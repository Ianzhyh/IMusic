package com.ianmusica.android.data.repository

import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.local.LyricEntity
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.LocalTrackIds
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.network.LyricsProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌词缓存仓库：
 * - L1 64 曲内存 LRU + Single-Flight 并发去重（播放器 / 厂商岛 / 桌面歌词同时读取只触发 1 次 Room/网络 IO）；
 * - L2 Room 缓存统一在 `Dispatchers.IO` 执行查询与 Gson 反序列化，零主线程卡顿；
 * - 缓存过期或解析器升级时自动后台刷新与自愈。
 */
@Singleton
class LyricsCacheRepository internal constructor(
    private val dao: MusicDao,
    private val lyricsProtocol: LyricsProtocol,
    private val scope: CoroutineScope,
) {
    private var appPreferences: AppPreferences? = null
    private var localTrackEnrichmentRepository: LocalTrackEnrichmentRepository? = null

    @Inject
    constructor(
        dao: MusicDao,
        lyricsProtocol: LyricsProtocol,
        @ApplicationScope scope: CoroutineScope,
        appPreferences: AppPreferences,
        localTrackEnrichmentRepository: LocalTrackEnrichmentRepository,
    ) : this(dao, lyricsProtocol, scope) {
        this.appPreferences = appPreferences
        this.localTrackEnrichmentRepository = localTrackEnrichmentRepository
    }

    companion object {
        private const val LYRICS_CACHE_TTL_MS = 7 * 24 * 60 * 60 * 1000L
        /** v3：新增 QQ 音乐 `roma` 粤语注音/日韩音译逐字对齐解析，一次性刷新历史无注音缓存。 */
        private const val CURRENT_LYRIC_CACHE_VERSION = 3
        private const val MAX_L1_LYRICS_ENTRIES = 64
        private val QRC_LEAK_REGEX = Regex("""\(\d+,\d+\)""")

        private val LYRICS_LIST_TYPE: java.lang.reflect.Type =
            object : TypeToken<List<LyricLine>>() {}.type
    }

    private data class CachedLyricsEntry(
        val lyrics: List<LyricLine>,
        val fetchedAt: Long,
    )

    private val gson = Gson()
    private val migrationMutex = Mutex()
    @Volatile
    private var cacheMigrationChecked = false

    private val memoryCache = object : LinkedHashMap<String, CachedLyricsEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedLyricsEntry>?): Boolean =
            size > MAX_L1_LYRICS_ENTRIES
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<List<LyricLine>>>()

    private suspend fun ensureCacheVersionMigrated() {
        if (cacheMigrationChecked) return
        val prefs = appPreferences ?: run {
            cacheMigrationChecked = true
            return
        }
        migrationMutex.withLock {
            if (cacheMigrationChecked) return
            try {
                val stored = prefs.lyricCacheVersionFlow.first()
                if (stored < CURRENT_LYRIC_CACHE_VERSION) {
                    dao.clearAllLyrics()
                    synchronized(memoryCache) { memoryCache.clear() }
                    prefs.saveLyricCacheVersion(CURRENT_LYRIC_CACHE_VERSION)
                    Log.i("LyricsCacheRepository", "歌词解析器升级至 v$CURRENT_LYRIC_CACHE_VERSION，已清理历史旧缓存")
                }
                cacheMigrationChecked = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("LyricsCacheRepository", "歌词缓存版本检查失败，稍后重试", e)
            }
        }
    }

    suspend fun getLyrics(songmid: String): List<LyricLine> {
        if (songmid.isBlank()) return emptyList()

        // 本地歌曲（普通 local:* 与加密 localcrypto:*）：
        // 1. 优先读同目录伴生 .lrc 文件（离线秒出）；
        // 2. 自动匹配在线 QQ 音乐 songmid 后复用完整 QRC 逐字歌词 + 翻译缓存链路（播放器与桌面歌词同步生效）。
        if (LocalTrackIds.isLocalTrackId(songmid)) {
            return resolveLocalTrackLyrics(songmid)
        }

        // 1. L1 内存命中（已确认版本迁移完成时 0 SQLite / 0 Gson）
        if (cacheMigrationChecked) {
            val memHit = synchronized(memoryCache) { memoryCache[songmid] }
            if (memHit != null) {
                if (memHit.fetchedAt > 0 && System.currentTimeMillis() - memHit.fetchedAt > LYRICS_CACHE_TTL_MS) {
                    launchBackgroundRefresh(songmid)
                }
                return memHit.lyrics
            }
        }

        // 2. Single-Flight 并发去重（共享 IO 挂在应用级 scope 上执行，任意调用方取消只退出自身的 await()，
        //    绝不中断或向同曲目其他等待者传播 CancellationException，彻底根治冷启动首曲竞态丢词）
        val newDeferred = CompletableDeferred<List<LyricLine>>()
        val existing = inFlight.putIfAbsent(songmid, newDeferred)
        if (existing != null) {
            return existing.await()
        }

        scope.launch(Dispatchers.IO) {
            try {
                ensureCacheVersionMigrated()
                val memHit = synchronized(memoryCache) { memoryCache[songmid] }
                val resolved = if (memHit != null) {
                    if (memHit.fetchedAt > 0 && System.currentTimeMillis() - memHit.fetchedAt > LYRICS_CACHE_TTL_MS) {
                        launchBackgroundRefresh(songmid)
                    }
                    memHit.lyrics
                } else {
                    loadFromDiskOrNetwork(songmid)
                }
                newDeferred.complete(resolved)
            } catch (t: Throwable) {
                newDeferred.completeExceptionally(t)
            } finally {
                inFlight.remove(songmid, newDeferred)
            }
        }
        return newDeferred.await()
    }

    private suspend fun loadFromDiskOrNetwork(songmid: String): List<LyricLine> = withContext(Dispatchers.IO) {
        val cached = dao.getLyric(songmid)
        if (cached != null) {
            val lyrics = try {
                gson.fromJson<List<LyricLine>>(cached.lyricsJson, LYRICS_LIST_TYPE) ?: emptyList()
            } catch (e: Exception) {
                Log.e("LyricsCacheRepository", "歌词JSON解析失败", e)
                emptyList()
            }
            // 自愈旧版解析器残留的数字标或缺失 endTimeMs 的旧 QRC 缓存
            if (isStaleOrCorruptedCache(lyrics)) {
                val refreshed = fetchAndCacheLyrics(songmid)
                if (refreshed.isNotEmpty()) return@withContext refreshed
            }
            if (lyrics.isNotEmpty()) {
                synchronized(memoryCache) {
                    memoryCache[songmid] = CachedLyricsEntry(lyrics, cached.fetchedAt)
                }
            }
            // 缓存过期：后台去重刷新
            if (cached.fetchedAt > 0 && System.currentTimeMillis() - cached.fetchedAt > LYRICS_CACHE_TTL_MS) {
                launchBackgroundRefresh(songmid)
            }
            return@withContext lyrics
        }
        fetchAndCacheLyrics(songmid)
    }

    private val refreshingInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private fun launchBackgroundRefresh(songmid: String) {
        if (!refreshingInFlight.add(songmid)) return
        scope.launch(Dispatchers.IO) {
            try {
                fetchAndCacheLyrics(songmid)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("LyricsCacheRepository", "歌词后台刷新失败: $songmid", e)
            } finally {
                refreshingInFlight.remove(songmid)
            }
        }
    }

    private fun isStaleOrCorruptedCache(lyrics: List<LyricLine>): Boolean {
        if (lyrics.isEmpty()) return false
        val hasLeakedQrcTag = lyrics.any { line ->
            QRC_LEAK_REGEX.containsMatchIn(line.text) ||
                line.chars.orEmpty().any { QRC_LEAK_REGEX.containsMatchIn(it.text) }
        }
        if (hasLeakedQrcTag) return true
        val hasQrcSyllables = lyrics.any { !it.chars.isNullOrEmpty() }
        val missingEndTime = hasQrcSyllables && lyrics.all { it.endTimeMs <= 0L }
        return missingEndTime
    }

    private suspend fun fetchAndCacheLyrics(songmid: String): List<LyricLine> = withContext(Dispatchers.IO) {
        val fetched = lyricsProtocol.getLyrics(songmid)
        if (fetched.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val json = gson.toJson(fetched)
            dao.insertLyric(LyricEntity(songmid, json, now))
            synchronized(memoryCache) {
                memoryCache[songmid] = CachedLyricsEntry(fetched, now)
            }
        }
        fetched
    }

    private suspend fun resolveLocalTrackLyrics(localId: String): List<LyricLine> {
        val enrichRepo = localTrackEnrichmentRepository ?: return emptyList()
        val sidecar = runCatching { enrichRepo.loadSidecarLyrics(localId) }.getOrDefault(emptyList())
        if (sidecar.isNotEmpty()) {
            synchronized(memoryCache) {
                memoryCache[localId] = CachedLyricsEntry(sidecar, System.currentTimeMillis())
            }
            return sidecar
        }
        val matchedMid = enrichRepo.getMatchedOnlineSongmid(localId)
            ?: enrichRepo.enrichTrack(localId = localId)?.matchedSongmid
            ?: return emptyList()
        if (matchedMid.isBlank() || LocalTrackIds.isLocalTrackId(matchedMid)) return emptyList()
        return getLyrics(matchedMid)
    }

    /** 清除所有歌词缓存（用于翻译功能修复后强制刷新）。 */
    suspend fun clearLyricsCache() {
        synchronized(memoryCache) { memoryCache.clear() }
        dao.clearAllLyrics()
    }
}
