package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.CloudAlbum
import com.ianmusica.android.domain.CloudArtist
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.CloudRelationPage
import com.ianmusica.android.domain.CloudRelationUser
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.DislikeEntry
import com.ianmusica.android.domain.FriendListenRankEntry
import com.ianmusica.android.domain.FriendListenRankSnapshot
import com.ianmusica.android.domain.ListenRankEntry
import com.ianmusica.android.domain.LocalTrackIds
import com.ianmusica.android.domain.PrivateMessageItem
import com.ianmusica.android.domain.PrivateMessageSendResult
import com.ianmusica.android.domain.PrivateMessageSessionSummary
import com.ianmusica.android.domain.QQUserProfile
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.SoundPowerMedal
import com.ianmusica.android.domain.SoundPowerProfile
import com.ianmusica.android.domain.SoundPowerTaskItem
import com.ianmusica.android.domain.UserMusicGeneSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐账号资料与云端曲库双向同步协议（对照 MeiloX + `luren-dc/QQMusicApi`）：
 * - 读取：用户资料/头像/VIP、云端「我喜欢」、自建歌单、收藏歌单、收藏专辑、关注歌手、云端最近播放；
 * - 写回：红心喜欢/取消喜欢（dirId=201）、云端创建/删除歌单、歌单增删曲目、收藏/取消收藏歌单与专辑、关注/取关歌手；
 * - 续期：使用 `refresh_token` / `refresh_key` 调用 `music.login.LoginServer.Login(loginMode=2)` 自动续期。
 */
