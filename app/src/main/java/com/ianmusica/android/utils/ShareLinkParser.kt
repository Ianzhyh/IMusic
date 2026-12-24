package com.ianmusica.android.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLDecoder

/**
 * 分享深链与 QQ 音乐链接解析器（纯 Kotlin 核心，供 JVM 单测直接覆盖）：
 * - 支持双协议分享文案：同时携带 `https://y.qq.com/...`（兼容无 App 浏览器）与 `imusic://...`（IMusic 瞬时直达）；
 * - 支持自研协议：`imusic://song/<mid>`、`imusic://songid/<id>`、`imusic://playlist/<id>`、`imusic://album/<mid>`、`imusic://artist/<mid>`；
 * - 支持 QQ 音乐全系直链与移动端分享页：`songDetail/<mid>`、`song/<mid>.html`、`playsong.html?songmid=<mid>` / `?songid=<num>`、
 *   `playlist/<id>`、`taoge.html?id=<id>`、`n/m/detail/taoge/index.html?id=<id>`、`w/album.html?albummid=<mid>`、`w/singer.html?singermid=<mid>`；
 * - 支持短链跳转（`c6.y.qq.com` / `c.y.qq.com` 等）：最多 5 跳 302 重定向，若返回 HTML 则继续从 `<meta>` / JS / 内联字段提取真实目标；
 * - 能从微信/QQ 多行分享文案中优先识别 `imusic://`，其次提取任意有效 QQ 音乐链接。
 */
sealed class ShareTarget {
    data class Song(val songmid: String) : ShareTarget()
    data class SongById(val songId: Long) : ShareTarget()
    data class Playlist(val dissId: String) : ShareTarget()
    data class Album(val albumMid: String) : ShareTarget()
    data class Artist(val singerMid: String) : ShareTarget()
    data class ShortUrl(val url: String) : ShareTarget()
}

/** 防止刚从 IMusic 主动分享出去的文案在切回前台时误弹剪贴板提示。 */
object ShareLinkClipboardGuard {
    @Volatile
    private var lastSelfSharedText: String? = null

    fun markSelfShared(text: String) {
        lastSelfSharedText = text.trim()
    }

    fun isSelfShared(text: String?): Boolean {
        val t = text?.trim().orEmpty()
        return t.isNotEmpty() && t == lastSelfSharedText
    }
}

