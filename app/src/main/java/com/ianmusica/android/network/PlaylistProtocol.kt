package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.DiscoverCategory
import com.ianmusica.android.domain.HomeFeedCard
import com.ianmusica.android.domain.PlaylistDetailResult
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.RadarPageResult
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.ToplistGroup
import com.ianmusica.android.domain.ToplistPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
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

    private val fastClient: OkHttpClient by lazy {
        transport.okHttpClient.newBuilder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(4500, TimeUnit.MILLISECONDS)
            .build()
    }

    private companion object {
        const val RECOMMEND_PLAYLIST_LIMIT = Int.MAX_VALUE
        val PLAYLIST_ID_REGEX = Regex("""[?&/](?:id=|playlist/)(\d+)""")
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
            val urlId = PLAYLIST_ID_REGEX.find(url)?.groupValues?.get(1)

            var tid = directId ?: urlId
            if (tid == null && (url.contains("c.y.qq.com") || url.contains("i.y.qq.com"))) {
                val req = okhttp3.Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    .build()
                val redirectedUrl = transport.okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.request.url.toString() else ""
                }
                tid = PLAYLIST_ID_REGEX.find(redirectedUrl)?.groupValues?.get(1)
            }

            val dissId = tid?.toLongOrNull() ?: return@withContext null
            val detail = fetchAllDissSongs(dissId)
            if (detail.songs.isEmpty()) null else Pair(detail.name, detail.songs)
        } catch (e: CancellationException) {
            throw e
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

    /**
     * 真实个性化首页推荐流（`music.recommend.RecommendFeed.get_recommend_feed`）：
     * 优先走 Android 通道（`ct=11`）并按 `direction=1 / page+1 / s_num / v_cache` 支持翻页续拉，
     * 完整提取官方楼层中的精选歌单/主题场景卡片供顶部 Hero 与推荐歌单使用。
     */
    override suspend fun getHomeRecommendFeed(maxPages: Int): List<HomeFeedCard> = withContext(Dispatchers.IO) {
        val pages = maxPages.coerceIn(1, 3)
        val androidCards = fetchRecommendFeedPages(useAndroidComm = true, maxPages = pages)
        if (androidCards.isNotEmpty()) return@withContext androidCards
        fetchRecommendFeedPages(useAndroidComm = false, maxPages = 1)
    }

    private suspend fun fetchRecommendFeedPages(
        useAndroidComm: Boolean,
        maxPages: Int,
    ): List<HomeFeedCard> {
        val seenCardIds = LinkedHashSet<String>()
        val seenShelfIds = LinkedHashSet<String>()
        val cardsOut = ArrayList<HomeFeedCard>()
        var sNum = 0

        for (page in 1..maxPages) {
            val dataJson = JSONObject().apply {
                put("comm", if (useAndroidComm) jsonParser.buildAndroidCommJson() else jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.recommend.RecommendFeed")
                    put("method", "get_recommend_feed")
                    put("param", JSONObject().apply {
                        put("direction", if (page == 1) 0 else 1)
                        put("page", page)
                        put("s_num", sNum)
                        put("v_cache", JSONArray().apply { seenShelfIds.forEach { put(it) } })
                    })
                })
            }
            val jsonObj = try {
                postMusicu(dataJson)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("PlaylistProtocol", "getHomeRecommendFeed page=$page android=$useAndroidComm failed", e)
                break
            }
            val reqData = jsonObj.optJSONObject("req_1")?.optJSONObject("data") ?: break
            val shelves = reqData.optJSONArray("v_shelf") ?: break
            if (shelves.length() == 0) break

            sNum += shelves.length()
            var addedThisPage = 0
            for (i in 0 until shelves.length()) {
                val shelf = shelves.optJSONObject(i) ?: continue
                val shelfId = shelf.optString("id", "").ifBlank { shelf.optInt("id", 0).takeIf { it > 0 }?.toString().orEmpty() }
                if (shelfId.isNotEmpty()) seenShelfIds += shelfId
                val shelfTitle = shelf.optString("title_content", "").trim()
                val niches = shelf.optJSONArray("v_niche") ?: continue
                for (j in 0 until niches.length()) {
                    val niche = niches.optJSONObject(j) ?: continue
                    val nicheTitle = niche.optString("title_content", "").trim()
                    val cards = niche.optJSONArray("v_card") ?: continue
                    for (k in 0 until cards.length()) {
                        val card = cards.optJSONObject(k) ?: continue
                        val cardType = card.optInt("type", -1)
                        val jumpType = card.optInt("jumptype", -1)
                        // 仅接收可稳定跳转到歌单详情的歌单/场景精选卡（type=500 或 jumptype=10014）
                        if (cardType != 500 && jumpType != 10014) continue
                        val dissId = card.optString("id", "").trim()
                            .takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: continue
                        val title = card.optString("title", "").trim()
                        if (title.isEmpty()) continue
                        val rawCover = card.optString("cover", "").ifEmpty { card.optString("pic", "") }
                            .replace("http://", "https://")
                        if (rawCover.isEmpty()) continue
                        if (!seenCardIds.add(dissId)) continue

                        val cover = QqCoverUrlUtils.upgradeCoverUrl(rawCover, 800)
                        val misc = card.optJSONObject("miscellany")
                        val rcmdLabel = misc?.optString("rcmdtemplate", "").orEmpty().trim()
                        val subTitle = card.optString("sub_title", "").trim()
                            .ifEmpty { rcmdLabel }
                            .ifEmpty { nicheTitle }
                        val badge = rcmdLabel.ifEmpty { shelfTitle }.take(12)
                        cardsOut.add(
                            HomeFeedCard(
                                id = "feed_$dissId",
                                title = title,
                                subtitle = subTitle,
                                badge = badge,
                                coverUrl = cover,
                                playlistId = dissId,
                                playCount = card.optLong("cnt", 0L),
                                shelfTitle = shelfTitle,
                            ),
                        )
                        addedThisPage++
                    }
                }
            }
            if (cardsOut.size >= 18 || addedThisPage == 0) break
        }
        return cardsOut
    }

    /** 个性化首页推荐流歌单（复用 Android 通道分页 RecommendFeed）。 */
    private suspend fun fetchRecommendFeedPlaylists(): List<PlaylistPreview> =
        getHomeRecommendFeed(maxPages = 2).map { card ->
            PlaylistPreview(
                id = card.playlistId,
                title = card.title,
                coverUrl = card.coverUrl,
                playCount = card.playCount,
            )
        }

    /** 独立「编辑严选」真实歌单源：歌单广场第 2 页偏移 + 官方精选标签补齐，与推荐歌单互不切片复用。 */
    override suspend fun getEditorPickPlaylists(limit: Int): List<PlaylistPreview> = withContext(Dispatchers.IO) {
        val target = limit.coerceIn(10, 30)
        val (page2, officialTag) = coroutineScope {
            val a = async { safePlaylists("EditorSquareP2") { fetchPlaylistSquareFeed(from = 30, size = target) } }
            val b = async { safePlaylists("EditorOfficialTag") { fetchPlaylistSquareByTag(3317, target) } }
            Pair(a.await(), b.await())
        }
        val merged = (page2 + officialTag).distinctBy { it.id }
        if (merged.size >= 10) return@withContext merged.take(target)
        val classicTag = safePlaylists("EditorClassicTag") { fetchPlaylistSquareByTag(71, target) }
        (merged + classicTag).distinctBy { it.id }.take(target)
    }

    /** 歌单广场官方推荐流（music.playlist.PlaylistSquare.GetRecommendFeed）。 */
    private suspend fun fetchPlaylistSquareFeed(from: Int = 0, size: Int = 30): List<PlaylistPreview> {
        val dataJson = JSONObject().apply {
            put("comm", jsonParser.buildCommJson())
            put("req_1", JSONObject().apply {
                put("module", "music.playlist.PlaylistSquare")
                put("method", "GetRecommendFeed")
                put("param", JSONObject().apply {
                    put("From", from)
                    put("Size", size)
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

        val body = fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            response.body?.string() ?: return emptyList()
        }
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

    /**
     * 真实个性化「猜你喜欢 / 私人漫游电台」（`music.radioProxy.MbTrackRadioSvr.get_radio_track`, id=99）。
     * 统一使用 Android 通道（`ct=11`）：对照 `QQMusicApi` 实测，Android 通道匿名与登录态均可用；
     * 若单次下发条数少于目标数（常见 5~10 首/批），自动带入已获 `song_ids` 补拉最多 3 轮凑足 30 首。
     */
    override suspend fun getGuessYouLikeSongs(count: Int): List<Song> = withContext(Dispatchers.IO) {
        val target = count.coerceIn(5, 30)
        val collected = LinkedHashMap<String, Song>()
        val seenNumericIds = LinkedHashSet<Long>()
        val maxRounds = 4
        try {
            for (round in 0 until maxRounds) {
                val remaining = (target - collected.size).coerceAtLeast(5)
                val dataJson = JSONObject().apply {
                    put("comm", jsonParser.buildAndroidCommJson())
                    put("req_1", JSONObject().apply {
                        put("module", "music.radioProxy.MbTrackRadioSvr")
                        put("method", "get_radio_track")
                        put("param", JSONObject().apply {
                            put("id", 99)
                            put("num", remaining.coerceIn(5, 30))
                            put("from", 0)
                            put("scene", 0)
                            put("song_ids", JSONArray().apply { seenNumericIds.take(30).forEach { put(it) } })
                        })
                    })
                }
                val root = postMusicu(dataJson)
                val data = root.optJSONObject("req_1")?.optJSONObject("data")
                val tracks = data?.optJSONArray("tracks") ?: data?.optJSONArray("songlist")
                if (tracks == null || tracks.length() == 0) break
                var added = 0
                for (i in 0 until tracks.length()) {
                    val obj = tracks.optJSONObject(i) ?: continue
                    val numericId = obj.optLong("id", 0L)
                    if (numericId > 0L) seenNumericIds += numericId
                    val song = jsonParser.parseSongObject(obj) ?: continue
                    if (song.id.isNotBlank() && collected.putIfAbsent(song.id, song) == null) {
                        added++
                    }
                }
                if (collected.size >= target || added == 0) break
            }
            if (collected.isNotEmpty()) return@withContext collected.values.take(target)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getGuessYouLikeSongs error", e)
        }
        // 电台通道受限时回退真实私人雷达第 2 页
        getRadarSongs(page = 2)
    }

    /** 真实「私人雷达」推荐曲目（兼容既有单页签名，内部委托带 `HasMore` 的 Android 分页实现）。 */
    override suspend fun getRadarSongs(page: Int): List<Song> =
        getRadarSongsPage(page = page).songs

    /**
     * 真实「私人雷达」分页接口（`music.recommend.TrackRelationServer.GetRadarSong`）：
     * 使用 Android 通道（`ct=11`）并透传用户红心/常听数字 `songId` 种子与服务端 `HasMore` 标记。
     */
    override suspend fun getRadarSongsPage(
        page: Int,
        favSongIds: List<Long>,
        entranceSongIds: List<Long>,
    ): RadarPageResult = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", jsonParser.buildAndroidCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.recommend.TrackRelationServer")
                    put("method", "GetRadarSong")
                    put("param", JSONObject().apply {
                        put("Page", page)
                        put("ReqType", 0)
                        put("FavSongs", JSONArray().apply { favSongIds.take(20).forEach { put(it) } })
                        put("EntranceSongs", JSONArray().apply { entranceSongIds.take(20).forEach { put(it) } })
                    })
                })
            }
            val root = postMusicu(dataJson)
            val data = root.optJSONObject("req_1")?.optJSONObject("data")
                ?: return@withContext RadarPageResult(emptyList(), hasMore = false)
            val tracks = data.optJSONArray("VecSongs")
                ?: data.optJSONArray("Tracks")
                ?: data.optJSONArray("tracks")
                ?: return@withContext RadarPageResult(emptyList(), hasMore = false)
            val result = mutableListOf<Song>()
            for (i in 0 until tracks.length()) {
                val item = tracks.optJSONObject(i) ?: continue
                val trackObj = item.optJSONObject("Track") ?: item.optJSONObject("track") ?: item
                jsonParser.parseSongObject(trackObj)?.let(result::add)
            }
            val hasMore = data.optBoolean("HasMore", false) || data.optInt("HasMore", 0) == 1
            RadarPageResult(songs = result, hasMore = hasMore)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getRadarSongsPage page=$page error", e)
            RadarPageResult(emptyList(), hasMore = false)
        }
    }

    override fun getCachedSongNumericIds(songmids: List<String>, maxCount: Int): List<Long> {
        if (songmids.isEmpty() || maxCount <= 0) return emptyList()
        val out = LinkedHashSet<Long>(minOf(songmids.size, maxCount))
        for (mid in songmids) {
            val id = jsonParser.getCachedSongId(mid)
            if (id != null && id > 0) {
                out += id.toLong()
                if (out.size >= maxCount) break
            }
        }
        return out.toList()
    }

    /** 真实「新碟上架」（newalbum.NewAlbumServer.get_new_album_info）。 */
    override suspend fun getRealNewAlbums(limit: Int): List<AlbumPreview> =
        getRealNewAlbumsByArea(area = 1, limit = limit)

    /** 按地区拉取真实「新碟上架」（1=内地, 2=港台, 3=欧美, 4=韩国, 5=日本）。 */
    override suspend fun getRealNewAlbumsByArea(area: Int, limit: Int): List<AlbumPreview> =
        withContext(Dispatchers.IO) {
            try {
                val dataJson = JSONObject().apply {
                    put("comm", jsonParser.buildCommJson())
                    put("req_1", JSONObject().apply {
                        put("module", "newalbum.NewAlbumServer")
                        put("method", "get_new_album_info")
                        put("param", JSONObject().apply {
                            put("area", area.coerceIn(1, 5))
                            put("start", 0)
                            put("sin", 0)
                            put("num", limit.coerceIn(6, 30))
                        })
                    })
                }
                val root = postMusicu(dataJson)
                parseNewAlbums(root)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("PlaylistProtocol", "getRealNewAlbumsByArea area=$area error", e)
                emptyList()
            }
        }

    internal fun parseNewAlbums(root: JSONObject): List<AlbumPreview> {
        val albums = root.optJSONObject("req_1")
            ?.optJSONObject("data")
            ?.optJSONArray("albums")
            ?: root.optJSONObject("data")?.optJSONArray("albums")
            ?: return emptyList()
        val out = ArrayList<AlbumPreview>(albums.length())
        val seen = HashSet<String>(albums.length())
        for (i in 0 until albums.length()) {
            val alb = albums.optJSONObject(i) ?: continue
            val mid = alb.optString("mid", "").trim()
            val name = alb.optString("name", "").trim()
            if (mid.isBlank() || name.isBlank() || !seen.add(mid)) continue
            val artist = jsonParser.parseSingerNames(alb.optJSONArray("singers"))
                .ifEmpty { jsonParser.parseSingerNames(alb.optJSONArray("singer")) }
            out.add(
                AlbumPreview(
                    id = mid,
                    name = name,
                    artist = artist,
                    coverUrl = "https://y.gtimg.cn/music/photo_new/T002R500x500M000$mid.jpg",
                    date = alb.optString("release_time", "").trim(),
                )
            )
        }
        return out
    }

    /** 真实「最新推荐新歌」（newsong.NewSongServer.get_new_song_info：1=内地, 2=欧美, 3=日本, 4=韩国, 5=最新, 6=港台）。 */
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("PlaylistProtocol", "getRealNewSongs type=$type error", e)
            emptyList()
        }
    }

    /**
     * 纯华语新歌：并行拉取 `type=1`（内地）与 `type=6`（港台）并交错去重合并。
     * 避免使用 `type=5`（全语种最新）导致「华语新歌」混入欧美/日韩歌曲。
     */
    override suspend fun getChineseNewSongs(): List<Song> = withContext(Dispatchers.IO) {
        val (mainland, hktw) = coroutineScope {
            val a = async { getRealNewSongs(1) }
            val b = async { getRealNewSongs(6) }
            Pair(a.await(), b.await())
        }
        if (mainland.isEmpty()) return@withContext hktw
        if (hktw.isEmpty()) return@withContext mainland
        val merged = LinkedHashMap<String, Song>(mainland.size + hktw.size)
        val maxLen = maxOf(mainland.size, hktw.size)
        for (i in 0 until maxLen) {
            mainland.getOrNull(i)?.takeIf { it.id.isNotBlank() }?.let { merged.putIfAbsent(it.id, it) }
            hktw.getOrNull(i)?.takeIf { it.id.isNotBlank() }?.let { merged.putIfAbsent(it.id, it) }
        }
        merged.values.toList()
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

    override suspend fun getToplist(): List<ToplistPreview> =
        getToplistGroups().flatMap { it.toplists }

    override suspend fun getToplistGroups(): List<ToplistGroup> = withContext(Dispatchers.IO) {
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
            parseToplistGroups(jsonObj)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getToplistGroups error", e)
            emptyList()
        }
    }

    internal fun parseToplistGroups(jsonObj: JSONObject): List<ToplistGroup> {
        val reqData = jsonObj.optJSONObject("req_1")?.optJSONObject("data")
            ?: jsonObj.optJSONObject("data")
            ?: return emptyList()
        val groups = reqData.optJSONArray("group") ?: return emptyList()
        val result = ArrayList<ToplistGroup>(groups.length())
        for (i in 0 until groups.length()) {
            val group = groups.optJSONObject(i) ?: continue
            val groupName = group.optString("groupName", "").trim()
            val toplists = group.optJSONArray("toplist") ?: continue
            val items = ArrayList<ToplistPreview>(toplists.length())
            for (j in 0 until toplists.length()) {
                val tl = toplists.optJSONObject(j) ?: continue
                val topId = tl.optInt("topId", 0)
                val title = tl.optString("title", "").trim()
                if (topId <= 0 || title.isEmpty()) continue
                val songList = mutableListOf<ToplistSong>()
                val songs = tl.optJSONArray("song")
                if (songs != null) {
                    for (k in 0 until minOf(songs.length(), 3)) {
                        val s = songs.optJSONObject(k) ?: continue
                        songList.add(
                            ToplistSong(
                                songName = s.optString("title", ""),
                                singerName = s.optString("singerName", ""),
                            )
                        )
                    }
                }
                val pic = tl.optString("mbFrontPicUrl", tl.optString("frontPicUrl", ""))
                    .replace("http://", "https://")
                items.add(
                    ToplistItem(
                        topId = topId,
                        topName = title,
                        frontPicUrl = pic,
                        songList = songList,
                    ).toDomainModel().copy(
                        listenCount = tl.optLong("listenNum", 0L),
                    )
                )
            }
            if (items.isNotEmpty()) {
                result += ToplistGroup(
                    groupName = groupName.ifBlank { "排行榜" },
                    toplists = items,
                )
            }
        }
        return result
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

            val body = fastClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                response.body?.string() ?: return@withContext emptyList()
            }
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("PlaylistProtocol", "getNewSongs error", e)
            emptyList()
        }
    }

    override suspend fun getPlaylistDetail(dissId: String): List<Song> = withContext(Dispatchers.IO) {
        try {
            val idLong = dissId.toLongOrNull() ?: return@withContext emptyList()
            fetchAllDissSongs(idLong).songs
        } catch (e: CancellationException) {
            throw e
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
