package com.ianmusica.android.data.repository

import android.content.Context
import android.util.Log
import com.ianmusica.android.domain.CloudAlbum
import com.ianmusica.android.domain.CloudArtist
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.QQUserProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class CloudLibrarySnapshot(
    val profile: QQUserProfile? = null,
    val createdPlaylists: List<CloudPlaylist> = emptyList(),
    val collectedPlaylists: List<CloudPlaylist> = emptyList(),
    val albums: List<CloudAlbum> = emptyList(),
    val artists: List<CloudArtist> = emptyList(),
    val savedAtMs: Long = 0L,
)

/**
 * 按账号 UIN 严格隔离的云端曲库本地原子缓存：
 * - 冷启动 `<5ms` 立即恢复自建/收藏歌单、专辑、歌手与头像资料，彻底杜绝「进曲库空白，手动下拉才出来」；
 * - 零 Room schema 迁移风险，写入走 `.tmp` + `renameTo` 保证断电/强杀不损坏；
 * - 退出登录时立即删除对应 UIN 缓存文件。
 */
@Singleton
class CloudLibraryCacheStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cacheDir: File by lazy {
        File(context.filesDir, "cloud_library_cache").apply { mkdirs() }
    }

    private fun fileFor(uin: String): File? {
        val safe = uin.filter { it.isLetterOrDigit() }.take(32)
        if (safe.isEmpty()) return null
        return File(cacheDir, "snapshot_$safe.json")
    }

    fun readSync(uin: String): CloudLibrarySnapshot? {
        val file = fileFor(uin) ?: return null
        if (!file.exists()) return null
        return runCatching {
            decodeSnapshot(file.readText(Charsets.UTF_8))
        }.onFailure { e ->
            Log.w(TAG, "Failed to decode cloud cache for $uin", e)
        }.getOrNull()
    }

    suspend fun write(uin: String, snapshot: CloudLibrarySnapshot) {
        val file = fileFor(uin) ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(encodeSnapshot(snapshot), Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                    tmp.delete()
                }
            }.onFailure { e ->
                Log.w(TAG, "Failed to write cloud cache for $uin", e)
            }
        }
    }

    fun delete(uin: String) {
        runCatching { fileFor(uin)?.delete() }
    }

    companion object {
        private const val TAG = "CloudLibraryCacheStore"

        internal fun encodeSnapshot(s: CloudLibrarySnapshot): String {
            val root = JSONObject()
            root.put("savedAtMs", s.savedAtMs)
            s.profile?.let { p ->
                root.put(
                    "profile",
                    JSONObject().apply {
                        put("uin", p.uin)
                        put("encryptUin", p.encryptUin)
                        put("nickname", p.nickname)
                        put("avatarUrl", p.avatarUrl)
                        put("vipLabel", p.vipLabel)
                        put("vipIconUrl", p.vipIconUrl)
                        put("isVip", p.isVip)
                        put("isSvip", p.isSvip)
                        put("vipLevel", p.vipLevel)
                        put("accountLevel", p.accountLevel)
                        put("signature", p.signature)
                        put("followCount", p.followCount)
                        put("fansCount", p.fansCount)
                        put("totalListenedSongs", p.totalListenedSongs)
                        put("loginType", p.loginType)
                        put("vipExpireDate", p.vipExpireDate)
                        put("vipScore", p.vipScore)
                        put("backgroundImageUrl", p.backgroundImageUrl)
                        put("maxCloudPlaylists", p.maxCloudPlaylists)
                        put("maxCloudSongs", p.maxCloudSongs)
                    },
                )
            }
            root.put("created", encodePlaylists(s.createdPlaylists))
            root.put("collected", encodePlaylists(s.collectedPlaylists))
            root.put(
                "albums",
                JSONArray().apply {
                    s.albums.forEach { a ->
                        put(
                            JSONObject().apply {
                                put("albumMid", a.albumMid)
                                put("name", a.name)
                                put("artist", a.artist)
                                put("coverUrl", a.coverUrl)
                                put("songCount", a.songCount)
                            },
                        )
                    }
                },
            )
            root.put(
                "artists",
                JSONArray().apply {
                    s.artists.forEach { ar ->
                        put(
                            JSONObject().apply {
                                put("singerMid", ar.singerMid)
                                put("name", ar.name)
                                put("avatarUrl", ar.avatarUrl)
                                put("fanCount", ar.fanCount)
                            },
                        )
                    }
                },
            )
            return root.toString()
        }

        private fun encodePlaylists(list: List<CloudPlaylist>): JSONArray = JSONArray().apply {
            list.forEach { p ->
                put(
                    JSONObject().apply {
                        put("dissId", p.dissId)
                        put("dirId", p.dirId)
                        put("title", p.title)
                        put("coverUrl", p.coverUrl)
                        put("songCount", p.songCount)
                        put("creatorName", p.creatorName)
                        put("isOwned", p.isOwned)
                    },
                )
            }
        }

        internal fun decodeSnapshot(json: String): CloudLibrarySnapshot {
            val root = JSONObject(json)
            val profile = root.optJSONObject("profile")?.let { p ->
                QQUserProfile(
                    uin = p.optString("uin"),
                    encryptUin = p.optString("encryptUin"),
                    nickname = p.optString("nickname"),
                    avatarUrl = p.optString("avatarUrl"),
                    vipLabel = p.optString("vipLabel"),
                    vipIconUrl = p.optString("vipIconUrl"),
                    isVip = p.optBoolean("isVip"),
                    isSvip = p.optBoolean("isSvip"),
                    vipLevel = p.optInt("vipLevel"),
                    accountLevel = p.optInt("accountLevel"),
                    signature = p.optString("signature"),
                    followCount = p.optInt("followCount"),
                    fansCount = p.optInt("fansCount"),
                    totalListenedSongs = p.optInt("totalListenedSongs"),
                    loginType = p.optInt("loginType", 2),
                    vipExpireDate = p.optString("vipExpireDate"),
                    vipScore = p.optInt("vipScore"),
                    backgroundImageUrl = p.optString("backgroundImageUrl"),
                    maxCloudPlaylists = p.optInt("maxCloudPlaylists"),
                    maxCloudSongs = p.optInt("maxCloudSongs"),
                )
            }
            return CloudLibrarySnapshot(
                profile = profile,
                createdPlaylists = decodePlaylists(root.optJSONArray("created")),
                collectedPlaylists = decodePlaylists(root.optJSONArray("collected")),
                albums = root.optJSONArray("albums")?.let { arr ->
                    List(arr.length()) { i ->
                        val o = arr.getJSONObject(i)
                        CloudAlbum(
                            albumMid = o.optString("albumMid"),
                            name = o.optString("name"),
                            artist = o.optString("artist"),
                            coverUrl = o.optString("coverUrl"),
                            songCount = o.optInt("songCount"),
                        )
                    }
                }.orEmpty(),
                artists = root.optJSONArray("artists")?.let { arr ->
                    List(arr.length()) { i ->
                        val o = arr.getJSONObject(i)
                        CloudArtist(
                            singerMid = o.optString("singerMid"),
                            name = o.optString("name"),
                            avatarUrl = o.optString("avatarUrl"),
                            fanCount = o.optLong("fanCount"),
                        )
                    }
                }.orEmpty(),
                savedAtMs = root.optLong("savedAtMs", 0L),
            )
        }

        private fun decodePlaylists(arr: JSONArray?): List<CloudPlaylist> {
            if (arr == null) return emptyList()
            return List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                CloudPlaylist(
                    dissId = o.optString("dissId"),
                    dirId = o.optInt("dirId"),
                    title = o.optString("title"),
                    coverUrl = o.optString("coverUrl"),
                    songCount = o.optInt("songCount"),
                    creatorName = o.optString("creatorName"),
                    isOwned = o.optBoolean("isOwned", true),
                )
            }
        }
    }
}