object ShareLinkParser {
    private val URL_REGEX = Regex(
        """(imusic://[^\s<>'"\])\u3000-\u303F\uFF00-\uFFEF\u2018-\u201D\u4E00-\u9FFF]+|https?://[^\s<>'"\])\u3000-\u303F\uFF00-\uFFEF\u2018-\u201D\u4E00-\u9FFF]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val MID_REGEX = Regex("""^[A-Za-z0-9]{6,24}$""")
    private val DIGITS_REGEX = Regex("""^\d{4,20}$""")

    fun buildSongShareUrl(songmid: String): String =
        "https://y.qq.com/n/ryqq/songDetail/${songmid.trim()}"

    fun buildSongDeepLink(songmid: String): String =
        "imusic://song/${songmid.trim()}"

    fun buildPlaylistShareUrl(dissId: String): String =
        "https://y.qq.com/n/ryqq/playlist/${dissId.trim()}"

    fun buildPlaylistDeepLink(dissId: String): String =
        "imusic://playlist/${dissId.trim()}"

    fun buildAlbumShareUrl(albumMid: String): String =
        "https://y.qq.com/n/ryqq/albumDetail/${albumMid.trim()}"

    fun buildAlbumDeepLink(albumMid: String): String =
        "imusic://album/${albumMid.trim()}"

    fun buildArtistShareUrl(singerMid: String): String =
        "https://y.qq.com/n/ryqq/singer/${singerMid.trim()}"

    fun buildArtistDeepLink(singerMid: String): String =
        "imusic://artist/${singerMid.trim()}"

    /**
     * 从任意文本（微信/QQ 分享文案、剪贴板、搜索输入）提取目标：
     * 优先匹配 `imusic://`（零网络延迟直达），其次匹配精确直链，最后回落短链。
     */
    fun extractTarget(rawText: String?): ShareTarget? {
        if (rawText.isNullOrBlank()) return null
        var firstDirect: ShareTarget? = null
        var firstShort: ShareTarget.ShortUrl? = null
        for (match in URL_REGEX.findAll(rawText)) {
            val candidate = match.value.trimEnd('.', ',', ';', '，', '。', '！', ')', '】')
            val parsed = parseSingleUrl(candidate) ?: continue
            if (candidate.startsWith("imusic://", ignoreCase = true)) {
                return parsed
            }
            if (parsed is ShareTarget.ShortUrl) {
                if (firstShort == null) firstShort = parsed
            } else if (firstDirect == null) {
                firstDirect = parsed
            }
        }
        return firstDirect ?: firstShort
    }

    fun parseSingleUrl(rawUrl: String): ShareTarget? {
        val cleaned = rawUrl.trim().replace("&amp;", "&")
        val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        val query = parseQueryParams(uri.rawQuery)
        val fragmentQuery = uri.rawFragment?.substringAfter('?', "")?.let(::parseQueryParams).orEmpty()
        val params = if (fragmentQuery.isEmpty()) query else LinkedHashMap(fragmentQuery).apply { putAll(query) }

        // 1. IMusic 自定义协议
        if (scheme == "imusic") {
            val pathId = path.trim('/').substringBefore('/')
            val id = pathId.ifBlank { params["id"].orEmpty().ifBlank { params["mid"].orEmpty() } }
            return when (host) {
                "song" -> when {
                    MID_REGEX.matches(id) && !DIGITS_REGEX.matches(id) -> ShareTarget.Song(id)
                    DIGITS_REGEX.matches(id) -> id.toLongOrNull()?.let(ShareTarget::SongById)
                    MID_REGEX.matches(id) -> ShareTarget.Song(id)
                    else -> null
                }
                "songid" -> id.takeIf { DIGITS_REGEX.matches(it) }?.toLongOrNull()?.let(ShareTarget::SongById)
                "playlist", "diss", "taoge" -> id.takeIf { DIGITS_REGEX.matches(it) }?.let(ShareTarget::Playlist)
                "album" -> id.takeIf { MID_REGEX.matches(it) }?.let(ShareTarget::Album)
                "artist", "singer" -> id.takeIf { MID_REGEX.matches(it) }?.let(ShareTarget::Artist)
                else -> null
            }
        }

        if (scheme != "http" && scheme != "https") return null
        if (!isQqMusicHost(host)) return null

        // 2. QQ 音乐短链：https://c6.y.qq.com/base/fcgi-bin/u?__=xxxx 或 c.y.qq.com/base/fcgi-bin/u
        if ((host == "c6.y.qq.com" || host == "c.y.qq.com" || host == "u.y.qq.com") &&
            (path.contains("/base/fcgi-bin/u") || params.containsKey("__"))
        ) {
            return ShareTarget.ShortUrl(cleaned)
        }

        // 3. 标准路径形式（PC / 新版 ryqq / 旧版 yqq）
        val songDetailMatch = Regex("""/n/(?:ryqq|yqq)/songDetail/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE).find(path)
        if (songDetailMatch != null) {
            val v = songDetailMatch.groupValues[1]
            if (DIGITS_REGEX.matches(v)) return v.toLongOrNull()?.let(ShareTarget::SongById)
            if (MID_REGEX.matches(v)) return ShareTarget.Song(v)
        }
        val legacySongMatch = Regex("""/n/yqq/song/([A-Za-z0-9]+)\.html""", RegexOption.IGNORE_CASE).find(path)
        if (legacySongMatch != null) {
            val v = legacySongMatch.groupValues[1]
            if (DIGITS_REGEX.matches(v)) return v.toLongOrNull()?.let(ShareTarget::SongById)
            if (MID_REGEX.matches(v)) return ShareTarget.Song(v)
        }
        val playlistPathMatch = Regex("""/n/(?:ryqq|yqq)/playlist/(\d+)""", RegexOption.IGNORE_CASE).find(path)
        if (playlistPathMatch != null) {
            return playlistPathMatch.groupValues[1].takeIf { DIGITS_REGEX.matches(it) }?.let(ShareTarget::Playlist)
        }
        val albumPathMatch = Regex("""/n/(?:ryqq|yqq)/albumDetail/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE).find(path)
        if (albumPathMatch != null) {
            return albumPathMatch.groupValues[1].takeIf { MID_REGEX.matches(it) }?.let(ShareTarget::Album)
        }
        val legacyAlbumMatch = Regex("""/n/yqq/album/([A-Za-z0-9]+)\.html""", RegexOption.IGNORE_CASE).find(path)
        if (legacyAlbumMatch != null) {
            return legacyAlbumMatch.groupValues[1].takeIf { MID_REGEX.matches(it) }?.let(ShareTarget::Album)
        }
        val singerPathMatch = Regex("""/n/(?:ryqq|yqq)/singer/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE).find(path)
        if (singerPathMatch != null) {
            return singerPathMatch.groupValues[1].takeIf { MID_REGEX.matches(it) }?.let(ShareTarget::Artist)
        }
        val legacySingerMatch = Regex("""/n/yqq/singer/([A-Za-z0-9]+)\.html""", RegexOption.IGNORE_CASE).find(path)
        if (legacySingerMatch != null) {
            return legacySingerMatch.groupValues[1].takeIf { MID_REGEX.matches(it) }?.let(ShareTarget::Artist)
        }

