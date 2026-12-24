package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.LocalTrackIds
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.ProducerCredit
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.SongInsight
import com.ianmusica.android.domain.SongInsightRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 单曲扩展资料协议，接口取自 [QQMusicApi](https://github.com/L-1124/QQMusicApi)：
 *
 * - `music.recommend.TrackRelationServer` → 相似歌曲 / 歌曲标签 / 相关歌单
 * - `music.musichallSong.OtherVersionServer` → 其他版本
 * - `music.sociality.KolWorksTag` → 制作人
 * - `music.musicasset.SongFavRead` → 收藏人数
 *
 * 这些模块都只认数字 songid，所以先用 `music.pf_song_detail_svr` 把 songmid 换一次 id
 * （与评论协议同一套换算法，会写进 [QQMusicJsonParser] 的缓存复用）。
 * 一次 payload 并发请求全部模块，少一次往返。
 */
@Singleton
class SongInsightProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val jsonParser: QQMusicJsonParser,
) : SongInsightRepository {

    companion object {
        private const val TAG = "SongInsightProtocol"
    }

    override suspend fun getInsight(songmid: String): SongInsight = withContext(Dispatchers.IO) {
        if (songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) return@withContext SongInsight()
        val songId = resolveSongId(songmid) ?: return@withContext SongInsight(songmid = songmid)
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("similar", module("music.recommend.TrackRelationServer", "GetSimilarSongs") {
                    put("songid", songId)
                })
                put("labels", module("music.recommend.TrackRelationServer", "GetSongLabels") {
                    put("songid", songId)
                })
                put("related", module("music.recommend.TrackRelationServer", "GetRelatedPlaylist") {
                    put("songid", songId)
                    put("vecPlaylist", JSONArray())
                })
                put("otherVersion", module("music.musichallSong.OtherVersionServer", "GetOtherVersionSongs") {
                    put("songid", songId)
                })
                put("producer", module("music.sociality.KolWorksTag", "SongProducer") {
                    put("songid", songId)
                })
                put("favNum", module("music.musicasset.SongFavRead", "GetSongFansNumberById") {
                    put("v_songId", JSONArray().put(songId))
                })
                put("relatedMv", module("MvService.MvInfoProServer", "GetSongRelatedMv") {
                    put("songid", songId.toString())
                    put("songtype", 1)
                    put("lastmvid", 0)
                })
            }
            val root = transport.postSignedMusicu(payload)
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                val similarData = root.optJSONObject("similar")?.optJSONObject("data")
                val relatedData = root.optJSONObject("related")?.optJSONObject("data")
                Log.d(
                    TAG,
                    "similar vecSongNew=${similarData?.optJSONArray("vecSongNew")?.length()} " +
                        "vecSong=${similarData?.optJSONArray("vecSong")?.length()} " +
                        "firstNewKeys=${similarData?.optJSONArray("vecSongNew")?.optJSONObject(0)?.keys()?.asSequence()?.joinToString()} " +
                        "firstSongKeys=${similarData?.optJSONArray("vecSong")?.optJSONObject(0)?.keys()?.asSequence()?.joinToString()}",
                )
                Log.d(
                    TAG,
                    "related vecPlaylistNew=${relatedData?.optJSONArray("vecPlaylistNew")?.length()} " +
                        "vecPlaylist=${relatedData?.optJSONArray("vecPlaylist")?.length()} " +
                        "firstNewKeys=${relatedData?.optJSONArray("vecPlaylistNew")?.optJSONObject(0)?.keys()?.asSequence()?.joinToString()} " +
                        "firstKeys=${relatedData?.optJSONArray("vecPlaylist")?.optJSONObject(0)?.keys()?.asSequence()?.joinToString()}",
                )
            }
            SongInsight(
                songmid = songmid,
                favCountText = parseFavCount(root.optJSONObject("favNum")?.optJSONObject("data"), songId),
                labels = parseLabels(root.optJSONObject("labels")?.optJSONObject("data")),
                producers = parseProducers(root.optJSONObject("producer")?.optJSONObject("data")),
                similar = parseSimilar(root.optJSONObject("similar")?.optJSONObject("data")),
                otherVersions = parseOtherVersions(root.optJSONObject("otherVersion")?.optJSONObject("data")),
                relatedPlaylists = parseRelatedPlaylists(root.optJSONObject("related")?.optJSONObject("data")),
                relatedMvs = parseRelatedMvs(root.optJSONObject("relatedMv")?.optJSONObject("data")),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "getInsight 失败: $songmid", e)
            SongInsight(songmid = songmid)
        }
    }

    private fun module(name: String, method: String, param: JSONObject.() -> Unit): JSONObject =
        JSONObject().apply {
            put("module", name)
            put("method", method)
            put("param", JSONObject().apply(param))
        }

    private suspend fun resolveSongId(songmid: String): Int? {
        jsonParser.getCachedSongId(songmid)?.let { return it }
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildWebSocialCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.pf_song_detail_svr")
                    put("method", "get_song_detail_yqq")
                    put("param", JSONObject().apply { put("song_mid", songmid) })
                })
            }
            val trackInfo = transport.postSignedMusicu(payload)
                .optJSONObject("req_1")?.optJSONObject("data")?.optJSONObject("track_info")
            val id = trackInfo?.optInt("id", 0) ?: 0
            if (id > 0) {
                jsonParser.cacheSongId(songmid, id, trackInfo?.optInt("type", 0))
                return id
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "数字 ID 解析失败: $songmid", e)
        }
        return null
    }

    private fun parseFavCount(data: JSONObject?, songId: Int): String {
        if (data == null) return ""
        val key = songId.toString()
        data.optJSONObject("m_show")?.optString(key)?.takeIf { it.isNotBlank() }?.let { return it }
        val number = data.optJSONObject("m_numbers")?.optLong(key, 0L) ?: 0L
        return if (number > 0) formatCount(number) else ""
    }

    private fun formatCount(value: Long): String = when {
        value >= 100_000_000L -> String.format("%.1f亿", value / 100_000_000.0)
        value >= 10_000L -> String.format("%.1f万", value / 10_000.0)
        else -> value.toString()
    }

    private fun parseLabels(data: JSONObject?): List<String> {
        val array = data?.optJSONArray("labels") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.optString("tagTxt")?.takeIf { it.isNotBlank() }
        }.distinct()
    }

    private fun parseProducers(data: JSONObject?): List<ProducerCredit> {
        val groups = data?.optJSONArray("Lst") ?: return emptyList()
        val credits = mutableListOf<ProducerCredit>()
        for (i in 0 until groups.length()) {
            val group = groups.optJSONObject(i) ?: continue
            val role = group.optString("Title").trim()
            val producers = group.optJSONArray("Producers") ?: continue
            val names = (0 until producers.length()).mapNotNull { index ->
                producers.optJSONObject(index)?.optString("Name")?.takeIf { it.isNotBlank() }
            }.distinct()
            if (role.isNotEmpty() && names.isNotEmpty()) {
                credits += ProducerCredit(role = role, names = names.joinToString(" / "))
            }
        }
        return credits
    }

    private fun parseSimilar(data: JSONObject?): List<Song> {
        val groups = data?.optJSONArray("vecSongNew") ?: return emptyList()
        val songs = mutableListOf<Song>()
        for (i in 0 until groups.length()) {
            val group = groups.optJSONObject(i) ?: continue
            val tracks = group.optJSONArray("songs")
            if (tracks != null) {
                for (j in 0 until tracks.length()) {
                    val track = tracks.optJSONObject(j)?.optJSONObject("track") ?: tracks.optJSONObject(j)
                    track?.let { AlbumArtistJson.parseSong(it) }?.let(songs::add)
                }
            } else {
                group.optJSONObject("track")?.let { AlbumArtistJson.parseSong(it) }?.let(songs::add)
            }
        }
        return songs.distinctBy { it.id }
    }

    private fun parseOtherVersions(data: JSONObject?): List<Song> {
        val array = data?.optJSONArray("versionList") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { AlbumArtistJson.parseSong(it) }
        }.distinctBy { it.id }
    }

    private fun parseRelatedPlaylists(data: JSONObject?): List<PlaylistPreview> {
        val groups = data?.optJSONArray("vecPlaylistNew") ?: return emptyList()
        val result = mutableListOf<PlaylistPreview>()
        for (i in 0 until groups.length()) {
            val playlists = groups.optJSONObject(i)?.optJSONArray("playlists") ?: continue
            for (j in 0 until playlists.length()) {
                val item = playlists.optJSONObject(j) ?: continue
                val id = item.optString("dissid").ifBlank { item.optString("content_id") }
                if (id.isBlank()) continue
                result += PlaylistPreview(
                    id = id,
                    title = item.optString("dissname").ifBlank { item.optString("title") },
                    coverUrl = QqCoverUrlUtils.upgradeCoverUrl(
                        item.optString("imgurl")
                            .ifBlank { item.optString("diss_cover") }
                            .ifBlank { item.optString("logo") },
                        500,
                    ),
                    playCount = item.optLong("listennum", 0L)
                        .takeIf { it > 0 } ?: item.optLong("play_count", 0L),
                )
            }
        }
        return result.distinctBy { it.id }
    }

    /** 解析 `MvService.MvInfoProServer.GetSongRelatedMv` 返回的歌曲关联 MV 列表。 */
    internal fun parseRelatedMvs(data: JSONObject?): List<MvPreview> {
        if (data == null) return emptyList()
        val array = data.optJSONArray("list")
            ?: data.optJSONArray("mv_list")
            ?: data.optJSONArray("vecMv")
            ?: return emptyList()
        val out = ArrayList<MvPreview>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val vid = item.optString("vid", "").ifBlank { item.optString("v_id", "") }.trim()
            val title = item.optString("title", "")
                .ifBlank { item.optString("name", "") }
                .ifBlank { item.optString("mvname", "") }
                .trim()
            if (vid.isEmpty() || title.isEmpty()) continue
            val singers = item.optJSONArray("singers") ?: item.optJSONArray("singer")
            val artist = buildString {
                if (singers != null) {
                    for (j in 0 until singers.length()) {
                        val name = singers.optJSONObject(j)?.optString("name", "").orEmpty().trim()
                        if (name.isNotEmpty()) {
                            if (isNotEmpty()) append(" / ")
                            append(name)
                        }
                    }
                }
            }.ifBlank { item.optString("singer_name", "").ifBlank { item.optString("singername", "") }.trim() }
            val rawCover = item.optString("picurl", "")
                .ifBlank { item.optString("cover_pic", "") }
                .ifBlank { item.optString("pic", "") }
                .trim()
            val coverUrl = if (rawCover.startsWith("http://")) {
                "https://" + rawCover.removePrefix("http://")
            } else {
                rawCover
            }
            out += MvPreview(
                vid = vid,
                title = title,
                artist = artist,
                coverUrl = coverUrl,
                durationSeconds = item.optInt("duration", 0).takeIf { it > 0 } ?: item.optInt("interval", 0),
                playCount = item.optLong("playcnt", 0L).takeIf { it > 0L } ?: item.optLong("play_count", 0L),
                publishDate = item.optString("pubdate", "").ifBlank { item.optString("publish_date", "") }.trim(),
            )
        }
        return out.distinctBy { it.vid }
    }
}
