package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.MvDetail
import com.ianmusica.android.domain.MvFilter
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.domain.MvRepository
import com.ianmusica.android.domain.MvStreamUrls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * MV 协议实现。
 *
 * 对照 `qqmusic_api/modules/mv.py`：
 * - 列表：`MvService.MvInfoProServer.GetAllocMvInfo`（offset/size 分页）
 * - 详情：`video.VideoDataServer.get_video_info_batch`（vidlist）
 * - 播放地址：`music.stream.MvUrlProxy.GetMvUrls`（format=265 / dolby=1 / use_ipv6）
 *
 * 与歌曲链路的关键差异：MV 的播放地址**不是 vkey 授权模式**，而是直接返回
 * 一组带签名的 mp4/m3u8 URL，因此不需要 `filename` 拼装，也不需要登录态
 * （但登录后能拿到更高清晰度）。
 */
@Singleton
class MvProtocol @Inject constructor(
    private val musicuClient: MusicuClient,
    private val jsonParser: QQMusicJsonParser,
) : MvRepository {

    companion object {
        private const val TAG = "MvProtocol"

        private const val MODULE_LIST = "MvService.MvInfoProServer"
        private const val MODULE_DETAIL = "video.VideoDataServer"
        private const val MODULE_URL = "music.stream.MvUrlProxy"

        /** 详情接口需要的字段白名单（与上游 `required` 参数一致）。 */
        private val DETAIL_REQUIRED = listOf(
            "vid", "type", "sid", "cover_pic", "duration", "singers", "video_switch", "msg",
            "name", "desc", "playcnt", "pubdate", "isfav", "gmid", "uploader_headurl",
            "uploader_nick", "uploader_encuin", "uploader_uin", "uploader_hasfollow",
            "uploader_follower_num", "related_songs",
        )
    }

    override suspend fun getMvList(
        area: Int,
        version: Int,
        order: Int,
        page: Int,
        pageSize: Int,
    ): List<MvPreview> = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 50)
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put(
                "req_0",
                musicuClient.module(MODULE_LIST, "GetAllocMvInfo") {
                    put("area", area)
                    put("version", version)
                    put("order", order)
                    put("start", safeSize * (safePage - 1))
                    put("size", safeSize)
                },
            )
        }
        val data = try {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "MV 列表获取失败", e)
            JSONObject()
        }

        parseMvList(data)
    }

    override suspend fun getMvDetail(vids: List<String>): List<MvDetail> = withContext(Dispatchers.IO) {
        val clean = vids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return@withContext emptyList()
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put(
                "req_0",
                musicuClient.module(MODULE_DETAIL, "get_video_info_batch") {
                    put("vidlist", JSONArray(clean))
                    put("required", JSONArray(DETAIL_REQUIRED))
                },
            )
        }
        val data = try {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "MV 详情获取失败", e)
            JSONObject()
        }

        parseMvDetail(data, clean)
    }

    override suspend fun getMvStreamUrls(vid: String): MvStreamUrls? = withContext(Dispatchers.IO) {
        val cleanVid = vid.trim()
        if (cleanVid.isEmpty()) return@withContext null
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put(
                "req_0",
                musicuClient.module(MODULE_URL, "GetMvUrls") {
                    put("vids", JSONArray(listOf(cleanVid)))
                    put("request_type", 10003)
                    put("guid", java.util.UUID.randomUUID().toString().replace("-", ""))
                    put("videoformat", 1)
                    // 默认 H.264（不强制 HEVC 265），保证全机型与模拟器 ExoPlayer 硬/软解兼容性
                    put("use_new_domain", 1)
                    put("use_ipv6", 0)
                },
            )
        }
        val data = try {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "MV 播放地址获取失败 vid=$cleanVid", e)
            JSONObject()
        }

        parseMvStreamUrls(data, cleanVid)
    }

    override suspend fun getFavoriteMvs(
        encryptUin: String,
        page: Int,
        pageSize: Int,
    ): List<MvPreview> = withContext(Dispatchers.IO) {
        val euin = encryptUin.trim()
        if (euin.isEmpty() || !jsonParser.isLoggedIn()) return@withContext emptyList()
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 50)
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put(
                "req_0",
                musicuClient.module("music.musicasset.MVFavRead", "getMyFavMV_v2") {
                    put("encuin", euin)
                    put("pagesize", safeSize)
                    put("num", safePage - 1)
                },
            )
        }
        val data = try {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "收藏 MV 列表获取失败", e)
            JSONObject()
        }
        parseFavMvList(data)
    }

    /** 解析用户云端收藏 MV 列表（`music.musicasset.MVFavRead.getMyFavMV_v2`，字段名 `mvlist[]` + `picUrl`/`singerName`）。 */
    internal fun parseFavMvList(data: JSONObject?): List<MvPreview> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("mvlist")
            ?: data.optJSONArray("mv_list")
            ?: data.optJSONArray("list")
            ?: return emptyList()
        val out = ArrayList<MvPreview>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val vid = firstNonBlank(item, "vid", "v_id", "vidStr")
            val title = firstNonBlank(item, "title", "name", "mvname")
            if (vid.isEmpty() || title.isEmpty()) continue
            val artist = firstNonBlank(item, "singerName", "singer_name", "singername").ifBlank {
                parseArtist(item)
            }
            val cover = upgradeHttps(firstNonBlank(item, "picUrl", "picurl", "cover_pic", "cover", "pic"))
            val pubRaw = item.optLong("publish_date", 0L)
            val publishDate = if (pubRaw > 100_000_000L) {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("GMT+8")
                }.format(java.util.Date(pubRaw * 1000L))
            } else {
                firstNonBlank(item, "pubdate", "publish_date", "time_public")
            }
            out += MvPreview(
                vid = vid,
                title = title,
                artist = artist,
                coverUrl = cover,
                durationSeconds = firstInt(item, "duration", "interval"),
                playCount = firstLong(item, "playcount", "playcnt", "play_count"),
                publishDate = publishDate,
                isFavorite = true,
            )
        }
        return out.distinctBy { it.vid }
    }

    // ==================== 纯解析（可单测） ====================

    /** 解析列表响应；兼容 `mv_list` / `list` / `vecMv` 三种上游键名。 */
    internal fun parseMvList(data: JSONObject?): List<MvPreview> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("mv_list")
            ?: data.optJSONArray("list")
            ?: data.optJSONArray("vecMv")
            ?: data.optJSONArray("mvList")
            ?: return emptyList()
        val out = ArrayList<MvPreview>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            parseMvItem(item)?.let(out::add)
        }
        return out
    }

    /** 解析单个 MV 条目；`vid` 或标题缺失时丢弃（无法定位/展示）。 */
    internal fun parseMvItem(raw: JSONObject): MvPreview? {
        val vid = firstNonBlank(raw, "vid", "v_id", "vidStr")
        val title = firstNonBlank(raw, "name", "title", "mvname")
        if (vid.isEmpty() || title.isEmpty()) return null
        return MvPreview(
            vid = vid,
            title = title,
            artist = parseArtist(raw),
            coverUrl = upgradeHttps(firstNonBlank(raw, "cover_pic", "picurl", "cover", "pic")),
            durationSeconds = firstInt(raw, "duration", "interval", "time"),
            playCount = firstLong(raw, "playcnt", "play_count", "listennum"),
            publishDate = firstNonBlank(raw, "pubdate", "publish_date", "time_public"),
            relatedSongMid = firstNonBlank(raw, "sid", "songmid", "song_mid"),
            isFavorite = firstInt(raw, "isfav", "is_fav") > 0,
        )
    }

    /**
     * 解析详情（兼容上游 `data: {"<vid>": {...}}` Map 形态及历史数组容器），并按请求顺序重排。
     */
    internal fun parseMvDetail(data: JSONObject?, requestedVids: List<String>): List<MvDetail> {
        if (data == null) return emptyList()
        val byVid = LinkedHashMap<String, MvDetail>()
        val array = data.optJSONArray("getinfo")
            ?: data.optJSONArray("mv_list")
            ?: data.optJSONArray("list")
            ?: data.optJSONArray("vecMv")
        if (array != null) {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val detail = parseMvDetailItem(item) ?: continue
                byVid[detail.vid] = detail
            }
        } else {
            // 上游真实结构（QQMusicApi/models/mv.py::GetMvDetailResponse）：data 直接是以 vid 为键的 Map
            val keys = data.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val item = data.optJSONObject(key) ?: continue
                if (!item.has("vid") && key.isNotBlank()) {
                    item.put("vid", key)
                }
                val detail = parseMvDetailItem(item) ?: continue
                byVid[detail.vid] = detail
            }
        }
        // 按请求顺序重排，未命中项直接省略（调用方按 vid 对齐展示）。
        return requestedVids.mapNotNull { byVid[it] }
    }

    internal fun parseMvDetailItem(raw: JSONObject): MvDetail? {
        val vid = firstNonBlank(raw, "vid", "v_id", "vidStr")
        val title = firstNonBlank(raw, "name", "title", "mvname")
        if (vid.isEmpty() || title.isEmpty()) return null
        return MvDetail(
            vid = vid,
            title = title,
            artist = parseArtist(raw),
            coverUrl = upgradeHttps(firstNonBlank(raw, "cover_pic", "picurl", "cover", "pic")),
            durationSeconds = firstInt(raw, "duration", "interval", "time"),
            playCount = firstLong(raw, "playcnt", "play_count", "listennum"),
            publishDate = firstNonBlank(raw, "pubdate", "publish_date", "time_public"),
            description = firstNonBlank(raw, "desc", "description", "content"),
            uploaderNick = firstNonBlank(raw, "uploader_nick", "uploaderNick", "nick"),
            uploaderAvatarUrl = upgradeHttps(firstNonBlank(raw, "uploader_headurl", "uploaderHeadurl", "headurl")),
        )
    }

    /**
     * 解析播放地址（对齐上游 `GetMvUrlsResponse`：`data[vid].mp4[]` / `hls[]`，每项内含字符串数组 `freeflow_url`/`url`/`comm_url`）。
     * 同时向后兼容 `urls[]` 与单字段旧结构，全部直链自动升级 HTTPS。
     */
    internal fun parseMvStreamUrls(data: JSONObject?, vid: String): MvStreamUrls? {
        if (data == null) return null
        val info = data.optJSONObject("getMvinfo")
            ?: data.optJSONObject("get_mvinfo")
            ?: data
        val mvUrlNode = info.optJSONObject("mvUrl")
            ?: info.optJSONObject("mvurl")
            ?: info

        val node = mvUrlNode.optJSONObject(vid) ?: mvUrlNode

        val urls = ArrayList<String>(6)
        val qualities = ArrayList<String>(6)

        fun addCandidate(rawLink: String, qualityLabel: String) {
            val trimmed = rawLink.trim()
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return
            val link = upgradeHttps(trimmed)
            if (urls.none { it == link }) {
                urls.add(link)
                qualities.add(qualityLabel)
            }
        }

        // 1. 上游真实形态：mp4[] / hls[] 数组，按 filetype 降序（60=4K, 40=1080P, 30=720P, 20=480P, 10=360P）
        fun extractMediaTrackArray(arr: JSONArray?) {
            if (arr == null) return
            val entries = (0 until arr.length())
                .mapNotNull { arr.optJSONObject(it) }
                .filter { it.optInt("code", 0) == 0 }
                .sortedByDescending { it.optInt("filetype", 0) }
            for (entry in entries) {
                val ft = entry.optInt("filetype", 0)
                val label = qualityLabelForFiletype(ft)
                val pickedUrl = firstUrlFromStringArray(entry, "freeflow_url", "url", "comm_url", "validUrl")
                    ?: entry.optString("m3u8", "").takeIf { it.startsWith("http") }
                if (!pickedUrl.isNullOrBlank()) {
                    addCandidate(pickedUrl, label)
                }
            }
        }
        extractMediaTrackArray(node.optJSONArray("mp4"))
        if (urls.isEmpty()) {
            extractMediaTrackArray(node.optJSONArray("hls"))
        }

        // 2. 兼容形态：多清晰度 urls[] 数组
        if (urls.isEmpty()) {
            val urlArray = node.optJSONArray("urls")
                ?: node.optJSONArray("freeflow_urls")
                ?: node.optJSONArray("url_list")
            if (urlArray != null) {
                for (i in 0 until urlArray.length()) {
                    val entry = urlArray.optJSONObject(i) ?: continue
                    val link = entry.optString("url", "")
                    val quality = entry.optString("filetype", entry.optString("quality", "")).ifBlank {
                        entry.optInt("height", 0).takeIf { it > 0 }?.let { "${it}P" }.orEmpty()
                    }
                    addCandidate(link, quality)
                }
            }
        }

        // 3. 兼容形态：单字段
        if (urls.isEmpty()) {
            listOf(
                "freeflow_url" to "流畅",
                "mp4_1080p" to "1080P",
                "mp4_720p" to "720P",
                "mp4_480p" to "480P",
                "mp4_360p" to "360P",
                "url" to "",
                "playurl" to "",
            ).forEach { (key, label) ->
                val link = node.optString(key, "")
                addCandidate(link, label)
            }
        }

        if (urls.isEmpty()) return null
        return MvStreamUrls(vid = vid, urls = urls, qualities = qualities)
    }

    private fun firstUrlFromStringArray(obj: JSONObject, vararg keys: String): String? {
        for (key in keys) {
            val arr = obj.optJSONArray(key)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "").trim()
                    if (v.startsWith("http://") || v.startsWith("https://")) return v
                }
            } else {
                val single = obj.optString(key, "").trim()
                if (single.startsWith("http://") || single.startsWith("https://")) return single
            }
        }
        return null
    }

    private fun qualityLabelForFiletype(filetype: Int): String = when (filetype) {
        60 -> "4K"
        40 -> "1080P"
        30 -> "720P"
        20 -> "480P"
        10 -> "360P"
        else -> if (filetype > 0) "${filetype}P" else ""
    }

    private fun upgradeHttps(url: String): String =
        if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url

    // ==================== 字段兜底工具 ====================

    private fun parseArtist(raw: JSONObject): String {
        // 1. 字符串字段
        firstNonBlank(raw, "singer_name", "singername", "artist", "uploader_nick").let {
            if (it.isNotEmpty()) return it
        }
        // 2. singer 数组 → "A / B"
        val singers = raw.optJSONArray("singers") ?: raw.optJSONArray("singer")
        if (singers != null && singers.length() > 0) {
            val names = (0 until singers.length()).mapNotNull { index ->
                singers.optJSONObject(index)?.optString("name", "")?.takeIf { it.isNotBlank() }
            }
            if (names.isNotEmpty()) return names.joinToString(" / ")
        }
        return ""
    }

    private fun firstNonBlank(raw: JSONObject, vararg keys: String): String {
        for (key in keys) {
            val value = raw.optString(key, "")
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun firstInt(raw: JSONObject, vararg keys: String): Int {
        for (key in keys) {
            if (raw.has(key)) {
                val value = raw.optInt(key, 0)
                if (value != 0) return value
            }
        }
        return 0
    }

    private fun firstLong(raw: JSONObject, vararg keys: String): Long {
        for (key in keys) {
            if (raw.has(key)) {
                val value = raw.optLong(key, 0L)
                if (value != 0L) return value
            }
        }
        return 0L
    }
}