        // 4. H5 / 移动端分享页查询参数形式（playsong.html / taoge.html / w/taoge.html / w/album.html / w/singer.html）
        params["songmid"]?.takeIf { MID_REGEX.matches(it) }?.let { return ShareTarget.Song(it) }
        params["songid"]?.takeIf { DIGITS_REGEX.matches(it) }?.toLongOrNull()?.let { return ShareTarget.SongById(it) }
        if (path.contains("playsong", ignoreCase = true) || path.contains("/song", ignoreCase = true)) {
            params["mid"]?.takeIf { MID_REGEX.matches(it) }?.let { return ShareTarget.Song(it) }
            params["id"]?.takeIf { DIGITS_REGEX.matches(it) }?.toLongOrNull()?.let { return ShareTarget.SongById(it) }
        }
        params["disstid"]?.takeIf { DIGITS_REGEX.matches(it) }?.let { return ShareTarget.Playlist(it) }
        params["tid"]?.takeIf { DIGITS_REGEX.matches(it) }?.let { return ShareTarget.Playlist(it) }
        if (path.contains("taoge", ignoreCase = true) || path.contains("playlist", ignoreCase = true) || path.contains("details", ignoreCase = true)) {
            val pid = params["id"].orEmpty().ifBlank { params["disstid"].orEmpty() }
            pid.takeIf { DIGITS_REGEX.matches(it) }?.let { return ShareTarget.Playlist(it) }
        }
        params["albummid"]?.takeIf { MID_REGEX.matches(it) }?.let { return ShareTarget.Album(it) }
        params["singermid"]?.takeIf { MID_REGEX.matches(it) }?.let { return ShareTarget.Artist(it) }

