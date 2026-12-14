package com.ianmusica.android.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.net.URLEncoder
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** 动态歌曲封面的画面比例形态。 */
enum class DynamicCoverAspect {
    /** 1:1 方形封面：在唱片封面框内无缝循环播放。 */
    SQUARE_1_1,

    /** 3:4 竖版全宽封面：在手机播放页顶部全宽沉浸融合展示。 */
    PORTRAIT_3_4,
}

/** 解析完成的动态歌曲封面播放源（兼容 QQ 音乐本地缓存 MP4 与 Apple Music 公开 HLS 流）。 */
data class ResolvedDynamicCover(
    val uri: String,
    val aspect: DynamicCoverAspect,
    val isHls: Boolean,
    val provider: String,
)

/** 候选动态封面 VID（`square=true` 为 1:1 方形，`false` 为 3:4 竖版）。 */
data class DynamicCoverVid(
    val vid: String,
    val square: Boolean,
    val source: String,
)

/** 解析得到的 QQ 音乐动态封面直链元信息（严格校验 `videoType == 8`、`code == 0` 及官方视频域名）。 */
data class DynamicCoverSource(
    val vid: String,
    val url: String,
    val filetype: Int,
    val width: Int = 0,
    val height: Int = 0,
    val durationSeconds: Int = 0,
    val expireSeconds: Int = 3600,
    val squareHint: Boolean = true,
) {
    fun resolvedAspect(): DynamicCoverAspect = when {
        width > 0 && height > 0 -> if (height > width * 1.12f) {
            DynamicCoverAspect.PORTRAIT_3_4
        } else {
            DynamicCoverAspect.SQUARE_1_1
        }
        squareHint -> DynamicCoverAspect.SQUARE_1_1
        else -> DynamicCoverAspect.PORTRAIT_3_4
    }
}

/** Apple Music 公开专辑页解析出的 3:4 与 1:1 动态封面 HLS 地址。 */
data class AppleEditorialVideos(
    val tallUrl: String? = null,
    val squareUrl: String? = null,
) {
    val isEmpty: Boolean get() = tallUrl == null && squareUrl == null
}

/** 单曲详情 `track_info` 提取结果：除动态封面 VID 外同时补全缺失的专辑名、歌名与歌手，提升 Apple Music 兜底命中率。 */
data class SongCoverLookup(
    val vids: List<DynamicCoverVid> = emptyList(),
    val albumMid: String = "",
    val albumName: String = "",
    val songTitle: String = "",
    val artist: String = "",
)

/**
 * 动态歌曲封面协议与本地循环缓存管理器（QQ 音乐为主 + Apple Music 公开 `mvod` HLS 兜底）：
 *
 * 1. **QQ 音乐官方通道（优先）**：
 *    - 单曲 `music.pf_song_detail_svr.get_song_detail` → `track_info.vs[25]`（3:4 竖版）与 `vs[10]`（1:1 方形）+ `album.mid`；
 *    - 专辑 `music.musichallAlbum.AlbumInfoServer.GetAlbumDetail`（`albumMId`）→ `basicInfo.dynamicCoverVid` / `headVideoVid` / `headMediaList[]`；
 *    - `music.stream.MvUrlProxy.GetMvUrls` → `code == 0 && videoType == 8 && duration in 1..120`，仅放行 `.stream.tencentmusic.com` `.mp4` 并升级 HTTPS，
 *      命中后落盘至 `cacheDir/dynamic-cover/{vid}-{filetype}.mp4`（64MB LRU 淘汰）零重复流量。
 * 2. **Apple Music 公开动态封面兜底**：
 *    - 当 QQ 音乐无官方动态封面且已知专辑/歌名与歌手时，按语言选择 `hk`/`us` 商店调用公开 iTunes Search API 精确核验歌手与专辑名；
 *    - 拉取对应 `music.apple.com` 公开专辑页 HTML，提取 `tallVideoArtwork`（3:4）与 `squareVideoArtwork`（1:1）对应的
 *      `https://mvod.itunes.apple.com/...m3u8` HLS 流（短超时 5s + 1h 正向 / 15min 负向缓存，严格域名白名单）。
 */
