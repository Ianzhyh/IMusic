package com.ianmusica.android.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.ianmusica.android.data.localcrypto.EncryptedMediaStore
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.LocalTrackIds
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.Song
import com.ianmusica.android.network.HttpTransport
import com.ianmusica.android.network.LyricParser
import com.ianmusica.android.network.QQMusicJsonParser
import com.ianmusica.android.network.QqCoverUrlUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * 单首本地曲目的自动匹配结果（持久化到应用私有目录，二次启动 0ms 命中封面与 QRC 歌词）。
 */
data class LocalTrackEnrichment(
    val localId: String,
    val matchedSongmid: String = "",
    val matchedSongId: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val artistId: String = "",
    val albumId: String = "",
    val albumName: String = "",
    val coverUrl: String = "",
    val coverUrlLarge: String = "",
    val durationSec: Int = 0,
    val matchedAtMs: Long = 0L,
    val lastAttemptMs: Long = 0L,
) {
    val hasMatch: Boolean get() = matchedSongmid.isNotBlank()
}

/**
 * 纯 Kotlin 本地曲目在线匹配打分器（无 Android/网络依赖，可完整单测）：
 * - 归一化中英文标题与歌手（去标点、全半角统一、括号版本剥离）；
 * - 综合标题相似度、歌手一致度、时长接近度；
 * - 对本地歌名未要求的 Live / DJ / Remix / 伴奏 / 翻唱 / 铃声 版本施加明显惩罚，优先命中原版专辑封面与 QRC 歌词。
 */
internal object LocalTrackMatcher {

    const val ACCEPTANCE_THRESHOLD = 48

    private val BRACKET_CONTENT_REGEX = Regex("""[\(\[（【][^)\]）】]*[\)\]）】]""")
    private val NON_WORD_REGEX = Regex("""[^\p{L}\p{N}]+""")
    private val VARIANT_MARKERS = listOf(
        "live", "现场", "演唱会", "dj", "remix", "伴奏", "instrumental",
        "翻唱", "cover", "铃声", "ringtone", "钢琴版", "吉他版", "纯音乐版", "变速", "sped up", "slowed",
    )

    internal fun normalizeForMatch(raw: String): String {
        if (raw.isBlank()) return ""
        val sb = StringBuilder(raw.length)
        for (ch in raw.lowercase(Locale.ROOT)) {
            val normalized = when (ch) {
                '\u3000' -> ' '
                in '\uFF01'..'\uFF5E' -> (ch.code - 0xFEE0).toChar()
                else -> ch
            }
            sb.append(normalized)
        }
        return sb.toString().replace(NON_WORD_REGEX, "")
    }

    internal fun stripBrackets(raw: String): String =
        raw.replace(BRACKET_CONTENT_REGEX, " ").trim()

