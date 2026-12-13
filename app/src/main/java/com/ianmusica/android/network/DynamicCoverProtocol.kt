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
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** 候选动态封面 VID（`square=true` 为 1:1 方形，`false` 为 3:4 竖版全屏）。 */
data class DynamicCoverVid(
    val vid: String,
    val square: Boolean,
    val source: String,
)

/** 解析得到的动态封面直链元信息（严格校验 `videoType == 8`、`code == 0` 及官方视频域名）。 */
data class DynamicCoverSource(
    val vid: String,
    val url: String,
    val filetype: Int,
    val width: Int = 0,
    val height: Int = 0,
    val durationSeconds: Int = 0,
    val expireSeconds: Int = 3600,
)

/**
 * QQ 音乐动态封面视频协议与本地循环缓存管理器。
 *
 * 协议链路（实证对齐 `QQMusicApi`）：
 * 1. 专辑封面 VID：`music.musichallAlbum.AlbumInfoServer.GetAlbumDetail` → `basicInfo.dynamicCoverVid` / `headVideoVid` / `headMediaList[]`；
 * 2. 单曲封面 VID：`music.pf_song_detail_svr.get_song_detail` → `track_info.vs[10]`（1:1 方形）与 `vs[25]`（3:4 竖版）+ `album.mid` 兜底；
 * 3. 取流地址：`music.stream.MvUrlProxy.GetMvUrls`（不强制 HEVC，取 H.264 MP4）→ `data[vid].mp4[]`，
 *    严格过滤 `code == 0 && videoType == 8 && duration in 1..120` 与 `.stream.tencentmusic.com` 的 `.mp4` 直链，
 *    并统一升级为 HTTPS（无需放宽明文安全白名单）。
 * 4. 首次命中后落盘至 `cacheDir/dynamic-cover/{vid}-{filetype}.mp4`（64MB LRU 淘汰），循环播放零额外流量。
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
        private const val MAX_MEMORY_CACHE_ENTRIES = 64
        private const val NEGATIVE_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val MAX_POSITIVE_TTL_SECONDS = 3600L
        private const val MAX_DISK_CACHE_BYTES = 64L * 1024L * 1024L
        private const val MAX_BATCH_VIDS = 4
        private const val MAX_HEAD_MEDIA_SCAN = 32
        private const val MAX_DYNAMIC_COVER_DURATION_SECONDS = 120

        private val VALID_VID_REGEX = Regex("""^[A-Za-z0-9]{1,64}$""")
        private val ALBUM_MID_FROM_URL_REGEX = Regex("""T002(?:R\d+x\d+)?M000([A-Za-z0-9]+)""")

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
            if (trackInfo == null) return emptyList<DynamicCoverVid>() to ""
            val out = ArrayList<DynamicCoverVid>(2)
            val seen = HashSet<String>()

            val vs = trackInfo.optJSONArray("vs")
            if (vs != null) {
                // 竖版 3:4 (`vs[25]`) 更契合全屏播放页，优先放入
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
            val albumMid = trackInfo.optJSONObject("album")?.optString("mid", "").orEmpty().trim()
            return out to albumMid
        }

        /**
         * 解析 `GetMvUrls` 响应中的动态封面视频源。
         *
         * 严格门槛（避免把 4 分钟普通 MV、空壳 `code=2000` 或非法域名当成动态封面）：
         * 1. `code == 0`
         * 2. `videoType == 8`（封面专属类型，普通 MV 为 0）
         * 3. `duration in 1..120`（允许 `duration == 0` 当且仅当外层 `vidNode.duration in 1..120`）
         * 4. Host 必须以 `.stream.tencentmusic.com` 结尾、路径以 `.mp4` 结尾、无 userinfo、端口为默认或 80/443
         * 5. 强制 `http:// → https://`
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

        /** 按屏幕方向偏好（默认全屏竖版优先，其次方形）与最高清晰度挑选最优动态封面。 */
        fun selectBest(
            sourcesByVid: Map<String, List<DynamicCoverSource>>,
            candidates: List<DynamicCoverVid>,
            preferSquare: Boolean = false,
        ): DynamicCoverSource? {
            if (sourcesByVid.isEmpty()) return null
            val vidSquareMap = candidates.associate { it.vid to it.square }
            val all = sourcesByVid.values.flatten()
            if (all.isEmpty()) return null

            return all.sortedWith(
                compareByDescending<DynamicCoverSource> { src ->
                    val isSquare = when {
                        src.width > 0 && src.height > 0 -> src.width == src.height
                        else -> vidSquareMap[src.vid] == true
                    }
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
        val source: DynamicCoverSource?,
        val expiresAtMs: Long,
    )

    private val memoryCache = object : LinkedHashMap<String, CacheEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_MEMORY_CACHE_ENTRIES
    }

    private fun cacheKey(songMid: String, albumMid: String, preferSquare: Boolean): String =
        "${songMid.trim()}|${albumMid.trim()}|$preferSquare"

    /**
     * 解析并落盘指定曲目的动态封面本地 MP4 路径；无动态封面、离线或蜂窝限流时返回 null（UI 回退 `COVER_BLUR`）。
     */
    suspend fun resolveLocalMediaUri(
        songMid: String,
        albumMid: String,
        coverUrl: String,
        wifiOnly: Boolean,
        preferSquare: Boolean = false,
    ): String? = withContext(Dispatchers.IO) {
        val cleanSongMid = songMid.trim()
        val resolvedAlbumMid = albumMid.trim().ifEmpty { extractAlbumMidFromCoverUrl(coverUrl) }
        if (cleanSongMid.isEmpty() && resolvedAlbumMid.isEmpty()) return@withContext null

        val key = cacheKey(cleanSongMid, resolvedAlbumMid, preferSquare)
        val now = System.currentTimeMillis()
        val cached = synchronized(memoryCache) { memoryCache[key] }

        val source: DynamicCoverSource? = if (cached != null && cached.expiresAtMs > now) {
            cached.source
        } else {
            if (wifiOnly && !isUnmeteredOrWifi()) {
                return@withContext null
            }
            val fetched = fetchBestSource(cleanSongMid, resolvedAlbumMid, preferSquare)
            val ttlMs = if (fetched != null) {
                minOf(fetched.expireSeconds.toLong(), MAX_POSITIVE_TTL_SECONDS) * 1000L
            } else {
                NEGATIVE_CACHE_TTL_MS
            }
            synchronized(memoryCache) {
                memoryCache[key] = CacheEntry(fetched, now + ttlMs)
            }
            fetched
        }

        if (source == null) return@withContext null

        // 优先命中已落盘的本地循环文件（不占蜂窝流量、循环零网络开销）
        val localFile = cacheFileFor(source)
        if (localFile.exists() && localFile.length() > 1024L) {
            localFile.setLastModified(now)
            return@withContext localFile.toURI().toString()
        }

        if (wifiOnly && !isUnmeteredOrWifi()) return@withContext null

        val downloaded = downloadToCache(source, localFile)
        downloaded?.toURI()?.toString() ?: source.url
    }

    private suspend fun fetchBestSource(
        songMid: String,
        albumMid: String,
        preferSquare: Boolean,
    ): DynamicCoverSource? {
        val candidates = ArrayList<DynamicCoverVid>(MAX_BATCH_VIDS)
        val seenVids = HashSet<String>()
        var effectiveAlbumMid = albumMid

        if (songMid.isNotEmpty() && !songMid.startsWith("local_")) {
            val (songVids, fetchedAlbumMid) = fetchSongCoverVids(songMid)
            songVids.forEach { if (seenVids.add(it.vid)) candidates.add(it) }
            if (effectiveAlbumMid.isEmpty() && fetchedAlbumMid.isNotEmpty()) {
                effectiveAlbumMid = fetchedAlbumMid
            }
        }

        if (effectiveAlbumMid.isNotEmpty() && candidates.size < MAX_BATCH_VIDS) {
            val albumVids = fetchAlbumCoverVids(effectiveAlbumMid)
            albumVids.forEach {
                if (candidates.size < MAX_BATCH_VIDS && seenVids.add(it.vid)) {
                    candidates.add(it)
                }
            }
        }

        if (candidates.isEmpty()) return null
        val vidList = candidates.take(MAX_BATCH_VIDS).map { it.vid }
        val urlsByVid = fetchUrls(vidList)
        return selectBest(urlsByVid, candidates, preferSquare = preferSquare)
    }

    private suspend fun fetchAlbumCoverVids(albumMid: String): List<DynamicCoverVid> {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put(
                "req_0",
                musicuClient.module("music.musichallAlbum.AlbumInfoServer", "GetAlbumDetail") {
                    put("albumMid", albumMid)
                },
            )
        }
        val data = runCatching {
            musicuClient.postForData(payload, "req_0", MusicuClient.Channel.PLAIN, MusicuClient.TimeoutTier.READ)
        }.onFailure { Log.w(TAG, "GetAlbumDetail 失败 albumMid=$albumMid", it) }.getOrNull()
        return parseAlbumCoverCandidates(data?.optJSONObject("basicInfo"))
    }

    private suspend fun fetchSongCoverVids(songMid: String): Pair<List<DynamicCoverVid>, String> {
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
        return parseSongCoverCandidates(data?.optJSONObject("track_info"))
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
