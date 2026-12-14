package com.ianmusica.android.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.ianmusica.android.domain.LocalTrackIds
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.net.URLEncoder
import java.util.LinkedHashMap
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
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

/** 解析完成的动态歌曲封面播放源（优先 Apple Music 国区/全球公开 HLS 流，次选本地缓存 MP4）。 */
data class ResolvedDynamicCover(
    val uri: String,
    val aspect: DynamicCoverAspect,
    val isHls: Boolean,
    val provider: String,
)

/** 动态封面解析结果与可读诊断状态（供「歌曲信息」抽屉直接展示来源、比例或失败原因）。 */
data class DynamicCoverLookupResult(
    val cover: ResolvedDynamicCover? = null,
    val status: String = "",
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
 * 动态歌曲封面协议与本地循环缓存管理器（Apple Music 国区优先 + 国际区与官方 MP4 兜底）：
 *
 * 1. **Apple Music 国区优先（`music.apple.com/cn`，国内 5G/Wi-Fi 免代理直连）**：
 *    - 直连 `https://music.apple.com/cn/search?term=...` 解析内嵌 `serialized-server-data` JSON，
 *      一次请求同时召回单曲与母专辑，严格核验歌手与歌名/专辑名并降权 Remix / Acoustic / Live / Single 衍生版；
 *    - 直抓 `https://music.apple.com/cn/album/...` 提取 `tallVideoArtwork`（3:4 全出血）与 `squareVideoArtwork`（1:1），
 *      若国区无命中再降级 iTunes Search（`hk`/`us`）且优先走 `/cn/` 专辑页；
 * 2. **官方 MP4 通道兜底（64MB LRU 本地循环缓存）**：
 *    - 单曲 `music.pf_song_detail_svr.get_song_detail` → `track_info.vs[25]` / `vs[10]` + `album.mid`；
 *    - 专辑 `music.musichallAlbum.AlbumInfoServer.GetAlbumDetail` → `basicInfo.dynamicCoverVid` / `headVideoVid` / `headMediaList[]`；
 *    - `music.stream.MvUrlProxy.GetMvUrls` → `code == 0 && videoType == 8 && duration in 1..120`，仅放行 `.stream.tencentmusic.com` `.mp4` 并升级 HTTPS。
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
        private const val APPLE_DESKTOP_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val APPLE_SERVER_DATA_PREFIX = """<script type="application/json" id="serialized-server-data">"""
        private const val MAX_CN_JSON_NODES = 40_000
        private const val MAX_CN_JSON_DEPTH = 24

        private val VALID_VID_REGEX = Regex("""^[A-Za-z0-9]{1,64}$""")
        private val ALBUM_MID_FROM_URL_REGEX = Regex("""T002(?:R\d+x\d+)?M000([A-Za-z0-9]+)""")
        private val APPLE_MVOD_URL_REGEX = Regex("""https://mvod\.itunes\.apple\.com/[A-Za-z0-9_./%-]+\.m3u8""")
        private val APPLE_STOREFRONT_REGEX = Regex("""^(https://music\.apple\.com)/[a-z]{2}(/album/.*)$""")
        private val PAREN_SUFFIX_REGEX = Regex("""[\(\[（【].*?[\)\]）】]""")
        private val NON_WORD_REGEX = Regex("""[\s\p{Punct}·•・，。！？、：；“”‘’《》【】（）\-_]+""")
        private val CJK_CHAR_REGEX = Regex("""[\u4E00-\u9FFF\u3400-\u4DBF\u3040-\u30FF\uAC00-\uD7AF]""")
        private val LATIN_RUN_REGEX = Regex("""[a-z0-9]+(?:\s+[a-z0-9]+)*""")
        private val CJK_RUN_REGEX = Regex("""[\u4E00-\u9FFF\u3400-\u4DBF\u3040-\u30FF\uAC00-\uD7AF]+""")
        private val DERIVATIVE_PENALTY_TAGS = listOf(
            "- Single",
            "Remix",
            "Acoustic",
            "Live",
            "Mixed",
            "Instrumental",
            "Karaoke",
            "Cover",
            "Piano Version",
            "Extended Version",
            "Sped Up",
        )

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

                // 降权单曲 / 混音 / 现场 / 不插电等衍生版（除非用户正在听的就是该版本），让带动态封面的母专辑稳居首位
                val rawSourceTitle = "$albumName $songTitle"
                val derivativePenalty = computeDerivativePenalty(
                    candidateLabel = "$rawCollectionName ${item.optString("trackName", "")}",
                    targetLabel = rawSourceTitle,
                )

                val combined = contentScore * 0.62f + artistScore * 0.38f - derivativePenalty
                val dedupKey = extractAppleAlbumIdKey(pageUrl)
                if (seenCleanPaths.add(dedupKey)) {
                    scored.add(pageUrl to combined)
                }
            }
            return scored.sortedByDescending { it.second }.take(maxResults).map { it.first }
        }

        internal fun computeDerivativePenalty(candidateLabel: String, targetLabel: String): Float {
            return DERIVATIVE_PENALTY_TAGS.sumOf { tag ->
                val inCandidate = candidateLabel.contains(tag, ignoreCase = true)
                val inTarget = targetLabel.contains(tag, ignoreCase = true)
                if (inCandidate && !inTarget) 0.08 else 0.0
            }.toFloat()
        }

        /** 清洗检索用主歌手名：去除括注译名（如 `"Ed Sheeran (艾德·希兰)"` → `"Ed Sheeran"`），避免污染 Apple 检索词。 */
        internal fun cleanQueryArtist(artist: String): String {
            val primary = artist.split('/', ',', '、').firstOrNull().orEmpty().trim()
            if (primary.isEmpty()) return ""
            val stripped = PAREN_SUFFIX_REGEX.replace(primary, " ").replace(Regex("""\s+"""), " ").trim()
            return stripped.ifEmpty { primary }
        }

        /**
         * 从 Apple Music 国区网页搜索（`https://music.apple.com/cn/search?term=...`）的 HTML 中解析内嵌
         * `serialized-server-data` JSON，严格按歌手 + 曲目/专辑相似度评分并按专辑 ID 去重返回最匹配的候选专辑页 URL。
         */
        fun parseAppleMusicCnSearchUrls(
            html: String,
            albumName: String,
            songTitle: String,
            artist: String,
            maxResults: Int = 3,
        ): List<String> {
            if (html.isBlank()) return emptyList()
            val startTag = html.indexOf(APPLE_SERVER_DATA_PREFIX)
            if (startTag < 0) return emptyList()
            val jsonStart = startTag + APPLE_SERVER_DATA_PREFIX.length
            val jsonEnd = html.indexOf("</script>", jsonStart)
            if (jsonEnd <= jsonStart) return emptyList()
            val jsonText = html.substring(jsonStart, jsonEnd).trim()
            if (jsonText.isEmpty()) return emptyList()

            val root: Any = runCatching {
                if (jsonText.startsWith("[")) JSONArray(jsonText) else JSONObject(jsonText)
            }.getOrNull() ?: return emptyList()

            val targetArtist = normalizeForMatch(artist)
            val targetAlbum = normalizeForMatch(albumName)
            val targetSong = normalizeForMatch(songTitle)
            if (targetAlbum.isEmpty() && targetSong.isEmpty()) return emptyList()
            val rawSourceTitle = "$albumName $songTitle"

            val bestByAlbumId = LinkedHashMap<String, Pair<String, Float>>()
            var visitedNodes = 0

            fun extractArtistFromSubtitle(rawSub: String): String {
                val trimmed = rawSub.trim()
                if (trimmed.isEmpty()) return ""
                val parts = trimmed.split('·', '•', '・').map { it.trim() }.filter { it.isNotEmpty() }
                return if (parts.size >= 2) parts.last() else trimmed
            }

            fun evaluateObject(obj: JSONObject) {
                val cd = obj.optJSONObject("contentDescriptor") ?: return
                val rawUrl = cd.optString("url", "")
                val cleanUrl = sanitizeAppleAlbumPageUrl(rawUrl) ?: return
                val kind = cd.optString("kind", "").lowercase()
                if (kind.isNotEmpty() && kind != "album" && kind != "song") return

                val rawTitle = obj.optString("title", "").ifBlank {
                    obj.optJSONArray("titleLinks")?.optJSONObject(0)?.optString("title", "").orEmpty()
                }.trim()
                if (rawTitle.isEmpty()) return

                val subtitleLinks = obj.optJSONArray("subtitleLinks")
                val rawArtist = buildString {
                    if (subtitleLinks != null) {
                        for (i in 0 until subtitleLinks.length()) {
                            val t = subtitleLinks.optJSONObject(i)?.optString("title", "").orEmpty().trim()
                            if (t.isNotEmpty()) {
                                if (isNotEmpty()) append(" / ")
                                append(extractArtistFromSubtitle(t))
                            }
                        }
                    }
                    if (isEmpty()) {
                        val sub = obj.optString("subtitle", "")
                        if (sub.isNotBlank()) append(extractArtistFromSubtitle(sub))
                    }
                }
                if (rawArtist.isBlank()) return

                val candArtist = normalizeForMatch(rawArtist)
                val artistScore = if (targetArtist.isEmpty()) 0.6f else bestArtistSimilarity(targetArtist, candArtist)
                if (targetArtist.isNotEmpty() && artistScore < 0.45f) return

                val candTitle = normalizeForMatch(rawTitle)
                val albumScore = if (targetAlbum.isNotEmpty()) textSimilarity(targetAlbum, candTitle) else 0f
                val songScore = if (targetSong.isNotEmpty()) textSimilarity(targetSong, candTitle) else 0f
                val contentScore = maxOf(albumScore, songScore)
                // 对母专辑节点（如搜 "Shape of You" 时返回 "÷ (Deluxe)" 专辑卡，标题是专辑名而非歌名）：
                // 若当前已同 ID 出现过匹配歌曲，或歌手完全匹配且用户搜索词即在同页结果首位，放行专辑节点
                val effectiveContentScore = when {
                    contentScore >= 0.48f -> contentScore
                    kind == "album" && artistScore >= 0.85f && targetAlbum.isEmpty() -> 0.56f
                    else -> return
                }

                val penalty = computeDerivativePenalty(rawTitle, rawSourceTitle)
                val albumBoost = if (kind == "album" && penalty == 0f) 0.03f else 0f
                val combined = effectiveContentScore * 0.62f + artistScore * 0.38f + albumBoost - penalty
                val dedupKey = extractAppleAlbumIdKey(cleanUrl)
                val canonicalUrl = cleanUrl.substringBefore('?')
                val existing = bestByAlbumId[dedupKey]
                if (existing == null || combined > existing.second) {
                    bestByAlbumId[dedupKey] = canonicalUrl to combined
                }
            }

            fun walk(node: Any?, depth: Int) {
                if (depth > MAX_CN_JSON_DEPTH || visitedNodes >= MAX_CN_JSON_NODES) return
                when (node) {
                    is JSONObject -> {
                        visitedNodes++
                        if (node.has("contentDescriptor")) {
                            evaluateObject(node)
                        }
                        val keys = node.keys()
                        while (keys.hasNext() && visitedNodes < MAX_CN_JSON_NODES) {
                            val child = node.opt(keys.next())
                            if (child is JSONObject || child is JSONArray) {
                                walk(child, depth + 1)
                            }
                        }
                    }
                    is JSONArray -> {
                        visitedNodes++
                        for (i in 0 until node.length()) {
                            if (visitedNodes >= MAX_CN_JSON_NODES) break
                            val child = node.opt(i)
                            if (child is JSONObject || child is JSONArray) {
                                walk(child, depth + 1)
                            }
                        }
                    }
                }
            }

            walk(root, 0)
            return bestByAlbumId.values
                .sortedByDescending { it.second }
                .take(maxResults)
                .map { it.first }
        }

        private val APPLE_ALBUM_ID_REGEX = Regex("""/album/(?:[^/]+/)?(\d+)""")

        internal fun extractAppleAlbumIdKey(pageUrl: String): String {
            return APPLE_ALBUM_ID_REGEX.find(pageUrl)?.groupValues?.getOrNull(1)
                ?: pageUrl.substringBefore('?')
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
        val lookup: DynamicCoverLookupResult,
        val expiresAtMs: Long,
    )

    private val memoryCache = object : LinkedHashMap<String, CacheEntry>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_MEMORY_CACHE_ENTRIES
    }

    private val appleClient by lazy {
        httpTransport.okHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    /** 同 key 并发去重（播放器与歌曲信息页同时查询只抓取一次 Apple/QQ）。 */
    private val inFlightLookups = ConcurrentHashMap<String, CompletableDeferred<DynamicCoverLookupResult>>()
    private val downloadLock = Any()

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
     * 解析当前曲目或专辑的动态歌曲封面（Apple Music 国区直连优先，无匹配时自动降级国际区与官方 MP4 兜底）。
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
    ): ResolvedDynamicCover? = resolveCoverWithDiagnostic(
        songMid = songMid,
        albumMid = albumMid,
        coverUrl = coverUrl,
        title = title,
        albumName = albumName,
        artist = artist,
        wifiOnly = wifiOnly,
        preferSquare = preferSquare,
    ).cover

    /** 解析当前曲目动态封面，并返回来源/比例/跳过或未命中原因，供「歌曲信息」面板展示。 */
    suspend fun resolveCoverWithDiagnostic(
        songMid: String = "",
        albumMid: String = "",
        coverUrl: String = "",
        title: String = "",
        albumName: String = "",
        artist: String = "",
        wifiOnly: Boolean = false,
        preferSquare: Boolean = false,
    ): DynamicCoverLookupResult = withContext(Dispatchers.IO) {
        val cleanSongMid = songMid.trim()
        val resolvedAlbumMid = albumMid.trim().ifEmpty { extractAlbumMidFromCoverUrl(coverUrl) }
        var effectiveTitle = title.trim()
        var effectiveAlbumName = albumName.trim()
        var effectiveArtist = artist.trim()
        if (cleanSongMid.isEmpty() && resolvedAlbumMid.isEmpty() && effectiveAlbumName.isEmpty() && effectiveTitle.isEmpty()) {
            return@withContext DynamicCoverLookupResult(null, "静态封面（缺少曲目信息）")
        }

        val key = cacheKey(cleanSongMid, resolvedAlbumMid, effectiveAlbumName, effectiveTitle, effectiveArtist, preferSquare)
        val now = System.currentTimeMillis()
        val cached = synchronized(memoryCache) { memoryCache[key] }
        if (cached != null && cached.expiresAtMs > now) {
            val hit = cached.lookup.cover
            if (hit == null) return@withContext cached.lookup
            // 本地缓存文件仍在则允许直接复用；远程 HLS 流仍受仅 Wi-Fi 守卫约束
            if (hit.uri.startsWith("file:") || !wifiOnly || isUnmeteredOrWifi()) {
                return@withContext cached.lookup
            }
            return@withContext DynamicCoverLookupResult(null, "已跳过（已开启仅 Wi-Fi 加载）")
        }

        if (wifiOnly && !isUnmeteredOrWifi()) {
            return@withContext DynamicCoverLookupResult(null, "已跳过（已开启仅 Wi-Fi 加载）")
        }

        val newDeferred = CompletableDeferred<DynamicCoverLookupResult>()
        val existing = inFlightLookups.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return@withContext existing.await()
        }

        try {
            val resolved = resolveCoverUncached(
                key = key,
                now = now,
                cleanSongMid = cleanSongMid,
                resolvedAlbumMid = resolvedAlbumMid,
                initialTitle = effectiveTitle,
                initialAlbumName = effectiveAlbumName,
                initialArtist = effectiveArtist,
                preferSquare = preferSquare,
            )
            newDeferred.complete(resolved)
            resolved
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightLookups.remove(key, newDeferred)
        }
    }

    private suspend fun resolveCoverUncached(
        key: String,
        now: Long,
        cleanSongMid: String,
        resolvedAlbumMid: String,
        initialTitle: String,
        initialAlbumName: String,
        initialArtist: String,
        preferSquare: Boolean,
    ): DynamicCoverLookupResult {
        var effectiveTitle = initialTitle
        var effectiveAlbumName = initialAlbumName
        var effectiveArtist = initialArtist

        // 若外部仅传入 songMid 而缺少歌名/专辑名，先向单曲详情补全元数据再检索 Apple Music 国区
        var prefetchedQqLookup: SongCoverLookup? = null
        if (effectiveTitle.isEmpty() && effectiveAlbumName.isEmpty() && cleanSongMid.isNotEmpty() && !LocalTrackIds.isLocalTrackId(cleanSongMid)) {
            val lookup = fetchSongCoverMetadata(cleanSongMid)
            prefetchedQqLookup = lookup
            effectiveTitle = lookup.songTitle
            effectiveAlbumName = lookup.albumName
            if (effectiveArtist.isEmpty()) effectiveArtist = lookup.artist
        }

        currentCoroutineContext().ensureActive()

        // 1. Apple Music 优先（国区 music.apple.com/cn 直连搜索 + 专辑页优先，未命中再降级 iTunes 国际区）
        val appleOutcome = fetchAppleMusicDynamicCover(
            albumName = effectiveAlbumName,
            songTitle = effectiveTitle,
            artist = effectiveArtist,
            preferSquare = preferSquare,
        )
        if (appleOutcome.resolved != null) {
            val status = formatHitStatus(appleOutcome.resolved)
            val result = DynamicCoverLookupResult(appleOutcome.resolved, status)
            synchronized(memoryCache) {
                memoryCache[key] = CacheEntry(result, now + MAX_POSITIVE_TTL_SECONDS * 1000L)
            }
            Log.i(TAG, "命中 $status album=$effectiveAlbumName title=$effectiveTitle")
            return result
        }

        currentCoroutineContext().ensureActive()

        // 2. 官方 MP4 通道兜底（同时回填单曲详情里可能补出的完整专辑名）
        val qqResult = fetchBestQqSourceWithMetadata(
            songMid = cleanSongMid,
            albumMid = resolvedAlbumMid,
            preferSquare = preferSquare,
            prefetchedSongLookup = prefetchedQqLookup,
        )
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
            val status = formatHitStatus(resolved)
            val result = DynamicCoverLookupResult(resolved, status)
            val ttlMs = minOf(qqSource.expireSeconds.toLong(), MAX_POSITIVE_TTL_SECONDS) * 1000L
            synchronized(memoryCache) { memoryCache[key] = CacheEntry(result, now + ttlMs) }
            Log.i(TAG, "命中 $status songMid=$cleanSongMid")
            return result
        }

        currentCoroutineContext().ensureActive()

        // 3. 若原先 UI 未提供专辑名而曲库详情补出了新专辑名，用补全后的专辑名再试一次 Apple Music CN
        val enrichedAlbum = qqResult.fetchedAlbumName.trim()
        val enrichedTitle = effectiveTitle.ifBlank { qqResult.fetchedTitle.trim() }
        val enrichedArtist = effectiveArtist.ifBlank { qqResult.fetchedArtist.trim() }
        if (enrichedAlbum.isNotEmpty() && normalizeForMatch(enrichedAlbum) != normalizeForMatch(effectiveAlbumName)) {
            val retryApple = fetchAppleMusicDynamicCover(
                albumName = enrichedAlbum,
                songTitle = enrichedTitle,
                artist = enrichedArtist,
                preferSquare = preferSquare,
            )
            if (retryApple.resolved != null) {
                val status = formatHitStatus(retryApple.resolved)
                val result = DynamicCoverLookupResult(retryApple.resolved, status)
                synchronized(memoryCache) {
                    memoryCache[key] = CacheEntry(result, now + MAX_POSITIVE_TTL_SECONDS * 1000L)
                }
                Log.i(TAG, "二次补全专辑名命中 $status album=$enrichedAlbum")
                return result
            }
        }

        val missStatus = "静态封面（${appleOutcome.diagnosticNote} · 曲库无动图）"
        val missResult = DynamicCoverLookupResult(null, missStatus)
        val ttlMs = if (appleOutcome.hadNetworkError) TRANSIENT_FAILURE_CACHE_TTL_MS else NEGATIVE_CACHE_TTL_MS
        synchronized(memoryCache) { memoryCache[key] = CacheEntry(missResult, now + ttlMs) }
        Log.i(TAG, "未命中动态封面: $missStatus title=$effectiveTitle artist=$effectiveArtist")
        return missResult
    }

    private fun formatHitStatus(cover: ResolvedDynamicCover): String {
        val providerLabel = when (cover.provider) {
            "apple_cn" -> "Apple Music (CN)"
            "apple_intl", "apple" -> "Apple Music (HK/US)"
            else -> "曲库兜底"
        }
        val aspectLabel = when (cover.aspect) {
            DynamicCoverAspect.PORTRAIT_3_4 -> "3:4 全宽沉浸"
            DynamicCoverAspect.SQUARE_1_1 -> "1:1 唱片框"
        }
        return "$providerLabel · $aspectLabel"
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
        val diagnosticNote: String = "Apple 无动图",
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
        prefetchedSongLookup: SongCoverLookup? = null,
    ): QqFetchOutcome {
        val candidates = ArrayList<DynamicCoverVid>(MAX_BATCH_VIDS)
        val seenVids = HashSet<String>()
        var effectiveAlbumMid = albumMid
        var fetchedAlbumName = ""
        var fetchedTitle = ""
        var fetchedArtist = ""

        if (songMid.isNotEmpty() && !LocalTrackIds.isLocalTrackId(songMid)) {
            val lookup = prefetchedSongLookup ?: fetchSongCoverMetadata(songMid)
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

    private suspend fun fetchAppleMusicDynamicCover(
        albumName: String,
        songTitle: String,
        artist: String,
        preferSquare: Boolean,
    ): AppleFetchOutcome {
        if (albumName.isBlank() && songTitle.isBlank()) {
            return AppleFetchOutcome(null, diagnosticNote = "缺少歌名/专辑名")
        }
        val queryArtist = cleanQueryArtist(artist)
        val triedAlbumIds = HashSet<String>()
        var hadNetworkError = false
        var inspectedPages = 0

        fun pickVideo(videos: AppleEditorialVideos, provider: String): ResolvedDynamicCover? {
            if (videos.isEmpty) return null
            return if (preferSquare) {
                when {
                    videos.squareUrl != null -> ResolvedDynamicCover(
                        uri = videos.squareUrl,
                        aspect = DynamicCoverAspect.SQUARE_1_1,
                        isHls = true,
                        provider = provider,
                    )
                    videos.tallUrl != null -> ResolvedDynamicCover(
                        uri = videos.tallUrl,
                        aspect = DynamicCoverAspect.PORTRAIT_3_4,
                        isHls = true,
                        provider = provider,
                    )
                    else -> null
                }
            } else {
                when {
                    videos.tallUrl != null -> ResolvedDynamicCover(
                        uri = videos.tallUrl,
                        aspect = DynamicCoverAspect.PORTRAIT_3_4,
                        isHls = true,
                        provider = provider,
                    )
                    videos.squareUrl != null -> ResolvedDynamicCover(
                        uri = videos.squareUrl,
                        aspect = DynamicCoverAspect.SQUARE_1_1,
                        isHls = true,
                        provider = provider,
                    )
                    else -> null
                }
            }
        }

        suspend fun tryResolveFromUrls(urls: Collection<String>, cnFirst: Boolean, maxInspect: Int): ResolvedDynamicCover? {
            var triedCount = 0
            for (albumPageUrl in urls) {
                currentCoroutineContext().ensureActive()
                if (triedCount >= maxInspect) break
                val idKey = extractAppleAlbumIdKey(albumPageUrl)
                if (!triedAlbumIds.add(idKey)) continue
                triedCount++
                inspectedPages++
                val (videos, usedCn, netErr) = if (cnFirst) {
                    fetchAppleEditorialVideosCnFirst(albumPageUrl)
                } else {
                    val (h, err) = fetchApplePageHtml(albumPageUrl)
                    val parsed = if (h.isNullOrBlank()) AppleEditorialVideos() else parseAppleMusicEditorialVideos(h)
                    Triple(parsed, albumPageUrl.contains("/cn/album/"), err)
                }
                if (netErr) hadNetworkError = true
                if (videos.isEmpty) continue
                pickVideo(videos, if (usedCn) "apple_cn" else "apple_intl")?.let { return it }
            }
            return null
        }

        // Phase 1：Apple Music 国区网页直搜（music.apple.com/cn/search，国内免代理直连）
        val cnQueries = LinkedHashSet<String>()
        if (songTitle.isNotBlank()) {
            cnQueries.add("$songTitle $queryArtist".trim())
        }
        if (albumName.isNotBlank() && normalizeForMatch(albumName) != normalizeForMatch(songTitle)) {
            cnQueries.add("$albumName $queryArtist".trim())
        }
        for (q in cnQueries) {
            currentCoroutineContext().ensureActive()
            val (urls, netErr) = searchAppleMusicCnAlbumUrls(
                term = q,
                albumName = albumName,
                songTitle = songTitle,
                artist = artist,
            )
            if (netErr) hadNetworkError = true
            if (urls.isNotEmpty()) {
                tryResolveFromUrls(urls, cnFirst = false, maxInspect = 3)?.let {
                    return AppleFetchOutcome(it, hadNetworkError = false)
                }
            }
        }

        // Phase 2：兜底 iTunes Search（hk/us 补全仅港台/欧美上架的曲目，并优先按 /cn/ 专辑页拉取）
        val sampleText = "${albumName.ifBlank { songTitle }} $queryArtist".trim()
        val preferHk = CJK_CHAR_REGEX.containsMatchIn(sampleText)
        val storefronts = if (preferHk) listOf("hk", "us") else listOf("us", "hk")

        if (songTitle.isNotBlank()) {
            val songQuery = "$songTitle $queryArtist".trim()
            val songUrls = LinkedHashSet<String>()
            for (country in storefronts) {
                currentCoroutineContext().ensureActive()
                val (urls, netErr) = searchAppleAlbumPageUrls(
                    term = songQuery,
                    entity = "song",
                    country = country,
                    albumName = albumName,
                    songTitle = songTitle,
                    artist = artist,
                )
                if (netErr) hadNetworkError = true
                songUrls.addAll(urls)
                if (songUrls.size >= 3) break
            }
            tryResolveFromUrls(songUrls, cnFirst = true, maxInspect = 3)?.let {
                return AppleFetchOutcome(it, hadNetworkError = false)
            }
        }

        if (albumName.isNotBlank() && normalizeForMatch(albumName) != normalizeForMatch(songTitle)) {
            val albumQuery = "$albumName $queryArtist".trim()
            val albumUrls = LinkedHashSet<String>()
            for (country in storefronts) {
                currentCoroutineContext().ensureActive()
                val (urls, netErr) = searchAppleAlbumPageUrls(
                    term = albumQuery,
                    entity = "album",
                    country = country,
                    albumName = albumName,
                    songTitle = songTitle,
                    artist = artist,
                )
                if (netErr) hadNetworkError = true
                albumUrls.addAll(urls)
                if (albumUrls.size >= 2) break
            }
            tryResolveFromUrls(albumUrls, cnFirst = true, maxInspect = 2)?.let {
                return AppleFetchOutcome(it, hadNetworkError = false)
            }
        }

        val note = when {
            inspectedPages > 0 -> "Apple 核验 $inspectedPages 张专辑均无动图"
            hadNetworkError -> "Apple 连接超时或不可达"
            else -> "Apple 未匹配到专辑"
        }
        return AppleFetchOutcome(null, hadNetworkError = hadNetworkError, diagnosticNote = note)
    }

    private suspend fun searchAppleMusicCnAlbumUrls(
        term: String,
        albumName: String,
        songTitle: String,
        artist: String,
    ): Pair<List<String>, Boolean> {
        val encoded = runCatching { URLEncoder.encode(term, "UTF-8") }.getOrNull() ?: return emptyList<String>() to false
        val url = "https://music.apple.com/cn/search?term=$encoded"
        val (html, netErr) = fetchApplePageHtml(url)
        if (html.isNullOrBlank()) return emptyList<String>() to netErr
        return parseAppleMusicCnSearchUrls(
            html = html,
            albumName = albumName,
            songTitle = songTitle,
            artist = artist,
            maxResults = 3,
        ) to false
    }

    private suspend fun searchAppleAlbumPageUrls(
        term: String,
        entity: String,
        country: String,
        albumName: String,
        songTitle: String,
        artist: String,
    ): Pair<List<String>, Boolean> {
        currentCoroutineContext().ensureActive()
        val encoded = runCatching { URLEncoder.encode(term, "UTF-8") }.getOrNull() ?: return emptyList<String>() to false
        val url = "https://itunes.apple.com/search?term=$encoded&entity=$entity&limit=8&country=$country"
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", APPLE_DESKTOP_UA)
                .get()
                .build()
            val call = appleClient.newCall(req)
            val cancelHandle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) return emptyList<String>() to (resp.code >= 500 || resp.code == 429)
                    val raw = resp.body?.string().orEmpty()
                    if (raw.isBlank()) return emptyList<String>() to false
                    pickTopItunesAlbumUrls(JSONObject(raw), albumName, songTitle, artist, maxResults = 3) to false
                }
            } finally {
                cancelHandle?.dispose()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "iTunes 兜底检索跳过 country=$country: ${e.message}")
            emptyList<String>() to true
        }
    }

    /** 优先走国区 `/cn/album/...` CDN 并直接返回解析结果（消除对 2.5MB HTML 的二次重复扫描）。 */
    private suspend fun fetchAppleEditorialVideosCnFirst(albumPageUrl: String): Triple<AppleEditorialVideos, Boolean, Boolean> {
        val cnUrl = APPLE_STOREFRONT_REGEX.replace(albumPageUrl, "$1/cn$2")
        if (cnUrl != albumPageUrl && sanitizeAppleAlbumPageUrl(cnUrl) != null) {
            val (cnHtml, cnErr) = fetchApplePageHtml(cnUrl)
            val cnVideos = if (cnHtml.isNullOrBlank()) AppleEditorialVideos() else parseAppleMusicEditorialVideos(cnHtml)
            if (!cnVideos.isEmpty) {
                return Triple(cnVideos, true, false)
            }
            currentCoroutineContext().ensureActive()
            val (origHtml, origErr) = fetchApplePageHtml(albumPageUrl)
            val origVideos = if (origHtml.isNullOrBlank()) AppleEditorialVideos() else parseAppleMusicEditorialVideos(origHtml)
            if (!origVideos.isEmpty) return Triple(origVideos, false, false)
            return Triple(AppleEditorialVideos(), true, cnErr || origErr)
        }
        val (html, err) = fetchApplePageHtml(albumPageUrl)
        val videos = if (html.isNullOrBlank()) AppleEditorialVideos() else parseAppleMusicEditorialVideos(html)
        return Triple(videos, albumPageUrl.contains("/cn/album/"), err)
    }

    private suspend fun fetchApplePageHtml(albumPageUrl: String): Pair<String?, Boolean> {
        currentCoroutineContext().ensureActive()
        return try {
            val req = Request.Builder()
                .url(albumPageUrl)
                .header("User-Agent", APPLE_DESKTOP_UA)
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .get()
                .build()
            val call = appleClient.newCall(req)
            val cancelHandle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) return null to (resp.code >= 500 || resp.code == 429)
                    val source = resp.body?.source() ?: return null to false
                    source.request(APPLE_HTML_MAX_BYTES.toLong())
                    val snapshot = source.buffer.clone()
                    val size = minOf(snapshot.size, APPLE_HTML_MAX_BYTES.toLong())
                    snapshot.readUtf8(size) to false
                }
            } finally {
                cancelHandle?.dispose()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Apple Music 页面抓取跳过 url=$albumPageUrl: ${e.message}")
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
        val tmp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        return try {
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
            synchronized(downloadLock) {
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    return null
                }
                trimDiskCache(target.parentFile)
            }
            target
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            Log.w(TAG, "动态封面落盘失败 vid=${source.vid}", e)
            null
        }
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