    private fun extractArtistTokens(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        return raw.split('/', '、', ',', '&', '×', ';', '，')
            .map { normalizeForMatch(it) }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    private fun hasVariantMarker(raw: String): Set<String> {
        val lower = raw.lowercase(Locale.ROOT)
        return VARIANT_MARKERS.filterTo(HashSet()) { lower.contains(it) }
    }

    internal fun scoreCandidate(
        queryTitle: String,
        queryArtist: String,
        durationSec: Int,
        candidate: Song,
    ): Int {
        val qTitleNorm = normalizeForMatch(queryTitle)
        if (qTitleNorm.isEmpty()) return Int.MIN_VALUE
        val cTitleNorm = normalizeForMatch(candidate.title)
        if (cTitleNorm.isEmpty()) return Int.MIN_VALUE

        val qBase = normalizeForMatch(stripBrackets(queryTitle))
        val cBase = normalizeForMatch(stripBrackets(candidate.title))

        var score = 0

        // 1. 标题匹配分（核心权重）
        score += when {
            cTitleNorm == qTitleNorm -> 62
            qBase.isNotEmpty() && cBase == qBase -> 52
            cTitleNorm.contains(qTitleNorm) || qTitleNorm.contains(cTitleNorm) -> {
                val ratio = minOf(qTitleNorm.length, cTitleNorm.length).toFloat() /
                    maxOf(qTitleNorm.length, cTitleNorm.length).toFloat()
                (28 + ratio * 24).toInt()
            }
            qBase.isNotEmpty() && cBase.isNotEmpty() &&
                (cBase.contains(qBase) || qBase.contains(cBase)) -> {
                val ratio = minOf(qBase.length, cBase.length).toFloat() /
                    maxOf(qBase.length, cBase.length).toFloat()
                (22 + ratio * 22).toInt()
            }
            else -> {
                val overlap = charBigramsOverlap(qBase.ifEmpty { qTitleNorm }, cBase.ifEmpty { cTitleNorm })
                if (overlap < 0.35f) return -100 else (overlap * 36).toInt()
            }
        }

        // 2. 歌手匹配分
        val qArtists = extractArtistTokens(queryArtist)
        val cArtists = extractArtistTokens(candidate.artist)
        if (qArtists.isNotEmpty() && cArtists.isNotEmpty()) {
            val matchedArtist = qArtists.any { qa ->
                cArtists.any { ca -> ca == qa || ca.contains(qa) || qa.contains(ca) }
            }
            score += if (matchedArtist) 35 else -22
        } else if (qArtists.isEmpty() && cArtists.isNotEmpty()) {
            // 本地无歌手标签时轻度加分，确保标题精准匹配也能过线
            score += 4
        }

        // 3. 时长接近度
        if (durationSec > 0 && candidate.interval > 0) {
            val diff = abs(durationSec - candidate.interval)
            score += when {
                diff <= 3 -> 22
                diff <= 8 -> 14
                diff <= 15 -> 6
                diff <= 35 -> 0
                diff <= 75 -> -18
                else -> -36
            }
        }

        // 4. 版本过滤：本地没标 Live/DJ/Remix/伴奏/翻唱 时，强烈避开非原版
        val qVariants = hasVariantMarker(queryTitle)
        val cVariants = hasVariantMarker(candidate.title)
        val unwantedVariants = cVariants - qVariants
        if (unwantedVariants.isNotEmpty()) {
            score -= 32
        }

        // 5. 封面完整度微调
        if (candidate.albumId.isNotBlank() || candidate.albumUrl.isNotBlank()) {
            score += 5
        }
        return score
    }

    fun pickBestCandidate(
        queryTitle: String,
        queryArtist: String,
        durationSec: Int,
        candidates: List<Song>,
    ): Song? {
        var bestSong: Song? = null
        var bestScore = ACCEPTANCE_THRESHOLD - 1
        for (candidate in candidates) {
            if (candidate.id.isBlank() || LocalTrackIds.isLocalTrackId(candidate.id)) continue
            val s = scoreCandidate(queryTitle, queryArtist, durationSec, candidate)
            if (s > bestScore) {
                bestScore = s
                bestSong = candidate
            }
        }
        return bestSong
    }

    private fun charBigramsOverlap(a: String, b: String): Float {
        if (a.length < 2 || b.length < 2) {
            return if (a == b) 1f else 0f
        }
        val setA = HashSet<String>(a.length)
        for (i in 0 until a.length - 1) setA.add(a.substring(i, i + 2))
        val setB = HashSet<String>(b.length)
        for (i in 0 until b.length - 1) setB.add(b.substring(i, i + 2))
        var inter = 0
        for (g in setA) if (g in setB) inter++
        val union = setA.size + setB.size - inter
        return if (union <= 0) 0f else inter.toFloat() / union.toFloat()
    }
}

/** 原子落盘编解码器（纯 JSONObject，无 Gson 反射依赖，R8 Full Mode 零风险）。 */
internal object LocalTrackEnrichmentCodec {
    private const val SCHEMA_VERSION = 1
    private const val MAX_PERSISTED_ENTRIES = 4_000

