package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AlbumArtistRepository
import com.ianmusica.android.domain.AlbumDetail
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistAlbumFilter
import com.ianmusica.android.domain.ArtistDetail
import com.ianmusica.android.domain.ArtistMvPage
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.ArtistWikiFact
import com.ianmusica.android.domain.ArtistWikiSection
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.domain.SingerPlazaPage
import com.ianmusica.android.domain.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 专辑 / 歌手协议（全面升级至 `u.y.qq.com/cgi-bin/musics.fcg` `ag-1` 高速接口 + 旧接口兜底）：
 * - 歌手详情：`music.musichallSinger.SingerInfoInter.GetSingerDetail`（粉丝数、百科、高清写真）+
 *   `musichall.song_list_server.GetSingerSongList`（精确总歌数）+
 *   `music.musichallAlbum.AlbumListServer.GetAlbumList`（精确总专辑数与专辑列表）同包并发拉取；
 * - 歌手歌曲：直连 `GetSingerSongList(order=1 热门 / order=0 最新)` 瞬时分页，带 `VIP`/`HR`/`SQ` 真实标记。
 */
@Singleton
class AlbumArtistProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val jsonParser: QQMusicJsonParser,
    private val musicuClient: MusicuClient = MusicuClient(transport),
) : AlbumArtistRepository {

    companion object {
        private const val TAG = "AlbumArtistProtocol"

        private const val ALBUM_PAGE_SIZE = 30
        private const val HOT_SEARCH_PAGES = 5
        private const val HOT_SEARCH_PAGE_SIZE = 30
        private const val ALBUM_EXPAND_CONCURRENCY = 8
        private const val MAX_ARTIST_SONG_CACHE_ENTRIES = 32
        private val ARTIST_SONG_CACHE_TTL_MS = 15 * 60 * 1000L

        private val CDATA_OPEN_REGEX = Regex("<!\\[CDATA\\[")
        private val CDATA_CLOSE_REGEX = Regex("]]>")
        private val CDATA_ANY_REGEX = Regex("<!\\[CDATA\\[|\\]\\]>")
        private val XML_TAG_REGEX = Regex("<[^>]+>")
        private val TRAILING_SPACE_REGEX = Regex("[ \\t]+\n")
        private val MULTI_NEWLINE_REGEX = Regex("\n{3,}")
        private val XML_FLAGS = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        private val ITEM_TAG_REGEX = Regex("""<item\b[^>]*>(.*?)</item>""", XML_FLAGS)
        private val DESC_TAG_REGEX = Regex("""<desc\b[^>]*>(.*?)</desc>""", XML_FLAGS)
        private val BASIC_TAG_REGEX = Regex("""<basic\b[^>]*>(.*?)</basic>""", XML_FLAGS)
        private val OTHER_TAG_REGEX = Regex("""<other\b[^>]*>(.*?)</other>""", XML_FLAGS)
        private val KEY_TAG_REGEX = Regex("""<key\b[^>]*>(.*?)</key>""", XML_FLAGS)
        private val VALUE_TAG_REGEX = Regex("""<value\b[^>]*>(.*?)</value>""", XML_FLAGS)
    }

    private class ArtistSongCacheEntry(val songs: List<Song>, val builtAt: Long)

    private val artistSongCache = object : LinkedHashMap<String, ArtistSongCacheEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtistSongCacheEntry>?): Boolean =
            size > MAX_ARTIST_SONG_CACHE_ENTRIES
    }
    private val cacheMutex = Mutex()
    private val inFlightArtistSongs = ConcurrentHashMap<String, CompletableDeferred<List<Song>>>()

    private val fastFanClient: OkHttpClient by lazy {
        transport.okHttpClient.newBuilder()
            .connectTimeout(2000, TimeUnit.MILLISECONDS)
            .readTimeout(2500, TimeUnit.MILLISECONDS)
            .build()
    }

    // ---------------------------------------------------------------- album

    override suspend fun getAlbumDetail(albummid: String): AlbumDetail? = withContext(Dispatchers.IO) {
        if (albummid.isEmpty()) return@withContext null
        try {
            val url = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_album_detail_cp.fcg" +
                "?albummid=$albummid&platform=yqq&format=json&newsong=1" +
                "&loginUin=0&hostUin=0&needNewCode=0"
            val json = JSONObject(get(url))
            AlbumArtistJson.parseAlbumDetail(json, albummid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "getAlbumDetail 失败: $albummid", e)
            null
        }
    }

    // --------------------------------------------------------------- artist

    override suspend fun getArtistDetail(singermid: String, name: String): ArtistDetail? =
        withContext(Dispatchers.IO) {
            if (singermid.isEmpty()) return@withContext null
            try {
                // 优先走单包并发 musics.fcg + 实时粉丝数查询（速度极快，含真实粉丝数、总歌数、总专辑数与结构化百科）
                val (musicuDetail, fetchedFans) = coroutineScope {
                    val detailDef = async { runCatching { fetchArtistDetailMusicu(singermid, name) }.getOrNull() }
                    val fansDef = async { runCatching { fetchArtistFanCount(singermid) }.getOrDefault(0L) }
                    detailDef.await() to fansDef.await()
                }
                if (musicuDetail != null) {
                    val finalDesc = if (musicuDetail.desc.isNotBlank()) {
                        musicuDetail.desc
                    } else {
                        fetchArtistDesc(singermid)
                    }
                    val finalFans = maxOf(musicuDetail.fanCount, fetchedFans)
                    val parsedFallbackWiki = if (musicuDetail.wikiSummary.isBlank() && finalDesc.isNotBlank()) {
                        parseStructuredWiki(finalDesc)
                    } else null
                    return@withContext musicuDetail.copy(
                        desc = finalDesc,
                        fanCount = finalFans,
                        wikiSummary = musicuDetail.wikiSummary.ifBlank { parsedFallbackWiki?.summary ?: finalDesc },
                        wikiFacts = musicuDetail.wikiFacts.ifEmpty { parsedFallbackWiki?.facts.orEmpty() },
                        wikiSections = musicuDetail.wikiSections.ifEmpty { parsedFallbackWiki?.sections.orEmpty() },
                    )
                }

                // 兜底：旧版并发接口
                coroutineScope {
                    val albumsDeferred = async { fetchArtistAlbums(singermid, name, order = "time") }
                    val descDeferred = async { fetchArtistDesc(singermid) }
                    val (albums, resolvedName) = albumsDeferred.await()
                    val fallbackDesc = descDeferred.await()
                    val parsed = parseStructuredWiki(fallbackDesc)
                    ArtistDetail(
                        id = singermid,
                        name = resolvedName.ifEmpty { name },
                        coverUrl = AlbumArtistJson.artistArtUrl(singermid),
                        desc = fallbackDesc,
                        albums = albums,
                        fanCount = fetchedFans,
                        totalAlbums = albums.size,
                        wikiSummary = parsed.summary.ifBlank { fallbackDesc },
                        wikiFacts = parsed.facts,
                        wikiSections = parsed.sections,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "getArtistDetail 失败: $singermid", e)
                null
            }
        }

    override suspend fun getArtistSongs(
        singermid: String,
        name: String,
        page: Int,
        limit: Int,
        order: Int,
    ): List<Song> = withContext(Dispatchers.IO) {
        if (singermid.isEmpty()) return@withContext emptyList()
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(1, 100)
        val begin = (safePage - 1) * safeLimit

        // 优先直连官方 GetSingerSongList（支持热门 order=1 与最新 order=0，瞬时分页）
        val directSongs = runCatching {
            fetchArtistSongsMusicu(singermid, begin, safeLimit, order)
        }.getOrDefault(emptyList())
        if (directSongs.isNotEmpty() || safePage > 1) {
            return@withContext directSongs
        }

        // 兜底：仅在首页直连失败时回退旧版全量构建
        val all = getOrBuildArtistSongs(singermid, name)
        if (begin >= all.size) return@withContext emptyList()
        all.subList(begin, minOf(begin + safeLimit, all.size)).toList()
    }

    // ------------------------------------------------------------ musics.fcg

    /**
     * 相似歌手（`music.SimilarSingerSvr.GetSimilarSingerList`）。
     *
     * 歌手页底部推荐用；接口按 singer mid 返回头像与名字，头像取 `singerPic`，
     * 没有时按 mid 拼官方图床地址。
     */
    override suspend fun getSimilarArtists(singermid: String, limit: Int): List<ArtistPreview> =
        withContext(Dispatchers.IO) {
            if (singermid.isEmpty()) return@withContext emptyList()
            runCatching {
                val payload = JSONObject().apply {
                    put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                    put("similar", JSONObject().apply {
                        put("module", "music.SimilarSingerSvr")
                        put("method", "GetSimilarSingerList")
                        put("param", JSONObject().apply {
                            put("singerMid", singermid)
                            put("number", limit.coerceIn(1, 30))
                        })
                    })
                }
                val data = musicuClient.post(payload, MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ_HEAVY)
                    .optJSONObject("similar")?.optJSONObject("data")
                val list = data?.optJSONArray("singerlist") ?: return@runCatching emptyList()
                (0 until list.length()).mapNotNull { index ->
                    val item = list.optJSONObject(index) ?: return@mapNotNull null
                    val mid = item.optString("singerMid")
                    if (mid.isBlank() || mid == singermid) return@mapNotNull null
                    val name = item.optString("singerName").ifBlank {
                        item.optString("singer_name")
                    }
                    if (name.isBlank()) return@mapNotNull null
                    ArtistPreview(
                        id = mid,
                        name = name,
                        coverUrl = QqCoverUrlUtils.upgradeCoverUrl(
                            item.optString("singerPic").ifBlank { item.optString("singer_pic") },
                            500,
                        ).ifBlank { AlbumArtistJson.artistArtUrl(mid) },
                    )
                }.distinctBy { it.id }
            }.onFailure {
                Log.w(TAG, "getSimilarArtists 失败: $singermid", it)
            }.getOrDefault(emptyList())
        }

    /**
     * 歌手 MV 分页列表（`MvService.MvInfoProServer.GetSingerMvList`）。
     * 实测 `order=1` 最热 / `order=0` 最新，响应位于 `mv.data.list[]` + `mv.data.total`。
     */
    override suspend fun getArtistMvs(
        singermid: String,
        artistName: String,
        page: Int,
        limit: Int,
        order: Int,
    ): ArtistMvPage = withContext(Dispatchers.IO) {
        if (singermid.isBlank()) return@withContext ArtistMvPage(emptyList())
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(1, 50)
        val start = (safePage - 1) * safeLimit
        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("mv", JSONObject().apply {
                    put("module", "MvService.MvInfoProServer")
                    put("method", "GetSingerMvList")
                    put("param", JSONObject().apply {
                        put("singermid", singermid)
                        put("order", order)
                        put("count", safeLimit)
                        put("start", start)
                    })
                })
            }
            val root = musicuClient.post(payload, MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
            parseArtistMvsMusicu(root, artistName = artistName, start = start, count = safeLimit)
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "getArtistMvs 失败: $singermid page=$safePage", it)
        }.getOrDefault(ArtistMvPage(emptyList()))
    }

    internal fun parseArtistMvsMusicu(
        root: JSONObject,
        artistName: String = "",
        start: Int = 0,
        count: Int = 20,
    ): ArtistMvPage {
        val data = root.optJSONObject("mv")?.optJSONObject("data")
            ?: root.optJSONObject("data")
            ?: return ArtistMvPage(emptyList())
        val total = data.optInt("total", 0)
        val arr = data.optJSONArray("list")
            ?: data.optJSONArray("mv_list")
            ?: data.optJSONArray("vecMv")
            ?: return ArtistMvPage(emptyList(), total = total, hasMore = false)
        val out = ArrayList<MvPreview>(arr.length())
        val seen = HashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val vid = item.optString("vid", "").ifBlank { item.optString("v_id", "") }.trim()
            val title = item.optString("title", "").ifBlank { item.optString("name", "") }.trim()
            if (vid.isEmpty() || title.isEmpty() || !seen.add(vid)) continue
            val rawCover = item.optString("picurl", "")
                .ifBlank { item.optString("cover_pic", "") }
                .ifBlank { item.optString("pic", "") }
                .trim()
            val coverUrl = if (rawCover.startsWith("http://")) {
                "https://" + rawCover.removePrefix("http://")
            } else rawCover
            val pubEpoch = item.optLong("pubdate", 0L)
            val publishDate = if (pubEpoch > 100_000_000L) {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("GMT+8")
                }.format(java.util.Date(pubEpoch * 1000L))
            } else {
                item.optString("pubdate", "").takeIf { it.contains('-') }.orEmpty()
            }
            out += MvPreview(
                vid = vid,
                title = title,
                artist = artistName,
                coverUrl = coverUrl,
                durationSeconds = item.optInt("duration", 0),
                playCount = item.optLong("playcnt", 0L).takeIf { it > 0L } ?: item.optLong("play_count", 0L),
                publishDate = publishDate,
            )
        }
        val hasMore = when {
            out.isEmpty() -> false
            total > 0 -> start + arr.length() < total
            else -> arr.length() >= count
        }
        return ArtistMvPage(items = out, total = maxOf(total, out.size), hasMore = hasMore)
    }

    /**
     * 发现页歌手广场分类浏览（`music.musichallSinger.SingerList.GetSingerListIndex`）。
     * 支持按地区、性别、流派、首字母分页拉取真实歌手列表。
     */
    override suspend fun getSingerPlazaList(
        area: Int,
        sex: Int,
        genre: Int,
        index: Int,
        page: Int,
        limit: Int,
    ): SingerPlazaPage = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(10, 80)
        val sin = (safePage - 1) * safeLimit
        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("singers", JSONObject().apply {
                    put("module", "music.musichallSinger.SingerList")
                    put("method", "GetSingerListIndex")
                    put("param", JSONObject().apply {
                        put("area", area)
                        put("sex", sex)
                        put("genre", genre)
                        put("index", index)
                        put("sin", sin)
                        put("cur_page", safePage)
                    })
                })
            }
            val root = musicuClient.post(payload, MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
            parseSingerPlazaMusicu(root, sin = sin, limit = safeLimit)
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "getSingerPlazaList 失败 area=$area sex=$sex genre=$genre page=$safePage", it)
        }.getOrDefault(SingerPlazaPage(emptyList()))
    }

    internal fun parseSingerPlazaMusicu(
        root: JSONObject,
        sin: Int = 0,
        limit: Int = 40,
    ): SingerPlazaPage {
        val data = root.optJSONObject("singers")?.optJSONObject("data")
            ?: root.optJSONObject("data")
            ?: return SingerPlazaPage(emptyList())
        val total = data.optInt("total", 0)
        val arr = data.optJSONArray("singerlist")
            ?: data.optJSONArray("hotlist")
            ?: return SingerPlazaPage(emptyList(), total = total, hasMore = false)
        val out = ArrayList<ArtistPreview>(minOf(arr.length(), limit))
        val seen = HashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val mid = item.optString("singer_mid", "")
                .ifBlank { item.optString("singerMid", "") }
                .ifBlank { item.optString("mid", "") }
                .trim()
            val name = item.optString("singer_name", "")
                .ifBlank { item.optString("singerName", "") }
                .ifBlank { item.optString("name", "") }
                .trim()
            if (mid.isEmpty() || name.isEmpty() || !seen.add(mid)) continue
            val rawPic = item.optString("singer_pic", "")
                .ifBlank { item.optString("singerPic", "") }
                .trim()
            val coverUrl = if (rawPic.isNotBlank()) {
                QqCoverUrlUtils.upgradeCoverUrl(rawPic, 500)
            } else {
                AlbumArtistJson.artistArtUrl(mid)
            }
            out += ArtistPreview(
                id = mid,
                name = name,
                coverUrl = coverUrl,
            )
            if (out.size >= limit) break
        }
        val hasMore = when {
            out.isEmpty() -> false
            total > 0 -> sin + out.size < total
            else -> arr.length() >= limit
        }
        return SingerPlazaPage(items = out, total = maxOf(total, out.size), hasMore = hasMore)
    }

    /**
     * 歌手按类型筛选专辑列表（`music.musichallAlbum.AlbumListServer.GetAlbumList`）：
     * `filterType = -1` 全部 / `0` 录音室 / `1` 现场 / `11` EP。
     */
    override suspend fun getArtistAlbums(
        singermid: String,
        artistName: String,
        filterType: Int,
        page: Int,
        limit: Int,
    ): List<AlbumPreview> = withContext(Dispatchers.IO) {
        if (singermid.isBlank()) return@withContext emptyList()
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(1, 100)
        val begin = (safePage - 1) * safeLimit
        runCatching {
            val param = JSONObject().apply {
                put("singerMid", singermid)
                put("order", 0)
                put("begin", begin)
                put("num", safeLimit)
                put("songNumTag", 0)
                put("singerID", 0)
                if (filterType >= 0) {
                    put("types", JSONArray().put(filterType))
                }
            }
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("albums", JSONObject().apply {
                    put("module", "music.musichallAlbum.AlbumListServer")
                    put("method", "GetAlbumList")
                    put("param", param)
                })
            }
            val root = musicuClient.post(payload, MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ)
            parseArtistAlbumsMusicu(root, singermid = singermid, artistName = artistName)
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "getArtistAlbums 失败: $singermid filterType=$filterType", it)
        }.getOrDefault(emptyList())
    }

    internal fun parseArtistAlbumsMusicu(
        root: JSONObject,
        singermid: String,
        artistName: String = "",
    ): List<AlbumPreview> {
        val albumsData = root.optJSONObject("albums")?.optJSONObject("data")
            ?: root.optJSONObject("data")
            ?: return emptyList()
        val albumListArr = albumsData.optJSONArray("albumList") ?: return emptyList()
        val out = ArrayList<AlbumPreview>(albumListArr.length())
        val seen = HashSet<String>(albumListArr.length())
        for (i in 0 until albumListArr.length()) {
            val a = albumListArr.optJSONObject(i) ?: continue
            val mid = a.optString("albumMid", a.optString("albumMID", "")).trim()
            val title = a.optString("albumName", "").trim()
            if (mid.isEmpty() || title.isEmpty() || !seen.add(mid)) continue
            val cover = "https://y.gtimg.cn/music/photo_new/T002R500x500M000$mid.jpg"
            out += AlbumPreview(
                id = mid,
                name = title,
                coverUrl = cover,
                date = a.optString("publishDate", "").trim(),
                artist = artistName,
                artistId = singermid,
                songCount = a.optInt("totalNum", 0),
            )
        }
        return out
    }

    private suspend fun fetchArtistDetailMusicu(singermid: String, fallbackName: String): ArtistDetail? {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
            put("artist", JSONObject().apply {
                put("module", "music.musichallSinger.SingerInfoInter")
                put("method", "GetSingerDetail")
                put("param", JSONObject().apply {
                    put("singer_mids", JSONArray().put(singermid))
                    put("ex_singer", 1)
                    put("wiki_singer", 1)
                    put("group_singer", 0)
                    put("pic", 1)
                    put("photos", 0)
                })
            })
            put("songsMeta", JSONObject().apply {
                put("module", "musichall.song_list_server")
                put("method", "GetSingerSongList")
                put("param", JSONObject().apply {
                    put("singerMid", singermid)
                    put("order", 1)
                    put("begin", 0)
                    put("num", 1)
                })
            })
            put("albums", JSONObject().apply {
                put("module", "music.musichallAlbum.AlbumListServer")
                put("method", "GetAlbumList")
                put("param", JSONObject().apply {
                    put("singerMid", singermid)
                    put("order", 0)
                    put("begin", 0)
                    put("num", 60)
                    put("songNumTag", 0)
                    put("singerID", 0)
                })
            })
        }
        val root = musicuClient.post(payload, MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ_HEAVY)
        return parseArtistDetailMusicu(root, singermid, fallbackName)
    }

    internal fun parseArtistDetailMusicu(
        root: JSONObject,
        singermid: String,
        fallbackName: String,
    ): ArtistDetail? {
        val artistData = root.optJSONObject("artist")?.optJSONObject("data")
        val singerItem = artistData?.optJSONArray("singer_list")?.optJSONObject(0)
        val basicInfo = singerItem?.optJSONObject("basic_info")
        val exInfo = singerItem?.optJSONObject("ex_info")
        val picObj = singerItem?.optJSONObject("pic")

        val resolvedName = basicInfo?.optString("name", "").orEmpty()
            .ifBlank { fallbackName }
        val rawPic = picObj?.optString("pic", "").orEmpty()
        val highResPic = QqCoverUrlUtils.upgradeCoverUrl(rawPic, 800)
            .ifBlank { QqCoverUrlUtils.artistArtUrl(singermid, 800) }

        val fanCount = maxOf(
            exInfo?.optLong("fans", 0L) ?: 0L,
            exInfo?.optLong("fan_num", 0L) ?: 0L,
            basicInfo?.optLong("fans", 0L) ?: 0L,
            singerItem?.optLong("fans", 0L) ?: 0L,
        )
        val desc = exInfo?.optString("desc", "").orEmpty().trim()
        val foreignName = sanitizeArtistMetaText(exInfo?.optString("foreign_name", "").orEmpty())
        val rawCountry = sanitizeArtistMetaText(
            exInfo?.optString("country", "").orEmpty()
                .ifBlank { exInfo?.optString("area", "").orEmpty() },
        )
        val birthday = sanitizeArtistMetaText(exInfo?.optString("birthday", "").orEmpty())
        val wikiRaw = exInfo?.optString("wiki", "").orEmpty()
            .ifBlank { singerItem?.optString("wiki", "").orEmpty() }.trim()
        val parsedWiki = parseStructuredWiki(wikiRaw)
        val country = rawCountry.ifBlank {
            parsedWiki.facts.firstOrNull {
                it.label.contains("国籍") || it.label.contains("地区") || it.label.contains("出生地")
            }?.value.orEmpty()
        }
        val mergedFacts = buildList {
            val seenLabels = HashSet<String>()
            fun push(label: String, value: String) {
                val cleanVal = sanitizeArtistMetaText(value)
                if (label.isNotBlank() && cleanVal.isNotBlank() && seenLabels.add(label)) {
                    add(ArtistWikiFact(label, cleanVal))
                }
            }
            if (foreignName.isNotBlank() && !foreignName.equals(resolvedName, ignoreCase = true)) {
                push("外文名", foreignName)
            }
            if (country.isNotBlank()) push("国籍/地区", country)
            if (birthday.isNotBlank()) push("出生日期", birthday)
            parsedWiki.facts.forEach { fact ->
                val normalized = fact.label.trim()
                val alreadyCovered = (normalized == "外文名" && "外文名" in seenLabels) ||
                    (normalized == "国籍" && "国籍/地区" in seenLabels) ||
                    ((normalized == "生日" || normalized == "出生日期") && "出生日期" in seenLabels)
                if (!alreadyCovered) push(normalized, fact.value)
            }
        }
        val wikiSummary = parsedWiki.summary.ifBlank { desc }

        val totalSongs = root.optJSONObject("songsMeta")
            ?.optJSONObject("data")
            ?.optInt("totalNum", 0) ?: 0

        val albumsData = root.optJSONObject("albums")?.optJSONObject("data")
        val totalAlbums = albumsData?.optInt("total", 0) ?: 0
        val albumListArr = albumsData?.optJSONArray("albumList")
        val albums = mutableListOf<AlbumPreview>()
        if (albumListArr != null) {
            for (i in 0 until albumListArr.length()) {
                val a = albumListArr.optJSONObject(i) ?: continue
                val mid = a.optString("albumMid", a.optString("albumMID", "")).trim()
                val title = a.optString("albumName", "").trim()
                if (mid.isEmpty() || title.isEmpty()) continue
                val cover = "https://y.gtimg.cn/music/photo_new/T002R500x500M000$mid.jpg"
                albums.add(
                    AlbumPreview(
                        id = mid,
                        name = title,
                        coverUrl = cover,
                        date = a.optString("publishDate", "").trim(),
                        artist = resolvedName,
                        artistId = singermid,
                        songCount = a.optInt("totalNum", 0),
                    )
                )
            }
        }

        if (singerItem == null && albums.isEmpty() && totalSongs == 0) return null

        return ArtistDetail(
            id = singermid,
            name = resolvedName.ifBlank { singermid },
            coverUrl = highResPic,
            desc = desc,
            albums = albums,
            fanCount = fanCount,
            totalSongs = totalSongs,
            totalAlbums = maxOf(totalAlbums, albums.size),
            foreignName = foreignName,
            country = country,
            birthday = birthday,
            wikiSummary = wikiSummary,
            wikiFacts = mergedFacts,
            wikiSections = parsedWiki.sections,
        )
    }

    private suspend fun fetchArtistSongsMusicu(
        singermid: String,
        begin: Int,
        limit: Int,
        order: Int,
    ): List<Song> {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
            put("songs", JSONObject().apply {
                put("module", "musichall.song_list_server")
                put("method", "GetSingerSongList")
                put("param", JSONObject().apply {
                    put("singerMid", singermid)
                    put("order", order)
                    put("begin", begin)
                    put("num", limit)
                })
            })
        }
        val root = musicuClient.post(payload, MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ_HEAVY)
        return parseArtistSongsMusicu(root)
    }

    internal fun parseArtistSongsMusicu(root: JSONObject): List<Song> {
        val arr = root.optJSONObject("songs")
            ?.optJSONObject("data")
            ?.optJSONArray("songList")
            ?: return emptyList()
        val out = mutableListOf<Song>()
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val wrapper = arr.optJSONObject(i) ?: continue
            val info = wrapper.optJSONObject("songInfo") ?: wrapper
            val base = jsonParser.parseSongObject(info) ?: continue
            if (!seen.add(base.id)) continue
            val pay = info.optJSONObject("pay")
            val isVip = (pay?.optInt("pay_play", 0) ?: 0) == 1
            val file = info.optJSONObject("file")
            val qualityBadge = when {
                (file?.optLong("size_hires", 0L) ?: 0L) > 0L -> "HR"
                (file?.optLong("size_flac", 0L) ?: 0L) > 0L -> "SQ"
                else -> ""
            }
            val interval = info.optInt("interval", base.interval)
            out.add(base.copy(interval = interval, isVip = isVip, qualityBadge = qualityBadge))
        }
        return out
    }

    internal data class ParsedArtistWiki(
        val summary: String,
        val facts: List<ArtistWikiFact>,
        val sections: List<ArtistWikiSection>,
    )

    /** 过滤 QQ 音乐 `ex_info.area` 返回的纯数字枚举（如 `"0"`）及占位符。 */
    internal fun sanitizeArtistMetaText(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return ""
        if (cleaned.all { it.isDigit() }) return ""
        if (cleaned.equals("null", ignoreCase = true) || cleaned == "未知" || cleaned == "-") return ""
        return cleaned
    }

    /**
     * 解析 QQ 音乐歌手百科 XML/文本（`<info><desc>...<basic><item><key>...<value>...` 与 `<other>`），
     * 抽取结构化档案条目、长段落章节与纯净简介。
     */
    internal fun parseStructuredWiki(raw: String): ParsedArtistWiki {
        if (raw.isBlank()) return ParsedArtistWiki("", emptyList(), emptyList())
        val unescaped = raw
            .replace(CDATA_OPEN_REGEX, "")
            .replace(CDATA_CLOSE_REGEX, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")

        fun extractTag(source: String, regex: Regex): String =
            regex.find(source)?.groupValues?.get(1)?.trim().orEmpty()

        fun extractItems(block: String): List<Pair<String, String>> {
            if (block.isBlank()) return emptyList()
            return ITEM_TAG_REGEX.findAll(block).mapNotNull { m ->
                val inner = m.groupValues[1]
                val key = cleanWikiText(extractTag(inner, KEY_TAG_REGEX))
                val value = cleanWikiText(extractTag(inner, VALUE_TAG_REGEX))
                if (key.isNotBlank() && value.isNotBlank()) key to value else null
            }.toList()
        }

        val descTag = cleanWikiText(extractTag(unescaped, DESC_TAG_REGEX))
        val basicItems = extractItems(extractTag(unescaped, BASIC_TAG_REGEX))
            .map { (k, v) -> ArtistWikiFact(k, v) }
            .filter { sanitizeArtistMetaText(it.value).isNotBlank() }
        val otherItems = extractItems(extractTag(unescaped, OTHER_TAG_REGEX))
            .map { (k, v) -> ArtistWikiSection(k, v) }
            .filter { it.content.isNotBlank() }

        val summary = when {
            descTag.isNotBlank() -> descTag
            basicItems.isEmpty() && otherItems.isEmpty() -> cleanWikiText(unescaped)
            else -> ""
        }
        return ParsedArtistWiki(summary = summary, facts = basicItems, sections = otherItems)
    }

    /** 公共快捷接口拉取歌手真实粉丝数（`fcg_order_singer_getnum.fcg`，匿名可调、2.5s 超时保护）。 */
    private fun fetchArtistFanCount(singermid: String): Long {
        val url = "https://c.y.qq.com/rsc/fcgi-bin/fcg_order_singer_getnum.fcg" +
            "?singermid=$singermid&format=json&inCharset=utf-8&outCharset=utf-8&notice=0&platform=yqq.json"
        val req = Request.Builder()
            .url(url)
            .header("Referer", "https://y.qq.com/")
            .build()
        return fastFanClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use 0L
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return@use 0L
            val json = JSONObject(body)
            maxOf(json.optLong("num", 0L), json.optLong("fans", 0L))
        }
    }

    private fun cleanWikiText(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(CDATA_ANY_REGEX, "")
            .replace(XML_TAG_REGEX, "\n")
            .replace(TRAILING_SPACE_REGEX, "\n")
            .replace(MULTI_NEWLINE_REGEX, "\n\n")
            .trim()
    }

    // ------------------------------------------------------------ legacy fallbacks

    private suspend fun getOrBuildArtistSongs(singermid: String, name: String): List<Song> {
        val key = "tencent:$singermid"
        val now = System.currentTimeMillis()
        cacheMutex.withLock {
            val cached = artistSongCache[key]
            if (cached != null && now - cached.builtAt < ARTIST_SONG_CACHE_TTL_MS) {
                return cached.songs
            }
        }
        val newDeferred = CompletableDeferred<List<Song>>()
        val existing = inFlightArtistSongs.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return existing.await()
        }
        return try {
            val songs = buildArtistSongs(singermid, name)
            cacheMutex.withLock {
                artistSongCache[key] = ArtistSongCacheEntry(songs, System.currentTimeMillis())
            }
            newDeferred.complete(songs)
            songs
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightArtistSongs.remove(key, newDeferred)
        }
    }

    private suspend fun buildArtistSongs(singermid: String, name: String): List<Song> {
        val (albums, resolvedName) = fetchArtistAlbums(singermid, name, order = "listen")

        val songs = mutableListOf<Song>()
        val seen = mutableSetOf<String>()

        if (resolvedName.isNotEmpty()) {
            for (p in 1..HOT_SEARCH_PAGES) {
                val page = try {
                    val url = "https://c.y.qq.com/soso/fcgi-bin/search_for_qq_cp" +
                        "?p=$p&n=$HOT_SEARCH_PAGE_SIZE&w=${encodeUrl(resolvedName)}&format=json"
                    AlbumArtistJson.parseSearchSongsBySinger(JSONObject(get(url)), singermid)
                } catch (e: Exception) {
                    Log.w(TAG, "热门搜索第 $p 页失败（忽略）", e)
                    break
                }
                if (page.isEmpty()) break
                page.forEach { if (seen.add(it.id)) songs.add(it) }
            }
        }

        val albumMids = albums.map { it.id }.filter { it.isNotEmpty() }
        val expanded = coroutineScope {
            albumMids.chunked(ALBUM_EXPAND_CONCURRENCY).flatMap { chunk ->
                chunk.map { mid ->
                    async { fetchAlbumSongs(mid) }
                }.awaitAll().flatten()
            }
        }
        expanded.forEach { if (seen.add(it.id)) songs.add(it) }

        return songs
    }

    private suspend fun fetchAlbumSongs(albummid: String): List<Song> = try {
        val url = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_album_detail_cp.fcg" +
            "?albummid=$albummid&platform=yqq&format=json&newsong=1" +
            "&loginUin=0&hostUin=0&needNewCode=0"
        val json = JSONObject(get(url))
        AlbumArtistJson.parseAlbumSongs(json.optJSONObject("data") ?: JSONObject())
    } catch (e: Exception) {
        Log.w(TAG, "专辑详情获取失败（忽略）: $albummid", e)
        emptyList()
    }

    /**
     * 歌手专辑列表：走 ag-1 签名主通道 `music.musichallAlbum.AlbumListServer.GetAlbumList`，
     * 按服务端 `data.total` 分页拉到空页为止。
     *
     * 旧实现走 `c.y.qq.com/v8/fcg-bin/fcg_v8_singer_album.fcg` 且写死 `ALBUM_PAGE_MAX = 10`，
     * 会**静默截断**在 300 张（周杰伦这类歌手远超此数）；同时那条通道没有超时，
     * 与 SOP「`c.y.qq.com` 仅作 ≤4.5s 兜底」相悖，故整体迁移到与 [fetchArtistDetailMusicu] 同源的主通道。
     */
    private suspend fun fetchArtistAlbums(
        singermid: String,
        fallbackName: String,
        order: String,
    ): Pair<List<AlbumPreview>, String> {
        val albums = mutableListOf<AlbumPreview>()
        var resolvedName = fallbackName
        val seen = HashSet<String>()
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("albums", JSONObject().apply {
                    put("module", "music.musichallAlbum.AlbumListServer")
                    put("method", "GetAlbumList")
                    put("param", JSONObject().apply {
                        put("singerMid", singermid)
                        put("order", if (order == "time") 1 else 0)
                        put("begin", 0)
                        put("num", ALBUM_PAGE_SIZE)
                        put("songNumTag", 0)
                        put("singerID", 0)
                    })
                })
            }
            var begin = 0
            // 防御：服务端总数异常时最多拉 2000 页（6 万张专辑），避免死循环
            val maxPages = 2000
            var pages = 0
            while (pages < maxPages) {
                payload.optJSONObject("albums")?.optJSONObject("param")?.put("begin", begin)
                val data = musicuClient.post(payload, MusicuClient.Channel.SIGNED, MusicuClient.TimeoutTier.READ_HEAVY)
                    .optJSONObject("albums")?.optJSONObject("data") ?: break
                val listArr = data.optJSONArray("albumList") ?: break
                if (listArr.length() == 0) break

                var added = 0
                for (i in 0 until listArr.length()) {
                    val a = listArr.optJSONObject(i) ?: continue
                    val mid = a.optString("albumMid", a.optString("albumMID", "")).trim()
                    val title = a.optString("albumName", "").trim()
                    if (mid.isEmpty() || title.isEmpty()) continue
                    if (!seen.add(mid)) continue
                    albums.add(
                        AlbumPreview(
                            id = mid,
                            name = title,
                            coverUrl = "https://y.gtimg.cn/music/photo_new/T002R500x500M000$mid.jpg",
                            date = a.optString("publishDate", "").trim(),
                            artist = resolvedName,
                            artistId = singermid,
                            songCount = a.optInt("totalNum", 0),
                        ),
                    )
                    added++
                }
                val totalNum = data.optInt("total", 0)
                begin += listArr.length()
                pages++
                if (added == 0 || listArr.length() < ALBUM_PAGE_SIZE) break
                if (totalNum > 0 && begin >= totalNum) break
            }
        } catch (e: Exception) {
            Log.w(TAG, "专辑列表获取失败（忽略）", e)
        }
        return albums to resolvedName
    }

    private suspend fun fetchArtistDesc(singermid: String): String = try {
        val url = "https://c.y.qq.com/splcloud/fcgi-bin/fcg_get_singer_desc.fcg" +
            "?singermid=$singermid&format=json&utf8=1"
        AlbumArtistJson.parseArtistDesc(JSONObject(get(url)))
    } catch (e: Exception) {
        Log.w(TAG, "歌手简介获取失败（忽略）", e)
        ""
    }

    private fun get(url: String): String {
        val request = okhttp3.Request.Builder().url(url).build()
        transport.okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return ""
            return response.body?.string().orEmpty()
        }
    }

    private fun encodeUrl(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")
}
