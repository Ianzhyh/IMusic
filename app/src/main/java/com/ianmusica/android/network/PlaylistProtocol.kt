package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.DiscoverCategory
import com.ianmusica.android.domain.PlaylistDetailResult
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.ToplistPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌单与推荐协议：真实个性化首页推荐流、猜你喜欢电台、私人雷达、真实新碟上架、
 * 发现页歌单广场分类、相似歌曲推荐、排行榜、歌单详情与外部歌单导入。
 */
@Singleton
class PlaylistProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val appPreferences: AppPreferences,
    private val jsonParser: QQMusicJsonParser,
    private val musicuClient: MusicuClient = MusicuClient(transport),
) : PlaylistRepository {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private companion object {
        /**
         * 推荐歌单条数上限：服务端给多少拿多少（不再硬砍到 30）。
         * 保留常量是为了让 `take()` 意图显式，后续要限流只改这一处。
         */
        const val RECOMMEND_PLAYLIST_LIMIT = Int.MAX_VALUE
    }

    /**
     * 统一走 [MusicuClient]：并发闸门 + 网络类失败重试 + 分级超时。
     *
     * 改造前这里直接用 Retrofit 单发，没有重试、没有并发上限，
     * 与其它 3 个协议类的同类方法行为不一致。
     */
    private suspend fun postMusicu(payload: JSONObject): JSONObject =
        musicuClient.post(
            payload = payload,
            channel = MusicuClient.Channel.PLAIN,
            tier = MusicuClient.TimeoutTier.READ,
        )

    override suspend fun getPlaylistSongs(url: String): Pair<String, List<Song>>? = withContext(Dispatchers.IO) {
        try {
            val directId = url.trim().toLongOrNull()?.toString()
            val urlId = Regex("""[?&/](?:id=|playlist/)(\d+)""").find(url)?.groupValues?.get(1)

            var tid = directId ?: urlId
            if (tid == null && (url.contains("c.y.qq.com") || url.contains("i.y.qq.com"))) {
                val req = okhttp3.Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    .build()
                val resp = transport.okHttpClient.newCall(req).execute()
                val redirectedUrl = if (resp.isSuccessful) resp.request.url.toString() else ""
                resp.close()
                tid = Regex("""[?&/](?:id=|playlist/)(\d+)""").find(redirectedUrl)?.groupValues?.get(1)
            }

            val dissId = tid?.toLongOrNull() ?: return@withContext null
            val detail = fetchAllDissSongs(dissId)
            if (detail.songs.isEmpty()) null else Pair(detail.name, detail.songs)
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getPlaylistSongs error", e)
            null
        }
    }

    /**
     * 分页拉取指定歌单的全部曲目与真实歌单封面/名称。
     *
     * 每页固定 200 首，按服务端 `total_song_num` 循环到空页为止（不再有客户端上限）。
     * 退出条件三重保险：返回条数不足一页 / 本页全部重复 / 已达服务端总数。
     */
    private suspend fun fetchAllDissSongs(dissId: Long): PlaylistDetailResult {
        val pageSize = 200
        var begin = 0
        var playlistName = "导入歌单"
        var playlistCover = ""
        val seen = HashSet<String>()
        val tracks = mutableListOf<Song>()
        // 防御：服务端总数异常（> 100 万）时最多拉 5000 页，避免死循环
        val maxPages = 5000
        var pages = 0

        while (pages < maxPages) {
            val requestNum = pageSize
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.srfDissInfo.DissInfo")
                    put("method", "CgiGetDiss")
                    put("param", JSONObject().apply {
                        put("disstid", dissId)
                        put("onlysonglist", if (begin == 0) 0 else 1)
                        put("song_begin", begin)
                        put("song_num", requestNum)
                    })
                })
            }
            val root = postMusicu(dataJson)
            val reqData = root.optJSONObject("req_1")?.optJSONObject("data") ?: break
            if (begin == 0) {
                val dirinfo = reqData.optJSONObject("dirinfo")
                val dissinfo = reqData.optJSONObject("dissinfo")
                playlistName = dirinfo?.optString("title", "")
                    ?.takeIf { it.isNotEmpty() }
                    ?: dissinfo?.optString("title", "")?.takeIf { it.isNotEmpty() }
                    ?: playlistName
                val rawCover = listOfNotNull(
                    dirinfo?.optString("picurl", ""),
                    dirinfo?.optString("picurl2", ""),
                    dirinfo?.optString("headurl", ""),
                    dirinfo?.optString("logo", ""),
                    dissinfo?.optString("picurl", ""),
                    dissinfo?.optString("logo", ""),
                ).firstOrNull { it.isNotBlank() }.orEmpty()
                playlistCover = QqCoverUrlUtils.upgradeCoverUrl(rawCover, 800)
            }
            val songlist = reqData.optJSONArray("songlist") ?: break
            val pageLen = songlist.length()
            if (pageLen == 0) break

            var addedThisPage = 0
            for (i in 0 until pageLen) {
                val s = songlist.optJSONObject(i) ?: continue
                val song = jsonParser.parseSongObject(s) ?: continue
                if (seen.add(song.id)) {
                    tracks.add(song)
                    addedThisPage++
                }
            }
            val totalNum = reqData.optInt("total_song_num", 0)
                .takeIf { it > 0 }
                ?: reqData.optJSONObject("dirinfo")?.optInt("songnum", 0) ?: 0
            begin += pageLen
            pages++
            if (pageLen < requestNum || addedThisPage == 0) break
            if (totalNum > 0 && begin >= totalNum) break
        }
        return PlaylistDetailResult(
            name = playlistName,
            coverUrl = playlistCover,
            songs = tracks,
        )
    }

    // ========== 首页真实个性化内容 API ==========

    override suspend fun getRecommendPlaylists(): List<PlaylistPreview> = withContext(Dispatchers.IO) {
        val (curated, plaza) = coroutineScope {
            val a = async { safePlaylists("RecommendFeed") { fetchRecommendFeedPlaylists() } }
            val b = async { safePlaylists("PlaylistSquareFeed") { fetchPlaylistSquareFeed() } }
            Pair(a.await(), b.await())
        }
        val combined = (curated + plaza).distinctBy { it.id }
        if (combined.size >= 10) {
            return@withContext combined.take(RECOMMEND_PLAYLIST_LIMIT)
        }
        val legacySquare = safePlaylists("PlaylistSquareLegacy") { fetchPlaylistSquareByTag(10000000, 30) }
        (combined + legacySquare).distinctBy { it.id }.take(RECOMMEND_PLAYLIST_LIMIT)
    }

    private suspend fun safePlaylists(
        label: String,
        block: suspend () -> List<PlaylistPreview>
    ): List<PlaylistPreview> = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("PlaylistProtocol", "getRecommendPlaylists/$label error", e)
        emptyList()
    }

    /** 个性化首页推荐流（music.recommend.RecommendFeed.get_recommend_feed）。 */
    private suspend fun fetchRecommendFeedPlaylists(): List<PlaylistPreview> {
        val dataJson = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put("req_1", JSONObject().apply {
                put("module", "music.recommend.RecommendFeed")
                put("method", "get_recommend_feed")
                put("param", JSONObject().apply {
                    put("direction", 0)
                    put("page", 1)
                    put("s_num", 0)
                    put("v_cache", JSONArray())
                })
            })
        }
        val jsonObj = postMusicu(dataJson)
        val playlists = mutableListOf<PlaylistPreview>()
        val reqData = jsonObj.optJSONObject("req_1")?.optJSONObject("data") ?: return emptyList()
        val shelves = reqData.optJSONArray("v_shelf") ?: return emptyList()
        for (i in 0 until shelves.length()) {
            val shelf = shelves.optJSONObject(i) ?: continue
            val niches = shelf.optJSONArray("v_niche") ?: continue
            for (j in 0 until niches.length()) {
                val niche = niches.optJSONObject(j) ?: continue
                val cards = niche.optJSONArray("v_card") ?: continue
                for (k in 0 until cards.length()) {
                    val card = cards.optJSONObject(k) ?: continue
                    val cardType = card.optInt("type", -1)
                    val jumpType = card.optInt("jumptype", -1)
                    // 歌单卡：type=500 或 jumptype=10014
                    if (cardType != 500 && jumpType != 10014) continue
                    val dissId = card.optString("id", "").takeIf { it.all(Char::isDigit) && it.isNotEmpty() } ?: continue
                    val cover = card.optString("cover", "").ifEmpty { card.optString("pic", "") }
                        .replace("http://", "https://")
                    if (cover.isEmpty()) continue
                    playlists.add(
                        RecommendPlaylist(
                            dissId = dissId,
                            dissName = card.optString("title", ""),
                            imgUrl = cover,
                            listenNum = card.optInt("cnt", 0),
                            creator = PlaylistCreator(
                                name = card.optJSONObject("miscellany")?.optString("rcmdtemplate", "") ?: ""
                            )
                        ).toDomainModel()
                    )
                }
            }
        }
        return playlists
    }

    /** 歌单广场官方推荐流（music.playlist.PlaylistSquare.GetRecommendFeed）。 */
    private suspend fun fetchPlaylistSquareFeed(): List<PlaylistPreview> {
        val dataJson = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put("req_1", JSONObject().apply {
                put("module", "music.playlist.PlaylistSquare")
                put("method", "GetRecommendFeed")
                put("param", JSONObject().apply {
                    put("From", 0)
                    put("Size", 30)
                })
            })
        }
        val jsonObj = postMusicu(dataJson)
        val data = jsonObj.optJSONObject("req_1")?.optJSONObject("data") ?: return emptyList()
        val list = data.optJSONArray("List") ?: data.optJSONArray("v_playlist") ?: return emptyList()
        val result = mutableListOf<PlaylistPreview>()
        for (i in 0 until list.length()) {
            val obj = list.optJSONObject(i) ?: continue
            val basic = obj.optJSONObject("Playlist")?.optJSONObject("basic")
                ?: obj.optJSONObject("basic")
                ?: obj
            val tid = basic.optString("tid", basic.optString("dissid", basic.optString("id", "")))
            val title = basic.optString("title", basic.optString("dissname", ""))
            val coverObj = basic.optJSONObject("cover")
            val rawCover = (coverObj?.optString("default_url", "")
                ?.ifEmpty { coverObj.optString("big_url", "") }
                ?.ifEmpty { coverObj.optString("medium_url", "") }
                ?: basic.optString("imgurl", basic.optString("cover_url_big", basic.optString("cover_url_medium", basic.optString("cover", "")))))
            val cover = QqCoverUrlUtils.upgradeCoverUrl(rawCover, 800)
            val playCount = obj.optJSONObject("Playlist")?.optJSONObject("ext")?.optLong("play_cnt", 0L)
                ?: basic.optLong("access_num", basic.optLong("listennum", 0L))
            if (tid.isNotEmpty() && title.isNotEmpty()) {
                result.add(PlaylistPreview(id = tid, title = title, coverUrl = cover, playCount = playCount))
            }
        }
        return result
    }

    /** 歌单广场按真实分类 ID 拉取（优先 fcg_get_diss_by_tag 精确匹配分类 ID，失败回退 PlayListPlazaServer）。 */
    override suspend fun getCategoryPlaylists(categoryId: Int, limit: Int): List<PlaylistPreview> = withContext(Dispatchers.IO) {
        val byTag = runCatching { fetchPlaylistSquareByTag(categoryId, limit) }.getOrDefault(emptyList())
        if (byTag.isNotEmpty()) return@withContext byTag

        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "playlist.PlayListPlazaServer")
                    put("method", "get_playlist_by_category")
                    put("param", JSONObject().apply {
                        put("id", categoryId)
                        put("curPage", 1)
                        put("size", limit)
                        put("order", 5)
                        put("titleid", categoryId)
                    })
                })
            }
            val jsonObj = postMusicu(dataJson)
            val vPlaylist = jsonObj.optJSONObject("req_1")
                ?.optJSONObject("data")
                ?.optJSONArray("v_playlist")
            if (vPlaylist != null && vPlaylist.length() > 0) {
                val out = mutableListOf<PlaylistPreview>()
                for (i in 0 until vPlaylist.length()) {
                    val item = vPlaylist.optJSONObject(i) ?: continue
                    val tid = item.optString("tid", item.optString("dissid", ""))
                    val title = item.optString("title", item.optString("dissname", ""))
                    val rawCover = item.optString("cover_url_medium", item.optString("cover_url_big", item.optString("imgurl", "")))
                    val cover = QqCoverUrlUtils.upgradeCoverUrl(rawCover, 800)
                    val playCount = item.optLong("access_num", item.optLong("listennum", 0L))
                    if (tid.isNotEmpty() && title.isNotEmpty()) {
                        out.add(PlaylistPreview(id = tid, title = title, coverUrl = cover, playCount = playCount))
                    }
                }
                if (out.isNotEmpty()) return@withContext out
            }
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "PlayListPlazaServer category=$categoryId failed", e)
        }
        emptyList()
    }

    private fun fetchPlaylistSquareByTag(categoryId: Int, limit: Int): List<PlaylistPreview> {
        val url = "https://c.y.qq.com/splcloud/fcgi-bin/fcg_get_diss_by_tag.fcg" +
            "?picmid=1&rnd=0.1&g_tk=${jsonParser.extractGtk()}&loginUin=${jsonParser.extractUin()}&hostUin=0&format=json" +
            "&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0" +
            "&categoryId=$categoryId&sortId=5&sin=0&ein=${(limit - 1).coerceAtLeast(0)}"
        val request = okhttp3.Request.Builder()
            .url(url)
            .addHeader("Referer", "https://y.qq.com/")
            .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()

        val fastClient = transport.okHttpClient.newBuilder()
            .connectTimeout(3500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(4500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val response = fastClient.newCall(request).execute()
        if (!response.isSuccessful) {
            response.close()
            return emptyList()
        }
        val body = response.body?.string() ?: return emptyList()
        val list = JSONObject(body).optJSONObject("data")?.optJSONArray("list") ?: return emptyList()

        val playlists = mutableListOf<PlaylistPreview>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val dissId = item.optString("dissid", "")
            if (dissId.isEmpty()) continue
            playlists.add(
                RecommendPlaylist(
                    dissId = dissId,
                    dissName = item.optString("dissname", ""),
                    imgUrl = item.optString("imgurl", "").replace("http://", "https://"),
                    listenNum = item.optInt("listennum", 0)
                ).toDomainModel()
            )
        }
        return playlists
    }

    /** 发现页热门分类标签（music.web_category_svr.get_hot_category）。 */
    override suspend fun getHotCategories(): List<DiscoverCategory> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.web_category_svr")
                    put("method", "get_hot_category")
                    put("param", JSONObject().apply { put("location", 0) })
                })
            }
            val jsonObj = postMusicu(dataJson)
            val data = jsonObj.optJSONObject("req_1")?.optJSONObject("data") ?: return@withContext emptyList()
            val arr = data.optJSONArray("v_item") ?: data.optJSONArray("categories") ?: return@withContext emptyList()
            val out = mutableListOf<DiscoverCategory>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optInt("item_id", item.optInt("id", 0))
                val name = item.optString("item_name", item.optString("name", ""))
                if (id > 0 && name.isNotBlank()) {
                    out.add(DiscoverCategory(id = id, name = name))
                }
            }
            out
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getHotCategories failed", e)
            emptyList()
        }
    }

    /** 真实个性化「猜你喜欢 / 私人漫游电台」（music.radioProxy.MbTrackRadioSvr.get_radio_track, id=99）。 */
    override suspend fun getGuessYouLikeSongs(count: Int): List<Song> = withContext(Dispatchers.IO) {
        try {
            val comm = if (jsonParser.isLoggedIn()) jsonParser.buildAndroidCommJson() else jsonParser.buildCommJson()
            val dataJson = JSONObject().apply {
                put("comm", comm)
                put("req_1", JSONObject().apply {
                    put("module", "music.radioProxy.MbTrackRadioSvr")
                    put("method", "get_radio_track")
                    put("param", JSONObject().apply {
                        put("id", 99)
                        put("num", count.coerceIn(5, 30))
                        put("from", 0)
                        put("scene", 0)
                        put("song_ids", JSONArray())
                    })
                })
            }
            val root = postMusicu(dataJson)
            val data = root.optJSONObject("req_1")?.optJSONObject("data")
            val tracks = data?.optJSONArray("tracks") ?: data?.optJSONArray("songlist")
            if (tracks != null && tracks.length() > 0) {
                val result = mutableListOf<Song>()
                for (i in 0 until tracks.length()) {
                    val obj = tracks.optJSONObject(i) ?: continue
                    jsonParser.parseSongObject(obj)?.let(result::add)
                }
                if (result.isNotEmpty()) return@withContext result
            }
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getGuessYouLikeSongs error", e)
        }
        // 未登录或电台通道受限时使用真实私人雷达第 2 页
        getRadarSongs(page = 2)
    }

    /** 真实「私人雷达」推荐曲目（music.recommend.TrackRelationServer.GetRadarSong，解析 VecSongs[].Track）。 */
    override suspend fun getRadarSongs(page: Int): List<Song> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.recommend.TrackRelationServer")
                    put("method", "GetRadarSong")
                    put("param", JSONObject().apply {
                        put("Page", page)
                        put("ReqType", 0)
                        put("FavSongs", JSONArray())
                        put("EntranceSongs", JSONArray())
                    })
                })
            }
            val root = postMusicu(dataJson)
            val data = root.optJSONObject("req_1")?.optJSONObject("data") ?: return@withContext emptyList()
            val tracks = data.optJSONArray("VecSongs")
                ?: data.optJSONArray("Tracks")
                ?: data.optJSONArray("tracks")
                ?: return@withContext emptyList()
            val result = mutableListOf<Song>()
            for (i in 0 until tracks.length()) {
                val item = tracks.optJSONObject(i) ?: continue
                val trackObj = item.optJSONObject("Track") ?: item.optJSONObject("track") ?: item
                jsonParser.parseSongObject(trackObj)?.let(result::add)
            }
            result
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getRadarSongs error", e)
            emptyList()
        }
    }

    /** 真实「新碟上架」（newalbum.NewAlbumServer.get_new_album_info）。 */
    override suspend fun getRealNewAlbums(limit: Int): List<AlbumPreview> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "newalbum.NewAlbumServer")
                    put("method", "get_new_album_info")
                    put("param", JSONObject().apply {
                        put("area", 1)
                        put("start", 0)
                        put("sin", 0)
                        put("num", limit.coerceIn(6, 30))
                    })
                })
            }
            val root = postMusicu(dataJson)
            val albums = root.optJSONObject("req_1")
                ?.optJSONObject("data")
                ?.optJSONArray("albums")
                ?: return@withContext emptyList()
            val out = mutableListOf<AlbumPreview>()
            for (i in 0 until albums.length()) {
                val alb = albums.optJSONObject(i) ?: continue
                val mid = alb.optString("mid", "")
                val name = alb.optString("name", "")
                if (mid.isBlank() || name.isBlank()) continue
                val artist = jsonParser.parseSingerNames(alb.optJSONArray("singers"))
                    .ifEmpty { jsonParser.parseSingerNames(alb.optJSONArray("singer")) }
                out.add(
                    AlbumPreview(
                        id = mid,
                        name = name,
                        artist = artist,
                        coverUrl = "https://y.gtimg.cn/music/photo_new/T002R500x500M000$mid.jpg",
                        date = alb.optString("release_time", ""),
                    )
                )
            }
            out
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getRealNewAlbums error", e)
            emptyList()
        }
    }

    /** 真实「最新推荐新歌」（newsong.NewSongServer.get_new_song_info）。 */
    override suspend fun getRealNewSongs(type: Int): List<Song> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "newsong.NewSongServer")
                    put("method", "get_new_song_info")
                    put("param", JSONObject().apply { put("type", type) })
                })
            }
            val root = postMusicu(dataJson)
            val list = root.optJSONObject("req_1")
                ?.optJSONObject("data")
                ?.optJSONArray("songlist")
                ?: return@withContext emptyList()
            val out = mutableListOf<Song>()
            for (i in 0 until list.length()) {
                val s = list.optJSONObject(i) ?: continue
                jsonParser.parseSongObject(s)?.let(out::add)
            }
            out
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getRealNewSongs error", e)
            emptyList()
        }
    }

    /** 根据曲目 songmid 获取相似歌曲（music.recommend.TrackRelationServer.GetSimilarSongs）。 */
    override suspend fun getSimilarSongs(songmid: String): List<Song> = withContext(Dispatchers.IO) {
        try {
            val numericId = resolveSongNumericId(songmid) ?: return@withContext emptyList()
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.recommend.TrackRelationServer")
                    put("method", "GetSimilarSongs")
                    put("param", JSONObject().apply { put("songid", numericId) })
                })
            }
            val root = postMusicu(dataJson)
            val arr = root.optJSONObject("req_1")
                ?.optJSONObject("data")
                ?.optJSONArray("vecSong")
                ?: return@withContext emptyList()
            val out = mutableListOf<Song>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                jsonParser.parseSongObject(obj)?.let(out::add)
            }
            out
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getSimilarSongs error", e)
            emptyList()
        }
    }

    private suspend fun resolveSongNumericId(songmid: String): Int? {
        jsonParser.getCachedSongId(songmid)?.let { return it }
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put("req_1", JSONObject().apply {
                put("module", "music.pf_song_detail_svr")
                put("method", "get_song_detail_yqq")
                put("param", JSONObject().apply { put("song_mid", songmid) })
            })
        }
        val root = postMusicu(payload)
        val id = root.optJSONObject("req_1")
            ?.optJSONObject("data")
            ?.optJSONObject("track_info")
            ?.optInt("id", 0)
            ?: 0
        if (id > 0) {
            jsonParser.cacheSongId(songmid, id)
            return id
        }
        return null
    }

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
            val jsonObj = postMusicu(dataJson)
            val items = mutableListOf<ToplistPreview>()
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
                            songList.add(
                                ToplistSong(
                                    songName = s.optString("title", ""),
                                    singerName = s.optString("singerName", "")
                                )
                            )
                        }
                    }
                    items.add(
                        ToplistItem(
                            topId = tl.optInt("topId", 0),
                            topName = tl.optString("title", ""),
                            frontPicUrl = tl.optString("mbFrontPicUrl", tl.optString("frontPicUrl", ""))
                                .replace("http://", "https://"),
                            songList = songList
                        ).toDomainModel()
                    )
                }
            }
            items
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getToplist error", e)
            emptyList()
        }
    }

    /**
     * 拉取指定巅峰榜曲目列表：
     * - 优先走 `u.y.qq.com` 的 `musicToplist.ToplistInfoServer.GetDetail`（高速稳定、解析 `songInfoList`）；
     * - 失败时回退 `c.y.qq.com` 的 `fcg_v8_toplist_cp.fcg`。
     */
    override suspend fun getNewSongs(topId: Int): List<Song> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "musicToplist.ToplistInfoServer")
                    put("method", "GetDetail")
                    put("param", JSONObject().apply {
                        put("topId", topId)
                        put("offset", 0)
                        put("num", 50)
                        put("period", "")
                    })
                })
            }
            val root = postMusicu(dataJson)
            val songInfoList = root.optJSONObject("req_1")
                ?.optJSONObject("data")
                ?.optJSONArray("songInfoList")
            if (songInfoList != null && songInfoList.length() > 0) {
                val out = mutableListOf<Song>()
                for (i in 0 until songInfoList.length()) {
                    val obj = songInfoList.optJSONObject(i) ?: continue
                    jsonParser.parseSongObject(obj)?.let(out::add)
                }
                if (out.isNotEmpty()) return@withContext out
            }
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "ToplistInfoServer.GetDetail topId=$topId failed, falling back", e)
        }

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

            val fastClient = transport.okHttpClient.newBuilder()
                .connectTimeout(3500, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(4500, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            val response = fastClient.newCall(request).execute()
            if (!response.isSuccessful) {
                response.close()
                return@withContext emptyList()
            }
            val body = response.body?.string() ?: return@withContext emptyList()
            val jsonObj = JSONObject(body)
            val songlist = jsonObj.optJSONArray("songlist") ?: return@withContext emptyList()

            val tracks = mutableListOf<Song>()
            for (i in 0 until songlist.length()) {
                val item = songlist.optJSONObject(i) ?: continue
                val data = item.optJSONObject("data") ?: continue
                tracks.add(
                    NewSongTrack(
                        songMid = data.optString("songmid", ""),
                        songName = data.optString("songname", ""),
                        albumMid = jsonParser.extractAlbumMid(data),
                        albumName = data.optString("albumname", ""),
                        singerList = jsonParser.parseSingerList(data.optJSONArray("singer"))
                    ).toDomainModel()
                )
            }
            tracks
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getNewSongs error", e)
            emptyList()
        }
    }

    override suspend fun getPlaylistDetail(dissId: String): List<Song> = withContext(Dispatchers.IO) {
        try {
            val idLong = dissId.toLongOrNull() ?: return@withContext emptyList()
            fetchAllDissSongs(idLong).songs
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getPlaylistDetail error", e)
            emptyList()
        }
    }

    override suspend fun getPlaylistDetailInfo(dissId: String): PlaylistDetailResult = withContext(Dispatchers.IO) {
        try {
            val idLong = dissId.toLongOrNull() ?: return@withContext PlaylistDetailResult("", "", emptyList())
            fetchAllDissSongs(idLong)
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getPlaylistDetailInfo error", e)
            PlaylistDetailResult("", "", emptyList())
        }
    }
}
