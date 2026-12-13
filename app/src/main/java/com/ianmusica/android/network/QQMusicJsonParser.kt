package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐 JSON 解析与共享状态 helper。
 *
 * 收拢公共 JSON 解析逻辑（singer list、albumMid、带真实登录态的 comm JSON、cookie 提取）
 * 以及 songmid→songId 缓存，供各 Protocol 共享注入。
 *
 * Android 公参的指纹字段（`QIMEI36`/`OpenUDID`/`aid`/`phonetype` 等）统一由
 * [QimeiProvider] 提供；取不到真实 QIMEI 时**省略该字段**而不是写入伪造值 ——
 * 伪造的 `QIMEI36=8888888888888888` 会被服务端识别为非官方设备。
 */
@Singleton
class QQMusicJsonParser @Inject constructor(
    private val appPreferences: AppPreferences,
    private val qimeiProvider: QimeiProvider?,
) {
    /**
     * 无设备指纹的构造重载，仅供纯 JVM 单测构造（生产路径始终由 Hilt 注入 [QimeiProvider]）。
     *
     * 缺少指纹时 [buildAndroidCommJson] 会退化为「只带帐号身份、不带设备字段」，
     * 不会抛异常，也不会写入伪造值。
     */
    internal constructor(appPreferences: AppPreferences) : this(appPreferences, null)
    /** songmid → songId 映射缓存，由 StreamProtocol / Detail 查询写入，供歌词和云端写操作复用 */
    private val songIdCache = ConcurrentHashMap<String, Int>()
    /** songmid → songType 映射缓存（部分单曲 type != 0，云端写红心必须传准确 songType） */
    private val songTypeCache = ConcurrentHashMap<String, Int>()
    /** 由 [AndroidSessionProvider] 同步写入的设备匿名会话（uid, sid），避免 Hilt 循环依赖。 */
    @Volatile
    private var androidSessionPair: Pair<String, String>? = null

    fun updateAndroidSession(uid: String, sid: String) {
        if (uid.isNotBlank() && sid.isNotBlank()) {
            androidSessionPair = uid to sid
        }
    }

    fun getCachedSongId(songmid: String): Int? = songIdCache[songmid]

    fun getCachedSongType(songmid: String): Int? = songTypeCache[songmid]

    fun cacheSongId(songmid: String, songId: Int, songType: Int? = null) {
        if (songId > 0) songIdCache[songmid] = songId
        if (songType != null && songType >= 0) songTypeCache[songmid] = songType
    }

    /** 构造带真实登录态（数值 uin / authst / g_tk / g_tk_new_20200303 / platform）的 musicu/musics.fcg `comm` 对象。 */
    fun buildCommJson(
        ct: Int = 24,
        cv: Int = 4747474,
        tmeLoginMethod: Int? = null,
        tmeLoginTypeOverride: Int? = null,
    ): JSONObject = JSONObject().apply {
        val uin = extractUin()
        val authst = extractAuthst()
        val skey = extractCookieValue("skey")
        val pSkey = extractCookieValue("p_skey")
        val pLskey = extractCookieValue("p_lskey")
        val lskey = extractCookieValue("lskey")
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
            put("tmeLoginType", tmeLoginTypeOverride ?: extractLoginType())
        } else if (tmeLoginTypeOverride != null) {
            put("tmeLoginType", tmeLoginTypeOverride)
        }
        if (tmeLoginMethod != null) {
            put("tmeLoginMethod", tmeLoginMethod)
        }
    }

    /**
     * 构造纯 Web 社交公参（`yqq.json` `ct=24, cv=4747474`，对齐上游 QQ 音乐插件 `Y(t)`）：
     * 专用于评论读取、发表、回复与点赞，避免在 Web `comm` 中混入 Android 私有字段导致写接口被静默拒签。
     */
    fun buildWebSocialCommJson(): JSONObject = JSONObject().apply {
        val uin = extractUin()
        val authst = extractAuthst()
        val skey = extractCookieValue("skey")
        val pSkey = extractCookieValue("p_skey")
        val pLskey = extractCookieValue("p_lskey")
        val lskey = extractCookieValue("lskey")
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

    private fun extractCookieValue(name: String): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""(?:^|;\s*)${Regex.escape(name)}=([^;\s]+)""").find(cookie)
        return match?.groupValues?.get(1).orEmpty()
    }

    /**
     * Android 客户端公参（手机验证码发送/登录、音响力/勋章/音乐基因、听歌流水等 Android 通道接口使用）。
     *
     * 与之前的差异（对齐 `qqmusic_api/core/versioning.py::build_comm`）：
     * - `cv` 默认取官方 Android 版本 `20090008`，不再是 `13020508`；
     * - 补齐设备指纹 `QIMEI36`/`QIMEI`/`OpenUDID`/`OpenUDID2`/`udid`/`aid`/`os_ver`/`phonetype`/`traceid`；
     * - QIMEI 缺失时**省略字段**，绝不写 `8888888888888888` 之类的伪造值。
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
        val uin = extractUin()
        val authst = extractAuthst()
        return uin != "0" && uin.isNotBlank() && authst.isNotBlank()
    }

    fun extractUin(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val direct = Regex("""(?:^|;\s*)(?:uin|qqmusic_uin|musicid|p_uin|wxuin)=o?(\d+)""").find(cookie)
        return direct?.groupValues?.get(1)?.trimStart('0')?.ifEmpty { "0" } ?: "0"
    }

    fun extractAuthst(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""(?:^|;\s*)(?:qm_keyst|qqmusic_key|musickey)=([^;\s]+)""").find(cookie)
        return match?.groupValues?.get(1) ?: ""
    }

    fun extractEncryptUin(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""(?:^|;\s*)(?:euin|encryptUin)=([^;\s]+)""").find(cookie)
        return match?.groupValues?.get(1) ?: ""
    }

    fun extractRefreshToken(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""(?:^|;\s*)refresh_token=([^;\s]+)""").find(cookie)
        return match?.groupValues?.get(1) ?: ""
    }

    fun extractRefreshKey(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""(?:^|;\s*)refresh_key=([^;\s]+)""").find(cookie)
        return match?.groupValues?.get(1) ?: ""
    }

    fun extractOpenId(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""(?:^|;\s*)openid=([^;\s]+)""").find(cookie)
        return match?.groupValues?.get(1) ?: ""
    }

    fun extractLoginType(): Int {
        val cookie = appPreferences.cookieStateFlow.value
        val explicit = Regex("""(?:^|;\s*)tmeLoginType=(\d+)""").find(cookie)?.groupValues?.get(1)?.toIntOrNull()
        if (explicit != null) return explicit
        val key = extractAuthst()
        return when {
            key.startsWith("W_X") -> 1 // WeChat
            key.startsWith("Q_H_L") -> 2 // QQ
            else -> 2
        }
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
        val artistName = parseSingerNames(singers).ifEmpty {
            track.optString("singer_name", track.optString("artist", ""))
        }
        val firstSingerMid = singers?.optJSONObject(0)?.optString("mid", "") ?: ""
        val albumObj = track.optJSONObject("album")
        val albumMid = extractAlbumMid(track)
        val albumName = albumObj?.optString("name", albumObj.optString("title", ""))
            ?: track.optString("albumname", "")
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
            albumUrlLarge = coverLarge,
        )
    }
}