@Singleton
class DynamicCoverProtocol @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicuClient: MusicuClient,
    private val jsonParser: QQMusicJsonParser,
    private val httpTransport: HttpTransport,
) {

    companion object {
        private const val TAG = "DynamicCover"
        private const val MAX_MEMORY_CACHE_ENTRIES = 96
        private const val NEGATIVE_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val TRANSIENT_FAILURE_CACHE_TTL_MS = 20 * 1000L
        private const val MAX_POSITIVE_TTL_SECONDS = 3600L
        private const val MAX_DISK_CACHE_BYTES = 64L * 1024L * 1024L
        private const val MAX_BATCH_VIDS = 4
        private const val MAX_HEAD_MEDIA_SCAN = 32
        private const val MAX_DYNAMIC_COVER_DURATION_SECONDS = 120
        private const val APPLE_HTML_MAX_BYTES = 2_500_000

        private val VALID_VID_REGEX = Regex("""^[A-Za-z0-9]{1,64}$""")
        private val ALBUM_MID_FROM_URL_REGEX = Regex("""T002(?:R\d+x\d+)?M000([A-Za-z0-9]+)""")
        private val APPLE_MVOD_URL_REGEX = Regex("""https://mvod\.itunes\.apple\.com/[A-Za-z0-9_./%-]+\.m3u8""")
        private val APPLE_STOREFRONT_REGEX = Regex("""^(https://music\.apple\.com)/[a-z]{2}(/album/.*)$""")
        private val PAREN_SUFFIX_REGEX = Regex("""[\(\[（【].*?[\)\]）】]""")
        private val NON_WORD_REGEX = Regex("""[\s\p{Punct}·•・，。！？、：；“”‘’《》【】（）\-_]+""")
        private val CJK_CHAR_REGEX = Regex("""[\u4E00-\u9FFF\u3400-\u4DBF\u3040-\u30FF\uAC00-\uD7AF]""")
        private val LATIN_RUN_REGEX = Regex("""[a-z0-9]+(?:\s+[a-z0-9]+)*""")
        private val CJK_RUN_REGEX = Regex("""[\u4E00-\u9FFF\u3400-\u4DBF\u3040-\u30FF\uAC00-\uD7AF]+""")

        /** Android 12+ 内置 ICU 繁简转换器（零包体积开销；JVM 单测环境不可用时自动退回内置常用音乐繁简映射表）。 */
        private val icuTradToSimp: Any? by lazy {
            runCatching {
                val clazz = Class.forName("android.icu.text.Transliterator")
                val method = clazz.getMethod("getInstance", String::class.java)
                method.invoke(null, "Traditional-Simplified")
            }.getOrNull()
        }

        private val icuTransliterateMethod by lazy {
            runCatching {
                icuTradToSimp?.javaClass?.getMethod("transliterate", String::class.java)
            }.getOrNull()
        }

        private val FALLBACK_TRAD_TO_SIMP: Map<Char, Char> = mapOf(
            '倫' to '伦', '鄧' to '邓', '陳' to '陈', '張' to '张', '學' to '学', '劉' to '刘',
            '華' to '华', '傑' to '杰', '偉' to '伟', '葉' to '叶', '蕭' to '萧', '驚' to '惊',
            '嘆' to '叹', '號' to '号', '單' to '单', '純' to '纯', '蘇' to '苏', '瀧' to '泷',
            '榮' to '荣', '孫' to '孙', '謙' to '谦', '說' to '说', '許' to '许', '樂' to '乐',
            '愛' to '爱', '夢' to '梦', '風' to '风', '聽' to '听', '聲' to '声', '麗' to '丽',
            '歲' to '岁', '無' to '无', '與' to '与', '這' to '这', '為' to '为', '對' to '对',
            '國' to '国', '時' to '时', '點' to '点', '開' to '开', '關' to '关', '飛' to '飞',
            '雲' to '云', '藍' to '蓝', '紅' to '红', '黃' to '黄', '靈' to '灵', '動' to '动',
            '畫' to '画', '書' to '书', '語' to '语', '話' to '话', '詞' to '词', '輯' to '辑',
            '錄' to '录', '選' to '选', '萬' to '万', '億' to '亿', '雙' to '双', '見' to '见',
            '親' to '亲', '記' to '记', '憶' to '忆', '戀' to '恋', '傷' to '伤', '淚' to '泪',
            '願' to '愿', '離' to '离', '過' to '过', '來' to '来', '後' to '后', '裡' to '里',
            '邊' to '边', '間' to '间', '陽' to '阳', '陰' to '阴', '電' to '电', '車' to '车',
            '機' to '机', '場' to '场', '門' to '门', '問' to '问', '題' to '题', '舊' to '旧',
            '長' to '长', '東' to '东', '當' to '当', '從' to '从', '進' to '进', '還' to '还',
            '會' to '会', '讓' to '让', '給' to '给', '樣' to '样', '覺' to '觉', '經' to '经',
            '總' to '总', '應' to '应', '該' to '该', '頭' to '头', '臉' to '脸', '體' to '体',
            '氣' to '气', '實' to '实', '際' to '际', '碼' to '码', '網' to '网', '絡' to '络',
            '線' to '线', '錯' to '错', '難' to '难', '誰' to '谁', '嗎' to '吗', '麼' to '么',
            '幾' to '几', '隻' to '只', '條' to '条', '個' to '个', '們' to '们', '寶' to '宝',
            '貝' to '贝', '烏' to '乌', '醬' to '酱', '啟' to '启', '紀' to '纪', '節' to '节',
            '慶' to '庆', '歡' to '欢', '謝' to '谢', '絕' to '绝', '緣' to '缘', '獨' to '独',
            '溫' to '温', '輕' to '轻', '緩' to '缓', '園' to '园', '劇' to '剧', '戲' to '戏',
            '臺' to '台', '灣' to '湾', '粵' to '粤', '閩' to '闽', '島' to '岛',
            '歸' to '归', '塵' to '尘', '煙' to '烟', '燈' to '灯', '燒' to '烧', '鐵' to '铁',
            '銀' to '银', '鏡' to '镜', '鐘' to '钟', '響' to '响', '顆' to '颗', '顏' to '颜',
        )

        internal fun toSimplifiedChinese(raw: String): String {
            if (raw.isBlank() || !CJK_CHAR_REGEX.containsMatchIn(raw)) return raw
            val icu = icuTradToSimp
            val method = icuTransliterateMethod
            if (icu != null && method != null) {
                val converted = runCatching { method.invoke(icu, raw) as? String }.getOrNull()
                if (!converted.isNullOrEmpty()) return converted
            }
            val sb = StringBuilder(raw.length)
            for (ch in raw) {
                sb.append(FALLBACK_TRAD_TO_SIMP[ch] ?: ch)
            }
            return sb.toString()
        }

        /** 从 QQ 音乐 `T002...M000{albumMid}` 封面 URL 反推专辑 MID；单曲图 `T062...` 返回空串。 */
        fun extractAlbumMidFromCoverUrl(coverUrl: String): String {
            if (coverUrl.isBlank()) return ""
            return ALBUM_MID_FROM_URL_REGEX.find(coverUrl)?.groupValues?.getOrNull(1).orEmpty()
        }

        /** 解析专辑 `basicInfo` 节点中的动态封面候选 VID。 */
        fun parseAlbumCoverCandidates(basicInfo: JSONObject?): List<DynamicCoverVid> {
            if (basicInfo == null) return emptyList()
            val out = ArrayList<DynamicCoverVid>(MAX_BATCH_VIDS)
            val seen = HashSet<String>()

            fun addCandidate(rawVid: String?, square: Boolean, source: String) {
                if (out.size >= MAX_BATCH_VIDS) return
                val vid = rawVid?.trim().orEmpty()
                if (vid.isEmpty() || !VALID_VID_REGEX.matches(vid) || !seen.add(vid)) return
                out.add(DynamicCoverVid(vid = vid, square = square, source = source))
            }

            addCandidate(basicInfo.optString("dynamicCoverVid", ""), square = false, source = "album_dynamic")
            addCandidate(basicInfo.optString("headVideoVid", ""), square = false, source = "album_head")

            val headMedia = basicInfo.optJSONArray("headMediaList")
            if (headMedia != null) {
                val limit = minOf(headMedia.length(), MAX_HEAD_MEDIA_SCAN)
                for (i in 0 until limit) {
                    if (out.size >= MAX_BATCH_VIDS) break
                    val item = headMedia.optJSONObject(i) ?: continue
                    val vid = item.optString("vid", "")
                    val isSquare = item.optInt("width", 0).let { w ->
                        val h = item.optInt("height", 0)
                        w > 0 && h > 0 && w == h
                    }
                    addCandidate(vid, square = isSquare, source = "album_head_list")
                }
            }
            return out
        }

        /** 解析单曲详情 `track_info` 中的 `vs[10]`（1:1）/ `vs[25]`（3:4）动态封面 VID 及兜底 `albumMid`。 */
        fun parseSongCoverCandidates(trackInfo: JSONObject?): Pair<List<DynamicCoverVid>, String> {
            val lookup = parseSongCoverMetadata(trackInfo)
            return lookup.vids to lookup.albumMid
        }

        /** 解析单曲详情 `track_info` 中的动态封面 VID 以及专辑 MID、专辑名、歌名、歌手。 */
        fun parseSongCoverMetadata(trackInfo: JSONObject?): SongCoverLookup {
            if (trackInfo == null) return SongCoverLookup()
            val out = ArrayList<DynamicCoverVid>(2)
            val seen = HashSet<String>()

            val vs = trackInfo.optJSONArray("vs")
            if (vs != null) {
                if (vs.length() > 25) {
                    val v25 = vs.optString(25, "").trim()
                    if (VALID_VID_REGEX.matches(v25) && seen.add(v25)) {
                        out.add(DynamicCoverVid(vid = v25, square = false, source = "song_vs_25"))
                    }
                }
                if (vs.length() > 10) {
                    val v10 = vs.optString(10, "").trim()
                    if (VALID_VID_REGEX.matches(v10) && seen.add(v10)) {
                        out.add(DynamicCoverVid(vid = v10, square = true, source = "song_vs_10"))
                    }
                }
            }
            val albumObj = trackInfo.optJSONObject("album")
            val albumMid = albumObj?.optString("mid", "").orEmpty().trim()
            val albumName = albumObj?.optString("name", "").orEmpty().trim()
            val songTitle = trackInfo.optString("name", "").ifBlank { trackInfo.optString("title", "") }.trim()
            val singersArr = trackInfo.optJSONArray("singer")
            val artist = buildString {
                if (singersArr != null) {
                    for (i in 0 until singersArr.length()) {
                        val name = singersArr.optJSONObject(i)?.optString("name", "").orEmpty().trim()
                        if (name.isNotEmpty()) {
                            if (isNotEmpty()) append(" / ")
                            append(name)
                        }
                    }
                }
            }
            return SongCoverLookup(
                vids = out,
                albumMid = albumMid,
                albumName = albumName,
                songTitle = songTitle,
                artist = artist,
            )
        }

        /**
         * 解析 `GetMvUrls` 响应中的动态封面视频源。
         */
        fun parseMvUrls(data: JSONObject?, vids: List<String>): Map<String, List<DynamicCoverSource>> {
            if (data == null || vids.isEmpty()) return emptyMap()
            val result = LinkedHashMap<String, List<DynamicCoverSource>>()
            for (vid in vids) {
                val vidNode = data.optJSONObject(vid) ?: continue
                val outerDuration = vidNode.optInt("duration", 0)
                val mp4Arr = vidNode.optJSONArray("mp4") ?: continue
                val sources = ArrayList<DynamicCoverSource>()

                for (i in 0 until mp4Arr.length()) {
                    val item = mp4Arr.optJSONObject(i) ?: continue
                    if (item.optInt("code", -1) != 0) continue
                    val videoType = item.optInt("videoType", item.optInt("video_type", -1))
                    if (videoType != 8) continue
                    val duration = item.optInt("duration", outerDuration)
                    if (duration <= 0 || duration > MAX_DYNAMIC_COVER_DURATION_SECONDS) continue

                    val url = pickValidatedCoverUrl(item) ?: continue
                    val filetype = item.optInt("filetype", 0)
                    val width = item.optInt("width", 0)
                    val height = item.optInt("height", 0)
                    val expire = item.optInt("expire", 3600).takeIf { it > 0 } ?: 3600
                    sources.add(
                        DynamicCoverSource(
                            vid = vid,
                            url = url,
                            filetype = filetype,
                            width = width,
                            height = height,
                            durationSeconds = duration,
                            expireSeconds = expire,
                        ),
                    )
                }

                if (sources.isNotEmpty()) {
                    result[vid] = sources.sortedByDescending { it.filetype }
                }
            }
            return result
        }

        /** 按展示位置偏好（手机全屏竖版优先，专辑详情/平板方形优先）与最高清晰度挑选最优动态封面。 */
        fun selectBest(
            sourcesByVid: Map<String, List<DynamicCoverSource>>,
            candidates: List<DynamicCoverVid>,
            preferSquare: Boolean = false,
        ): DynamicCoverSource? {
            if (sourcesByVid.isEmpty()) return null
            val vidSquareMap = candidates.associate { it.vid to it.square }
            val all = sourcesByVid.values.flatten().map { src ->
                src.copy(squareHint = vidSquareMap[src.vid] ?: true)
            }
            if (all.isEmpty()) return null

            return all.sortedWith(
                compareByDescending<DynamicCoverSource> { src ->
                    val isSquare = src.resolvedAspect() == DynamicCoverAspect.SQUARE_1_1
                    isSquare == preferSquare
                }.thenByDescending { it.filetype },
            ).firstOrNull()
        }

        internal fun sanitizeCoverMp4Url(raw: String): String? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (!host.endsWith(".stream.tencentmusic.com")) return null
            if (!uri.userInfo.isNullOrEmpty()) return null
            if (uri.port != -1 && uri.port != 80 && uri.port != 443) return null
            val path = uri.path?.lowercase() ?: return null
            if (!path.endsWith(".mp4")) return null
            return if (trimmed.startsWith("http://")) {
                "https://" + trimmed.removePrefix("http://")
            } else {
                trimmed
            }
        }

        /** 仅放行 Apple Music 官方 `https://mvod.itunes.apple.com/...m3u8` 动态封面流。 */
        internal fun sanitizeAppleMvodUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("https://")) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (host != "mvod.itunes.apple.com") return null
            if (!uri.userInfo.isNullOrEmpty()) return null
            if (uri.port != -1 && uri.port != 443) return null
            val path = uri.path?.lowercase() ?: return null
            if (!path.endsWith(".m3u8")) return null
            return trimmed
        }

        /** 仅放行官方 `https://music.apple.com/...` 专辑页地址。 */
        internal fun sanitizeAppleAlbumPageUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("https://")) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (host != "music.apple.com") return null
            if (!uri.userInfo.isNullOrEmpty()) return null
            if (uri.port != -1 && uri.port != 443) return null
            val path = uri.path?.lowercase() ?: return null
            if (!path.contains("/album/")) return null
            return trimmed
        }

        /**
         * 从 Apple Music 公开专辑页 HTML 中提取 3:4 竖版与 1:1 方形动态封面 HLS 流地址。
         *
         * 页面内嵌 JSON 使用 `"squareVideoArtwork"` / `"tallVideoArtwork"`（或 `"editorialVideo"`）标记对应 `.m3u8`；
         * 通过就近上下文归类，零 HTML 解析库依赖。
         */
        fun parseAppleMusicEditorialVideos(html: String): AppleEditorialVideos {
            if (html.isBlank()) return AppleEditorialVideos()
            var tallUrl: String? = null
            var squareUrl: String? = null
            val unlabelled = LinkedHashSet<String>()

            for (match in APPLE_MVOD_URL_REGEX.findAll(html)) {
                val clean = sanitizeAppleMvodUrl(match.value) ?: continue
                // Apple 专辑页内嵌 JSON 的 previewFrame 对象约 420-800 字符，扩大回溯窗至 1600 避免漏掉 tallVideoArtwork 键
                val ctxStart = (match.range.first - 1600).coerceAtLeast(0)
                val ctxEnd = (match.range.last + 160).coerceAtMost(html.length)
                val beforeCtx = html.substring(ctxStart, match.range.first)
                val aroundCtx = html.substring(ctxStart, ctxEnd)

                val tallIdx = maxOf(
                    beforeCtx.lastIndexOf("tallVideoArtwork"),
                    beforeCtx.lastIndexOf("motionDetailTall"),
                    beforeCtx.lastIndexOf("motionFullVideo"),
                )
                val squareIdx = maxOf(
                    beforeCtx.lastIndexOf("squareVideoArtwork"),
                    beforeCtx.lastIndexOf("motionDetailSquare"),
                    beforeCtx.lastIndexOf("editorial-video--cover"),
                )

                when {
                    tallIdx > squareIdx && tallIdx >= 0 -> if (tallUrl == null) tallUrl = clean
                    squareIdx > tallIdx && squareIdx >= 0 -> if (squareUrl == null) squareUrl = clean
                    aroundCtx.contains("tallVideo", ignoreCase = true) -> if (tallUrl == null) tallUrl = clean
                    aroundCtx.contains("squareVideo", ignoreCase = true) -> if (squareUrl == null) squareUrl = clean
                    else -> unlabelled.add(clean)
                }
            }

            if (squareUrl == null && unlabelled.isNotEmpty()) {
                squareUrl = unlabelled.first()
            }
            return AppleEditorialVideos(tallUrl = tallUrl, squareUrl = squareUrl)
        }

        /**
         * 从 iTunes Search API 返回结果中挑选与当前歌曲/专辑严格匹配的 Apple Music 专辑页 URL 候选列表
         *（按匹配度降序去重，且完整专辑优先于 `- Single` / `- EP` 单曲版，防止跨歌手误播）。
         */
        fun pickTopItunesAlbumUrls(
            searchJson: JSONObject?,
            albumName: String,
            songTitle: String,
            artist: String,
            maxResults: Int = 2,
        ): List<String> {
            val results = searchJson?.optJSONArray("results") ?: return emptyList()
            val targetArtist = normalizeForMatch(artist)
            val targetAlbum = normalizeForMatch(albumName)
            val targetSong = normalizeForMatch(songTitle)
            if (targetAlbum.isEmpty() && targetSong.isEmpty()) return emptyList()

            val scored = ArrayList<Pair<String, Float>>()
            val seenCleanPaths = HashSet<String>()

            for (i in 0 until minOf(results.length(), 10)) {
                val item = results.optJSONObject(i) ?: continue
                val pageUrl = sanitizeAppleAlbumPageUrl(item.optString("collectionViewUrl", "")) ?: continue
                val rawCollectionName = item.optString("collectionName", "")
                val candArtist = normalizeForMatch(item.optString("artistName", ""))
                val candAlbum = normalizeForMatch(rawCollectionName)
                val candTrack = normalizeForMatch(item.optString("trackName", ""))

                val artistScore = if (targetArtist.isEmpty()) 0.6f else bestArtistSimilarity(targetArtist, candArtist)
                if (targetArtist.isNotEmpty() && artistScore < 0.45f) continue

                val albumScore = if (targetAlbum.isNotEmpty()) textSimilarity(targetAlbum, candAlbum) else 0f
                val trackScore = if (targetSong.isNotEmpty()) {
                    maxOf(textSimilarity(targetSong, candTrack), textSimilarity(targetSong, candAlbum))
                } else 0f
                val contentScore = maxOf(albumScore, trackScore)
                if (contentScore < 0.48f) continue

                // 若用户传了完整专辑名，轻微降权 "- Single" 版本，优先访问常带动态封面的完整专辑页
                val singlePenalty = if (
                    targetAlbum.isNotEmpty() &&
                    rawCollectionName.contains("- Single", ignoreCase = true) &&
                    !albumName.contains("Single", ignoreCase = true)
                ) 0.06f else 0f

                val combined = contentScore * 0.62f + artistScore * 0.38f - singlePenalty
                val dedupKey = pageUrl.substringBefore('?')
                if (seenCleanPaths.add(dedupKey)) {
                    scored.add(pageUrl to combined)
                }
            }
            return scored.sortedByDescending { it.second }.take(maxResults).map { it.first }
        }

        /** 兼容单条返回签名：返回最高匹配度的 Apple Music 专辑页 URL。 */
        fun pickBestItunesAlbumUrl(
            searchJson: JSONObject?,
            albumName: String,
            songTitle: String,
            artist: String,
        ): String? = pickTopItunesAlbumUrls(
            searchJson = searchJson,
            albumName = albumName,
            songTitle = songTitle,
            artist = artist,
            maxResults = 1,
        ).firstOrNull()

        internal fun normalizeForMatch(raw: String): String {
            if (raw.isBlank()) return ""
            val simplified = toSimplifiedChinese(raw)
            val stripped = PAREN_SUFFIX_REGEX.replace(simplified, " ")
            val cleaned = NON_WORD_REGEX.replace(stripped, " ").trim().lowercase()
            return if (cleaned.isNotEmpty()) cleaned else NON_WORD_REGEX.replace(simplified, " ").trim().lowercase()
        }

        private fun expandArtistSegments(normalized: String): List<String> {
            val out = LinkedHashSet<String>()
            if (normalized.isNotEmpty()) out.add(normalized)
            normalized.split('/', ',', '&', '、').forEach { part ->
                val p = part.trim()
                if (p.isNotEmpty()) {
                    out.add(p)
                    // 拆分中英复合艺名（如 "g e m 邓紫棋" → "g e m" + "邓紫棋"）
                    CJK_RUN_REGEX.findAll(p).forEach { m ->
                        if (m.value.length >= 2) out.add(m.value)
                    }
                    LATIN_RUN_REGEX.findAll(p).forEach { m ->
                        if (m.value.replace(" ", "").length >= 2) out.add(m.value)
                    }
                }
            }
            return out.toList()
        }

        private fun bestArtistSimilarity(target: String, candidate: String): Float {
            if (target.isEmpty() || candidate.isEmpty()) return 0f
            val targetParts = expandArtistSegments(target)
            val candParts = expandArtistSegments(candidate)
            var best = textSimilarity(target, candidate)
            for (tp in targetParts) {
                for (cp in candParts) {
                    val score = textSimilarity(tp, cp)
                    if (score > best) best = score
                }
            }
            return best
        }

        /** 兼容中英混排及繁简字形差异（如 `周杰伦` ↔ `周杰倫`、`最伟大的作品` ↔ `最偉大的作品`）的相似度评估。 */
        internal fun textSimilarity(a: String, b: String): Float {
            if (a.isEmpty() || b.isEmpty()) return 0f
            if (a == b) return 1f
            val compactA = a.replace(" ", "")
            val compactB = b.replace(" ", "")
            if (compactA == compactB) return 1f
            if (compactA.length >= 2 && compactB.length >= 2 &&
                (compactA.contains(compactB) || compactB.contains(compactA))
            ) {
                val ratio = minOf(compactA.length, compactB.length).toFloat() /
                    maxOf(compactA.length, compactB.length).toFloat()
                return (0.72f + 0.25f * ratio).coerceAtMost(0.98f)
            }
            val aHasCjk = CJK_CHAR_REGEX.containsMatchIn(compactA)
            val bHasCjk = CJK_CHAR_REGEX.containsMatchIn(compactB)
            return if (aHasCjk || bHasCjk) {
                val setA = compactA.toSet()
                val setB = compactB.toSet()
                val inter = setA.intersect(setB).size
                val denom = maxOf(setA.size, setB.size).coerceAtLeast(1)
                inter.toFloat() / denom.toFloat()
            } else {
                val tokensA = a.split(' ').filter { it.isNotEmpty() }.toSet()
                val tokensB = b.split(' ').filter { it.isNotEmpty() }.toSet()
                val inter = tokensA.intersect(tokensB).size
                val denom = maxOf(tokensA.size, tokensB.size).coerceAtLeast(1)
                inter.toFloat() / denom.toFloat()
            }
        }

        private fun pickValidatedCoverUrl(entry: JSONObject): String? {
            for (key in listOf("freeflow_url", "url", "comm_url", "validUrl")) {
                val arr = entry.optJSONArray(key)
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        sanitizeCoverMp4Url(arr.optString(i, ""))?.let { return it }
                    }
                } else {
                    sanitizeCoverMp4Url(entry.optString(key, ""))?.let { return it }
                }
            }
            return null
        }
    }

    private data class CacheEntry(
        val resolved: ResolvedDynamicCover?,
        val expiresAtMs: Long,
    )

    private val memoryCache = object : LinkedHashMap<String, CacheEntry>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_MEMORY_CACHE_ENTRIES
    }

    private val appleClient by lazy {
        httpTransport.okHttpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private fun cacheKey(
        songMid: String,
        albumMid: String,
        albumName: String,
        title: String,
        artist: String,
        preferSquare: Boolean,
    ): String = listOf(
        songMid.trim(),
        albumMid.trim(),
        albumName.trim().lowercase(),
        title.trim().lowercase(),
        artist.trim().lowercase(),
        preferSquare.toString(),
    ).joinToString("|")

    /**
     * 解析当前曲目或专辑的动态歌曲封面（QQ 音乐本地缓存 MP4 优先，无匹配时自动走 Apple Music 公开 HLS 兜底）。
     */
    suspend fun resolveCover(
        songMid: String = "",
        albumMid: String = "",
        coverUrl: String = "",
        title: String = "",
        albumName: String = "",
        artist: String = "",
        wifiOnly: Boolean = false,
        preferSquare: Boolean = false,
    ): ResolvedDynamicCover? = withContext(Dispatchers.IO) {
        val cleanSongMid = songMid.trim()
        val resolvedAlbumMid = albumMid.trim().ifEmpty { extractAlbumMidFromCoverUrl(coverUrl) }
        val cleanTitle = title.trim()
        val cleanAlbumName = albumName.trim()
        val cleanArtist = artist.trim()
        if (cleanSongMid.isEmpty() && resolvedAlbumMid.isEmpty() && cleanAlbumName.isEmpty() && cleanTitle.isEmpty()) {
            return@withContext null
        }

        val key = cacheKey(cleanSongMid, resolvedAlbumMid, cleanAlbumName, cleanTitle, cleanArtist, preferSquare)
        val now = System.currentTimeMillis()
        val cached = synchronized(memoryCache) { memoryCache[key] }
        if (cached != null && cached.expiresAtMs > now) {
            val hit = cached.resolved ?: return@withContext null
            // 本地缓存文件仍在则允许直接复用；远程 HLS 流仍受仅 Wi-Fi 守卫约束
            if (hit.uri.startsWith("file:") || !wifiOnly || isUnmeteredOrWifi()) {
                return@withContext hit
            }
            return@withContext null
        }

        if (wifiOnly && !isUnmeteredOrWifi()) {
            return@withContext null
        }

        // 1. QQ 音乐官方动态封面（同时从 get_song_detail 回填缺失的专辑名/歌名/歌手）
        val qqResult = fetchBestQqSourceWithMetadata(cleanSongMid, resolvedAlbumMid, preferSquare)
        val qqSource = qqResult.source
        if (qqSource != null) {
            val localFile = cacheFileFor(qqSource)
            val mediaUri = if (localFile.exists() && localFile.length() > 1024L) {
                localFile.setLastModified(now)
                localFile.toURI().toString()
            } else {
                downloadToCache(qqSource, localFile)?.toURI()?.toString() ?: qqSource.url
            }
            val resolved = ResolvedDynamicCover(
                uri = mediaUri,
                aspect = qqSource.resolvedAspect(),
                isHls = false,
                provider = "qq",
            )
            val ttlMs = minOf(qqSource.expireSeconds.toLong(), MAX_POSITIVE_TTL_SECONDS) * 1000L
            synchronized(memoryCache) { memoryCache[key] = CacheEntry(resolved, now + ttlMs) }
            Log.i(TAG, "命中 QQ 动态封面 aspect=${resolved.aspect} songMid=$cleanSongMid")
            return@withContext resolved
        }

        // 2. Apple Music 公开动态封面（mvod HLS）兜底：优先使用补全后的专辑名/歌名/歌手
        val effectiveAlbumName = cleanAlbumName.ifBlank { qqResult.fetchedAlbumName }
        val effectiveTitle = cleanTitle.ifBlank { qqResult.fetchedTitle }
        val effectiveArtist = cleanArtist.ifBlank { qqResult.fetchedArtist }
        val appleOutcome = fetchAppleMusicDynamicCover(
            albumName = effectiveAlbumName,
            songTitle = effectiveTitle,
            artist = effectiveArtist,
            preferSquare = preferSquare,
        )
        val ttlMs = when {
            appleOutcome.resolved != null -> MAX_POSITIVE_TTL_SECONDS * 1000L
            appleOutcome.hadNetworkError -> TRANSIENT_FAILURE_CACHE_TTL_MS
            else -> NEGATIVE_CACHE_TTL_MS
        }
        synchronized(memoryCache) { memoryCache[key] = CacheEntry(appleOutcome.resolved, now + ttlMs) }
        if (appleOutcome.resolved != null) {
            Log.i(TAG, "命中 Apple Music 动态封面 aspect=${appleOutcome.resolved.aspect} album=$effectiveAlbumName")
        }
        appleOutcome.resolved
    }

    private data class QqFetchOutcome(
        val source: DynamicCoverSource?,
        val fetchedAlbumName: String = "",
        val fetchedTitle: String = "",
        val fetchedArtist: String = "",
    )

    private data class AppleFetchOutcome(
        val resolved: ResolvedDynamicCover?,
        val hadNetworkError: Boolean = false,
    )

    /** 兼容旧调用签名：返回动态封面可播放 URI。 */
    suspend fun resolveLocalMediaUri(
        songMid: String,
        albumMid: String,
        coverUrl: String,
        wifiOnly: Boolean,
        preferSquare: Boolean = false,
    ): String? = resolveCover(
        songMid = songMid,
        albumMid = albumMid,
        coverUrl = coverUrl,
        wifiOnly = wifiOnly,
        preferSquare = preferSquare,
    )?.uri

    private suspend fun fetchBestQqSourceWithMetadata(
        songMid: String,
        albumMid: String,
        preferSquare: Boolean,
    ): QqFetchOutcome {
        val candidates = ArrayList<DynamicCoverVid>(MAX_BATCH_VIDS)
        val seenVids = HashSet<String>()
        var effectiveAlbumMid = albumMid
        var fetchedAlbumName = ""
        var fetchedTitle = ""
        var fetchedArtist = ""

        if (songMid.isNotEmpty() && !songMid.startsWith("local_")) {
            val lookup = fetchSongCoverMetadata(songMid)
            lookup.vids.forEach { if (seenVids.add(it.vid)) candidates.add(it) }
            if (effectiveAlbumMid.isEmpty() && lookup.albumMid.isNotEmpty()) {
                effectiveAlbumMid = lookup.albumMid
            }
            fetchedAlbumName = lookup.albumName
            fetchedTitle = lookup.songTitle
            fetchedArtist = lookup.artist
        }

        if (effectiveAlbumMid.isNotEmpty() && candidates.size < MAX_BATCH_VIDS) {
            val albumVids = fetchAlbumCoverVids(effectiveAlbumMid)
            albumVids.forEach {
                if (candidates.size < MAX_BATCH_VIDS && seenVids.add(it.vid)) {
                    candidates.add(it)
                }
            }
        }

        if (candidates.isEmpty()) {
            return QqFetchOutcome(
                source = null,
                fetchedAlbumName = fetchedAlbumName,
                fetchedTitle = fetchedTitle,
                fetchedArtist = fetchedArtist,
            )
        }
        val vidList = candidates.take(MAX_BATCH_VIDS).map { it.vid }
        val urlsByVid = fetchUrls(vidList)
        return QqFetchOutcome(
            source = selectBest(urlsByVid, candidates, preferSquare = preferSquare),
            fetchedAlbumName = fetchedAlbumName,
            fetchedTitle = fetchedTitle,
            fetchedArtist = fetchedArtist,
        )
    }

    private fun fetchAppleMusicDynamicCover(
        albumName: String,
        songTitle: String,
        artist: String,
        preferSquare: Boolean,
    ): AppleFetchOutcome {
        if (albumName.isBlank() && songTitle.isBlank()) return AppleFetchOutcome(null)
        val primaryArtist = artist.split('/', ',', '、').firstOrNull().orEmpty().trim()
        val primaryQuery = buildString {
            append(albumName.ifBlank { songTitle })
            if (primaryArtist.isNotBlank()) {
                append(' ')
                append(primaryArtist)
            }
        }.trim()
        if (primaryQuery.isEmpty()) return AppleFetchOutcome(null)

        val preferHk = CJK_CHAR_REGEX.containsMatchIn(primaryQuery)
        val storefronts = if (preferHk) listOf("hk", "us") else listOf("us", "hk")
        val entity = if (albumName.isNotBlank()) "album" else "song"

        var hadNetworkError = false
        val candidateUrls = LinkedHashSet<String>()
        for (country in storefronts) {
            val (urls, netErr) = searchAppleAlbumPageUrls(
                term = primaryQuery,
                entity = entity,
                country = country,
                albumName = albumName,
                songTitle = songTitle,
                artist = artist,
            )
            if (netErr) hadNetworkError = true
            candidateUrls.addAll(urls)
            if (candidateUrls.size >= 2) break
        }
        // 专辑名未命中时，用歌名 + 歌手补查单曲所属专辑页
        if (candidateUrls.isEmpty() && albumName.isNotBlank() && songTitle.isNotBlank() && songTitle != albumName) {
            val songQuery = "$songTitle $primaryArtist".trim()
            val (urls, netErr) = searchAppleAlbumPageUrls(
                term = songQuery,
                entity = "song",
                country = storefronts.first(),
                albumName = albumName,
                songTitle = songTitle,
                artist = artist,
            )
            if (netErr) hadNetworkError = true
            candidateUrls.addAll(urls)
        }
        if (candidateUrls.isEmpty()) return AppleFetchOutcome(null, hadNetworkError = hadNetworkError)

        for (albumPageUrl in candidateUrls.take(2)) {
            val (html, netErr) = fetchApplePageHtmlWithCnFallback(albumPageUrl)
            if (netErr) hadNetworkError = true
            if (html.isNullOrBlank()) continue
            val videos = parseAppleMusicEditorialVideos(html)
            if (videos.isEmpty) continue

            val picked = if (preferSquare) {
                when {
                    videos.squareUrl != null -> ResolvedDynamicCover(
                        uri = videos.squareUrl,
                        aspect = DynamicCoverAspect.SQUARE_1_1,
                        isHls = true,
                        provider = "apple",
                    )
                    videos.tallUrl != null -> ResolvedDynamicCover(
                        uri = videos.tallUrl,
                        aspect = DynamicCoverAspect.PORTRAIT_3_4,
                        isHls = true,
                        provider = "apple",
                    )
                    else -> null
                }
            } else {
                when {
                    videos.tallUrl != null -> ResolvedDynamicCover(
                        uri = videos.tallUrl,
                        aspect = DynamicCoverAspect.PORTRAIT_3_4,
                        isHls = true,
                        provider = "apple",
                    )
                    videos.squareUrl != null -> ResolvedDynamicCover(
                        uri = videos.squareUrl,
                        aspect = DynamicCoverAspect.SQUARE_1_1,
                        isHls = true,
                        provider = "apple",
                    )
                    else -> null
                }
            }
            if (picked != null) return AppleFetchOutcome(picked, hadNetworkError = false)
        }
        return AppleFetchOutcome(null, hadNetworkError = hadNetworkError)
    }

    private fun searchAppleAlbumPageUrls(
        term: String,
        entity: String,
        country: String,
        albumName: String,
        songTitle: String,
        artist: String,
    ): Pair<List<String>, Boolean> {
        val encoded = runCatching { URLEncoder.encode(term, "UTF-8") }.getOrNull() ?: return emptyList<String>() to false
        val url = "https://itunes.apple.com/search?term=$encoded&entity=$entity&limit=8&country=$country"
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36")
                .get()
                .build()
            appleClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList<String>() to (resp.code >= 500 || resp.code == 429)
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return emptyList<String>() to false
                pickTopItunesAlbumUrls(JSONObject(raw), albumName, songTitle, artist, maxResults = 2) to false
            }
        } catch (e: Exception) {
            Log.d(TAG, "Apple Music 检索跳过 country=$country: ${e.message}")
            emptyList<String>() to true
        }
    }

    private fun fetchApplePageHtmlWithCnFallback(albumPageUrl: String): Pair<String?, Boolean> {
        val (primaryHtml, primaryErr) = fetchApplePageHtml(albumPageUrl)
        if (!primaryHtml.isNullOrBlank()) return primaryHtml to false
        val cnUrl = APPLE_STOREFRONT_REGEX.replace(albumPageUrl, "$1/cn$2")
        if (cnUrl != albumPageUrl && sanitizeAppleAlbumPageUrl(cnUrl) != null) {
            val (cnHtml, cnErr) = fetchApplePageHtml(cnUrl)
            if (!cnHtml.isNullOrBlank()) return cnHtml to false
            return null to (primaryErr || cnErr)
        }
        return null to primaryErr
    }

    private fun fetchApplePageHtml(albumPageUrl: String): Pair<String?, Boolean> {
        return try {
            val req = Request.Builder()
                .url(albumPageUrl)
                .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36")
                .get()
                .build()
            appleClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null to (resp.code >= 500 || resp.code == 429)
                val source = resp.body?.source() ?: return null to false
                source.request(APPLE_HTML_MAX_BYTES.toLong())
                val snapshot = source.buffer.clone()
                val size = minOf(snapshot.size, APPLE_HTML_MAX_BYTES.toLong())
                snapshot.readUtf8(size) to false
            }
        } catch (e: Exception) {
            Log.d(TAG, "Apple Music 专辑页抓取跳过: ${e.message}")
            null to true
        }
    }

    private suspend fun fetchAlbumCoverVids(albumMid: String): List<DynamicCoverVid> {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put(
                "req_0",
                musicuClient.module("music.musichallAlbum.AlbumInfoServer", "GetAlbumDetail") {
                    put("albumMId", albumMid)
                },
            )
        }
        val data = runCatching {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.PLAIN, MusicuClient.TimeoutTier.READ)
        }.onFailure { Log.w(TAG, "GetAlbumDetail 失败 albumMid=$albumMid", it) }.getOrNull()
        return parseAlbumCoverCandidates(data?.optJSONObject("basicInfo"))
    }

    private suspend fun fetchSongCoverMetadata(songMid: String): SongCoverLookup {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put(
                "req_0",
                musicuClient.module("music.pf_song_detail_svr", "get_song_detail") {
                    put("song_mid", songMid)
                    put("song_type", 0)
                },
            )
        }
        val data = runCatching {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.PLAIN, MusicuClient.TimeoutTier.READ)
        }.onFailure { Log.w(TAG, "get_song_detail 失败 songMid=$songMid", it) }.getOrNull()
        return parseSongCoverMetadata(data?.optJSONObject("track_info"))
    }

    private suspend fun fetchUrls(vids: List<String>): Map<String, List<DynamicCoverSource>> {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put(
                "req_0",
                musicuClient.module("music.stream.MvUrlProxy", "GetMvUrls") {
                    put("vids", JSONArray(vids))
                    put("request_type", 10003)
                    put("guid", java.util.UUID.randomUUID().toString().replace("-", ""))
                    put("videoformat", 1)
                    put("use_new_domain", 1)
                },
            )
        }
        val data = runCatching {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.PLAIN, MusicuClient.TimeoutTier.READ)
        }.onFailure { Log.w(TAG, "GetMvUrls 失败 vids=$vids", it) }.getOrNull()
        return parseMvUrls(data, vids)
    }

    /** 返回动态封面视频缓存目录当前占用的总字节数。 */
    fun diskCacheSizeBytes(): Long {
        val dir = File(context.cacheDir, "dynamic-cover")
        if (!dir.exists() || !dir.isDirectory) return 0L
        return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    /** 清空所有动态封面缓存文件与内存缓存，返回释放字节数。 */
    fun clearDiskCache(): Long {
        synchronized(memoryCache) { memoryCache.clear() }
        val dir = File(context.cacheDir, "dynamic-cover")
        if (!dir.exists() || !dir.isDirectory) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val len = file.length()
                if (file.delete()) freed += len
            }
        }
        return freed
    }

    private fun cacheDir(): File {
        return File(context.cacheDir, "dynamic-cover").apply { if (!exists()) mkdirs() }
    }

    private fun cacheFileFor(source: DynamicCoverSource): File {
        val dir = cacheDir()
        val safeVid = source.vid.filter { it.isLetterOrDigit() }
        return File(dir, "${safeVid}-${source.filetype}.mp4")
    }

    private fun downloadToCache(source: DynamicCoverSource, target: File): File? {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        return runCatching {
            val req = Request.Builder().url(source.url).get().build()
            httpTransport.okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body ?: return null
                body.byteStream().use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
            }
            if (tmp.length() <= 1024L) {
                tmp.delete()
                return null
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return null
            }
            trimDiskCache(target.parentFile)
            target
        }.onFailure {
            runCatching { tmp.delete() }
            Log.w(TAG, "动态封面落盘失败 vid=${source.vid}", it)
        }.getOrNull()
    }

    private fun trimDiskCache(dir: File?) {
        val files = dir?.listFiles { f -> f.isFile && f.name.endsWith(".mp4") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_DISK_CACHE_BYTES) return
        files.sortedBy { it.lastModified() }.forEach { f ->
            if (total <= MAX_DISK_CACHE_BYTES) return
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun isUnmeteredOrWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
