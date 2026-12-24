package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐 JSON 解析与共享状态 helper。
 *
 * 收拢公共 JSON 解析逻辑（singer list、albumMid、带真实登录态的 comm JSON、cookie 提取）
 * 以及有界 2048 条 LRU songmid→songId 缓存，供各 Protocol 共享注入。
 */
@Singleton
class QQMusicJsonParser @Inject constructor(
    private val appPreferences: AppPreferences,
    private val qimeiProvider: QimeiProvider?,
) {
    companion object {
        private const val MAX_SONG_ID_CACHE_ENTRIES = 2048

        private val REGEX_UIN = Regex("""(?:^|;\s*)(?:uin|qqmusic_uin|musicid|p_uin|wxuin)=o?(\d+)""")
        private val REGEX_AUTHST = Regex("""(?:^|;\s*)(?:qm_keyst|qqmusic_key|musickey)=([^;\s]+)""")
        private val REGEX_EUIN = Regex("""(?:^|;\s*)(?:euin|encryptUin)=([^;\s]+)""")
        private val REGEX_REFRESH_TOKEN = Regex("""(?:^|;\s*)refresh_token=([^;\s]+)""")
        private val REGEX_REFRESH_KEY = Regex("""(?:^|;\s*)refresh_key=([^;\s]+)""")
        private val REGEX_OPENID = Regex("""(?:^|;\s*)openid=([^;\s]+)""")
        private val REGEX_LOGIN_TYPE = Regex("""(?:^|;\s*)tmeLoginType=(\d+)""")
        private val REGEX_SKEY = Regex("""(?:^|;\s*)skey=([^;\s]+)""")
        private val REGEX_P_SKEY = Regex("""(?:^|;\s*)p_skey=([^;\s]+)""")
        private val REGEX_P_LSKEY = Regex("""(?:^|;\s*)p_lskey=([^;\s]+)""")
        private val REGEX_LSKEY = Regex("""(?:^|;\s*)lskey=([^;\s]+)""")
    }

    /**
     * 无设备指纹的构造重载，仅供纯 JVM 单测构造（生产路径始终由 Hilt 注入 [QimeiProvider]）。
     */
    internal constructor(appPreferences: AppPreferences) : this(appPreferences, null)

    /** songmid → songId 有界 LRU 缓存（上限 2048），由 StreamProtocol / Detail 查询写入，供歌词和云端写操作复用 */
    private val songIdCache = object : LinkedHashMap<String, Int>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean =
            size > MAX_SONG_ID_CACHE_ENTRIES
    }

    /** songmid → songType 有界 LRU 缓存（上限 2048，部分单曲 type != 0，云端写红心必须传准确 songType） */
    private val songTypeCache = object : LinkedHashMap<String, Int>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean =
            size > MAX_SONG_ID_CACHE_ENTRIES
    }

    /** 曲库时长缓存只用于匿名截断试听兜底，独立于歌单与用户状态，不落盘。 */
    private val songDurationSecCache = object : LinkedHashMap<String, Long>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > MAX_SONG_ID_CACHE_ENTRIES
    }

    /** songmid → 完整多歌手列表 LRU 缓存（供播放页/红心/队列等多歌手跳转零 RTT 命中）。 */
    private val songArtistsCache = object : LinkedHashMap<String, List<com.ianmusica.android.domain.ArtistRef>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<com.ianmusica.android.domain.ArtistRef>>?): Boolean =
            size > MAX_SONG_ID_CACHE_ENTRIES
    }

    /** songmid → (albumMid, albumName) LRU 缓存（供播放页直达所属专辑零 RTT 命中）。 */
    private val songAlbumCache = object : LinkedHashMap<String, Pair<String, String>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, String>>?): Boolean =
            size > MAX_SONG_ID_CACHE_ENTRIES
    }

    fun cacheSongArtists(songmid: String, artists: List<com.ianmusica.android.domain.ArtistRef>) {
        if (songmid.isBlank() || artists.isEmpty()) return
        synchronized(songArtistsCache) { songArtistsCache[songmid] = artists }
    }

    fun getCachedSongArtists(songmid: String): List<com.ianmusica.android.domain.ArtistRef> =
        if (songmid.isBlank()) emptyList() else synchronized(songArtistsCache) { songArtistsCache[songmid].orEmpty() }

    fun cacheSongAlbum(songmid: String, albumMid: String, albumName: String) {
        if (songmid.isBlank() || albumMid.isBlank()) return
        synchronized(songAlbumCache) { songAlbumCache[songmid] = albumMid to albumName }
    }

    fun getCachedSongAlbum(songmid: String): Pair<String, String>? =
        if (songmid.isBlank()) null else synchronized(songAlbumCache) { songAlbumCache[songmid] }

    fun cacheSongDurationSec(songmid: String, durationSec: Long) {
        if (songmid.isBlank() || durationSec <= 0L) return
        synchronized(songDurationSecCache) { songDurationSecCache[songmid] = durationSec }
    }

    fun expectedDurationMsFor(songmid: String): Long =
        synchronized(songDurationSecCache) { songDurationSecCache[songmid] ?: 0L } * 1000L

    /** 由 [AndroidSessionProvider] 同步写入的设备匿名会话（uid, sid），避免 Hilt 循环依赖。 */
    @Volatile
    private var androidSessionPair: Pair<String, String>? = null

    fun updateAndroidSession(uid: String, sid: String) {
        if (uid.isNotBlank() && sid.isNotBlank()) {
            androidSessionPair = uid to sid
        }
    }

    fun getCachedSongId(songmid: String): Int? = synchronized(songIdCache) { songIdCache[songmid] }

    fun getCachedSongType(songmid: String): Int? = synchronized(songTypeCache) { songTypeCache[songmid] }

    fun cacheSongId(songmid: String, songId: Int, songType: Int? = null) {
        if (songId > 0) {
            synchronized(songIdCache) { songIdCache[songmid] = songId }
        }
        if (songType != null && songType >= 0) {
            synchronized(songTypeCache) { songTypeCache[songmid] = songType }
        }
    }

    /** 构造带真实登录态（单次 Cookie 快照，确保 uin / authst / g_tk 一致）的 musicu/musics.fcg `comm` 对象。 */
    fun buildCommJson(
        ct: Int = 24,
        cv: Int = 4747474,
        tmeLoginMethod: Int? = null,
        tmeLoginTypeOverride: Int? = null,
    ): JSONObject = JSONObject().apply {
        val cookie = appPreferences.cookieStateFlow.value
        val uin = extractUinFrom(cookie)
        val authst = extractAuthstFrom(cookie)
        val skey = REGEX_SKEY.find(cookie)?.groupValues?.get(1).orEmpty()
        val pSkey = REGEX_P_SKEY.find(cookie)?.groupValues?.get(1).orEmpty()
        val pLskey = REGEX_P_LSKEY.find(cookie)?.groupValues?.get(1).orEmpty()
        val lskey = REGEX_LSKEY.find(cookie)?.groupValues?.get(1).orEmpty()
        val csrfKey = skey.ifEmpty { authst }
        val csrfNewKey = authst.ifEmpty { pSkey }.ifEmpty { skey }.ifEmpty { pLskey }.ifEmpty { lskey }
        val gtk = if (csrfKey.isNotEmpty()) QqLoginCrypto.calcGtk(csrfKey) else 5381
        val gtkNew = if (csrfNewKey.isNotEmpty()) QqLoginCrypto.calcGtk(csrfNewKey) else gtk
        put("cv", cv)
        put("ct", ct)
        put("format", "json")
        put("inCharset", "utf-8")
        put("outCharset", "utf-8")
        put("notice", 0)
        put("platform", if (ct == 11) "android" else "yqq.json")
        put("needNewCode", 1)
        put("g_tk", gtk)
        put("g_tk_new_20200303", gtkNew)
        if (uin != "0" && uin.isNotEmpty()) {
            val numericUin = if (uin.length < 14) uin.toLongOrNull() else null
            if (numericUin != null) put("uin", numericUin) else put("uin", uin)
            put("qq", uin)
        } else {
            put("uin", 0)
        }
        if (authst.isNotEmpty()) {
            put("authst", authst)
            put("tmeLoginType", tmeLoginTypeOverride ?: extractLoginTypeFrom(cookie, authst))
        } else if (tmeLoginTypeOverride != null) {
            put("tmeLoginType", tmeLoginTypeOverride)
        }
        if (tmeLoginMethod != null) {
            put("tmeLoginMethod", tmeLoginMethod)
        }
    }

    /**
     * 构造纯 Web 社交公参（`yqq.json` `ct=24, cv=4747474`）：
     * 单次 Cookie 快照，专用于评论读取、发表、回复与点赞。
     */
    fun buildWebSocialCommJson(): JSONObject = JSONObject().apply {
        val cookie = appPreferences.cookieStateFlow.value
        val uin = extractUinFrom(cookie)
        val authst = extractAuthstFrom(cookie)
        val skey = REGEX_SKEY.find(cookie)?.groupValues?.get(1).orEmpty()
        val pSkey = REGEX_P_SKEY.find(cookie)?.groupValues?.get(1).orEmpty()
        val pLskey = REGEX_P_LSKEY.find(cookie)?.groupValues?.get(1).orEmpty()
        val lskey = REGEX_LSKEY.find(cookie)?.groupValues?.get(1).orEmpty()
        val csrfKey = skey.ifEmpty { authst }
        val csrfNewKey = authst.ifEmpty { pSkey }.ifEmpty { skey }.ifEmpty { pLskey }.ifEmpty { lskey }
        val gtk = if (csrfKey.isNotEmpty()) QqLoginCrypto.calcGtk(csrfKey) else 5381
        val gtkNew = if (csrfNewKey.isNotEmpty()) QqLoginCrypto.calcGtk(csrfNewKey) else gtk
        put("cv", 4747474)
        put("ct", 24)
        put("format", "json")
        put("inCharset", "utf-8")
        put("outCharset", "utf-8")
        put("notice", 0)
        put("platform", "yqq.json")
        put("needNewCode", 1)
        if (uin != "0" && uin.isNotEmpty()) {
            val numericUin = if (uin.length < 14) uin.toLongOrNull() else null
            if (numericUin != null) put("uin", numericUin) else put("uin", uin)
        } else {
            put("uin", 0)
        }
        put("g_tk", gtk)
        put("g_tk_new_20200303", gtkNew)
    }

    private fun extractUinFrom(cookie: String): String =
        REGEX_UIN.find(cookie)?.groupValues?.get(1)?.trimStart('0')?.ifEmpty { "0" } ?: "0"

    private fun extractAuthstFrom(cookie: String): String =
        REGEX_AUTHST.find(cookie)?.groupValues?.get(1).orEmpty()

    private fun extractLoginTypeFrom(cookie: String, authst: String): Int {
        val explicit = REGEX_LOGIN_TYPE.find(cookie)?.groupValues?.get(1)?.toIntOrNull()
        if (explicit != null) return explicit
        return when {
            authst.startsWith("W_X") -> 1 // WeChat
            authst.startsWith("Q_H_L") -> 2 // QQ
            else -> 2
        }
    }

    /**
     * Android 客户端公参（手机验证码发送/登录、音响力/勋章/音乐基因、听歌流水等 Android 通道接口使用）。
     */
    fun buildAndroidCommJson(
        tmeLoginMethod: Int? = null,
        tmeLoginType: Int? = null,
        cv: Int = QimeiProvider.APP_VERSION_CODE,
    ): JSONObject = buildCommJson(
        ct = 11,
        cv = cv,
        tmeLoginMethod = tmeLoginMethod,
        tmeLoginTypeOverride = tmeLoginType,
    ).apply {
        put("v", cv)
        put("tmeAppID", "qqmusic")
        put("chid", "10003505")
        val device = qimeiProvider?.device
        if (device != null) {
            put("OpenUDID", device.openUdid)
            put("OpenUDID2", device.openUdid2)
            put("udid", device.openUdid)
            put("aid", device.androidId)
            put("os_ver", device.osVersion)
            put("phonetype", device.phoneType)
        }
        val uidPart = extractUin().takeIf { it.isNotEmpty() && it != "0" }
            ?: device?.openUdid
            ?: ""
        if (uidPart.isNotEmpty()) {
            put("traceid", "10002_${uidPart}_${System.currentTimeMillis() / 1000L}")
        }
        // QIMEI 只在真实取到时下发，避免伪造指纹触发服务端风控。
        qimeiProvider?.q36?.takeIf { it.isNotBlank() }?.let { put("QIMEI36", it) }
        qimeiProvider?.q16?.takeIf { it.isNotBlank() }?.let { put("QIMEI", it) }
        androidSessionPair?.let { (uid, sid) ->
            put("uid", uid)
            put("sid", sid)
        }
    }

    fun isLoggedIn(): Boolean {
        val cookie = appPreferences.cookieStateFlow.value
        val uin = extractUinFrom(cookie)
        val authst = extractAuthstFrom(cookie)
        return uin != "0" && uin.isNotBlank() && authst.isNotBlank()
    }

    fun extractUin(): String = extractUinFrom(appPreferences.cookieStateFlow.value)

    fun extractAuthst(): String = extractAuthstFrom(appPreferences.cookieStateFlow.value)

    fun extractEncryptUin(): String =
        REGEX_EUIN.find(appPreferences.cookieStateFlow.value)?.groupValues?.get(1).orEmpty()

    fun extractRefreshToken(): String =
        REGEX_REFRESH_TOKEN.find(appPreferences.cookieStateFlow.value)?.groupValues?.get(1).orEmpty()

    fun extractRefreshKey(): String =
        REGEX_REFRESH_KEY.find(appPreferences.cookieStateFlow.value)?.groupValues?.get(1).orEmpty()

    fun extractOpenId(): String =
        REGEX_OPENID.find(appPreferences.cookieStateFlow.value)?.groupValues?.get(1).orEmpty()

    fun extractLoginType(): Int {
        val cookie = appPreferences.cookieStateFlow.value
        return extractLoginTypeFrom(cookie, extractAuthstFrom(cookie))
    }

    fun extractGtk(): Int {
        val key = extractAuthst()
        return if (key.isNotEmpty()) QqLoginCrypto.calcGtk(key) else 5381
    }

    /** 解析 singer 数组为拼接的名字字符串（"歌手1 / 歌手2"） */
    fun parseSingerNames(singersArr: JSONArray?): String {
        if (singersArr == null || singersArr.length() == 0) return ""
        return (0 until singersArr.length()).mapNotNull {
            singersArr.optJSONObject(it)?.optString("name", "")?.takeIf { n -> n.isNotBlank() }
        }.joinToString(" / ")
    }

    /** 解析 singer 数组为完整 [com.ianmusica.android.domain.ArtistRef] 列表（自动去重与过滤空名）。 */
    fun parseArtistRefs(singersArr: JSONArray?): List<com.ianmusica.android.domain.ArtistRef> {
        if (singersArr == null || singersArr.length() == 0) return emptyList()
        val out = ArrayList<com.ianmusica.android.domain.ArtistRef>(singersArr.length())
        val seen = HashSet<String>(singersArr.length())
        for (j in 0 until singersArr.length()) {
            val sg = singersArr.optJSONObject(j) ?: continue
            val name = sg.optString("name", sg.optString("title", "")).trim()
            val mid = sg.optString("mid", sg.optString("singerMID", "")).trim()
            if (name.isEmpty()) continue
            val key = mid.ifEmpty { name.lowercase() }
            if (seen.add(key)) {
                out += com.ianmusica.android.domain.ArtistRef(id = mid, name = name)
            }
        }
        return out
    }

    /** 解析 singer 数组为 NewSongSinger 列表（兜底 title 字段） */
    fun parseSingerList(singersArr: JSONArray?): List<NewSongSinger> {
        if (singersArr == null) return emptyList()
        val list = mutableListOf<NewSongSinger>()
        for (j in 0 until singersArr.length()) {
            val sg = singersArr.optJSONObject(j) ?: continue
            list.add(
                NewSongSinger(
                    name = sg.optString("name", sg.optString("title", "")),
                    mid = sg.optString("mid", "")
                )
            )
        }
        return list
    }

    /** 统一提取 albumMid：优先 album.mid，兜底 albummid 字段 */
    fun extractAlbumMid(songObj: JSONObject): String {
        return songObj.optJSONObject("album")?.optString("mid", "")?.takeIf { it.isNotEmpty() }
            ?: songObj.optString("albummid", "")
    }

    /** 通用歌曲 JSONObject 解析（兼容 RecommendFeed / MbTrackRadioSvr / GetRadarSong / DissInfo 等多种结构）。 */
    fun parseSongObject(songObj: JSONObject): com.ianmusica.android.domain.Song? {
        val track = songObj.optJSONObject("track_info") ?: songObj
        val mid = track.optString("mid", track.optString("songmid", ""))
        val title = track.optString("title", track.optString("name", track.optString("songname", "")))
        if (mid.isBlank() || title.isBlank()) return null

        val numericId = track.optInt("id", track.optInt("songid", 0))
        val songType = if (track.has("type")) track.optInt("type", 0) else null
        if (numericId > 0) cacheSongId(mid, numericId, songType)

        val singers = track.optJSONArray("singer")
        val artistRefs = parseArtistRefs(singers)
        val artistName = if (artistRefs.isNotEmpty()) {
            artistRefs.joinToString(" / ") { it.name }
        } else {
            parseSingerNames(singers).ifEmpty {
                track.optString("singer_name", track.optString("artist", ""))
            }
        }
        val firstSingerMid = artistRefs.firstOrNull { it.id.isNotBlank() }?.id
            ?: singers?.optJSONObject(0)?.optString("mid", "") ?: ""
        if (artistRefs.isNotEmpty()) cacheSongArtists(mid, artistRefs)
        val albumObj = track.optJSONObject("album")
        val albumMid = extractAlbumMid(track)
        val albumName = albumObj?.optString("name", albumObj.optString("title", ""))
            ?: track.optString("albumname", "")
        if (albumMid.isNotBlank()) cacheSongAlbum(mid, albumMid, albumName)
        val mediaMid = track.optJSONObject("file")?.optString("media_mid", "")?.takeIf { it.isNotEmpty() }
            ?: track.optString("strMediaMid", "").takeIf { it.isNotEmpty() }
            ?: mid
        val coverSmall = QqCoverUrlUtils.albumArtUrl(albumMid, 500)
        val coverLarge = QqCoverUrlUtils.albumArtUrl(albumMid, 800)

        return com.ianmusica.android.domain.Song(
            id = mid,
            title = title,
            artist = artistName.ifEmpty { "未知歌手" },
            albumUrl = coverSmall,
            mediaMid = mediaMid,
            albumId = albumMid,
            albumName = albumName,
            artistId = firstSingerMid,
            artists = artistRefs,
            albumUrlLarge = coverLarge,
        )
    }
}