    fun encode(entries: Map<String, LocalTrackEnrichment>): String {
        val sorted = entries.values
            .sortedByDescending { maxOf(it.matchedAtMs, it.lastAttemptMs) }
            .take(MAX_PERSISTED_ENTRIES)
        val arr = JSONArray()
        for (e in sorted) {
            arr.put(
                JSONObject().apply {
                    put("localId", e.localId)
                    put("matchedSongmid", e.matchedSongmid)
                    put("matchedSongId", e.matchedSongId)
                    put("title", e.title)
                    put("artist", e.artist)
                    put("artistId", e.artistId)
                    put("albumId", e.albumId)
                    put("albumName", e.albumName)
                    put("coverUrl", e.coverUrl)
                    put("coverUrlLarge", e.coverUrlLarge)
                    put("durationSec", e.durationSec)
                    put("matchedAtMs", e.matchedAtMs)
                    put("lastAttemptMs", e.lastAttemptMs)
                },
            )
        }
        return JSONObject().apply {
            put("version", SCHEMA_VERSION)
            put("entries", arr)
        }.toString()
    }

    fun decode(rawJson: String): Map<String, LocalTrackEnrichment> {
        if (rawJson.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(rawJson)
            if (root.optInt("version", 0) != SCHEMA_VERSION) return emptyMap()
            val arr = root.optJSONArray("entries") ?: return emptyMap()
            val out = LinkedHashMap<String, LocalTrackEnrichment>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val localId = obj.optString("localId", "").trim()
                if (localId.isEmpty()) continue
                out[localId] = LocalTrackEnrichment(
                    localId = localId,
                    matchedSongmid = obj.optString("matchedSongmid", ""),
                    matchedSongId = obj.optLong("matchedSongId", 0L),
                    title = obj.optString("title", ""),
                    artist = obj.optString("artist", ""),
                    artistId = obj.optString("artistId", ""),
                    albumId = obj.optString("albumId", ""),
                    albumName = obj.optString("albumName", ""),
                    coverUrl = obj.optString("coverUrl", ""),
                    coverUrlLarge = obj.optString("coverUrlLarge", ""),
                    durationSec = obj.optInt("durationSec", 0),
                    matchedAtMs = obj.optLong("matchedAtMs", 0L),
                    lastAttemptMs = obj.optLong("lastAttemptMs", 0L),
                )
            }
            out
        }.getOrDefault(emptyMap())
    }
}

/** 本地同目录伴生 `.lrc` 歌词文件读取工具（纯文件 IO，自动识别 UTF-8 / UTF-16 BOM / GBK）。 */
internal object LocalSidecarLyricsReader {
    private const val MAX_LRC_BYTES = 512 * 1024L

    fun findSidecarLrcFile(audioFilePath: String?): File? {
        val rawPath = audioFilePath?.trim().orEmpty()
        if (rawPath.isEmpty()) return null
        val audioFile = File(rawPath)
        val parent = audioFile.parentFile ?: return null
        val baseName = audioFile.name
        val stemOnce = baseName.substringBeforeLast('.', baseName)
        val cleanStem = LocalTrackMetadataParser.stripAudioExtensionsAndNoise(baseName)
        val candidates = LinkedHashSet<String>()
        if (stemOnce.isNotBlank()) {
            candidates += "$stemOnce.lrc"
            candidates += "$stemOnce.LRC"
        }
        if (cleanStem.isNotBlank()) {
            candidates += "$cleanStem.lrc"
            candidates += "$cleanStem.LRC"
        }
        for (name in candidates) {
            val file = File(parent, name)
            if (file.isFile && file.canRead() && file.length() in 1..MAX_LRC_BYTES) {
                return file
            }
        }
        return null
    }

    fun readTextWithCharsetDetection(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // UTF-8 BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        // UTF-16 LE / BE BOM
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        // 若按 UTF-8 解码出现大量替换字符，回退 GB18030（常见于中文 MP3 伴生 LRC）
        val replacementCount = utf8.count { it == '\uFFFD' }
        if (replacementCount > 0) {
            val gb = runCatching { String(bytes, Charset.forName("GB18030")) }.getOrNull()
            if (gb != null && gb.count { it == '\uFFFD' } < replacementCount) {
                return gb
            }
        }
        return utf8
    }