@Singleton
class QQUserCloudProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val appPreferences: AppPreferences,
    private val jsonParser: QQMusicJsonParser,
    private val musicuClient: MusicuClient = MusicuClient(transport),
    private val qimeiProvider: QimeiProvider? = null,
) {
    private val musicuUrl = "https://u.y.qq.com/cgi-bin/musicu.fcg"

    internal companion object {
        /** 云端歌单列表安全上限：真实重度用户的收藏量级远低于此，仅用于防无限翻页。 */
        private const val MAX_CLOUD_PLAYLISTS = 2000

        /** 云端收藏专辑安全上限。 */
        private const val MAX_CLOUD_ALBUMS = 2000

        /** 云端关注歌手安全上限。 */
        private const val MAX_CLOUD_ARTISTS = 2000

        /** 云端「我喜欢」一次同步的安全上限（重度用户实测收藏量通常 <3000，留足余量）。 */
        private const val MAX_LIKED_SONGS = 10000

        /** 云端最近播放一次同步的安全上限。 */
        private const val MAX_RECENT_SONGS = 5000

        private val YEAR_MONTH_REGEX = Regex("^[1-9]\\d{3}(?:0[1-9]|1[0-2])$")

        /**
         * 凭据续期后原地合并 Cookie：只覆盖新下发的凭证字段，完整保留原有 `openid`/`skey`/`p_skey`/`p_lskey`/`lskey`
         * 等辅助登录态，避免续期一次后二次续期丢失 `openid` 或旧 CGI 鉴权失效。
         */
        internal fun mergeRefreshedCookie(
            existingCookie: String,
            updates: Map<String, String>,
        ): String {
            val ordered = LinkedHashMap<String, String>()
            existingCookie.split(';').forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val key = part.substring(0, eq).trim()
                    val value = part.substring(eq + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) {
                        ordered[key] = value
                    }
                }
            }
            updates.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) {
                    ordered[k.trim()] = v.trim()
                }
            }
            return ordered.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }
    }

    private val refreshMutex = Mutex()

    /** 由 QQAccountRepository 注册：在续期写回 Cookie 前记录自刷新快照，防止触发重复全量云同步。 */
    @Volatile
    var onCredentialRefreshed: ((String) -> Unit)? = null

    data class CloudPlaylistsResult(
        val playlists: List<CloudPlaylist> = emptyList(),
        val complete: Boolean = true,
    )

    data class CloudLikedSongsResult(
        val songs: List<Song> = emptyList(),
        val complete: Boolean = false,
    )

    data class CloudListenStatsResult(
        val playCounts: Map<String, Int> = emptyMap(),
        val weekRank: List<ListenRankEntry> = emptyList(),
        val monthRank: List<ListenRankEntry> = emptyList(),
    )

    /**
     * 签名通道（写接口 / 风控敏感读）：统一走 [MusicuClient]。
     *
     * 改造前的实现直接调 `transport.postSignedMusicu`，没有任何重试与并发闸门；
     * 红心、歌单、评论等写操作在弱网下会直接失败且被上层 `catch` 吞掉。
     */
    private suspend fun postMusicu(
        payload: JSONObject,
        tier: MusicuClient.TimeoutTier = MusicuClient.TimeoutTier.READ,
    ): JSONObject =
        musicuClient.post(
            payload = payload,
            channel = MusicuClient.Channel.SIGNED,
            tier = tier,
        )

    /** 明文通道（`musicu.fcg`）：读接口与 Android 通道。 */
    private suspend fun postMusicuPlain(
        payload: JSONObject,
        userAgent: String? = null,
    ): JSONObject = musicuClient.post(
        payload = payload,
        channel = MusicuClient.Channel.PLAIN,
        tier = MusicuClient.TimeoutTier.READ,
        extraHeaders = if (userAgent.isNullOrBlank()) emptyMap() else mapOf("User-Agent" to userAgent),
    )

    /**
     * 对齐 `luren-dc/QQMusicApi` 默认 Android 通道（`ct=11, cv=20090008, v=20090008`, `musicu.fcg`）执行请求，
     * 用于音响力、勋章馆、音乐基因等仅在移动端通道返回完整数据的接口。
     */
    private suspend fun postAndroidMusicu(
        buildModules: JSONObject.() -> Unit,
    ): JSONObject {
        val androidPayload = JSONObject().apply {
            put("comm", jsonParser.buildAndroidCommJson())
            buildModules()
        }
        return postMusicuPlain(
            payload = androidPayload,
            userAgent = qimeiProvider?.device?.userAgent,
        )
    }

    private fun getRaw(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .header("Referer", "https://y.qq.com/")
            .build()
        return transport.okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) null else JSONObject(body)
        }
    }

    /** 解析 QQ 音乐 VIP 身份标签与官方徽章图标 URL（对齐 `userInfo.VipQueryServer.SRFVipQuery_V2`）。 */
    internal data class VipBadgeInfo(
        val label: String,
        val iconUrl: String,
        val isVip: Boolean,
        val isSvip: Boolean,
        val level: Int,
    )

    internal fun parseVipMembership(t: JSONObject?): VipBadgeInfo? {
        if (t == null) return null
        val hugeVip = t.optInt("HugeVip", 0) == 1
        val vipFlag = t.optInt("iVipFlag", 0) == 1
        val eightFlag = t.optInt("ieight", 0) == 1
        val curLevel = t.optInt("iCurLevel", 0)
        val (name, pathDir, slug, isYear, level, isSvip) = when {
            hugeVip -> VipParseTuple("超级会员", "svip", "svip", t.optInt("HugeYearFlag", 0) == 1, curLevel, true)
            vipFlag -> {
                val superVip = t.optInt("iSuperVip", 0) == 1
                VipParseTuple(
                    if (superVip) "绿钻豪华版" else "绿钻",
                    "vip",
                    if (superVip) "svip" else "vip",
                    t.optInt("iYearFlag", 0) == 1,
                    curLevel,
                    superVip,
                )
            }
            eightFlag -> {
                val twelve = t.optInt("itwelve", 0) == 1
                VipParseTuple(
                    if (twelve) "豪华付费包" else "付费音乐包",
                    "pay",
                    if (twelve) "ssui" else "sui",
                    t.optInt("Ffbyear", 0) == 1,
                    t.optInt("FfbLevel", curLevel),
                    false,
                )
            }
            else -> return null
        }
        val prefix = if (isYear) "年费" else ""
        val label = if (level > 0) "$prefix$name Lv.$level" else "$prefix$name"
        val iconUrl = if (level > 0) {
            val yearMark = if (isYear) {
                if (slug == "ssui") "y" else "n"
            } else ""
            "https://y.qq.com/mediastyle/lv-icon/v10/$pathDir/2x/$yearMark$slug$level.png"
        } else ""
        return VipBadgeInfo(
            label = label,
            iconUrl = iconUrl,
            isVip = true,
            isSvip = isSvip,
            level = level,
        )
    }

    private data class VipParseTuple(
        val name: String,
        val pathDir: String,
        val slug: String,
        val isYear: Boolean,
        val level: Int,
        val isSvip: Boolean,
    )

    /** 拉取登录用户头像、昵称、账号等级、关注/粉丝、VIP 状态与官方徽章图标。 */
    suspend fun fetchUserProfile(): QQUserProfile? = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext null
        val uin = jsonParser.extractUin()
        val gtk = jsonParser.extractGtk()
        try {
            val profileUrl = "https://c6.y.qq.com/rsc/fcgi-bin/fcg_get_profile_homepage.fcg" +
                "?g_tk=$gtk&format=json&inCharset=utf-8&outCharset=utf-8&notice=0&cid=205360838" +
                "&ct=20&needNewCode=0&loginUin=$uin&hostUin=0&userid=0&reqfrom=1&reqtype=0"
            val root = getRaw(profileUrl)
            val data = root?.optJSONObject("data")
            val creator = data?.optJSONObject("creator")
            val nickname = creator?.optString("nick", "").orEmpty().ifBlank { "QQ 音乐用户" }
            val avatar = creator?.optString("headpic", "").orEmpty()
                .replace("http://", "https://")
            var encryptUin = creator?.optString("encrypt_uin", "").orEmpty()
                .ifBlank { jsonParser.extractEncryptUin() }
            val lvInfo = creator?.optJSONObject("lvinfo") ?: data?.optJSONObject("lvinfo")
            val accountLevel = maxOf(
                lvInfo?.optInt("level", 0) ?: 0,
                lvInfo?.optInt("cur_level", 0) ?: 0,
            )
            val nums = creator?.optJSONObject("nums")
            val followCount = nums?.optInt("follownum", 0) ?: 0
            val fansCount = nums?.optInt("fansnum", 0) ?: 0
            val totalListened = nums?.optInt("listennum", 0) ?: 0
            val signature = creator?.optString("desc", "").orEmpty()
                .ifBlank { creator?.optString("signature", "").orEmpty() }

            // 同包并发查询 SRFVipQuery_V2（主，含官方徽章等级）+ vip_login_base（兜底 + 到期日/配额）+ GetHomepageHeader（主页背景图）
            var badge: VipBadgeInfo? = null
            var vipExtras = VipExtras()
            var backgroundImageUrl = ""
            runCatching {
                val vipPayload = JSONObject().apply {
                    put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                    put("membership", JSONObject().apply {
                        put("module", "userInfo.VipQueryServer")
                        put("method", "SRFVipQuery_V2")
                        put("param", JSONObject().apply {
                            put("uin_list", JSONArray().put(uin))
                        })
                    })
                    put("vip_fallback", JSONObject().apply {
                        put("module", "VipLogin.VipLoginInter")
                        put("method", "vip_login_base")
                        put("param", JSONObject())
                    })
                    if (encryptUin.isNotBlank()) {
                        put("homepage", JSONObject().apply {
                            put("module", "music.UnifiedHomepage.UnifiedHomepageSrv")
                            put("method", "GetHomepageHeader")
                            put("param", JSONObject().apply {
                                put("uin", encryptUin)
                                put("IsQueryTabDetail", 1)
                            })
                        })
                    }
                }
                val vipRoot = postMusicu(vipPayload)
                val infoMap = vipRoot.optJSONObject("membership")
                    ?.optJSONObject("data")
                    ?.optJSONObject("infoMap")
                val v2Obj = infoMap?.optJSONObject(uin)
                    ?: infoMap?.keys()?.asSequence()?.firstOrNull()?.let { infoMap.optJSONObject(it) }
                val fallbackObj = vipRoot.optJSONObject("vip_fallback")?.optJSONObject("data")
                badge = parseVipMembership(v2Obj) ?: parseVipMembership(fallbackObj)
                vipExtras = parseVipExtras(fallbackObj)
                val homepageData = vipRoot.optJSONObject("homepage")?.optJSONObject("data")
                backgroundImageUrl = parseHomepageBackgroundUrl(homepageData)
                if (encryptUin.isBlank()) {
                    encryptUin = homepageData?.optJSONObject("Info")
                        ?.optJSONObject("BaseInfo")
                        ?.optString("EncryptedUin", "")
                        .orEmpty()
                        .ifBlank {
                            fallbackObj?.optJSONObject("userinfo")?.optString("enc_uin", "").orEmpty()
                        }
                        .ifBlank {
                            fallbackObj?.optString("enc_uin", "").orEmpty()
                        }
                }
            }

            if (root?.optInt("code", -1) != 0 && avatar.isEmpty() && nickname == "QQ 音乐用户") {
                return@withContext null
            }

            QQUserProfile(
                uin = uin,
                encryptUin = encryptUin,
                nickname = nickname,
                avatarUrl = avatar,
                vipLabel = badge?.label.orEmpty(),
                vipIconUrl = badge?.iconUrl.orEmpty(),
                isVip = badge?.isVip == true,
                isSvip = badge?.isSvip == true,
                vipLevel = badge?.level ?: 0,
                accountLevel = accountLevel,
                signature = signature,
                followCount = followCount,
                fansCount = fansCount,
                totalListenedSongs = totalListened,
                loginType = jsonParser.extractLoginType(),
                vipExpireDate = vipExtras.expireDate,
                vipScore = vipExtras.score,
                backgroundImageUrl = backgroundImageUrl,
                maxCloudPlaylists = vipExtras.maxCloudPlaylists,
                maxCloudSongs = vipExtras.maxCloudSongs,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "fetchUserProfile failed", e)
            null
        }
    }

    /** 尝试刷新即将过期的凭据（仅在已保存 refresh_token 时执行；Mutex 串行化并原地保留全部辅助 Cookie 字段）。 */
    suspend fun refreshCredentialIfPossible(): String? = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            val existingCookie = appPreferences.cookieStateFlow.value
            val refreshToken = jsonParser.extractRefreshToken()
            val musickey = jsonParser.extractAuthst()
            val uin = jsonParser.extractUin()
            if (refreshToken.isBlank() || musickey.isBlank() || uin == "0") return@withLock null
            try {
                val loginType = jsonParser.extractLoginType()
                val existingOpenId = jsonParser.extractOpenId()
                val payload = JSONObject().apply {
                    put("comm", jsonParser.buildCommJson(tmeLoginTypeOverride = loginType))
                    put("req_0", JSONObject().apply {
                        put("module", "music.login.LoginServer")
                        put("method", "Login")
                        put("param", JSONObject().apply {
                            put("openid", existingOpenId)
                            put("refresh_token", refreshToken)
                            put("refresh_key", jsonParser.extractRefreshKey())
                            put("str_musicid", uin)
                            uin.toLongOrNull()?.let { put("musicid", it) }
                            put("musickey", musickey)
                            put("loginMode", 2)
                        })
                    })
                }
                val root = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
                val req0 = root.optJSONObject("req_0") ?: return@withLock null
                if (req0.optInt("code", -1) != 0) return@withLock null
                val data = req0.optJSONObject("data") ?: return@withLock null
                val newKey = data.optString("musickey", "")
                val newUin = data.optString("str_musicid", "").ifEmpty { data.optString("musicid", uin) }
                if (newKey.isBlank()) return@withLock null
                val newRefresh = data.optString("refresh_token", refreshToken)
                val newRefreshKey = data.optString("refresh_key", jsonParser.extractRefreshKey())
                val newEuin = data.optString("encryptUin", jsonParser.extractEncryptUin())
                val newOpenId = data.optString("openid", "").ifBlank { existingOpenId }
                val updates = LinkedHashMap<String, String>().apply {
                    put("uin", newUin)
                    put("qm_keyst", newKey)
                    put("qqmusic_key", newKey)
                    put("tmeLoginType", loginType.toString())
                    if (newEuin.isNotEmpty()) put("euin", newEuin)
                    if (newRefresh.isNotEmpty()) put("refresh_token", newRefresh)
                    if (newRefreshKey.isNotEmpty()) put("refresh_key", newRefreshKey)
                    if (newOpenId.isNotEmpty()) put("openid", newOpenId)
                }
                mergeRefreshedCookie(existingCookie, updates)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("QQUserCloud", "refreshCredential failed", e)
                null
            }
        }
    }

    /** 拉取云端「我喜欢」红心歌曲列表（dirid = 201，每页 200 首按 total_song_num 循环到空页）。 */
    suspend fun fetchCloudLikedSongs(encryptUin: String = "", limit: Int = MAX_LIKED_SONGS): List<Song> =
        fetchCloudLikedSongsResult(encryptUin = encryptUin, limit = limit).songs

    /**
     * 拉取云端「我喜欢」并显式标记本次分页是否完整完成（`complete = true` 时才允许与本地做差集对齐，
     * 弱网中途中断时 `complete = false`，仅允许增量合并、严禁误删本地收藏）。
     */
    suspend fun fetchCloudLikedSongsResult(
        encryptUin: String = "",
        limit: Int = MAX_LIKED_SONGS,
    ): CloudLikedSongsResult = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext CloudLikedSongsResult(emptyList(), complete = false)
        val pageSize = 200
        val maxTotal = limit.coerceIn(1, MAX_LIKED_SONGS)
        val euin = encryptUin.ifBlank { jsonParser.extractEncryptUin() }
        val seen = HashSet<String>()
        val out = mutableListOf<Song>()
        var begin = 0
        val maxPages = 5000
        var pages = 0
        var completedCleanly = false
        try {
            while (begin < maxTotal && pages < maxPages) {
                val requestNum = pageSize
                val payload = JSONObject().apply {
                    put("comm", jsonParser.buildCommJson())
                    put("req_1", JSONObject().apply {
                        put("module", "music.srfDissInfo.DissInfo")
                        put("method", "CgiGetDiss")
                        put("param", JSONObject().apply {
                            put("disstid", 0)
                            put("dirid", 201)
                            put("tag", true)
                            put("song_begin", begin)
                            put("song_num", requestNum)
                            put("userinfo", begin == 0)
                            put("orderlist", true)
                            if (euin.isNotEmpty()) put("enc_host_uin", euin)
                        })
                    })
                }
                val root = postMusicu(payload)
                val req1 = root.optJSONObject("req_1") ?: break
                if (req1.optInt("code", -1) != 0) break
                val data = req1.optJSONObject("data") ?: break
                val songlist = data.optJSONArray("songlist") ?: break
                val pageLen = songlist.length()
                if (pageLen == 0) {
                    completedCleanly = true
                    break
                }

                var addedThisPage = 0
                for (i in 0 until pageLen) {
                    val obj = songlist.optJSONObject(i) ?: continue
                    val song = jsonParser.parseSongObject(obj) ?: continue
                    if (seen.add(song.id)) {
                        out.add(song)
                        addedThisPage++
                    }
                }
                val totalNum = data.optInt("total_song_num", 0)
                    .takeIf { it > 0 }
                    ?: data.optJSONObject("dirinfo")?.optInt("songnum", 0) ?: 0
                begin += pageLen
                pages++
                if (pageLen < requestNum || addedThisPage == 0 || (totalNum > 0 && begin >= totalNum)) {
                    completedCleanly = true
                    break
                }
            }
            CloudLikedSongsResult(out, complete = completedCleanly)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "fetchCloudLikedSongs failed at offset=$begin", e)
            CloudLikedSongsResult(out, complete = false)
        }
    }

    /** 拉取云端自建歌单列表（包含 dirId 与 dissId，按 sin/size 分页至多 2000 个）。 */
    suspend fun fetchCloudCreatedPlaylists(): List<CloudPlaylist> = fetchCloudCreatedPlaylistsResult().playlists

    /** 拉取云端自建歌单并显式标记请求是否完整成功，避免网络失败误触发同名重复建单。 */
    suspend fun fetchCloudCreatedPlaylistsResult(): CloudPlaylistsResult = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext CloudPlaylistsResult(emptyList(), complete = false)
        val uin = jsonParser.extractUin()
        val gtk = jsonParser.extractGtk()
        val seenTid = HashSet<String>()
        val out = mutableListOf<CloudPlaylist>()
        try {
            var sin = 0
            val pageSize = 200
            var ch1Failed = false
            while (sin < MAX_CLOUD_PLAYLISTS) {
                val url = "https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss" +
                    "?hostuin=$uin&sin=$sin&size=$pageSize&g_tk=$gtk&format=json&inCharset=utf8&outCharset=utf-8&platform=yqq.json"
                val root = getRaw(url) ?: run {
                    ch1Failed = true
                    break
                }
                val disslist = root.optJSONObject("data")?.optJSONArray("disslist") ?: run {
                    ch1Failed = true
                    break
                }
                val pageLen = disslist.length()
                if (pageLen == 0) break
                var added = 0
                for (i in 0 until pageLen) {
                    val item = disslist.optJSONObject(i) ?: continue
                    val dirId = item.optInt("dirid", 0)
                    // 跳过系统自带的 201「我喜欢」和空占位
                    if (dirId == 201 || dirId == 205 || dirId == 206) continue
                    val tid = item.optString("tid", "")
                    val title = item.optString("diss_name", item.optString("title", ""))
                    if (tid.isBlank() || tid == "0" || title.isBlank()) continue
                    if (!seenTid.add(tid)) continue
                    val cover = item.optString("diss_cover", item.optString("picurl", ""))
                        .replace("http://", "https://")
                    out.add(
                        CloudPlaylist(
                            dissId = tid,
                            dirId = dirId,
                            title = title,
                            coverUrl = cover,
                            songCount = item.optInt("song_cnt", 0),
                            isOwned = true,
                        )
                    )
                    added++
                }
                sin += pageLen
                if (pageLen < pageSize || added == 0) break
            }
            if (out.isNotEmpty()) return@withContext CloudPlaylistsResult(out, complete = !ch1Failed)
            if (!ch1Failed) {
                Log.w("QQUserCloud", "fetchCloudCreatedPlaylists(ch1) empty, trying fallback")
            }

            // 备用通道：music.musicasset.PlaylistBaseRead.GetPlaylistByUin
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.musicasset.PlaylistBaseRead")
                    put("method", "GetPlaylistByUin")
                    put("param", JSONObject().apply { put("uin", uin) })
                })
            }
            val res = postMusicu(payload)
            val req1 = res.optJSONObject("req_1")
            val vPlaylist = req1?.optJSONObject("data")?.optJSONArray("v_playlist")
                ?: return@withContext CloudPlaylistsResult(emptyList(), complete = req1?.optInt("code", -1) == 0 && !ch1Failed)
            val fallbackOut = mutableListOf<CloudPlaylist>()
            for (i in 0 until vPlaylist.length()) {
                val item = vPlaylist.optJSONObject(i) ?: continue
                val dirId = item.optInt("dirId", 0)
                if (dirId == 201) continue
                val tid = item.optString("tid", "")
                val title = item.optString("dirName", "")
                if (tid.isBlank() || tid == "0" || title.isBlank()) continue
                if (!seenTid.add(tid)) continue
                fallbackOut.add(
                    CloudPlaylist(
                        dissId = tid,
                        dirId = dirId,
                        title = title,
                        coverUrl = item.optString("picUrl", "").replace("http://", "https://"),
                        songCount = item.optInt("songNum", 0),
                        isOwned = true,
                    )
                )
            }
            CloudPlaylistsResult(fallbackOut, complete = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "fetchCloudCreatedPlaylists failed", e)
            CloudPlaylistsResult(out, complete = false)
        }
    }

    /** 拉取云端收藏的外部歌单列表（自动分页至多 [MAX_CLOUD_PLAYLISTS] 个）。 */
    suspend fun fetchCloudCollectedPlaylists(): List<CloudPlaylist> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext emptyList()
        val uin = jsonParser.extractUin()
        val gtk = jsonParser.extractGtk()
        val pageSize = 100
        val out = mutableListOf<CloudPlaylist>()
        val seen = HashSet<String>()
        var sin = 0
        try {
            while (sin < MAX_CLOUD_PLAYLISTS) {
                val ein = sin + pageSize - 1
                val url = "https://c.y.qq.com/fav/fcgi-bin/fcg_get_profile_order_asset.fcg" +
                    "?ct=20&cid=205360956&userid=$uin&reqtype=3&sin=$sin&ein=$ein&g_tk=$gtk&format=json&platform=yqq.json"
                val root = getRaw(url) ?: break
                val data = root.optJSONObject("data") ?: break
                val list = data.optJSONArray("cdlist") ?: break
                val pageLen = list.length()
                if (pageLen == 0) break
                var added = 0
                for (i in 0 until pageLen) {
                    val item = list.optJSONObject(i) ?: continue
                    val tid = item.optString("dissid", "")
                    val title = item.optString("dissname", "")
                    if (tid.isBlank() || title.isBlank() || !seen.add(tid)) continue
                    out.add(
                        CloudPlaylist(
                            dissId = tid,
                            dirId = 0,
                            title = title,
                            coverUrl = item.optString("logo", "").replace("http://", "https://"),
                            songCount = item.optInt("songnum", 0),
                            creatorName = item.optString("nickname", ""),
                            isOwned = false,
                        )
                    )
                    added++
                }
                val total = data.optInt("totaldiss", 0)
                sin += pageLen
                if (pageLen < pageSize || added == 0 || (total > 0 && sin >= total)) break
            }
            out
        } catch (e: Exception) {
            Log.w("QQUserCloud", "fetchCloudCollectedPlaylists failed", e)
            out
        }
    }

    /** 拉取云端收藏专辑（自动分页至多 [MAX_CLOUD_ALBUMS] 张）。 */
    suspend fun fetchCloudCollectedAlbums(): List<CloudAlbum> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext emptyList()
        val uin = jsonParser.extractUin()
        val gtk = jsonParser.extractGtk()
        val pageSize = 100
        val out = mutableListOf<CloudAlbum>()
        val seen = HashSet<String>()
        var sin = 0
        try {
            while (sin < MAX_CLOUD_ALBUMS) {
                val ein = sin + pageSize - 1
                val url = "https://c.y.qq.com/fav/fcgi-bin/fcg_get_profile_order_asset.fcg" +
                    "?ct=20&cid=205360956&userid=$uin&reqtype=2&sin=$sin&ein=$ein&g_tk=$gtk&format=json&platform=yqq.json"
                val root = getRaw(url) ?: break
                val data = root.optJSONObject("data") ?: break
                val list = data.optJSONArray("albumlist") ?: break
                val pageLen = list.length()
                if (pageLen == 0) break
                var added = 0
                for (i in 0 until pageLen) {
                    val item = list.optJSONObject(i) ?: continue
                    val mid = item.optString("albummid", "")
                    val name = item.optString("albumname", "")
                    if (mid.isBlank() || name.isBlank() || !seen.add(mid)) continue
                    out.add(
                        CloudAlbum(
                            albumMid = mid,
                            name = name,
                            artist = item.optString("singername", ""),
                            coverUrl = "https://y.gtimg.cn/music/photo_new/T002R500x500M000$mid.jpg",
                            songCount = item.optInt("songnum", 0),
                        )
                    )
                    added++
                }
                val total = data.optInt("total", 0)
                sin += pageLen
                if (pageLen < pageSize || added == 0 || (total > 0 && sin >= total)) break
            }
            out
        } catch (e: Exception) {
            Log.w("QQUserCloud", "fetchCloudCollectedAlbums failed", e)
            out
        }
    }

    /** 拉取云端关注歌手（自动分页至多 [MAX_CLOUD_ARTISTS] 位）。 */
    suspend fun fetchCloudFollowedArtists(): List<CloudArtist> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext emptyList()
        val pageSize = 80
        val out = mutableListOf<CloudArtist>()
        val seen = HashSet<String>()
        var from = 0
        try {
            while (from < MAX_CLOUD_ARTISTS) {
                val payload = JSONObject().apply {
                    put("comm", jsonParser.buildCommJson())
                    put("req_1", JSONObject().apply {
                        put("module", "music.concern.RelationList")
                        put("method", "GetFollowSingerList")
                        put("param", JSONObject().apply {
                            put("From", from)
                            put("Size", pageSize)
                            put("HostUin", "")
                        })
                    })
                }
                val root = postMusicu(payload)
                val data = root.optJSONObject("req_1")?.optJSONObject("data") ?: break
                val list = data.optJSONArray("List") ?: break
                val pageLen = list.length()
                if (pageLen == 0) break
                var added = 0
                for (i in 0 until pageLen) {
                    val item = list.optJSONObject(i) ?: continue
                    val mid = item.optString("MID", item.optString("singer_mid", ""))
                    val name = item.optString("Name", item.optString("singer_name", ""))
                    if (mid.isBlank() || name.isBlank() || !seen.add(mid)) continue
                    val rawPic = item.optString("Pic", "").ifEmpty {
                        "https://y.gtimg.cn/music/photo_new/T001R500x500M000$mid.jpg"
                    }
                    val pic = QqCoverUrlUtils.upgradeCoverUrl(rawPic, 500)
                    out.add(
                        CloudArtist(
                            singerMid = mid,
                            name = name,
                            avatarUrl = pic,
                            fanCount = item.optLong("FansNum", 0L),
                        )
                    )
                    added++
                }
                val total = data.optInt("Total", 0)
                from += pageLen
                if (pageLen < pageSize || added == 0 || (total > 0 && from >= total)) break
            }
            out
        } catch (e: Exception) {
            Log.w("QQUserCloud", "fetchCloudFollowedArtists failed", e)
            out
        }
    }

    /**
     * 拉取云端最近播放曲目及其播放次数（`music.musicasset.PlayRecentlyRead.GetPlayRecentlyInfo`）：
     * - 优先走 `ag-1` 签名通道 + Web 公参（`ct=24, cv=4747474`），首页为空时回退 Android 公参；
     * - 同步提取每条记录自带的 `listenCnt` / `playCnt` 计数供播放量排序使用。
     */
    /** 云端最近播放查询结果：歌曲列表 + 播放次数 + 每首曲目真实最后播放时间戳（毫秒）。 */
    data class CloudRecentSyncResult(
        val songs: List<Song>,
        val playCounts: Map<String, Int>,
        val lastPlayTimeMs: Map<String, Long>,
    )

    suspend fun fetchCloudRecentSongs(limit: Int = MAX_RECENT_SONGS): List<Song> =
        fetchCloudRecentSongsWithMetadata(limit).songs

    suspend fun fetchCloudRecentSongsWithCounts(limit: Int = MAX_RECENT_SONGS): Pair<List<Song>, Map<String, Int>> {
        val result = fetchCloudRecentSongsWithMetadata(limit)
        return result.songs to result.playCounts
    }

    suspend fun fetchCloudRecentSongsWithMetadata(limit: Int = MAX_RECENT_SONGS): CloudRecentSyncResult =
        withContext(Dispatchers.IO) {
            if (!jsonParser.isLoggedIn()) {
                return@withContext CloudRecentSyncResult(emptyList(), emptyMap(), emptyMap())
            }
            val maxTotal = limit.coerceIn(1, MAX_RECENT_SONGS)
            val seen = HashSet<String>()
            val collected = mutableListOf<Song>()
            val playCounts = HashMap<String, Int>()
            val lastPlayTimeMs = HashMap<String, Long>()
            var cursorLastTime = 0L
            var useAndroidComm = false
            var page = 0
            // 防御性上限（单页最多 2500 条，200 页 = 50 万条）；正常由 maxTotal / 游标耗尽终止
            val maxPages = 200

            try {
                while (collected.size < maxTotal && page < maxPages) {
                    // 恒定请求 2500 条：不能写成 minOf(2500, maxTotal - collected.size)，
                    // 否则接近上限时请求量会缩小，末页可能只回半页数据
                    val requestCnt = 2500
                    var root = postRecentPage(requestCnt, cursorLastTime, useAndroidComm)
                    var pageEntries = parseRecentTimedEntries(root)
                    if (page == 0 && pageEntries.isEmpty() && !useAndroidComm) {
                        useAndroidComm = true
                        root = postRecentPage(requestCnt, cursorLastTime, useAndroidComm = true)
                        pageEntries = parseRecentTimedEntries(root)
                    }
                    if (pageEntries.isEmpty()) break

                    var added = 0
                    var oldestTime = Long.MAX_VALUE
                    for (entry in pageEntries) {
                        if (entry.lastTime in 1 until oldestTime) {
                            oldestTime = entry.lastTime
                        }
                        if (entry.lastTime > 0L) {
                            val tsMs = if (entry.lastTime < 10_000_000_000L) entry.lastTime * 1000L else entry.lastTime
                            val prevTs = lastPlayTimeMs[entry.song.id] ?: 0L
                            if (tsMs > prevTs) lastPlayTimeMs[entry.song.id] = tsMs
                        }
                        if (entry.listenCount > 0) {
                            val prev = playCounts[entry.song.id] ?: 0
                            if (entry.listenCount > prev) playCounts[entry.song.id] = entry.listenCount
                        }
                        if (seen.add(entry.song.id)) {
                            collected.add(entry.song)
                            added++
                        }
                    }
                    page++
                    if (added == 0 || collected.size >= maxTotal) break
                    // 只靠「游标严格递减」推进：服务端忽略 lastTime 重放同一页时 oldestTime 不会变小，
                    // 循环自然终止；重复条目由 seen 去重，不会写脏数据。
                    // 旧版还有 `looksPaged = pageEntries.size in 50 until requestCnt` 判断，
                    // 恰好在服务端返回「满页」（还有更多数据）时为 false 而 break，等于隐式截断在首页。
                    val canAdvanceCursor = oldestTime < Long.MAX_VALUE &&
                        (cursorLastTime == 0L || oldestTime < cursorLastTime)
                    if (!canAdvanceCursor) break
                    cursorLastTime = oldestTime
                }
                Log.i("QQUserCloud", "fetchCloudRecentSongs synced=${collected.size} counts=${playCounts.size} pages=$page")
                CloudRecentSyncResult(collected.take(maxTotal), playCounts, lastPlayTimeMs)
            } catch (e: Exception) {
                Log.w("QQUserCloud", "fetchCloudRecentSongs failed at size=${collected.size}", e)
                CloudRecentSyncResult(collected.take(maxTotal), playCounts, lastPlayTimeMs)
            }
        }

    private suspend fun postRecentPage(
        requestCnt: Int,
        lastTime: Long,
        useAndroidComm: Boolean,
    ): JSONObject {
        val comm = if (useAndroidComm) {
            jsonParser.buildAndroidCommJson()
        } else {
            jsonParser.buildCommJson(ct = 24, cv = 4747474)
        }
        val payload = JSONObject().apply {
            put("comm", comm)
            put("req_1", JSONObject().apply {
                put("module", "music.musicasset.PlayRecentlyRead")
                put("method", "GetPlayRecentlyInfo")
                put("param", JSONObject().apply {
                    put("requestCnt", requestCnt)
                    put("type", 2)
                    put("updateTime", 0)
                    put("lastTime", lastTime)
                })
            })
        }
        return if (useAndroidComm) postMusicuPlain(payload) else postMusicu(payload)
    }

    private data class TimedRecentSong(
        val song: Song,
        val lastTime: Long,
        val listenCount: Int,
        val order: Int,
    )

    private fun parseRecentTimedEntries(root: JSONObject): List<TimedRecentSong> {
        val dataNode = root.optJSONObject("req_1")?.optJSONObject("data") ?: return emptyList()
        val list = dataNode.optJSONObject("data")?.optJSONArray("songList")
            ?: dataNode.optJSONObject("data")?.optJSONArray("SongList")
            ?: dataNode.optJSONArray("songList")
            ?: dataNode.optJSONArray("list")
            ?: return emptyList()

        val parsed = mutableListOf<TimedRecentSong>()
        val seen = HashSet<String>()
        for (i in 0 until list.length()) {
            val entry = list.optJSONObject(i) ?: continue
            val trackObj = entry.optJSONObject("track")
                ?: entry.optJSONObject("Track")
                ?: entry
            val song = jsonParser.parseSongObject(trackObj) ?: continue
            if (!seen.add(song.id)) continue
            val lastTime = entry.optLong("lastTime", entry.optLong("LastTime", 0L))
            val listenCount = maxOf(
                entry.optInt("listenCnt", 0),
                entry.optInt("playCnt", 0),
                entry.optInt("listen_cnt", 0),
                entry.optInt("play_cnt", 0),
                trackObj.optInt("listenCnt", 0),
            )
            parsed.add(TimedRecentSong(song = song, lastTime = lastTime, listenCount = listenCount, order = i))
        }
        val hasTimestamps = parsed.any { it.lastTime > 0L }
        return if (hasTimestamps) {
            parsed.sortedWith(compareByDescending<TimedRecentSong> { it.lastTime }.thenBy { it.order })
        } else {
            parsed
        }
    }

    internal fun parseRecentSongsResponse(root: JSONObject, limit: Int = 3000): List<Song> =
        parseRecentTimedEntries(root).take(limit).map { it.song }

    /**
     * 拉取 QQ 音乐云端个人听歌排行播放量（`music.individuation.ListenReportSvr.GetRank`）：
     * - 首个批次同时拉取当前月榜（`type=3`）与本周榜（`type=2`），并获取 `availableDates` 历史月份清单；
     * - 按最多近 18 个历史月份分批聚合（单次请求打包 6 个月），将各月 `listenCnt` 累加并与本周计数取较大值，
     *   产出每首曲目的真实云端听歌次数供资料库展示与「按播放量排序」。
     */
    suspend fun fetchCloudPlayCounts(maxHistoryMonths: Int = 18): Map<String, Int> =
        fetchCloudListenStats(maxHistoryMonths).playCounts

    /**
     * 一次拉齐云端听歌统计（本周榜 + 本月榜 + 近 [maxHistoryMonths] 个历史月度播放计数）：
     * - 合并原本重复请求的 `ListenReportSvr.GetRank`（当前周榜/月榜只请求 1 次）；
     * - 历史月份按每批 6 个月并发请求（3 批并发总耗时从 ~2.5s 降至 ~0.8s）。
     */
    suspend fun fetchCloudListenStats(maxHistoryMonths: Int = 18): CloudListenStatsResult = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext CloudListenStatsResult()
        val monthlyTotals = HashMap<String, Int>()
        val weekCounts = HashMap<String, Int>()
        var weekEntries: List<ListenRankEntry> = emptyList()
        var monthEntries: List<ListenRankEntry> = emptyList()
        try {
            val initialPayload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("month_now", buildListenRankModule(type = 3, date = ""))
                put("week_now", buildListenRankModule(type = 2, date = ""))
            }
            val initialRoot = postMusicu(initialPayload)
            val (curMonthMap, availableMonths) = parseListenRankModule(initialRoot, "month_now")
            val (curWeekMap, _) = parseListenRankModule(initialRoot, "week_now")
            weekEntries = parseListenRankEntries(initialRoot, "week_now")
            monthEntries = parseListenRankEntries(initialRoot, "month_now")

            curMonthMap.forEach { (mid, cnt) -> monthlyTotals[mid] = (monthlyTotals[mid] ?: 0) + cnt }
            curWeekMap.forEach { (mid, cnt) -> weekCounts[mid] = maxOf(weekCounts[mid] ?: 0, cnt) }

            val sortedMonths = availableMonths
                .filter { YEAR_MONTH_REGEX.matches(it) }
                .distinct()
                .sortedDescending()
            val historyMonths = if (curMonthMap.isNotEmpty() && sortedMonths.size > 1) {
                sortedMonths.drop(1).take(maxHistoryMonths)
            } else if (curMonthMap.isEmpty()) {
                sortedMonths.take(maxHistoryMonths)
            } else {
                emptyList()
            }

            // 历史月份每批 6 个月，并发拉取各批减少登录同步总 RTT
            if (historyMonths.isNotEmpty()) {
                val batchMaps = coroutineScope {
                    historyMonths.chunked(6).map { batch ->
                        async {
                            try {
                                val batchPayload = JSONObject().apply {
                                    put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                                    batch.forEachIndexed { idx, monthStr ->
                                        put("m_$idx", buildListenRankModule(type = 3, date = monthStr))
                                    }
                                }
                                val batchRoot = postMusicu(batchPayload)
                                val localSum = HashMap<String, Int>()
                                batch.indices.forEach { idx ->
                                    val (monthMap, _) = parseListenRankModule(batchRoot, "m_$idx")
                                    monthMap.forEach { (mid, cnt) ->
                                        localSum[mid] = (localSum[mid] ?: 0) + cnt
                                    }
                                }
                                localSum
                            } catch (e: CancellationException) {
                                throw e
                            } catch (err: Exception) {
                                Log.w("QQUserCloud", "fetchCloudListenStats batch=$batch failed", err)
                                emptyMap<String, Int>()
                            }
                        }
                    }.awaitAll()
                }
                batchMaps.forEach { map ->
                    map.forEach { (mid, cnt) ->
                        monthlyTotals[mid] = (monthlyTotals[mid] ?: 0) + cnt
                    }
                }
            }

            val merged = HashMap(monthlyTotals)
            weekCounts.forEach { (mid, cnt) ->
                merged[mid] = maxOf(merged[mid] ?: 0, cnt)
            }
            Log.i("QQUserCloud", "fetchCloudListenStats synced=${merged.size} months=${historyMonths.size + 1}")
            CloudListenStatsResult(
                playCounts = merged,
                weekRank = weekEntries,
                monthRank = monthEntries,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "fetchCloudListenStats failed", e)
            CloudListenStatsResult(
                playCounts = monthlyTotals,
                weekRank = weekEntries,
                monthRank = monthEntries,
            )
        }
    }

    private fun buildListenRankModule(type: Int, date: String): JSONObject = JSONObject().apply {
        put("module", "music.individuation.ListenReportSvr")
        put("method", "GetRank")
        put("param", JSONObject().apply {
            put("type", type)
            put("uin", "")
            put("version", "v2")
            put("token", "")
            if (date.isNotEmpty()) put("date", date)
        })
    }

    /**
     * 拉取个人听歌排行完整曲目列表（本周 `type=2` / 本月 `type=3`，真实曲目 + `listenCnt` 次数）。
     */
    suspend fun fetchListenRankSongs(): Pair<List<ListenRankEntry>, List<ListenRankEntry>> =
        withContext(Dispatchers.IO) {
            if (!jsonParser.isLoggedIn()) return@withContext emptyList<ListenRankEntry>() to emptyList()
            try {
                val payload = JSONObject().apply {
                    put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                    put("week", buildListenRankModule(type = 2, date = ""))
                    put("month", buildListenRankModule(type = 3, date = ""))
                }
                val root = postMusicu(payload)
                val weekEntries = parseListenRankEntries(root, "week")
                val monthEntries = parseListenRankEntries(root, "month")
                weekEntries to monthEntries
            } catch (e: Exception) {
                Log.w("QQUserCloud", "fetchListenRankSongs failed", e)
                emptyList<ListenRankEntry>() to emptyList()
            }
        }

    internal fun parseListenRankEntries(root: JSONObject, reqKey: String): List<ListenRankEntry> {
        val reqObj = root.optJSONObject(reqKey) ?: return emptyList()
        if (reqObj.optInt("code", -1) != 0) return emptyList()
        val rankArr = reqObj.optJSONObject("data")?.optJSONArray("rank") ?: return emptyList()
        val out = mutableListOf<ListenRankEntry>()
        val seen = HashSet<String>()
        for (i in 0 until rankArr.length()) {
            val item = rankArr.optJSONObject(i) ?: continue
            val cnt = item.optInt("listenCnt", 0)
            val trackObj = item.optJSONObject("track") ?: continue
            val song = jsonParser.parseSongObject(trackObj) ?: continue
            if (seen.add(song.id)) {
                out.add(ListenRankEntry(song = song, listenCount = cnt.coerceAtLeast(0)))
            }
        }
        return out
    }

    /** 关注 / 取消关注云端歌手（`music.concern.RelationWrite.AddFollowSinger/DelFollowSinger`）。 */
    suspend fun setArtistFollowed(singerMid: String, follow: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || singerMid.isBlank()) return@withContext false
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_1", JSONObject().apply {
                    put("module", "music.concern.RelationWrite")
                    put("method", if (follow) "AddFollowSinger" else "DelFollowSinger")
                    put("param", JSONObject().apply {
                        put("From", 1)
                        put("SingerMid", singerMid)
                    })
                })
            }
            val root = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
            root.optJSONObject("req_1")?.optInt("code", -1) == 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "setArtistFollowed $singerMid=$follow failed", e)
            false
        }
    }

    internal fun parseListenRankModule(
        root: JSONObject,
        reqKey: String,
    ): Pair<Map<String, Int>, List<String>> {
        val reqObj = root.optJSONObject(reqKey) ?: return emptyMap<String, Int>() to emptyList()
        if (reqObj.optInt("code", -1) != 0) return emptyMap<String, Int>() to emptyList()
        val data = reqObj.optJSONObject("data") ?: return emptyMap<String, Int>() to emptyList()

        val dates = mutableListOf<String>()
        val datesArr = data.optJSONArray("availableDates")
        if (datesArr != null) {
            for (i in 0 until datesArr.length()) {
                val d = datesArr.optString(i, "").trim()
                if (d.isNotEmpty()) dates.add(d)
            }
        }

        val counts = HashMap<String, Int>()
        val rankArr = data.optJSONArray("rank")
        if (rankArr != null) {
            for (i in 0 until rankArr.length()) {
                val item = rankArr.optJSONObject(i) ?: continue
                val cnt = item.optInt("listenCnt", 0)
                if (cnt <= 0) continue
                val track = item.optJSONObject("track") ?: continue
                val mid = track.optString("mid", track.optString("songmid", "")).trim()
                if (mid.isNotEmpty()) {
                    counts[mid] = maxOf(counts[mid] ?: 0, cnt)
                }
            }
        }
        return counts to dates
    }

    /** 将本地播放记录上报到 QQ 音乐云端最近播放（`music.musicasset.PlayRecentlyWrite.ReportPlayRecentlyInfo`）。 */
    suspend fun reportRecentPlay(songmid: String): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) {
            return@withContext false
        }
        try {
            val (songId, _, albumId) = resolveSongDetailIds(songmid) ?: return@withContext false
            val nowSec = System.currentTimeMillis() / 1000L
            val record = JSONObject().apply {
                put("id", songId.toString())
                put("type", 2)
                put("lastTime", nowSec)
                put("listenCnt", 1)
                put("auxillaryID", if (albumId > 0) albumId.toString() else "0")
            }
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.musicasset.PlayRecentlyWrite")
                    put("method", "ReportPlayRecentlyInfo")
                    put("param", JSONObject().apply {
                        put("data", JSONArray().put(record))
                    })
                })
            }
            val root = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
            root.optJSONObject("req_1")?.optInt("code", -1) == 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "reportRecentPlay failed for $songmid", e)
            false
        }
    }

    // ========== 云端双向写回（红心 / 歌单 CRUD / 收藏） ==========

    /**
     * 将单曲红心状态实时同步写回 QQ 音乐云端「我喜欢」(dirId = 201)：
     * - 走 `musics.fcg` (`ag-1` AES-GCM + `zzc` 签名) 发送 `PlaylistDetailWrite.AddSonglist/DelSonglist`；
     * - 写回后通过 `SongFavRead.IsSongFanByMid` 复核云端真实状态；若因凭据临期未生效则自动续期并重试一次。
     */
    suspend fun syncLikeSong(songmid: String, liked: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) return@withContext false
        val firstWrite = syncPlaylistTracks(dirId = 201, songmids = listOf(songmid), add = liked)
        if (firstWrite) {
            val verified = querySongLikedOnCloud(songmid)
            if (verified == null || verified == liked) {
                return@withContext true
            }
            Log.w("QQUserCloud", "syncLikeSong verify mismatch for $songmid: expected=$liked actual=$verified, refreshing credential")
        }
        // 首次失败或云端状态未变更：尝试自动续期凭据后重试一次
        val refreshed = refreshCredentialIfPossible()
        if (!refreshed.isNullOrBlank()) {
            onCredentialRefreshed?.invoke(refreshed)
            val saved = try {
                appPreferences.saveCookie(refreshed)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("QQUserCloud", "syncLikeSong saveCookie failed", e)
                false
            }
            if (saved) {
                val retryWrite = syncPlaylistTracks(dirId = 201, songmids = listOf(songmid), add = liked)
                if (retryWrite) {
                    val verified = querySongLikedOnCloud(songmid)
                    return@withContext verified == null || verified == liked
                }
            }
        }
        false
    }

    /** 查询单曲在 QQ 音乐云端「我喜欢」中的真实红心状态（`music.musicasset.SongFavRead.IsSongFanByMid`）。 */
    suspend fun querySongLikedOnCloud(songmid: String): Boolean? = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || songmid.isBlank()) return@withContext null
        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("liked", JSONObject().apply {
                    put("module", "music.musicasset.SongFavRead")
                    put("method", "IsSongFanByMid")
                    put("param", JSONObject().apply {
                        put("v_songMid", JSONArray().put(songmid))
                    })
                })
            }
            val root = postMusicu(payload)
            val req = root.optJSONObject("liked") ?: return@runCatching null
            if (req.optInt("code", -1) != 0) return@runCatching null
            val m = req.optJSONObject("data")?.optJSONObject("m_isFav")
                ?: req.optJSONObject("data")?.optJSONObject("m_isFan")
                ?: return@runCatching null
            if (!m.has(songmid)) return@runCatching null
            m.optInt(songmid, 0) == 1
        }.getOrNull()
    }

    /** 云端新建歌单（返回新建歌单的 (dissId, dirId)）。 */
    suspend fun createCloudPlaylist(title: String, description: String = ""): Pair<String, Int>? = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || title.isBlank()) return@withContext null
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.musicasset.PlaylistBaseWrite")
                    put("method", "AddPlaylist")
                    put("param", JSONObject().apply {
                        put("dirName", title.trim().take(20))
                        put("dirDesc", description)
                        put("dirPicUrl", "")
                        put("taglist", "")
                        put("dirShow", 1)
                    })
                })
            }
            val root = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
            val data = root.optJSONObject("req_1")?.optJSONObject("data") ?: return@withContext null
            val tid = data.optString("tid", "")
            val dirId = data.optInt("dirId", 0)
            if (tid.isNotEmpty() && dirId > 0) Pair(tid, dirId) else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "createCloudPlaylist failed", e)
            null
        }
    }

    /** 云端删除自建歌单。 */
    suspend fun deleteCloudPlaylist(dirId: Int): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || dirId <= 0 || dirId == 201) return@withContext false
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.musicasset.PlaylistBaseWrite")
                    put("method", "DelPlaylist")
                    put("param", JSONObject().apply { put("dirId", dirId) })
                })
            }
            val root = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
            root.optJSONObject("req_1")?.optInt("code", -1) == 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "deleteCloudPlaylist failed", e)
            false
        }
    }

    /** 向指定云端歌单（含 dirId=201 我喜欢）添加或移除曲目（批量解析 songId，消除 N 次串行往返）。 */
    suspend fun syncPlaylistTracks(dirId: Int, songmids: List<String>, add: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || dirId <= 0 || songmids.isEmpty()) return@withContext false
        try {
            val cleanMids = songmids
                .filter { it.isNotBlank() && !LocalTrackIds.isLocalTrackId(it) }
                .distinct()
            if (cleanMids.isEmpty()) return@withContext false
            val resolvedMap = resolveSongIdsAndTypesBatch(cleanMids)
            val songInfos = JSONArray()
            for (mid in cleanMids) {
                val (songId, songType) = resolvedMap[mid] ?: continue
                songInfos.put(JSONObject().apply {
                    put("songId", songId)
                    put("songType", toSonglistWriteType(songType))
                })
            }
            if (songInfos.length() == 0) return@withContext false
            if (songInfos.length() != cleanMids.size) {
                Log.w("QQUserCloud", "syncPlaylistTracks partial songId resolution dirId=$dirId resolved=${songInfos.length()}/${cleanMids.size}")
                return@withContext false
            }
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("mutation", JSONObject().apply {
                    put("module", "music.musicasset.PlaylistDetailWrite")
                    put("method", if (add) "AddSonglist" else "DelSonglist")
                    put("param", JSONObject().apply {
                        put("dirId", dirId)
                        put("v_songInfo", songInfos)
                    })
                })
            }
            val root = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
            val req = root.optJSONObject("mutation") ?: root.optJSONObject("req_1") ?: return@withContext false
            val code = req.optInt("code", -1)
            val data = req.optJSONObject("data")
            val result = if (data != null && data.has("result")) data.optInt("result", 0) else 0
            val ok = code == 0 && result == 0
            if (!ok) {
                Log.w("QQUserCloud", "syncPlaylistTracks rejected dirId=$dirId add=$add code=$code result=$result raw=${req.toString().take(240)}")
            }
            ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "syncPlaylistTracks dirId=$dirId add=$add failed", e)
            false
        }
    }

    /** 云端收藏 / 取消收藏外部歌单。 */
    suspend fun favPlaylistCloud(dissId: String, save: Boolean): Boolean = withContext(Dispatchers.IO) {
        val idNum = dissId.toLongOrNull() ?: return@withContext false
        if (!jsonParser.isLoggedIn()) return@withContext false
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_1", JSONObject().apply {
                    put("module", "music.musicasset.PlaylistFavWrite")
                    put("method", if (save) "FavPlaylist" else "CancelFavPlaylist")
                    put("param", JSONObject().apply {
                        put("uin", jsonParser.extractEncryptUin().ifEmpty { jsonParser.extractUin() })
                        put("v_playlistId", JSONArray().put(idNum))
                    })
                })
            }
            val root = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
            root.optJSONObject("req_1")?.optInt("code", -1) == 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloud", "favPlaylistCloud failed", e)
            false
        }
    }

    // ── P0：VIP 附加信息、主页背景图、服务端登出、凭证探活与专辑云端收藏 ──

    internal data class VipExtras(
        val expireDate: String = "",
        val score: Int = 0,
        val maxCloudPlaylists: Int = 0,
        val maxCloudSongs: Int = 0,
    )

    internal fun parseVipExtras(fallbackData: JSONObject?): VipExtras {
        if (fallbackData == null) return VipExtras()
        val identity = fallbackData.optJSONObject("identity")
        val userinfo = fallbackData.optJSONObject("userinfo")
        val directDate = sequenceOf(
            identity?.optString("HugeVipEnd", ""),
            identity?.optString("twelveEnd", ""),
            identity?.optString("eightEnd", ""),
            identity?.optString("GroupVipEnd", ""),
            identity?.optString("CPLoverEnd", ""),
            fallbackData.optString("starend", ""),
            fallbackData.optString("ystarend", ""),
        ).mapNotNull { raw ->
            raw?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("0000") }
        }.firstOrNull().orEmpty()
        val expireDate = directDate.ifBlank {
            val ts = userinfo?.optLong("expire", 0L) ?: 0L
            if (ts > 0L) {
                val millis = if (ts > 10_000_000_000L) ts else ts * 1000L
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT+8")
                }.format(Date(millis))
            } else ""
        }
        val score = userinfo?.optInt("score", 0) ?: 0
        val maxPlaylists = maxOf(
            fallbackData.optInt("maxDirNum", 0),
            fallbackData.optInt("max_dir_num", 0),
            fallbackData.optInt("maxdirnum", 0),
        )
        val maxSongs = maxOf(
            fallbackData.optInt("maxSongNum", 0),
            fallbackData.optInt("max_song_num", 0),
            fallbackData.optInt("maxsongnum", 0),
        )
        return VipExtras(
            expireDate = expireDate,
            score = score,
            maxCloudPlaylists = maxPlaylists,
            maxCloudSongs = maxSongs,
        )
    }

    internal fun parseHomepageBackgroundUrl(homepageData: JSONObject?): String =
        homepageData
            ?.optJSONObject("Info")
            ?.optJSONObject("BaseInfo")
            ?.optString("BackgroundImage", "")
            ?.trim()
            ?.replace("http://", "https://")
            .orEmpty()

    internal fun isCredentialExpiredCode(code: Int): Boolean =
        code == 1000 || code == 104401 || code == 104400

    internal fun parseAlbumFavWriteSuccess(reqData: JSONObject?, albumId: Long): Boolean {
        if (reqData == null || reqData.optInt("result", -1) != 0) return false
        val failed = reqData.optJSONArray("v_failedAlbumId") ?: return true
        for (i in 0 until failed.length()) {
            if (failed.optLong(i, -1L) == albumId) return false
        }
        return true
    }

    /** 服务端正式吊销登录态（`music.login.LoginServer.Logout`）。 */
    suspend fun logoutOnServer(): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext false
        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.login.LoginServer")
                    put("method", "Logout")
                    put("param", JSONObject())
                })
            }
            postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
                .optJSONObject("req_0")?.optInt("code", -1) == 0
        }.getOrDefault(false)
    }

    /** 轻量探活登录凭证是否过期（`music.UserInfo.userInfoServer.GetLoginUserInfo`）。 */
    suspend fun checkCredentialExpired(): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext true
        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.UserInfo.userInfoServer")
                    put("method", "GetLoginUserInfo")
                    put("param", JSONObject())
                })
            }
            val code = postMusicu(payload).optJSONObject("req_0")?.optInt("code", 0) ?: 0
            isCredentialExpiredCode(code)
        }.getOrDefault(false)
    }

    /** 云端收藏 / 取消收藏专辑（`music.musicasset.AlbumFavWrite`，强制要求数字 `albumId`）。 */
    suspend fun favAlbumCloud(albumId: Long, save: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || albumId <= 0L) return@withContext false
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.musicasset.AlbumFavWrite")
                    put("method", if (save) "FavAlbum" else "CancelFavAlbum")
                    put("param", JSONObject().apply {
                        put("v_albumId", JSONArray().put(albumId))
                    })
                })
            }
            val req0 = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE).optJSONObject("req_0")
            req0?.optInt("code", -1) == 0 && parseAlbumFavWriteSuccess(req0.optJSONObject("data"), albumId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    // ── P1：音响力等级 + 今日听歌时长 + 听歌勋章墙 + 音乐基因 ──

    internal fun parseSoundPowerResponse(
        powerData: JSONObject?,
        medalData: JSONObject?,
    ): SoundPowerProfile? {
        if (powerData == null && medalData == null) return null
        val powerInfo = powerData?.optJSONObject("powerInfo")
            ?: powerData?.optJSONObject("power_info")
            ?: powerData?.optJSONObject("PowerInfo")
        val todayListenSeconds = maxOf(
            powerData?.optInt("todayLT", 0) ?: 0,
            powerData?.optInt("today_lt", 0) ?: 0,
            powerData?.optInt("TodayLT", 0) ?: 0,
        ).coerceAtLeast(0)

        val medals = buildList {
            val arr = medalData?.optJSONArray("MedalList")
                ?: medalData?.optJSONArray("medalList")
                ?: medalData?.optJSONArray("medal_list")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pic = sequenceOf("PicURL", "picUrl", "pic_url", "Icon", "icon")
                        .mapNotNull { key -> obj.optString(key, "").trim().takeIf { it.isNotEmpty() } }
                        .firstOrNull()
                        ?.replace("http://", "https://")
                        .orEmpty()
                    if (pic.isNotEmpty()) {
                        add(SoundPowerMedal(picUrl = pic, scheme = obj.optString("Scheme", "").trim()))
                    }
                }
            }
        }
        val medalCount = maxOf(
            medalData?.optInt("MedalCnt", 0) ?: 0,
            medalData?.optInt("medalCnt", 0) ?: 0,
            powerData?.optInt("medalNum", 0) ?: 0,
            medals.size,
        )
        // 即使 powerInfo 缺失，只要今日听歌时长或勋章数据任意一项有值也构建有效模型，不静默丢弃
        if (powerInfo == null && todayListenSeconds <= 0 && medalCount <= 0 && medals.isEmpty()) {
            return null
        }

        val level = powerInfo?.optInt("level", 0) ?: 0
        val levelName = powerInfo?.optString("name", "")?.trim()
            .orEmpty()
            .ifBlank { if (level > 0) "S$level" else "S0" }
        val levelIconUrl = powerInfo?.optString("icon", "")?.trim()
            .orEmpty()
            .replace("http://", "https://")
        val totalValue = (powerInfo?.optInt("value", 0) ?: 0).coerceAtLeast(0)
        val currentLevelValue = (powerInfo?.optInt("currentValue", 0) ?: 0).coerceAtLeast(0)
        val nextLevelValue = (powerInfo?.optInt("nextValue", 0) ?: 0).coerceAtLeast(0)
        val reachMaxLevel = (powerInfo?.optInt("reachMaxLevel", 0) ?: 0) == 1
        val isHugeVipBoost = (powerInfo?.optBoolean("isHugeVip", false) == true) ||
            (powerData?.optInt("isHugevip", 0) ?: 0) == 1

        return SoundPowerProfile(
            level = level,
            levelName = levelName,
            levelIconUrl = levelIconUrl,
            totalValue = totalValue,
            currentLevelValue = currentLevelValue,
            nextLevelValue = nextLevelValue,
            reachMaxLevel = reachMaxLevel,
            isHugeVipBoost = isHugeVipBoost,
            todayListenSeconds = todayListenSeconds,
            medalCount = medalCount,
            medals = medals,
        )
    }

    /**
     * 解析个人音乐基因与听歌报告（`GetProfileReport`）。
     *
     * 真实报文（2026-12 实测）的基因数据不在 `UserInfoCard.Preferences`（那里只有 JumpUrl），
     * 而在这几个顶层字段：
     * - `Singers[].Base`：`TypeTitle`（歌手名）+ `KeyWord`（「我的歌手榜」等栏目标题）+ `Slogan`
     * - `Genres` / `BPM` / `SlowDegrees` / `MusicTastes` / `Grooving` / `TimePreference` /
     *   `Personality` / `CharacterColor` / `MainDescription`：真正的音乐偏好画像
     * - `ListeningReport.Report[]`：`{Month, Num}` 月度听歌数
     *
     * 旧实现只找 `Preferences` / `Tags` / `StyleTags`，字段名全对不上，所以永远返回 null。
     */
    internal fun parseMusicGeneResponse(data: JSONObject?): UserMusicGeneSummary? {
        if (data == null) return null
        val tags = LinkedHashSet<String>()
        val highlights = mutableListOf<Pair<String, String>>()

        // ── 1. 歌手画像：TypeTitle（歌手名）+ Slogan（描述），KeyWord 是栏目标题 ──
        data.optJSONArray("Singers")?.let { singers ->
            for (i in 0 until singers.length()) {
                if (tags.size >= 8) break
                val base = singers.optJSONObject(i)?.optJSONObject("Base") ?: continue
                val singer = base.optString("TypeTitle", "").trim()
                val slogan = base.optString("Slogan", "").trim()
                if (singer.isNotEmpty()) tags += singer
                if (slogan.isNotEmpty() && slogan.length <= 20) tags += slogan
            }
        }

        // ── 2. 偏好画像字段：可能是数组 / 对象 / 字符串，递归抽取短文本 ──
        fun collectShortText(node: Any?, budget: Int) {
            if (tags.size >= 8 || node == null) return
            when (node) {
                is String -> {
                    val cleaned = node.trim()
                    if (cleaned.length in 1..20 && !cleaned.startsWith("http") &&
                        !cleaned.startsWith("qqmusic:")
                    ) {
                        tags += cleaned
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        collectShortText(node.opt(i), budget)
                        if (tags.size >= 8) break
                    }
                }
                is JSONObject -> {
                    // 先取常见的「名称」键，取不到再遍历非 URL / 非 ID / 非色值字段
                    val named = sequenceOf("Name", "name", "Title", "title", "TagName", "tagName", "Label", "label", "Desc", "desc", "Text", "Value")
                        .mapNotNull { k -> node.optString(k, "").trim().takeIf { it.isNotEmpty() } }
                        .firstOrNull()
                    if (named != null) {
                        collectShortText(named, budget)
                    } else {
                        val keys = node.keys()
                        while (keys.hasNext() && tags.size < 8) {
                            val key = keys.next()
                            if (key.contains("Url", true) || key.contains("Icon", true) ||
                                key.contains("Pic", true) || key.contains("Scheme", true) ||
                                key.contains("Id", true) || key.contains("Color", true) ||
                                key.contains("Jump", true)
                            ) continue
                            collectShortText(node.opt(key), budget)
                        }
                    }
                }
            }
        }
        listOf(
            "Genres", "MusicTastes", "TimePreference", "Personality",
            "CharacterColor", "BPM", "SlowDegrees", "Grooving",
        ).forEach { key -> collectShortText(data.opt(key), 8) }

        // ── 2b. 旧结构兜底：`Preferences` / 顶层 `Tags` / `StyleTags`（老版本服务端与现有测试覆盖）──
        if (tags.isEmpty()) {
            val legacy = data.optJSONObject("UserInfoCard")?.optJSONObject("Preferences")
                ?: data.optJSONObject("userInfoCard")?.optJSONObject("preferences")
                ?: data.optJSONObject("Preferences")
                ?: data.optJSONArray("Tags")
                ?: data.optJSONArray("StyleTags")
            if (legacy != null) collectShortText(legacy, 8)
        }

        // ── 3. 听歌报告 ──
        val report = data.optJSONObject("ListeningReport")
        val reportArr = report?.optJSONArray("Report")
            ?: data.optJSONObject("listeningReport")?.optJSONArray("report")
            ?: data.optJSONArray("Report")
        if (reportArr != null && reportArr.length() > 0) {
            val currentMonth = report?.optInt("CurrentMonth", 0) ?: 0
            // 旧结构：带 Title/Desc 键的卡片式报告（保留兼容）
            val cardStyle = (0 until reportArr.length()).mapNotNull { i ->
                val obj = reportArr.optJSONObject(i) ?: return@mapNotNull null
                val label = sequenceOf("Title", "title", "Name", "name", "MainTitle", "Header", "CardTitle")
                    .mapNotNull { k -> obj.optString(k, "").trim().takeIf { it.isNotEmpty() } }
                    .firstOrNull()
                val value = sequenceOf("Desc", "desc", "SubTitle", "subTitle", "Value", "value", "Text", "Content", "Summary")
                    .mapNotNull { k -> obj.optString(k, "").trim().takeIf { it.isNotEmpty() } }
                    .firstOrNull()
                if (label != null && value != null) label to value else null
            }
            if (cardStyle.isNotEmpty()) {
                highlights += cardStyle.take(4)
            } else {
                // 新结构：`{Month, Num}` 月度听歌数，取最近 3 个月
                (0 until reportArr.length()).mapNotNull { i ->
                    val obj = reportArr.optJSONObject(i) ?: return@mapNotNull null
                    val month = obj.optInt("Month", 0)
                    val num = obj.optInt("Num", 0)
                    if (month <= 0 || num <= 0) null else month to num
                }.sortedByDescending { it.first }.take(3).forEach { (month, num) ->
                    val label = if (month == currentMonth) "本月听歌" else "${month} 月听歌"
                    highlights += label to "$num 首"
                }
            }
        }

        // ── 4. 主描述（`MainDescription` / `DeepseekInterpretation`）作为报告行兜底 ──
        if (highlights.isEmpty()) {
            sequenceOf("MainDescription", "DeepseekInterpretation")
                .mapNotNull { k -> data.opt(k)?.toString()?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("{") } }
                .firstOrNull()
                ?.let { desc ->
                    if (desc.length in 1..60) highlights += "听歌画像" to desc
                }
        }

        if (tags.isEmpty() && highlights.isEmpty()) return null
        return UserMusicGeneSummary(tags = tags.toList(), reportHighlights = highlights)
    }

    /**
     * 同包并发拉取音响力等级、今日听歌时长与听歌勋章墙。
     * 优先走与 `QQMusicApi` 一致的 Android `ct=11, cv=20090008` `musicu.fcg` 通道，
     * 失败或无数据时自动回退 Web `ag-1` 签名通道。
     */
    suspend fun fetchSoundPowerAndMedals(encryptUin: String): SoundPowerProfile? = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext null
        val buildModules: JSONObject.() -> Unit = {
            put("power", JSONObject().apply {
                put("module", "music.soundPower.SoundPowerSvr")
                put("method", "QueryLevelDetailPage")
                put("param", JSONObject())
            })
            put("medals", JSONObject().apply {
                put("module", "music.medalHall.MedalHallEntrySrv")
                put("method", "GetSoundPowerEntry")
                put("param", JSONObject().apply {
                    put("EncUin", encryptUin)
                })
            })
        }

        val androidResult = runCatching {
            val root = postAndroidMusicu(buildModules)
            val powerNode = root.optJSONObject("power")
            val medalNode = root.optJSONObject("medals")
            val parsed = parseSoundPowerResponse(
                powerData = powerNode?.optJSONObject("data"),
                medalData = medalNode?.optJSONObject("data"),
            )
            if (parsed == null) {
                Log.w(
                    "QQUserCloud",
                    "fetchSoundPowerAndMedals(android) empty: powerCode=${powerNode?.optInt("code", -1)} medalCode=${medalNode?.optInt("code", -1)}",
                )
            }
            parsed
        }.onFailure { err ->
            Log.w("QQUserCloud", "fetchSoundPowerAndMedals(android) failed", err)
        }.getOrNull()
        if (androidResult != null) return@withContext androidResult

        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                buildModules()
            }
            val root = postMusicu(payload)
            val powerNode = root.optJSONObject("power")
            val medalNode = root.optJSONObject("medals")
            val parsed = parseSoundPowerResponse(
                powerData = powerNode?.optJSONObject("data"),
                medalData = medalNode?.optJSONObject("data"),
            )
            if (parsed == null) {
                Log.w(
                    "QQUserCloud",
                    "fetchSoundPowerAndMedals(web) empty: powerCode=${powerNode?.optInt("code", -1)} medalCode=${medalNode?.optInt("code", -1)}",
                )
            }
            parsed
        }.onFailure { err ->
            Log.w("QQUserCloud", "fetchSoundPowerAndMedals(web) failed", err)
        }.getOrNull()
    }

    /**
     * 拉取个人音乐基因与听歌报告摘要（`music.recommend.UserProfileSettingSvr.GetProfileReport`）。
     * 优先走 Android `ct=11, cv=20090008` 通道，失败或为空时自动回退 Web `ag-1` 签名通道。
     */
    suspend fun fetchUserMusicGene(encryptUin: String): UserMusicGeneSummary? = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext null
        val targetAccount = encryptUin.ifBlank { jsonParser.extractEncryptUin() }
        val buildModules: JSONObject.() -> Unit = {
            put("req_0", JSONObject().apply {
                put("module", "music.recommend.UserProfileSettingSvr")
                put("method", "GetProfileReport")
                put("param", JSONObject().apply {
                    put("VisitAccount", targetAccount)
                })
            })
        }

        val androidResult = runCatching {
            val root = postAndroidMusicu(buildModules)
            val req0 = root.optJSONObject("req_0")
            val parsed = parseMusicGeneResponse(req0?.optJSONObject("data"))
            if (parsed == null) {
                Log.w("QQUserCloud", "fetchUserMusicGene(android) empty: code=${req0?.optInt("code", -1)} euinBlank=${targetAccount.isBlank()}")
            }
            parsed
        }.onFailure { err ->
            Log.w("QQUserCloud", "fetchUserMusicGene(android) failed", err)
        }.getOrNull()
        if (androidResult != null) return@withContext androidResult

        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                buildModules()
            }
            val root = postMusicu(payload)
            val req0 = root.optJSONObject("req_0")
            val parsed = parseMusicGeneResponse(req0?.optJSONObject("data"))
            if (parsed == null) {
                Log.w("QQUserCloud", "fetchUserMusicGene(web) empty: code=${req0?.optInt("code", -1)}")
            }
            parsed
        }.onFailure { err ->
            Log.w("QQUserCloud", "fetchUserMusicGene(web) failed", err)
        }.getOrNull()
    }

    // ── P2：不喜欢 / 推荐屏蔽黑名单协议 + 歌单云端排序写回 ──

    internal fun toSonglistWriteType(songType: Int): Int = when (songType) {
        0, 1 -> 0
        5, 111, 112, 113 -> songType
        else -> 1
    }

    internal fun parseDislikeListResponse(
        data: JSONObject?,
        category: DislikeCategory,
    ): List<DislikeEntry> {
        if (data == null) return emptyList()
        if (data.has("Retcode") && data.optInt("Retcode", 0) != 0) return emptyList()
        val primaryKey = when (category) {
            DislikeCategory.SONGS -> "Songs"
            DislikeCategory.ARTISTS -> "Singers"
            DislikeCategory.STYLES -> "Styles"
        }
        val arr = data.optJSONArray(primaryKey)
            ?: data.optJSONArray("List")
            ?: data.optJSONArray("list")
            ?: return emptyList()

        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = sequenceOf(
                    obj.optString("ID", "").toLongOrNull(),
                    obj.optLong("ID", 0L).takeIf { it > 0L },
                    obj.optLong("id", 0L).takeIf { it > 0L },
                    obj.optLong("songId", 0L).takeIf { it > 0L },
                    obj.optLong("singerId", 0L).takeIf { it > 0L },
                    obj.optLong("styleId", 0L).takeIf { it > 0L },
                ).firstOrNull { it != null && it > 0L } ?: continue
                val title = sequenceOf("Name", "Title", "name", "title", "songName", "singerName")
                    .mapNotNull { k -> obj.optString(k, "").trim().takeIf { it.isNotEmpty() } }
                    .firstOrNull() ?: continue
                val subtitle = sequenceOf("SingerName", "SubTitle", "Desc", "singerName", "desc")
                    .mapNotNull { k -> obj.optString(k, "").trim().takeIf { it.isNotEmpty() } }
                    .firstOrNull().orEmpty()
                val coverUrl = sequenceOf("Img", "Pic", "Cover", "img", "pic")
                    .mapNotNull { k -> obj.optString(k, "").trim().takeIf { it.isNotEmpty() } }
                    .firstOrNull()
                    ?.replace("http://", "https://")
                    .orEmpty()
                add(
                    DislikeEntry(
                        id = id,
                        title = title,
                        subtitle = subtitle,
                        coverUrl = coverUrl,
                        category = category,
                    ),
                )
            }
        }
    }

    internal fun parseFeedbackBlackWriteSuccess(reqData: JSONObject?): Boolean =
        reqData != null && reqData.optInt("Retcode", -1) == 0

    internal fun parseSeqSonglistSuccess(reqData: JSONObject?): Boolean =
        reqData != null && reqData.optInt("retCode", -1) == 0

    /** 查询不喜欢 / 推荐屏蔽列表（`music.feedback.FeedbackBlack.GetDislikeList`）。 */
    suspend fun fetchDislikeList(
        category: DislikeCategory,
        page: Int = 1,
        lastId: Long = 0L,
    ): List<DislikeEntry> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext emptyList()
        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.feedback.FeedbackBlack")
                    put("method", "GetDislikeList")
                    put("param", JSONObject().apply {
                        put("Cmd", category.queryCmd)
                        put("Page", page)
                        if (lastId > 0L) {
                            val cursorKey = when (category) {
                                DislikeCategory.ARTISTS -> "SingersLastid"
                                DislikeCategory.SONGS -> "SongLastid"
                                DislikeCategory.STYLES -> "StyleLastid"
                            }
                            put(cursorKey, lastId)
                        }
                    })
                })
            }
            parseDislikeListResponse(
                data = postMusicu(payload).optJSONObject("req_0")?.optJSONObject("data"),
                category = category,
            )
        }.getOrDefault(emptyList())
    }

    /** 添加或取消不喜欢条目（`music.feedback.FeedbackBlack.{AddDislike,CancelDislike}`）。 */
    suspend fun setDislike(
        category: DislikeCategory,
        ids: List<Long>,
        dislike: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        val validIds = ids.filter { it > 0L }.distinct()
        if (!jsonParser.isLoggedIn() || validIds.isEmpty()) return@withContext false
        val paramKey = when (category) {
            DislikeCategory.SONGS -> "Songs"
            DislikeCategory.ARTISTS -> "Singers"
            DislikeCategory.STYLES -> "Styles"
        }
        runCatching {
            val items = JSONArray().apply {
                validIds.forEach { id ->
                    put(
                        JSONObject().apply {
                            put("ID", id.toString())
                            put("IdType", category.idType)
                        },
                    )
                }
            }
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.feedback.FeedbackBlack")
                    put("method", if (dislike) "AddDislike" else "CancelDislike")
                    put("param", JSONObject().apply {
                        put(paramKey, items)
                    })
                })
            }
            val req0 = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE).optJSONObject("req_0")
            req0?.optInt("code", -1) == 0 && parseFeedbackBlackWriteSuccess(req0.optJSONObject("data"))
        }.getOrDefault(false)
    }

    /** 按 `songmid` 解析数字 `songId` 并写入不喜欢歌曲黑名单。 */
    suspend fun dislikeSongByMid(songmid: String): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) {
            return@withContext false
        }
        val (songId, _) = resolveSongIdAndType(songmid) ?: return@withContext false
        if (songId <= 0) return@withContext false
        setDislike(DislikeCategory.SONGS, listOf(songId.toLong()), dislike = true)
    }

    /** 清空全部不喜欢歌曲（两段式 Token 确认协议：`CancelAllDislike`）。 */
    suspend fun clearAllDislikedSongs(): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext false
        try {
            val tokenPayload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.feedback.FeedbackBlack")
                    put("method", "CancelAllDislike")
                    put("param", JSONObject().apply {
                        put("ISOnlyGetToken", true)
                    })
                })
            }
            val tokenData = postMusicu(tokenPayload).optJSONObject("req_0")?.optJSONObject("data")
            val token = tokenData?.optString("Token", "").orEmpty().trim()
            if (token.isEmpty()) return@withContext false

            val clearPayload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.feedback.FeedbackBlack")
                    put("method", "CancelAllDislike")
                    put("param", JSONObject().apply {
                        put("DelType", 3)
                        put("Token", token)
                    })
                })
            }
            val req0 = postMusicu(clearPayload, tier = MusicuClient.TimeoutTier.WRITE).optJSONObject("req_0")
            req0?.optInt("code", -1) == 0 && parseFeedbackBlackWriteSuccess(req0.optJSONObject("data"))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** 歌单曲目云端排序写回（`music.musicasset.PlaylistDetailWrite.SeqSonglist`；必须传完整曲目列表）。 */
    suspend fun reorderCloudPlaylistTracks(
        dirId: Int,
        tid: Long,
        songPairs: List<Pair<Long, Int>>,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || dirId <= 0 || songPairs.isEmpty()) return@withContext false
        try {
            val pairArray = JSONArray().apply {
                songPairs.forEach { (songId, rawType) ->
                    if (songId > 0L) {
                        put(
                            JSONObject().apply {
                                put("songId", songId)
                                put("songType", toSonglistWriteType(rawType))
                            },
                        )
                    }
                }
            }
            if (pairArray.length() == 0) return@withContext false
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.musicasset.PlaylistDetailWrite")
                    put("method", "SeqSonglist")
                    put("param", JSONObject().apply {
                        put("dirId", dirId)
                        put("tid", tid)
                        put("v_songPair", pairArray)
                    })
                })
            }
            val req0 = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE).optJSONObject("req_0")
            req0?.optInt("code", -1) == 0 && parseSeqSonglistSuccess(req0.optJSONObject("data"))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** 按有序 `songmid` 列表批量解析 `(songId, songType)` 并写回云端歌单排序（`SeqSonglist`）。 */
    suspend fun reorderCloudPlaylistByMids(
        dirId: Int,
        tid: Long,
        songmids: List<String>,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || dirId <= 0 || songmids.isEmpty()) return@withContext false
        val onlineMids = songmids.filter { it.isNotBlank() && !LocalTrackIds.isLocalTrackId(it) }
        if (onlineMids.isEmpty()) return@withContext false
        val resolved = resolveSongIdsAndTypesBatch(onlineMids)
        val pairs = onlineMids.mapNotNull { mid ->
            val pair = resolved[mid] ?: return@mapNotNull null
            if (pair.first > 0) pair.first.toLong() to pair.second else null
        }
        if (pairs.isEmpty()) return@withContext false
        reorderCloudPlaylistTracks(dirId = dirId, tid = tid, songPairs = pairs)
    }

    /** 关注的人列表（`music.concern.RelationList.GetFollowUserList`）。 */
    suspend fun fetchFollowUsers(
        encryptUin: String,
        page: Int = 1,
        size: Int = 30,
    ): CloudRelationPage = fetchRelationUsers(
        method = "GetFollowUserList",
        encryptUin = encryptUin,
        page = page,
        size = size,
    )

    /** 我的粉丝列表（`music.concern.RelationList.GetFansList`）。 */
    suspend fun fetchFans(
        encryptUin: String,
        page: Int = 1,
        size: Int = 30,
    ): CloudRelationPage = fetchRelationUsers(
        method = "GetFansList",
        encryptUin = encryptUin,
        page = page,
        size = size,
    )

    private suspend fun fetchRelationUsers(
        method: String,
        encryptUin: String,
        page: Int,
        size: Int,
    ): CloudRelationPage = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext CloudRelationPage()
        val hostUin = encryptUin.ifBlank { jsonParser.extractEncryptUin() }
        if (hostUin.isBlank()) return@withContext CloudRelationPage()
        val safePage = page.coerceAtLeast(1)
        val safeSize = size.coerceIn(10, 50)
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("rel", JSONObject().apply {
                    put("module", "music.concern.RelationList")
                    put("method", method)
                    put("param", JSONObject().apply {
                        put("HostUin", hostUin)
                        put("From", (safePage - 1) * safeSize)
                        put("Size", safeSize)
                    })
                })
            }
            val data = postMusicu(payload).optJSONObject("rel")?.optJSONObject("data")
            parseRelationUsers(data)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloudProtocol", "$method 失败: ${e.message}")
            CloudRelationPage()
        }
    }

    internal fun parseRelationUsers(data: JSONObject?): CloudRelationPage {
        if (data == null) return CloudRelationPage()
        val total = data.optInt("Total", data.optInt("total", 0))
        val hasMore = data.optBoolean("HasMore", data.optInt("HasMore", 0) == 1)
        val arr = data.optJSONArray("List") ?: data.optJSONArray("list")
            ?: return CloudRelationPage(total = total, hasMore = false)
        val out = ArrayList<CloudRelationUser>(arr.length())
        val seen = HashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val encUin = item.optString("EncUin", item.optString("encUin", "")).trim()
            val mid = item.optString("MID", item.optString("mid", "")).trim()
            val name = item.optString("Name", item.optString("name", "")).trim()
            val key = encUin.ifBlank { mid }.ifBlank { name }
            if (name.isEmpty() || !seen.add(key)) continue
            val rawAvatar = item.optString("AvatarUrl", item.optString("avatarUrl", "")).trim()
            val avatarUrl = if (rawAvatar.startsWith("http://")) {
                "https://" + rawAvatar.removePrefix("http://")
            } else rawAvatar
            out += CloudRelationUser(
                mid = mid,
                encUin = encUin,
                name = name,
                desc = item.optString("Desc", item.optString("desc", "")).trim(),
                avatarUrl = avatarUrl,
                fanCount = item.optInt("FanNum", item.optInt("fanNum", 0)),
                isFollow = item.optBoolean("IsFollow", item.optInt("IsFollow", 0) == 1),
            )
        }
        return CloudRelationPage(
            users = out,
            total = maxOf(total, out.size),
            hasMore = hasMore,
        )
    }

    /** 好友听歌日榜（`music.activeCenter.FriendRankSvr.GetRank`）。 */
    suspend fun fetchFriendListenRank(
        offset: Int = 0,
        limit: Int = 30,
        lastUin: String = "",
        rankno: Int = 0,
    ): FriendListenRankSnapshot = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext FriendListenRankSnapshot()
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("rank", JSONObject().apply {
                    put("module", "music.activeCenter.FriendRankSvr")
                    put("method", "GetRank")
                    put("param", JSONObject().apply {
                        put("rank_type", 1)
                        put("offset", offset.coerceAtLeast(0))
                        put("limit", limit.coerceIn(10, 50))
                        put("last_uin", lastUin)
                        put("rankno", rankno)
                    })
                })
            }
            val data = postMusicu(payload).optJSONObject("rank")?.optJSONObject("data")
            parseFriendListenRank(data)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloudProtocol", "fetchFriendListenRank 失败: ${e.message}")
            FriendListenRankSnapshot()
        }
    }

    internal fun parseFriendListenRank(data: JSONObject?): FriendListenRankSnapshot {
        if (data == null) return FriendListenRankSnapshot()
        val arr = data.optJSONArray("ranks")
        val entries = ArrayList<FriendListenRankEntry>(arr?.length() ?: 0)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val uin = item.optString("uin", "").trim()
                val nick = item.optString("nick", "").trim()
                if (uin.isEmpty() && nick.isEmpty()) continue
                val rawPic = item.optString("pic", "").trim()
                val pic = if (rawPic.startsWith("http://")) {
                    "https://" + rawPic.removePrefix("http://")
                } else rawPic
                val spInfo = item.optJSONObject("spInfo")
                val levelName = spInfo?.optString("name", "").orEmpty().trim()
                    .ifBlank {
                        val lv = spInfo?.optInt("level", -1) ?: -1
                        if (lv >= 0) "S$lv" else ""
                    }
                entries += FriendListenRankEntry(
                    uin = uin,
                    nickname = nick.ifBlank { uin },
                    avatarUrl = pic,
                    playSeconds = item.optInt("play_time", 0).coerceAtLeast(0),
                    likeCount = item.optInt("like_num", 0).coerceAtLeast(0),
                    isLiked = item.optInt("like_status", 0) == 1,
                    rankNo = item.optInt("no", i + 1),
                    levelName = levelName,
                )
            }
        }
        return FriendListenRankSnapshot(
            entries = entries,
            myRankNo = data.optInt("my_rank_no", 0),
            myPlaySeconds = data.optInt("my_play_time", 0).coerceAtLeast(0),
            myLikeCount = data.optInt("my_like_num", 0).coerceAtLeast(0),
            hasMore = data.optInt("has_more", 0) == 1,
            rankBatchNo = data.optInt("rankno", 0),
        )
    }

    /** 好友听歌榜点赞 / 取消点赞（`music.activeCenter.FriendRankSvr.Like`）。 */
    suspend fun likeFriendRank(uin: String, cancel: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || uin.isBlank()) return@withContext false
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("req_0", JSONObject().apply {
                    put("module", "music.activeCenter.FriendRankSvr")
                    put("method", "Like")
                    put("param", JSONObject().apply {
                        put("rank_type", 1)
                        put("uin", uin)
                        put("cancel", if (cancel) 1 else 0)
                    })
                })
            }
            val req0 = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE).optJSONObject("req_0")
            req0?.optInt("code", -1) == 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloudProtocol", "likeFriendRank 失败: ${e.message}")
            false
        }
    }

    /** 音响力成长任务列表（`music.activeCenter.ActTaskNewSvr.GetTaskModules`）。 */
    suspend fun fetchSoundPowerTasks(
        actId: String = "1nsAQf",
        taskModuleIds: List<String> = listOf("Z1jtHy7"),
    ): List<SoundPowerTaskItem> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext emptyList()
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("tasks", JSONObject().apply {
                    put("module", "music.activeCenter.ActTaskNewSvr")
                    put("method", "GetTaskModules")
                    put("param", JSONObject().apply {
                        put("actID", actId)
                        put("taskModuleIDs", JSONArray().apply { taskModuleIds.forEach { put(it) } })
                    })
                })
            }
            val data = postMusicu(payload).optJSONObject("tasks")?.optJSONObject("data")
            parseSoundPowerTasks(data)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloudProtocol", "fetchSoundPowerTasks 失败: ${e.message}")
            emptyList()
        }
    }

    internal fun parseSoundPowerTasks(data: JSONObject?): List<SoundPowerTaskItem> {
        if (data == null) return emptyList()
        val modules = data.optJSONArray("taskModules")
            ?: data.optJSONArray("modules")
            ?: return emptyList()
        val out = ArrayList<SoundPowerTaskItem>()
        val seen = HashSet<String>()
        for (i in 0 until modules.length()) {
            val mod = modules.optJSONObject(i) ?: continue
            val taskArr = mod.optJSONArray("tasks")
                ?: mod.optJSONArray("taskList")
                ?: mod.optJSONArray("items")
                ?: continue
            for (j in 0 until taskArr.length()) {
                val t = taskArr.optJSONObject(j) ?: continue
                val title = t.optString("taskName", "")
                    .ifBlank { t.optString("title", "") }
                    .ifBlank { t.optString("name", "") }
                    .trim()
                if (title.isEmpty()) continue
                val id = t.optString("taskID", "")
                    .ifBlank { t.optString("taskId", "") }
                    .ifBlank { t.optString("id", "") }
                    .ifBlank { "${i}_${j}_$title" }
                if (!seen.add(id)) continue
                val subtitle = t.optString("taskDesc", "")
                    .ifBlank { t.optString("desc", "") }
                    .ifBlank { t.optString("subTitle", "") }
                    .trim()
                val reward = t.optString("rewardDesc", "")
                    .ifBlank { t.optString("awardText", "") }
                    .ifBlank { t.optString("reward", "") }
                    .trim()
                val cur = t.optInt("finishNum", t.optInt("curProgress", t.optInt("progress", 0))).coerceAtLeast(0)
                val target = t.optInt("totalNum", t.optInt("maxProgress", t.optInt("target", 0))).coerceAtLeast(0)
                val statusVal = t.optInt("status", -1)
                val completed = t.optBoolean("isFinished", false) ||
                    t.optInt("isFinished", 0) == 1 ||
                    statusVal in setOf(2, 3) ||
                    (target > 0 && cur >= target)
                out += SoundPowerTaskItem(
                    id = id,
                    title = title,
                    subtitle = subtitle,
                    rewardText = reward,
                    currentCount = cur,
                    targetCount = target,
                    completed = completed,
                )
            }
        }
        return out
    }

    /** QQ 音乐私信与音乐人消息会话列表（Android 通道 `music.privateMsg.PrivateMsgRead.GetSessionList`）。 */
    suspend fun fetchPrivateMessageSessions(size: Int = 30): List<PrivateMessageSessionSummary> =
        withContext(Dispatchers.IO) {
            if (!jsonParser.isLoggedIn()) return@withContext emptyList()
            try {
                val payload = JSONObject().apply {
                    put("comm", jsonParser.buildAndroidCommJson())
                    put("pm", JSONObject().apply {
                        put("module", "music.privateMsg.PrivateMsgRead")
                        put("method", "GetSessionList")
                        put("param", JSONObject().apply {
                            put("last_id", "")
                            put("order", 1)
                            put("size", size.coerceIn(10, 50))
                            put("last_time", 0)
                            put("from", 0)
                            put("FansFlag", 1)
                        })
                    })
                }
                val data = postMusicu(payload).optJSONObject("pm")?.optJSONObject("data")
                parsePrivateMessageSessions(data)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("QQUserCloudProtocol", "fetchPrivateMessageSessions 失败: ${e.message}")
                emptyList()
            }
        }

    internal fun parsePrivateMessageSessions(data: JSONObject?): List<PrivateMessageSessionSummary> {
        if (data == null) return emptyList()
        val arr = data.optJSONArray("sessions") ?: return emptyList()
        val out = ArrayList<PrivateMessageSessionSummary>(arr.length())
        val seen = HashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val sessionId = s.optString("session_id", "").trim()
            val user = s.optJSONObject("user")
            val userId = user?.optString("uin", "").orEmpty().trim()
            val encUin = user?.optString("encrypt_uin", "").orEmpty().trim()
            val nick = user?.optString("nick", "").orEmpty().trim()
            val key = sessionId.ifBlank { userId }.ifBlank { encUin }
            if (key.isEmpty() || !seen.add(key)) continue
            val rawAvatar = user?.optString("avatar", "").orEmpty().trim()
            val avatar = if (rawAvatar.startsWith("http://")) "https://" + rawAvatar.removePrefix("http://") else rawAvatar
            val newMsg = s.optJSONObject("new_msg")
            val meta = newMsg?.optJSONObject("meta_data")
            val preview = meta?.optString("content", "").orEmpty().trim()
                .ifBlank { meta?.optString("title", "").orEmpty().trim() }
                .ifBlank { newMsg?.optString("tips", "").orEmpty().trim() }
            val identity = user?.optInt("identity", -1) ?: -1
            val isMusician = identity > 0 || user?.optString("identity_pic", "").orEmpty().isNotBlank()
            out += PrivateMessageSessionSummary(
                sessionId = sessionId,
                userId = userId,
                encryptUin = encUin,
                nickname = nick.ifBlank { "QQ 音乐用户" },
                avatarUrl = avatar,
                previewText = preview,
                unreadCount = s.optInt("new_msg_cnt", 0).coerceAtLeast(0),
                timestampSec = s.optLong("sort_time", newMsg?.optLong("time", 0L) ?: 0L),
                isMusician = isMusician,
            )
        }
        return out
    }

    /** 拉取单个私信会话内的消息记录（Android 通道 `music.privateMsg.PrivateMsgRead.GetMessage`）。 */
    suspend fun fetchPrivateMessages(
        sessionId: String,
        userId: String = "",
        size: Int = 40,
    ): List<PrivateMessageItem> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn() || (sessionId.isBlank() && userId.isBlank())) return@withContext emptyList()
        try {
            val param = JSONObject().apply {
                put("order", 1)
                put("size", size.coerceIn(10, 60))
                put("flag", 0)
                if (sessionId.isNotBlank()) put("session_id", sessionId)
                if (userId.isNotBlank()) put("user_id", userId)
            }
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildAndroidCommJson())
                put("pm", JSONObject().apply {
                    put("module", "music.privateMsg.PrivateMsgRead")
                    put("method", "GetMessage")
                    put("param", param)
                })
            }
            val data = postMusicu(payload).optJSONObject("pm")?.optJSONObject("data")
            parsePrivateMessages(data, selfUin = jsonParser.extractUin())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloudProtocol", "fetchPrivateMessages 失败: ${e.message}")
            emptyList()
        }
    }

    internal fun parsePrivateMessages(
        data: JSONObject?,
        selfUin: String = "",
    ): List<PrivateMessageItem> {
        if (data == null) return emptyList()
        val arr = data.optJSONArray("messages") ?: return emptyList()
        val out = ArrayList<PrivateMessageItem>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val id = m.optString("id", "").trim().ifBlank { "msg_$i" }
            val fromUser = m.optJSONObject("from_user")
            val senderUin = fromUser?.optString("uin", "").orEmpty().trim()
            val senderName = fromUser?.optString("nick", "").orEmpty().trim()
            val rawAvatar = fromUser?.optString("avatar", "").orEmpty().trim()
            val avatar = if (rawAvatar.startsWith("http://")) "https://" + rawAvatar.removePrefix("http://") else rawAvatar
            val meta = m.optJSONObject("meta_data")
            val title = meta?.optString("title", "").orEmpty().trim()
            val content = meta?.optString("content", "").orEmpty().trim()
                .ifBlank { m.optString("tips", "").trim() }
            if (title.isEmpty() && content.isEmpty()) continue
            val rawPic = meta?.optString("pic", "").orEmpty().trim()
            val pic = if (rawPic.startsWith("http://")) "https://" + rawPic.removePrefix("http://") else rawPic
            out += PrivateMessageItem(
                id = id,
                senderName = senderName,
                senderAvatar = avatar,
                isSelf = selfUin.isNotBlank() && senderUin == selfUin,
                title = title,
                content = content,
                coverUrl = pic,
                timestampSec = m.optLong("time", m.optLong("sort_time", 0L)),
                msgType = m.optInt("msg_type", 0),
                showType = m.optInt("show_type", 0),
                sequence = m.optLong("sequence", 0L),
            )
        }
        return out.sortedWith(compareBy<PrivateMessageItem> { it.timestampSec }.thenBy { it.sequence })
    }

    /** 发送一条文本私信（Android 通道 `music.privateMsg.PrivateMsgWrite.SendMessageAsync`）。 */
    suspend fun sendPrivateMessage(
        sessionId: String,
        userId: String,
        content: String,
        lastId: String = "",
        lastMsgSeq: Long = 0L,
    ): PrivateMessageSendResult = withContext(Dispatchers.IO) {
        val trimmed = content.trim()
        if (!jsonParser.isLoggedIn() || trimmed.isEmpty() || (sessionId.isBlank() && userId.isBlank())) {
            return@withContext PrivateMessageSendResult(success = false)
        }
        try {
            val clientKey = "im_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(8)}"
            val param = JSONObject().apply {
                put("user_id", userId)
                // QQ 音乐私信纯文本 msg_type=0；msg_type=1 会触发服务端模板「你收藏了他在听的《》」
                put("msg_type", 0)
                put("last_msg_seq", lastMsgSeq)
                put("entrance", 0)
                put("client_key", clientKey)
                put("super_msg_flag", 0)
                put("user_input", trimmed)
                put("meta_data", JSONObject().apply {
                    put("content", trimmed)
                })
                if (sessionId.isNotBlank()) put("session_id", sessionId)
                if (lastId.isNotBlank()) put("last_id", lastId)
            }
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildAndroidCommJson())
                put("req_0", JSONObject().apply {
                    put("module", "music.privateMsg.PrivateMsgWrite")
                    put("method", "SendMessageAsync")
                    put("param", param)
                })
            }
            val reqObj = postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE).optJSONObject("req_0")
            val code = reqObj?.optInt("code", -1) ?: -1
            val data = reqObj?.optJSONObject("data")
            parseSendPrivateMessageResult(
                data = data,
                code = code,
                selfUin = jsonParser.extractUin(),
                fallbackContent = trimmed,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloudProtocol", "sendPrivateMessage 失败: ${e.message}")
            PrivateMessageSendResult(success = false)
        }
    }

    internal fun parseSendPrivateMessageResult(
        data: JSONObject?,
        code: Int,
        selfUin: String = "",
        fallbackContent: String = "",
    ): PrivateMessageSendResult {
        val tip = data?.optString("tips", "").orEmpty().trim()
            .ifBlank { data?.optString("msg", "").orEmpty().trim() }
        val reason = data?.optInt("reason", 0) ?: 0
        val parsedList = parsePrivateMessages(data, selfUin = selfUin)
        val firstMsg = parsedList.lastOrNull()?.let { item ->
            if (item.isSelf) item else item.copy(isSelf = true)
        }
        val ok = code == 0 && reason == 0
        if (!ok) {
            return PrivateMessageSendResult(success = false, tip = tip)
        }
        val effectiveMsg = firstMsg ?: fallbackContent.takeIf { it.isNotBlank() }?.let { text ->
            PrivateMessageItem(
                id = "local_${System.currentTimeMillis()}",
                senderName = "",
                isSelf = true,
                content = text,
                timestampSec = System.currentTimeMillis() / 1000L,
                msgType = 0,
                sequence = data?.optLong("end_msg_seq", 0L) ?: 0L,
            )
        }
        return PrivateMessageSendResult(success = true, sentMessage = effectiveMsg, tip = tip)
    }

    /** 将全部私信设为已读（`music.privateMsg.PrivateMsgWrite.SetAllMsgMardRead`）。 */
    suspend fun markAllPrivateMessagesRead(encryptUin: String): Boolean = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) return@withContext false
        val enc = encryptUin.ifBlank { jsonParser.extractEncryptUin() }
        if (enc.isBlank()) return@withContext false
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildAndroidCommJson())
                put("req_0", JSONObject().apply {
                    put("module", "music.privateMsg.PrivateMsgWrite")
                    put("method", "SetAllMsgMardRead")
                    put("param", JSONObject().apply {
                        put("CmdFlag", 1)
                        put("EncryptUin", enc)
                    })
                })
            }
            postMusicu(payload, tier = MusicuClient.TimeoutTier.WRITE)
                .optJSONObject("req_0")
                ?.optInt("code", -1) == 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("QQUserCloudProtocol", "markAllPrivateMessagesRead 失败: ${e.message}")
            false
        }
    }

    /** 批量解析未缓存曲目的 `(songId, songType)`（走 `CgiGetTrackInfo` 单次批量请求，缺失项再单条兜底）。 */
    private suspend fun resolveSongIdsAndTypesBatch(songmids: List<String>): Map<String, Pair<Int, Int>> {
        val result = LinkedHashMap<String, Pair<Int, Int>>(songmids.size)
        val missing = mutableListOf<String>()
        for (mid in songmids) {
            val cachedId = jsonParser.getCachedSongId(mid)
            val cachedType = jsonParser.getCachedSongType(mid)
            if (cachedId != null && cachedType != null) {
                result[mid] = Pair(cachedId, cachedType)
            } else {
                missing.add(mid)
            }
        }
        if (missing.isEmpty()) return result

        // 单次批量请求（每批 50 首）获取 id + type
        missing.chunked(50).forEach { chunk ->
            try {
                val payload = JSONObject().apply {
                    put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                    put("req_0", JSONObject().apply {
                        put("module", "music.trackInfo.UniformRuleCtrl")
                        put("method", "CgiGetTrackInfo")
                        put("param", JSONObject().apply {
                            put("mids", JSONArray(chunk))
                            put("types", JSONArray(List(chunk.size) { 0 }))
                        })
                    })
                }
                val tracks = postMusicu(payload)
                    .optJSONObject("req_0")
                    ?.optJSONObject("data")
                    ?.optJSONArray("tracks")
                if (tracks != null) {
                    for (i in 0 until tracks.length()) {
                        val t = tracks.optJSONObject(i) ?: continue
                        val mid = t.optString("mid", "").trim()
                        val id = t.optInt("id", 0)
                        val type = t.optInt("type", 0)
                        if (mid.isNotEmpty() && id > 0) {
                            jsonParser.cacheSongId(mid, id, type)
                            result[mid] = Pair(id, type)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        // 仍有极少数未命中的曲目才退回单条查询兜底
        for (mid in missing) {
            if (mid !in result) {
                resolveSongIdAndType(mid)?.let { result[mid] = it }
            }
        }
        return result
    }

    private suspend fun resolveSongIdAndType(songmid: String): Pair<Int, Int>? {
        val cachedId = jsonParser.getCachedSongId(songmid)
        val cachedType = jsonParser.getCachedSongType(songmid)
        if (cachedId != null && cachedType != null) return Pair(cachedId, cachedType)
        val detail = resolveSongDetailIds(songmid) ?: return cachedId?.let { Pair(it, 0) }
        return Pair(detail.first, detail.second)
    }

    private suspend fun resolveSongDetailIds(songmid: String): Triple<Int, Int, Int>? {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
            put("req_1", JSONObject().apply {
                put("module", "music.pf_song_detail_svr")
                put("method", "get_song_detail_yqq")
                put("param", JSONObject().apply { put("song_mid", songmid) })
            })
        }
        val root = postMusicu(payload)
        val info = root.optJSONObject("req_1")?.optJSONObject("data")?.optJSONObject("track_info") ?: return null
        val id = info.optInt("id", 0)
        val type = info.optInt("type", 0)
        val albumId = info.optJSONObject("album")?.optInt("id", 0) ?: 0
        if (id > 0) {
            jsonParser.cacheSongId(songmid, id, type)
            return Triple(id, type, albumId)
        }
        return null
    }
}