        return null
    }

    /**
     * 从短链返回的 HTML 中兜底提取跳转 URL 或内嵌 ID（应对部分移动分享页使用 JS/Meta 跳转而非 HTTP 302）。
     */
    internal fun extractTargetFromHtml(html: String): ShareTarget? {
        if (html.isBlank()) return null
        val normalized = html.replace("\\/", "/").replace("&amp;", "&")
        // 优先尝试从页面里的完整链接提取（跳过短链自身）
        for (match in URL_REGEX.findAll(normalized)) {
            val candidate = match.value.trimEnd('.', ',', ';', '"', '\'', ')', ']')
            val parsed = parseSingleUrl(candidate)
            if (parsed != null && parsed !is ShareTarget.ShortUrl) return parsed
        }
        // 兜底匹配内嵌 JSON / 查询参数键值
        Regex("""["']?songmid["']?\s*[:=]\s*["']([A-Za-z0-9]{6,24})["']""", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.get(1)?.let { return ShareTarget.Song(it) }
        Regex("""["']?songid["']?\s*[:=]\s*["']?(\d{4,20})["']?""", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.get(1)?.toLongOrNull()?.let { return ShareTarget.SongById(it) }
        Regex("""["']?disstid["']?\s*[:=]\s*["']?(\d{4,20})["']?""", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.get(1)?.let { return ShareTarget.Playlist(it) }
        Regex("""["']?albummid["']?\s*[:=]\s*["']([A-Za-z0-9]{6,24})["']""", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.get(1)?.let { return ShareTarget.Album(it) }
        Regex("""["']?singermid["']?\s*[:=]\s*["']([A-Za-z0-9]{6,24})["']""", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.get(1)?.let { return ShareTarget.Artist(it) }
        return null
    }

    /** 在 IO 线程解析 QQ 音乐短链重定向（最多 5 跳；遇到 200 HTML 自动走内嵌提取，严禁跳转到非 QQ 域名）。 */
    suspend fun resolveShortUrl(
        shortUrl: String,
        okHttpClient: OkHttpClient,
    ): ShareTarget? = withContext(Dispatchers.IO) {
        val noRedirectClient = okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        var current = shortUrl
        repeat(5) {
            val req = Request.Builder()
                .url(current)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
                )
                .build()
            val hopResult = runCatching {
                noRedirectClient.newCall(req).execute().use { resp ->
                    val location = resp.header("Location")
                    if (!location.isNullOrBlank()) {
                        location to null
                    } else if (resp.isSuccessful) {
                        val contentType = resp.header("Content-Type").orEmpty()
                        val bodySnippet = if (contentType.contains("html", ignoreCase = true) || contentType.contains("text", ignoreCase = true) || contentType.isBlank()) {
                            resp.body?.source()?.let { src ->
                                src.request(65_536L)
                                src.buffer.clone().readUtf8(minOf(src.buffer.size, 65_536L))
                            }
                        } else null
                        null to bodySnippet
                    } else {
                        null to null
                    }
                }
            }.getOrNull() ?: return@withContext null

            val (location, bodySnippet) = hopResult
            if (!location.isNullOrBlank()) {
                val nextUrl = runCatching { URI(current).resolve(location).toString() }.getOrDefault(location)
                val parsed = parseSingleUrl(nextUrl)
                if (parsed != null && parsed !is ShareTarget.ShortUrl) return@withContext parsed
                val host = runCatching { URI(nextUrl).host?.lowercase().orEmpty() }.getOrDefault("")
                if (!isQqMusicHost(host)) return@withContext null
                current = nextUrl
            } else if (!bodySnippet.isNullOrBlank()) {
                return@withContext extractTargetFromHtml(bodySnippet)
            } else {
                return@withContext null
            }
        }
        null
    }

    private fun isQqMusicHost(host: String): Boolean =
        host == "y.qq.com" || host.endsWith(".y.qq.com")

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        rawQuery.split('&').forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val key = part.substring(0, idx).lowercase()
                val value = runCatching { URLDecoder.decode(part.substring(idx + 1), "UTF-8") }
                    .getOrDefault(part.substring(idx + 1))
                result[key] = value
            }
        }
        return result
    }
}