    fun readSidecarLrc(audioFilePath: String?): String? {
        val file = findSidecarLrcFile(audioFilePath) ?: return null
        return runCatching { readTextWithCharsetDetection(file.readBytes()) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }
}

/**
 * 本地曲目自动封面 & 歌词元数据匹配仓库：
 * - 统一服务普通 MediaStore 本地音频（`local:*`）与加密 QQ 音频（`localcrypto:*`）；
 * - 加密音频自带数字 `songId` 时直查官方 `get_song_detail_yqq` 实现 100% 精准匹配；
 * - 普通本地音频与无 `songId` 曲目通过 [SearchRepository] + [LocalTrackMatcher] 智能打分匹配；
 * - 结果原子落盘至 `filesDir/local_track_enrichment.json`，并采用单飞去重 + `Semaphore(3)` 限流，
 *   保障列表、迷你播放器、全屏播放页、动态封面与悬浮桌面歌词无缝共享高清封面与逐字 QRC 歌词。
 */
@Singleton
class LocalTrackEnrichmentRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val searchRepository: SearchRepository,
    private val transport: HttpTransport,
    private val jsonParser: QQMusicJsonParser,
    private val encryptedStore: EncryptedMediaStore,
    private val lyricParser: LyricParser,
    @ApplicationScope private val scope: CoroutineScope,
) {
    companion object {
        private const val TAG = "LocalTrackEnrich"
        private const val CACHE_FILE_NAME = "local_track_enrichment.json"
        private const val NEGATIVE_COOLDOWN_MS = 12 * 60 * 60 * 1000L
        private const val MAX_CONCURRENT_MATCHES = 3
        private const val PERSIST_DEBOUNCE_MS = 900L
    }

    private val cacheFile: File by lazy { File(context.filesDir, CACHE_FILE_NAME) }
    private val cacheMap = ConcurrentHashMap<String, LocalTrackEnrichment>()
    private val _enrichments = MutableStateFlow<Map<String, LocalTrackEnrichment>>(emptyMap())
    val enrichments: StateFlow<Map<String, LocalTrackEnrichment>> = _enrichments.asStateFlow()

    /** `localId -> 磁盘路径`（供伴生 `.lrc` 文件读取）。 */
    private val localFilePaths = ConcurrentHashMap<String, String>()
    /** `localId -> 本地已知歌曲信息`（供播放器/桌面歌词按 ID 随时反查标题/歌手/时长）。 */
    private val knownLocalSongs = ConcurrentHashMap<String, Song>()
    /** `localId -> 系统 albumart URI 是否真实可读`（仅测试一次并缓存，避免每次列表重组打 IO）。 */
    private val embeddedArtValidity = ConcurrentHashMap<String, Boolean>()

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<LocalTrackEnrichment?>>()
    private val matchSemaphore = Semaphore(MAX_CONCURRENT_MATCHES)
    @Volatile private var diskLoaded = false
    private val diskLoadDeferred = CompletableDeferred<Unit>()
    private var persistJob: Job? = null
    private var batchJob: Job? = null

    init {
        scope.launch(Dispatchers.IO) {
            try {
                if (cacheFile.isFile) {
                    val decoded = LocalTrackEnrichmentCodec.decode(cacheFile.readText(Charsets.UTF_8))
                    if (decoded.isNotEmpty()) {
                        cacheMap.putAll(decoded)
                        _enrichments.value = HashMap(cacheMap)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "读取本地曲目匹配缓存失败", e)
            } finally {
                diskLoaded = true
                diskLoadDeferred.complete(Unit)
            }
        }
    }

    /** 注册扫描到的本地曲目及其文件路径，供后续封面检查与伴生 `.lrc` 读取复用。 */
    fun registerLocalTrack(song: Song, filePath: String? = null) {
        if (song.id.isBlank()) return
        knownLocalSongs[song.id] = song
        if (!filePath.isNullOrBlank()) {
            localFilePaths[song.id] = filePath
        }
    }

    fun getCached(localId: String): LocalTrackEnrichment? = cacheMap[localId]

    fun getMatchedOnlineSongmid(localId: String): String? =
        cacheMap[localId]?.matchedSongmid?.takeIf { it.isNotBlank() }

    /**
     * 检查普通本地曲目的 `content://media/external/audio/albumart/...` 是否真实存在内嵌封面；
     * 加密曲目（`localcrypto:*`）天然无系统封面，直接返回 false。
     */
    fun hasValidEmbeddedArtwork(song: Song): Boolean {
        if (song.id.startsWith(LocalTrackIds.PREFIX_ENCRYPTED)) return false
        val art = song.albumUrl
        if (art.isBlank()) return false
        if (art.startsWith("http://") || art.startsWith("https://")) return true
        return embeddedArtValidity.getOrPut(song.id) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(art), "r")?.use { afd ->
                    afd.length != 0L
                } ?: false
            }.getOrDefault(false)
        }
    }

    /** 把已匹配的在线高清封面与元数据无损叠合到本地 [Song] 上。 */
    fun applyEnrichment(
        song: Song,
        enrichment: LocalTrackEnrichment?,
        hasEmbeddedArt: Boolean = hasValidEmbeddedArtwork(song),
    ): Song {
        if (enrichment == null || !enrichment.hasMatch) {
            // 即便尚未匹配到在线曲目，也把已知不可读的空 albumart 置空，避免 Coil 反复报 FileNotFoundException
            return if (!hasEmbeddedArt && song.albumUrl.startsWith("content://media/")) {
                song.copy(albumUrl = "", albumUrlLarge = "")
            } else {
                song
            }
        }
        val cleanCover = enrichment.coverUrl.ifBlank { enrichment.coverUrlLarge }
        val cleanCoverLarge = enrichment.coverUrlLarge.ifBlank { cleanCover }
        val useOnlineCover = cleanCover.isNotBlank() && (!hasEmbeddedArt || song.albumUrl.isBlank() || song.albumUrl.startsWith("content://media/"))
        val resolvedTitle = when {
            song.title.isBlank() || LocalTrackMetadataParser.isCrypticServerFileName(song.title) ->
                enrichment.title.ifBlank { song.title }
            else -> song.title
        }
        val resolvedArtist = song.artist.takeIf { it.isNotBlank() && it != "未知歌手" }
            ?: enrichment.artist.ifBlank { song.artist }
        return song.copy(
            title = resolvedTitle,
            artist = resolvedArtist,
            albumUrl = if (useOnlineCover) cleanCover else song.albumUrl,
            albumUrlLarge = if (useOnlineCover) cleanCoverLarge else song.albumUrlLarge,
            albumName = song.albumName.ifBlank { enrichment.albumName },
            artistId = song.artistId.ifBlank { enrichment.artistId },
            albumId = song.albumId.ifBlank { enrichment.albumId },
            interval = if (song.interval > 0) song.interval else enrichment.durationSec,
        )
    }

    /** 后台批量自动匹配未匹配的本地歌曲（限流 3 并发，逐首实时刷新列表封面）。 */
    fun enrichBatchInBackground(songs: List<Song>, force: Boolean = false) {
        if (songs.isEmpty()) return
        if (force) batchJob?.cancel()
        batchJob = scope.launch(Dispatchers.IO) {
            ensureDiskLoaded()
            songs.forEach { song -> registerLocalTrack(song) }
            val now = System.currentTimeMillis()
            val pending = songs.filter { song ->
                if (!LocalTrackIds.isLocalTrackId(song.id)) return@filter false
                val existing = cacheMap[song.id]
                when {
                    force -> true
                    existing == null -> true
                    existing.hasMatch -> false
                    else -> now - existing.lastAttemptMs > NEGATIVE_COOLDOWN_MS
                }
            }
            if (pending.isEmpty()) return@launch
            pending.forEach { song ->
                launch {
                    try {
                        enrichTrack(song = song, force = force)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d(TAG, "批量匹配跳过 ${song.id}: ${e.message}")
                    }
                }
            }
        }
    }

    /** 清理全部本地匹配缓存并重新触发匹配。 */
    suspend fun clearAllMatches() = withContext(Dispatchers.IO) {
        ensureDiskLoaded()
        cacheMap.clear()
        _enrichments.value = emptyMap()
        runCatching { cacheFile.delete() }
    }

    /**
     * 为单首本地歌曲匹配在线 QQ 音乐曲目（单飞并发去重，适合点击播放时即时补齐封面与歌词）。
     */
    suspend fun enrichTrack(
        song: Song? = null,
        localId: String = song?.id.orEmpty(),
        hintSongId: String = "",
        force: Boolean = false,
    ): LocalTrackEnrichment? = withContext(Dispatchers.IO) {
        if (localId.isBlank() || !LocalTrackIds.isLocalTrackId(localId)) return@withContext null
        ensureDiskLoaded()

        val cached = cacheMap[localId]
        val now = System.currentTimeMillis()
        if (!force && cached != null) {
            if (cached.hasMatch) return@withContext cached
            if (now - cached.lastAttemptMs < NEGATIVE_COOLDOWN_MS) return@withContext null
        }

        val deferred = CompletableDeferred<LocalTrackEnrichment?>()
        val existingFlight = inFlight.putIfAbsent(localId, deferred)
        if (existingFlight != null) {
            return@withContext existingFlight.await()
        }

        try {
            val resolvedSong = song ?: knownLocalSongs[localId]
            val encTrack = if (localId.startsWith(LocalTrackIds.PREFIX_ENCRYPTED)) {
                encryptedStore.findTrack(localId.removePrefix(LocalTrackIds.PREFIX_ENCRYPTED))
            } else null

            val numericHint = hintSongId.trim().toLongOrNull()
                ?: encTrack?.songId?.trim()?.toLongOrNull()
                ?: 0L

            val result = matchSemaphore.withPermit {
                var matched: LocalTrackEnrichment? = null

                // 1. 加密音频自带 QQ 数字 songId 时，直连官方单曲详情接口（100% 精确命中）
                if (numericHint > 0L) {
                    matched = fetchByNumericSongId(localId, numericHint)
                }

                // 2. 搜索智能打分匹配（覆盖所有普通本地 mp3/flac/m4a 及无 songId 加密文件）
                if (matched == null) {
                    val rawTitle = resolvedSong?.title.orEmpty().ifBlank { encTrack?.title.orEmpty() }
                    val rawArtist = resolvedSong?.artist.orEmpty().ifBlank { encTrack?.artist.orEmpty() }
                    val cleaned = LocalTrackMetadataParser.cleanLocalMetadata(
                        rawTitle = rawTitle,
                        rawArtist = rawArtist,
                        displayName = encTrack?.fileName,
                    )
                    val durationSec = resolvedSong?.interval?.takeIf { it > 0 } ?: encTrack?.durationSec ?: 0
                    if (cleaned.title.isNotBlank() && !LocalTrackMetadataParser.isCrypticServerFileName(cleaned.title)) {
                        matched = matchBySearch(
                            localId = localId,
                            cleanTitle = cleaned.title,
                            cleanArtist = cleaned.artist,
                            durationSec = durationSec,
                        )
                    }
                }
                matched
            }

            val stampedAt = System.currentTimeMillis()
            val entry = result?.copy(matchedAtMs = stampedAt, lastAttemptMs = stampedAt)
                ?: LocalTrackEnrichment(localId = localId, lastAttemptMs = stampedAt)
            cacheMap[localId] = entry
            _enrichments.value = HashMap(cacheMap)
            schedulePersist()

            val out = entry.takeIf { it.hasMatch }
            deferred.complete(out)
            out
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            if (t is CancellationException) throw t
            Log.w(TAG, "本地曲目匹配失败: $localId", t)
            null
        } finally {
            inFlight.remove(localId, deferred)
        }
    }

    /** 尝试读取音频同目录下的伴生 `.lrc` 歌词文件（纯离线可用）。 */
    suspend fun loadSidecarLyrics(localId: String): List<LyricLine> = withContext(Dispatchers.IO) {
        val path = localFilePaths[localId] ?: return@withContext emptyList()
        val lrcText = LocalSidecarLyricsReader.readSidecarLrc(path) ?: return@withContext emptyList()
        runCatching { lyricParser.parse(qrcRaw = null, lyricRaw = lrcText, transRaw = null) }
            .getOrDefault(emptyList())
    }

    private suspend fun fetchByNumericSongId(localId: String, numericSongId: Long): LocalTrackEnrichment? {
        return runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.pf_song_detail_svr")
                    put("method", "get_song_detail_yqq")
                    put("param", JSONObject().apply { put("song_id", numericSongId) })
                })
            }
            val trackInfo = transport.postSignedMusicu(payload)
                .optJSONObject("req_1")
                ?.optJSONObject("data")
                ?.optJSONObject("track_info")
                ?: return@runCatching null
            val song = jsonParser.parseSongObject(trackInfo) ?: return@runCatching null
            if (song.id.isBlank()) return@runCatching null
            val songType = trackInfo.optInt("type", 0)
            jsonParser.cacheSongId(song.id, numericSongId.toInt(), songType)
            enrichmentFromOnlineSong(localId, song, numericSongId)
        }.onFailure {
            if (it is CancellationException) throw it
            Log.d(TAG, "按 songId=$numericSongId 查询失败: ${it.message}")
        }.getOrNull()
    }

    private suspend fun matchBySearch(
        localId: String,
        cleanTitle: String,
        cleanArtist: String,
        durationSec: Int,
    ): LocalTrackEnrichment? {
        val queries = buildList {
            if (cleanArtist.isNotBlank()) add("$cleanTitle $cleanArtist")
            add(cleanTitle)
            val noBrackets = LocalTrackMatcher.stripBrackets(cleanTitle)
            if (noBrackets.isNotBlank() && !noBrackets.equals(cleanTitle, ignoreCase = true)) {
                add(if (cleanArtist.isNotBlank()) "$noBrackets $cleanArtist" else noBrackets)
            }
        }.distinct()

        for (query in queries) {
            val candidates = try {
                searchRepository.search(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "本地匹配搜索失败 query=$query: ${e.message}")
                emptyList()
            }
            if (candidates.isEmpty()) continue
            val picked = LocalTrackMatcher.pickBestCandidate(
                queryTitle = cleanTitle,
                queryArtist = cleanArtist,
                durationSec = durationSec,
                candidates = candidates.take(15),
            )
            if (picked != null) {
                val cachedId = jsonParser.getCachedSongId(picked.id)?.toLong() ?: 0L
                return enrichmentFromOnlineSong(localId, picked, cachedId)
            }
        }
        return null
    }

    private fun enrichmentFromOnlineSong(
        localId: String,
        song: Song,
        numericSongId: Long,
    ): LocalTrackEnrichment {
        val cover500 = when {
            song.albumId.isNotBlank() -> "https://y.gtimg.cn/music/photo_new/T002R500x500M000${song.albumId}.jpg"
            else -> QqCoverUrlUtils.upgradeCoverUrl(song.albumUrl, 500)
        }
        val cover800 = when {
            song.albumId.isNotBlank() -> "https://y.gtimg.cn/music/photo_new/T002R800x800M000${song.albumId}.jpg"
            else -> QqCoverUrlUtils.upgradeCoverUrl(song.albumUrlLarge.ifBlank { song.albumUrl }, 800)
        }
        return LocalTrackEnrichment(
            localId = localId,
            matchedSongmid = song.id,
            matchedSongId = numericSongId,
            title = song.title,
            artist = song.artist,
            artistId = song.artistId,
            albumId = song.albumId,
            albumName = song.albumName,
            coverUrl = cover500,
            coverUrlLarge = cover800,
            durationSec = song.interval,
        )
    }

    private suspend fun ensureDiskLoaded() {
        if (!diskLoaded) {
            diskLoadDeferred.await()
        }
    }

    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = scope.launch(Dispatchers.IO) {
            delay(PERSIST_DEBOUNCE_MS)
            persistSnapshot()
        }
    }

    private fun persistSnapshot() {
        runCatching {
            val encoded = LocalTrackEnrichmentCodec.encode(cacheMap)
            val tmp = File(cacheFile.parentFile, "$CACHE_FILE_NAME.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }.onFailure {
            Log.w(TAG, "写入本地曲目匹配缓存失败", it)
        }
    }
}
