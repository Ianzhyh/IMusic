package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.ToplistPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌单协议：首页推荐、排行榜、新歌、歌单详情、外部歌单导入。
 *
 * 共享的 JSON 解析（singer list、albumMid、comm JSON）由 [QQMusicJsonParser] 提供，
 * 传输委托给 [HttpTransport]。方法直接返回 domain 模型，UI 层无需经 Repository 转发。
 */
@Singleton
class PlaylistProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val appPreferences: AppPreferences,
    private val jsonParser: QQMusicJsonParser
) : PlaylistRepository {
    private val musicuUrl = "https://u.y.qq.com/cgi-bin/musicu.fcg"

    /**
     * 解析 QQ 音乐歌单链接并获取歌曲列表
     * 支持格式：
     *   https://i.y.qq.com/n2/m/share/details/taoge.html?id=xxxxxx
     *   https://y.qq.com/n/ryqq/playlist/xxxxxx
     *   https://c.y.qq.com/base/fcgi-bin/u?__=xxxxxx (短链接)
     *   纯数字歌单 ID
     *
     * @return (歌单名, 歌曲列表) 或 null（链接无法解析）
     */
    override suspend fun getPlaylistSongs(url: String): Pair<String, List<Song>>? = withContext(Dispatchers.IO) {
        // 1. 如果是纯数字，直接当 ID 用
        val directId = url.trim().toLongOrNull()?.toString()

        // 2. 尝试从 URL 中直接提取 ID
        val urlId = Regex("""[?&/](?:id=|playlist/)(\d+)""").find(url)?.groupValues?.get(1)

        // 3. 如果都没提取到，尝试跟随短链接重定向
        var tid = directId ?: urlId
        if (tid == null && (url.contains("c.y.qq.com") || url.contains("i.y.qq.com"))) {
            val req = okhttp3.Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            val resp = transport.okHttpClient.newCall(req).execute()
            val redirectedUrl = resp.request.url.toString()
            resp.close()
            tid = Regex("""[?&/](?:id=|playlist/)(\d+)""").find(redirectedUrl)?.groupValues?.get(1)
        }

        if (tid == null) return@withContext null

        // 使用 CgiGetDiss API（和在线歌单页面一致）
        val dataJson = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put("req_1", JSONObject().apply {
                put("module", "music.srfDissInfo.DissInfo")
                put("method", "CgiGetDiss")
                put("param", JSONObject().apply {
                    put("disstid", tid.toLongOrNull() ?: 0L)
                    put("onlysonglist", 0)
                    put("song_begin", 0)
                    put("song_num", 200)
                })
            })
        }

        val responseBody = transport.apiService.getMusicuRaw(
            musicuUrl,
            dataJson.toString()
        )
        val body = responseBody.string()
        val root = JSONObject(body)
        val reqData = root.optJSONObject("req_1")?.optJSONObject("data") ?: return@withContext null

        // 提取歌单名称
        val dirinfo = reqData.optJSONObject("dirinfo")
        val playlistName = dirinfo?.optString("title", "")
            ?.takeIf { it.isNotEmpty() }
            ?: reqData.optJSONObject("dissinfo")?.optString("title", "")?.takeIf { it.isNotEmpty() }
            ?: "导入歌单"

        val songList = reqData.optJSONArray("songlist") ?: return@withContext null

        val songs = mutableListOf<Song>()
        for (i in 0 until songList.length()) {
            val songObj = songList.optJSONObject(i) ?: continue
            val mid = songObj.optString("mid", songObj.optString("songmid", ""))
            val name = songObj.optString("title", songObj.optString("songname", ""))
            val albumMid = jsonParser.extractAlbumMid(songObj)
            val artistName = jsonParser.parseSingerNames(songObj.optJSONArray("singer"))
            if (mid.isNotEmpty() && name.isNotEmpty()) {
                songs.add(QQSong(
                    songname = name,
                    songmid = mid,
                    singer = listOf(QQSinger(name = artistName, mid = "")),
                    albummid = albumMid
                ).toDomainModel())
            }
        }

        Pair(playlistName, songs)
    }

    // ========== 首页内容 API ==========

    /**
     * 获取推荐歌单
     * 使用 music.recommend.RecommendFeed 接口（无需登录）
     * 响应结构: req_1.data.v_shelf[].v_niche[].v_card[]
     */
    override suspend fun getRecommendPlaylists(): List<PlaylistPreview> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.recommend.RecommendFeed")
                    put("method", "get_recommend_feed")
                    put("param", JSONObject().apply {
                        put("last_index", 0)
                        put("num", 12)
                    })
                })
            }
            val responseBody = transport.apiService.getMusicuRaw(
                musicuUrl,
                dataJson.toString()
            )
            // musicu.fcg 响应结构: {"code":0, "req_1":{"code":0, "data":{...}}}
            val jsonObj = JSONObject(responseBody.string())
            val playlists = mutableListOf<PlaylistPreview>()
            val reqData = jsonObj.optJSONObject("req_1")?.optJSONObject("data") ?: return@withContext emptyList()
            val shelves = reqData.optJSONArray("v_shelf") ?: return@withContext emptyList()
            for (i in 0 until shelves.length()) {
                val shelf = shelves.optJSONObject(i) ?: continue
                val niches = shelf.optJSONArray("v_niche") ?: continue
                for (j in 0 until niches.length()) {
                    val niche = niches.optJSONObject(j) ?: continue
                    val cards = niche.optJSONArray("v_card") ?: continue
                    for (k in 0 until cards.length()) {
                        val card = cards.optJSONObject(k) ?: continue
                        val type = card.optInt("type", -1)
                        // type=500 且 jumptype=10014 是歌单
                        if (type == 500) {
                            playlists.add(RecommendPlaylist(
                                dissId = card.optString("id", ""),
                                dissName = card.optString("title", ""),
                                imgUrl = card.optString("cover", ""),
                                listenNum = card.optInt("cnt", 0),
                                creator = PlaylistCreator(name = card.optJSONObject("miscellany")?.optString("rcmdtemplate", "") ?: "")
                            ).toDomainModel())
                        }
                        if (playlists.size >= 12) break
                    }
                    if (playlists.size >= 12) break
                }
                if (playlists.size >= 12) break
            }
            playlists
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getRecommendPlaylists error", e)
            emptyList()
        }
    }

    /**
     * 获取排行榜列表
     * 使用 musicToplist.ToplistInfoServer.GetAll（无需登录）
     * 响应结构: req_1.data.group[].toplist[]
     */
    override suspend fun getToplist(): List<ToplistPreview> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "musicToplist.ToplistInfoServer")
                    put("method", "GetAll")
                    put("param", JSONObject())
                })
            }
            val responseBody = transport.apiService.getMusicuRaw(
                musicuUrl,
                dataJson.toString()
            )
            val items = mutableListOf<ToplistPreview>()
            val jsonObj = JSONObject(responseBody.string())
            val reqData = jsonObj.optJSONObject("req_1")?.optJSONObject("data") ?: return@withContext emptyList()
            val groups = reqData.optJSONArray("group") ?: return@withContext emptyList()
            for (i in 0 until groups.length()) {
                val group = groups.optJSONObject(i) ?: continue
                val toplists = group.optJSONArray("toplist") ?: continue
                for (j in 0 until toplists.length()) {
                    val tl = toplists.optJSONObject(j) ?: continue
                    val songList = mutableListOf<ToplistSong>()
                    val songs = tl.optJSONArray("song")
                    if (songs != null) {
                        for (k in 0 until minOf(songs.length(), 3)) {
                            val s = songs.optJSONObject(k) ?: continue
                            songList.add(ToplistSong(
                                songName = s.optString("title", ""),
                                singerName = s.optString("singerName", "")
                            ))
                        }
                    }
                    items.add(ToplistItem(
                        topId = tl.optInt("topId", 0),
                        topName = tl.optString("title", ""),
                        frontPicUrl = tl.optString("mbFrontPicUrl", tl.optString("frontPicUrl", "")),
                        songList = songList
                    ).toDomainModel())
                }
            }
            items
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getToplist error", e)
            emptyList()
        }
    }

    /**
     * 获取新歌 - 使用排行榜详情接口替代（无需登录）
     * topId: 27=新歌榜, 62=飙升榜, 26=热歌榜
     */
    override suspend fun getNewSongs(topId: Int): List<Song> = withContext(Dispatchers.IO) {
        try {
            val url = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg?tpl=3&page=detail&topid=$topId&type=top&song_begin=0&song_num=30&g_tk=5381&format=json&inCharset=utf8&outCharset=utf-8&platform=yqq.json"
            val request = okhttp3.Request.Builder()
                .url(url)
                .addHeader("Referer", "https://y.qq.com/")
                .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .apply {
                    val cookie = appPreferences.cookieStateFlow.value.replace("\n", "").replace("\r", "").trim()
                    if (cookie.isNotEmpty()) addHeader("Cookie", cookie)
                }
                .build()

            val response = transport.okHttpClient.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext emptyList()
            val jsonObj = JSONObject(body)
            val songlist = jsonObj.optJSONArray("songlist") ?: return@withContext emptyList()

            val tracks = mutableListOf<Song>()
            for (i in 0 until songlist.length()) {
                val item = songlist.optJSONObject(i) ?: continue
                val data = item.optJSONObject("data") ?: continue
                tracks.add(NewSongTrack(
                    songMid = data.optString("songmid", ""),
                    songName = data.optString("songname", ""),
                    albumMid = jsonParser.extractAlbumMid(data),
                    singerList = jsonParser.parseSingerList(data.optJSONArray("singer"))
                ).toDomainModel())
            }
            tracks
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getNewSongs error", e)
            emptyList()
        }
    }

    /**
     * 获取歌单详情
     * 使用 music.srfDissInfo.DissInfo.CgiGetDiss
     */
    override suspend fun getPlaylistDetail(dissId: String): List<Song> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.srfDissInfo.DissInfo")
                    put("method", "CgiGetDiss")
                    put("param", JSONObject().apply {
                        put("disstid", dissId.toLongOrNull() ?: 0L)
                        put("onlysonglist", 0)
                        put("song_begin", 0)
                        put("song_num", 50)
                    })
                })
            }
            val responseBody = transport.apiService.getMusicuRaw(
                musicuUrl,
                dataJson.toString()
            )
            val tracks = mutableListOf<Song>()
            val jsonObj = JSONObject(responseBody.string())
            val reqData = jsonObj.optJSONObject("req_1")?.optJSONObject("data") ?: return@withContext emptyList()
            val songlist = reqData.optJSONArray("songlist") ?: return@withContext emptyList()
            for (i in 0 until songlist.length()) {
                val s = songlist.optJSONObject(i) ?: continue
                tracks.add(PlaylistTrack(
                    songMid = s.optString("mid", ""),
                    songName = s.optString("title", s.optString("name", "")),
                    albumMid = jsonParser.extractAlbumMid(s),
                    singerList = jsonParser.parseSingerList(s.optJSONArray("singer")),
                    interval = s.optInt("interval", 0)
                ).toDomainModel())
            }
            tracks
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getPlaylistDetail error", e)
            emptyList()
        }
    }
}
