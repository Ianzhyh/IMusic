package com.example.ianmusic.network

import android.util.Log
import com.example.ianmusic.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RetrofitClient @Inject constructor(
    private val appPreferences: com.example.ianmusic.data.AppPreferences
) {
    companion object {
        private const val QQ_BASE_URL = "https://c.y.qq.com/"
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY
               else HttpLoggingInterceptor.Level.NONE
    }

    private val _currentActualQuality = kotlinx.coroutines.flow.MutableStateFlow(AudioQuality.LOSSLESS)
    val currentActualQuality: kotlinx.coroutines.flow.StateFlow<AudioQuality> = _currentActualQuality.asStateFlow()

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .addInterceptor { chain ->
            val requestBuilder = chain.request().newBuilder()
                .addHeader("Referer", "https://y.qq.com/")
                .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Safari/537.36")

            val currentCookie = appPreferences.cookieStateFlow.value.replace("\n", "").replace("\r", "").trim()
            if (currentCookie.isNotEmpty()) {
                requestBuilder.addHeader("Cookie", currentCookie)
            }

            chain.proceed(requestBuilder.build())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl(QQ_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val apiService: QQMusicApiService by lazy {
        retrofit.create(QQMusicApiService::class.java)
    }

    private fun extractUin(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""uin=(\d+)""").find(cookie)
        return match?.groupValues?.get(1) ?: "0"
    }

    private fun extractAuthst(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""qm_keyst=([^;]+)""").find(cookie)
        return match?.groupValues?.get(1) ?: ""
    }

    /**
     * Meting tencent_url 逻辑 - 直接在 App 内实现
     * 1. fcg_play_single_song.fcg 获取 media_mid 和 type
     * 2. 构造多种音质 filename，调用 vkey.GetVkeyServer
     * 3. 遍历结果，返回第一个有 purl 的
     */
    suspend fun getStreamUrl(songmid: String, mediaMid: String? = null): String? = withContext(Dispatchers.IO) {
        try {
            val uin = extractUin()
            val authst = extractAuthst()
            val guid = (System.currentTimeMillis() % 10000000000).toString()

            // Step 1: 获取歌曲详情
            val detailResponse = apiService.getPlaySingleSong(songmid)
            val songData = detailResponse.data?.firstOrNull() ?: return@withContext null
            val resolvedMediaMid = songData.file?.mediaMid?.takeIf { it.isNotEmpty() } ?: mediaMid ?: songmid
            val songType = songData.type ?: 0

            // Step 2: 构造多种音质 filename（从高到低）
            val targetQualityStr = appPreferences.audioQualityStateFlow.value
            val targetQuality = when(targetQualityStr) {
                "lossless" -> AudioQuality.LOSSLESS
                "high" -> AudioQuality.HIGH
                else -> AudioQuality.STANDARD
            }
            
            val allQualities = AudioQuality.values().sortedByDescending { it.level }
            val qualityList = allQualities.filter { it.level <= targetQuality.level }

            val songmidArr = JSONArray()
            val filenameArr = JSONArray()
            val songtypeArr = JSONArray()
            for (quality in qualityList) {
                songmidArr.put(songmid)
                filenameArr.put("${quality.prefix}${resolvedMediaMid}.${quality.ext}")
                songtypeArr.put(songType)
            }

            // Step 3: 调用 vkey.GetVkeyServer
            val data = JSONObject().apply {
                put("req_0", JSONObject().apply {
                    put("module", "vkey.GetVkeyServer")
                    put("method", "CgiGetVkey")
                    put("param", JSONObject().apply {
                        put("guid", guid)
                        put("songmid", songmidArr)
                        put("filename", filenameArr)
                        put("songtype", songtypeArr)
                        put("uin", uin)
                        put("loginflag", 1)
                        put("platform", "20")
                    })
                })
                put("comm", JSONObject().apply {
                    put("uin", uin)
                    put("format", "json")
                    put("ct", 24)
                    put("cv", 0)
                    if (authst.isNotEmpty()) {
                        put("authst", authst)
                        put("tmeLoginType", 2)
                    }
                })
            }
            val response = apiService.getVKey(
                "https://u.y.qq.com/cgi-bin/musicu.fcg",
                data.toString()
            )
            val vkeyData = response.req0?.data
            val sip = vkeyData?.sip?.firstOrNull() ?: return@withContext null
            val midurlinfoList = vkeyData.midurlinfo ?: return@withContext null

            // Step 4: 遍历找第一个有 purl 的
            for (info in midurlinfoList) {
                val purl = info.purl
                if (!purl.isNullOrEmpty()) {
                    val resolvedQuality = allQualities.find { purl.startsWith(it.prefix) } ?: AudioQuality.STANDARD
                    _currentActualQuality.value = resolvedQuality
                    return@withContext "$sip$purl"
                }
            }
            null
        } catch (e: Exception) {
            Log.e("RetrofitClient", "getStreamUrl error", e)
            null
        }
    }

    suspend fun getLyrics(songmid: String): List<LyricLine> = withContext(Dispatchers.IO) {
        try {
            // Step 1: 通过 fcg_play_single_song.fcg 获取数字 songID
            val detailResponse = apiService.getPlaySingleSong(songmid)
            val songData = detailResponse.data?.firstOrNull() ?: return@withContext emptyList()
            val songId = songData.id ?: return@withContext emptyList()

            // Step 2: 构造正确的歌词 API 请求参数
            val data = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("ct", "19")
                    put("cv", "1859")
                    put("uin", "0")
                })
                put("req", JSONObject().apply {
                    put("module", "music.musichallSong.PlayLyricInfo")
                    put("method", "GetPlayLyricInfo")
                    put("param", JSONObject().apply {
                        put("format", "json")
                        put("crypt", 1)
                        put("ct", 19)
                        put("cv", 1873)
                        put("interval", 0)
                        put("lrc_t", 0)
                        put("qrc", 1)
                        put("qrc_t", 0)
                        put("roma", 1)
                        put("roma_t", 0)
                        put("songID", songId)
                        put("trans", 1)
                        put("trans_t", 0)
                        put("type", -1)
                    })
                })
            }

            // Step 3: 调用歌词 API
            val response = apiService.getLyric(
                "https://u.y.qq.com/cgi-bin/musicu.fcg",
                data.toString()
            )
            val lyricData = response.req?.data ?: return@withContext emptyList()

            // Step 4: 优先使用独立的 QRC 字段，其次使用 lyric 字段
            // 注意：API 中 qrc 可能是整数 1（标志位）而非加密字符串
            val qrcRaw = lyricData.qrcString
            val lyricRaw = lyricData.lyric
            val transRaw = lyricData.trans

            Log.d("RetrofitClient", "getLyrics: qrcRaw=${qrcRaw != null}, lyricRaw=${lyricRaw != null}(${lyricRaw?.length}), transRaw=${transRaw != null}(${transRaw?.length})")

            if (!qrcRaw.isNullOrBlank()) {
                // 独立 QRC 字段有数据（加密字符串）
                val qrcText = tryDecrypt(qrcRaw)
                // 翻译解密后可能是纯 LRC 或 XML 包裹，统一处理
                val transText = if (!transRaw.isNullOrBlank()) {
                    val decrypted = tryDecrypt(transRaw)
                    Log.d("RetrofitClient", "trans decrypted (qrc branch): length=${decrypted.length}, first100=${decrypted.take(100)}")
                    extractLyricContent(decrypted) ?: decrypted
                } else null
                Log.d("RetrofitClient", "transText (qrc branch): ${transText != null}, length=${transText?.length}")
                parseQrcLyrics(qrcText, transText).also {
                    Log.d("RetrofitClient", "parseQrcLyrics result: ${it.size} lines, withTrans=${it.count { l -> l.trans != null }}")
                }
            } else if (!lyricRaw.isNullOrBlank()) {
                // lyric 字段有数据，解密后可能是 XML 包裹的 QRC 或纯 LRC
                val decrypted = tryDecrypt(lyricRaw)
                val transText = if (!transRaw.isNullOrBlank()) {
                    val decryptedTrans = tryDecrypt(transRaw)
                    Log.d("RetrofitClient", "trans decrypted (lyric branch): length=${decryptedTrans.length}, first100=${decryptedTrans.take(100)}")
                    extractLyricContent(decryptedTrans) ?: decryptedTrans
                } else null
                Log.d("RetrofitClient", "transText (lyric branch): ${transText != null}, length=${transText?.length}")

                // 从 XML 中提取 LyricContent（解密后的 QRC 歌词通常被 XML 包裹）
                val lyricContent = extractLyricContent(decrypted)
                if (lyricContent != null) {
                    parseQrcLyrics(lyricContent, transText)
                } else {
                    parseLrcLyrics(decrypted, transText)
                }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.e("RetrofitClient", "getLyrics error", e)
            emptyList()
        }
    }

    private fun tryDecrypt(raw: String): String {
        return try {
            QrcDecryptor.decrypt(raw)
        } catch (e: Exception) {
            raw
        }
    }

    /**
     * 从 XML 包裹的 QRC 歌词中提取 LyricContent 内容
     * 解密后的格式示例：
     *   <?xml version="1.0" encoding="utf-8"?>
     *   <QrcInfos><LyricInfo LyricCount="1">
     *     <Lyric_1 LyricType="1" LyricContent="[0,2250]晴(0,160)天..."/>
     *   </LyricInfo></QrcInfos>
     *
     * 注意：LyricContent 属性值可能包含 &#10; 换行实体，
     * 解码后变成真实换行符，导致简单的 [^"]* 正则无法完整匹配。
     * 使用 DOTALL 模式和非贪婪匹配来正确提取。
     */
    private fun extractLyricContent(xml: String): String? {
        if (!xml.contains("LyricContent")) return null
        // 使用 DOTALL 模式（. 匹配换行），非贪婪匹配到下一个属性引号
        // 匹配 LyricContent="..." 后跟空格或 />（XML 属性结束标志）
        val regex = Regex("""LyricContent="(.*?)"(\s|/)""", RegexOption.DOT_MATCHES_ALL)
        val match = regex.find(xml) ?: return null
        // 解码 XML 实体
        return match.groupValues[1]
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#10;", "\n")
            .replace("&#13;", "\r")
            .replace("&#9;", "\t")
            .replace("&amp;", "&")   // 必须最后解码，避免双重解码
    }

    /**
     * 解析 QRC 格式歌词（含逐字时间信息）
     * 格式示例：
     *   [offset:0]
     *   [12345,678]text1(100,50)text2(200,60)
     * 其中 [行开始ms,行持续ms] 后跟文本和逐字时间
     */
    private fun parseQrcLyrics(qrcText: String, transText: String?): List<LyricLine> {
        val transMap = parseTranslations(transText)
        val result = mutableListOf<LyricLine>()
        // 匹配 [行开始ms,行持续ms] 后面的内容
        val lineRegex = Regex("""^\[(\d+),(\d+)\](.*)$""")
        // 匹配逐字时间 text(startMs,durationMs)
        val charRegex = Regex("""([^(]+?)\((\d+),(\d+)\)""")

        for (line in qrcText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // 跳过元数据行如 [offset:0]
            if (trimmed.startsWith("[") && !trimmed.matches(Regex("""^\[\d+,\d+\].*"""))) {
                val metaCheck = Regex("""^\[\w+:.+\]$""")
                if (metaCheck.matches(trimmed)) continue
            }

            val match = lineRegex.find(trimmed) ?: continue
            val lineStartMs = match.groupValues[1].toLong()
            val lineDurationMs = match.groupValues[2].toLong()
            val content = match.groupValues[3]

            // 解析逐字时间
            val chars = mutableListOf<LyricChar>()
            val textBuilder = StringBuilder()
            var pos = 0
            while (pos < content.length) {
                // 查找下一个 (startMs,durationMs) 模式
                val remaining = content.substring(pos)
                val charMatch = charRegex.find(remaining)
                if (charMatch != null && charMatch.range.first == 0) {
                    val charText = charMatch.groupValues[1]
                    val charStartMs = charMatch.groupValues[2].toLong()
                    val charDurationMs = charMatch.groupValues[3].toLong()
                    textBuilder.append(charText)
                    chars.add(LyricChar(text = charText, startMs = charStartMs, durationMs = charDurationMs))
                    pos += charMatch.range.last + 1
                } else {
                    // 没有逐字时间的纯文本（可能是行尾无时间标记的部分）
                    val parenIdx = remaining.indexOf('(')
                    if (parenIdx > 0) {
                        val plainText = remaining.substring(0, parenIdx)
                        textBuilder.append(plainText)
                        pos += parenIdx
                    } else {
                        val plainText = remaining
                        textBuilder.append(plainText)
                        pos += plainText.length
                    }
                }
            }

            val text = textBuilder.toString().trim()
            if (text.isEmpty()) continue

            result.add(LyricLine(
                timeMs = lineStartMs,
                text = text,
                chars = chars.ifEmpty { null },
                trans = getNearestTrans(lineStartMs, transMap)
            ))
        }
        return result
    }

    private fun getNearestTrans(timeMs: Long, transMap: Map<Long, String>): String? {
        if (transMap.containsKey(timeMs)) return transMap[timeMs]
        var bestTime = -1L
        var minDiff = 2000L // 增加容错时间到 2 秒，部分外文歌曲翻译时间轴偏移较大
        for ((t, trans) in transMap) {
            val diff = kotlin.math.abs(t - timeMs)
            if (diff < minDiff) {
                minDiff = diff
                bestTime = t
            }
        }
        return if (bestTime != -1L) transMap[bestTime] else null
    }

    private fun parseLrcLyrics(lyricText: String, transText: String?): List<LyricLine> {
        val transMap = parseTranslations(transText)
        val result = mutableListOf<LyricLine>()
        
        for (line in lyricText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            
            // 匹配 [mm:ss.xx] 或 [mm:ss] 格式的时间戳
            val timeRegex = Regex("""\[(\d{2,}):(\d{2})(?:\.(\d{1,3}))?]""")
            val matches = timeRegex.findAll(trimmed).toList()
            if (matches.isEmpty()) continue
            
            // 提取纯文本部分（去掉所有匹配到的时间戳以及可能的 QRC 逐字标签）
            var text = trimmed.replace(timeRegex, "").trim()
            text = text.replace(Regex("""\(\d+,\d+\)"""), "").trim()
            if (text.isEmpty()) continue
            
            for (match in matches) {
                val min = match.groupValues[1].toLong()
                val sec = match.groupValues[2].toLong()
                val msStr = match.groupValues[3]
                val ms = if (msStr.isNotEmpty()) {
                    msStr.padEnd(3, '0').substring(0, 3).toLong()
                } else 0L
                val timeMs = min * 60000 + sec * 1000 + ms
                
                result.add(LyricLine(timeMs = timeMs, text = text, trans = getNearestTrans(timeMs, transMap)))
            }
        }
        // 因为可能有形如 [00:22][00:11] 乱序，或者多个时间戳在一行，所以需要按时间重新排序
        result.sortBy { it.timeMs }
        return result
    }

    private fun parseTranslations(transText: String?): Map<Long, String> {
        if (transText.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<Long, String>()
        val qrcLineRegex = Regex("""^\[(\d+),(\d+)\](.*)$""")
        val lrcTimeRegex = Regex("""\[(\d{2,}):(\d{2})(?:\.(\d{1,3}))?]""")
        
        for (line in transText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            
            // 尝试解析 QRC 格式
            val qrcMatch = qrcLineRegex.find(trimmed)
            if (qrcMatch != null) {
                val timeMs = qrcMatch.groupValues[1].toLong()
                val text = qrcMatch.groupValues[3].replace(Regex("""\(\d+,\d+\)"""), "").trim()
                if (text.isNotEmpty() && !isInvalidTranslation(text)) result[timeMs] = text
                continue
            }
            
            // 尝试解析多时间戳 LRC 格式
            val matches = lrcTimeRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                var text = trimmed.replace(lrcTimeRegex, "").trim()
                text = text.replace(Regex("""\(\d+,\d+\)"""), "").trim() // 去除 QRC 标签
                if (text.isNotEmpty() && !isInvalidTranslation(text)) {
                    for (match in matches) {
                        val min = match.groupValues[1].toLong()
                        val sec = match.groupValues[2].toLong()
                        val msStr = match.groupValues[3]
                        val ms = if (msStr.isNotEmpty()) {
                            msStr.padEnd(3, '0').substring(0, 3).toLong()
                        } else 0L
                        val timeMs = min * 60000 + sec * 1000 + ms
                        result[timeMs] = text
                    }
                }
            }
        }
        return result
    }

    /** 判断是否为无意义的翻译文本（如 //、版权声明等） */
    private fun isInvalidTranslation(text: String): Boolean {
        val trimmed = text.trim()
        // "//" 表示该行无翻译
        if (trimmed == "//") return true
        // QQ 音乐版权声明行
        if (trimmed.contains("QQ音乐享有本翻译作品的著作权")) return true
        // 纯标点或纯符号
        if (trimmed.all { it in setOf('/', '-', ' ', '.', ',', '!', '?', '…') }) return true
        return false
    }

    /**
     * 解析 QQ 音乐歌单链接并获取歌曲列表
     * 支持格式：
     *   https://i.y.qq.com/n2/m/share/details/taoge.html?id=xxxxxx
     *   https://y.qq.com/n/ryqq/playlist/xxxxxx
     *   https://c.y.qq.com/base/fcgi-bin/u?__=xxxxxx (短链接)
     *   纯数字歌单 ID
     */
    suspend fun getPlaylistSongs(url: String): QQPlaylistDetail? = withContext(Dispatchers.IO) {
        try {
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
                val resp = okHttpClient.newCall(req).execute()
                val redirectedUrl = resp.request.url.toString()
                resp.close()
                tid = Regex("""[?&/](?:id=|playlist/)(\d+)""").find(redirectedUrl)?.groupValues?.get(1)
            }

            if (tid == null) return@withContext null

            // 使用 CgiGetDiss API（和在线歌单页面一致）
            val dataJson = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("g_tk", 5381)
                    put("platform", "yqq")
                    put("ct", 24)
                    put("cv", 0)
                })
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

            val responseBody = apiService.getMusicuRaw(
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

            val songs = mutableListOf<QQSong>()
            for (i in 0 until songList.length()) {
                val songObj = songList.optJSONObject(i) ?: continue
                val mid = songObj.optString("mid", songObj.optString("songmid", ""))
                val name = songObj.optString("title", songObj.optString("songname", ""))
                val albumMid = songObj.optJSONObject("album")?.optString("mid", "")
                    ?: songObj.optString("albummid", "")
                val singersArr = songObj.optJSONArray("singer")
                val artistName = if (singersArr != null && singersArr.length() > 0) {
                    (0 until singersArr.length()).joinToString(" / ") {
                        singersArr.optJSONObject(it)?.optString("name", "") ?: ""
                    }
                } else ""
                if (mid.isNotEmpty() && name.isNotEmpty()) {
                    songs.add(QQSong(
                        songname = name,
                        songmid = mid,
                        singer = listOf(QQSinger(name = artistName, mid = "")),
                        albummid = albumMid
                    ))
                }
            }

            QQPlaylistDetail(name = playlistName, songs = songs)
        } catch (e: Exception) {
            Log.e("RetrofitClient", "getPlaylistSongs error", e)
            null
        }
    }

    // ========== 首页内容 API ==========

    private val musicuUrl = "https://u.y.qq.com/cgi-bin/musicu.fcg"

    /**
     * 获取推荐歌单
     * 使用 music.recommend.RecommendFeed 接口（无需登录）
     * 响应结构: req_1.data.v_shelf[].v_niche[].v_card[]
     */
    suspend fun getRecommendPlaylists(): List<RecommendPlaylist> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("g_tk", 5381)
                    put("platform", "yqq")
                    put("ct", 24)
                    put("cv", 0)
                })
                put("req_1", JSONObject().apply {
                    put("module", "music.recommend.RecommendFeed")
                    put("method", "get_recommend_feed")
                    put("param", JSONObject().apply {
                        put("last_index", 0)
                        put("num", 12)
                    })
                })
            }
            val responseBody = apiService.getMusicuRaw(
                musicuUrl,
                dataJson.toString()
            )
            // musicu.fcg 响应结构: {"code":0, "req_1":{"code":0, "data":{...}}}
            val jsonObj = JSONObject(responseBody.string())
            val playlists = mutableListOf<RecommendPlaylist>()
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
                            ))
                        }
                        if (playlists.size >= 12) break
                    }
                    if (playlists.size >= 12) break
                }
                if (playlists.size >= 12) break
            }
            playlists
        } catch (e: Exception) {
            Log.e("RetrofitClient", "getRecommendPlaylists error", e)
            emptyList()
        }
    }

    /**
     * 获取排行榜列表
     * 使用 musicToplist.ToplistInfoServer.GetAll（无需登录）
     * 响应结构: req_1.data.group[].toplist[]
     */
    suspend fun getToplist(): List<ToplistItem> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("g_tk", 5381)
                    put("platform", "yqq")
                    put("ct", 24)
                    put("cv", 0)
                })
                put("req_1", JSONObject().apply {
                    put("module", "musicToplist.ToplistInfoServer")
                    put("method", "GetAll")
                    put("param", JSONObject())
                })
            }
            val responseBody = apiService.getMusicuRaw(
                musicuUrl,
                dataJson.toString()
            )
            val items = mutableListOf<ToplistItem>()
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
                    ))
                }
            }
            items
        } catch (e: Exception) {
            Log.e("RetrofitClient", "getToplist error", e)
            emptyList()
        }
    }

    /**
     * 获取新歌 - 使用排行榜详情接口替代（无需登录）
     * topId: 27=新歌榜, 62=飙升榜, 26=热歌榜
     */
    suspend fun getNewSongs(topId: Int = 27): List<NewSongTrack> = withContext(Dispatchers.IO) {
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

            val response = okHttpClient.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext emptyList()
            val jsonObj = JSONObject(body)
            val songlist = jsonObj.optJSONArray("songlist") ?: return@withContext emptyList()
            
            val tracks = mutableListOf<NewSongTrack>()
            for (i in 0 until songlist.length()) {
                val item = songlist.optJSONObject(i) ?: continue
                val data = item.optJSONObject("data") ?: continue
                
                val singerList = mutableListOf<NewSongSinger>()
                val singers = data.optJSONArray("singer")
                if (singers != null) {
                    for (j in 0 until singers.length()) {
                        val sg = singers.optJSONObject(j) ?: continue
                        singerList.add(NewSongSinger(name = sg.optString("name", "")))
                    }
                }
                
                tracks.add(NewSongTrack(
                    songMid = data.optString("songmid", ""),
                    songName = data.optString("songname", ""),
                    albumMid = data.optString("albummid", ""),
                    singerList = singerList
                ))
            }
            tracks
        } catch (e: Exception) {
            Log.e("RetrofitClient", "getNewSongs error", e)
            emptyList()
        }
    }

    /**
     * 获取歌单详情
     * 使用 music.srfDissInfo.DissInfo.CgiGetDiss
     */
    suspend fun getPlaylistDetail(dissId: String): List<PlaylistTrack> = withContext(Dispatchers.IO) {
        try {
            val dataJson = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("g_tk", 5381)
                    put("platform", "yqq")
                    put("ct", 24)
                    put("cv", 0)
                })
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
            val responseBody = apiService.getMusicuRaw(
                musicuUrl,
                dataJson.toString()
            )
            val tracks = mutableListOf<PlaylistTrack>()
            val jsonObj = JSONObject(responseBody.string())
            val reqData = jsonObj.optJSONObject("req_1")?.optJSONObject("data") ?: return@withContext emptyList()
            val songlist = reqData.optJSONArray("songlist") ?: return@withContext emptyList()
            for (i in 0 until songlist.length()) {
                val s = songlist.optJSONObject(i) ?: continue
                val singerList = mutableListOf<NewSongSinger>()
                val singers = s.optJSONArray("singer")
                if (singers != null) {
                    for (j in 0 until singers.length()) {
                        val sg = singers.optJSONObject(j) ?: continue
                        singerList.add(NewSongSinger(name = sg.optString("name", sg.optString("title", ""))))
                    }
                }
                val albumMid = s.optJSONObject("album")?.optString("mid", "") ?: ""
                tracks.add(PlaylistTrack(
                    songMid = s.optString("mid", ""),
                    songName = s.optString("title", s.optString("name", "")),
                    albumMid = albumMid,
                    singerList = singerList,
                    interval = s.optInt("interval", 0)
                ))
            }
            tracks
        } catch (e: Exception) {
            Log.e("RetrofitClient", "getPlaylistDetail error", e)
            emptyList()
        }
    }
}
