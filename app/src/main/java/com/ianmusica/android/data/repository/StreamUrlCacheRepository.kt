package com.ianmusica.android.data.repository

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.data.local.StreamUrlCache
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.network.StreamProtocol
import com.ianmusica.android.network.StreamResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 流地址缓存仓库：
 * - L1 内存有界 LRU（128 条 / 15min TTL）+ Room L2 持久化双层缓存，消除拖动/重连时的 SQLite 阻塞；
 * - 统一把空串 `""` `mediaMid` 归一化为 `songmid`，彻底根除 `playSong()` 与 `ResolvingDataSource` 的 2 倍缓存穿透；
 * - Single-Flight 并发请求合并，同一曲目同时被播放、预加载、下载请求时只发一次网络；
 * - 过期记录清理节流至 5 分钟一次，避免每次命中缓存都触发表级 DELETE 事务。
 */
@Singleton
class StreamUrlCacheRepository @Inject constructor(
    private val dao: MusicDao,
    private val streamProtocol: StreamProtocol,
    private val prefs: AppPreferences,
    @ApplicationScope private val scope: CoroutineScope
) {
    companion object {
        private const val STREAM_URL_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val MAX_MEMORY_CACHE_ENTRIES = 128
        private const val CLEANUP_INTERVAL_MS = 5 * 60 * 1000L
    }

    private data class MemoryCacheEntry(
        val url: String,
        val actualQuality: AudioQuality,
        val availableQualities: List<AudioQuality>?,
        val fetchedAt: Long,
    )

    private val memoryCache = object : LinkedHashMap<String, MemoryCacheEntry>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MemoryCacheEntry>?): Boolean =
            size > MAX_MEMORY_CACHE_ENTRIES
    }

    /** 并发同键请求合并（key -> 进行中的网络解析结果）。 */
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<StreamResult>>()

    /** 最近一次解析是否已穷尽全部可降级档位（供播放错误恢复判断是否跳过重复降级）。 */
    private val exhaustedFallbackBySongmid = ConcurrentHashMap<String, Boolean>()

    private val lastCleanupAtMs = AtomicLong(0L)

    // 最近一次解析的音质与按 songmid 精确索引的真实音质
    private val _currentActualQuality = MutableStateFlow(AudioQuality.LOSSLESS)
    val currentActualQuality: StateFlow<AudioQuality> = _currentActualQuality.asStateFlow()

    private val actualQualityBySongmid = object : LinkedHashMap<String, AudioQuality>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AudioQuality>?): Boolean =
            size > 256
    }
    private val _qualityUpdates = MutableSharedFlow<Pair<String, AudioQuality>>(extraBufferCapacity = 16)
    val qualityUpdates: SharedFlow<Pair<String, AudioQuality>> = _qualityUpdates.asSharedFlow()

    /** songmid → 这首歌实际支持的档位（由上游文件尺寸推导）。 */
    private val availableQualitiesBySongmid = object : LinkedHashMap<String, List<AudioQuality>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<AudioQuality>>?): Boolean =
            size > 256
    }
    private val _availableQualityUpdates =
        MutableSharedFlow<Pair<String, List<AudioQuality>>>(extraBufferCapacity = 16)

    fun getActualQuality(songmid: String): AudioQuality? =
        synchronized(actualQualityBySongmid) { actualQualityBySongmid[songmid] }

    fun getAvailableQualities(songmid: String): List<AudioQuality>? =
        synchronized(availableQualitiesBySongmid) { availableQualitiesBySongmid[songmid] }

    /** 最近一次解析该曲目时上游是否已跑完所有降级档位仍无可用地址。 */
    fun wasFallbackExhausted(songmid: String): Boolean = exhaustedFallbackBySongmid[songmid] == true

    /** 可用音质变化的通知流（songmid → 档位列表），供 UI 就地刷新菜单。 */
    val availableQualityUpdates: SharedFlow<Pair<String, List<AudioQuality>>> =
        _availableQualityUpdates.asSharedFlow()

    /** 播放失败或音质降级前清除该曲目的流地址缓存，避免重试命中同一条坏链接。 */
    suspend fun invalidateCache(songmid: String) {
        if (songmid.isBlank()) return
        synchronized(memoryCache) {
            val iter = memoryCache.keys.iterator()
            while (iter.hasNext()) {
                if (iter.next().startsWith("$songmid|")) iter.remove()
            }
        }
        synchronized(actualQualityBySongmid) { actualQualityBySongmid.remove(songmid) }
        synchronized(availableQualitiesBySongmid) { availableQualitiesBySongmid.remove(songmid) }
        exhaustedFallbackBySongmid.remove(songmid)
        try {
            dao.deleteStreamUrlCacheForSong(songmid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** 登录、登出或 VIP 状态变化时清空全部流地址缓存，避免旧权限下的试听/低质链接继续残留 15 分钟。 */
    suspend fun clearAllUrlCache() {
        synchronized(memoryCache) { memoryCache.clear() }
        synchronized(actualQualityBySongmid) { actualQualityBySongmid.clear() }
        synchronized(availableQualitiesBySongmid) { availableQualitiesBySongmid.clear() }
        exhaustedFallbackBySongmid.clear()
        streamProtocol.clearMetaCache()
        try {
            dao.clearExpiredStreamUrls(Long.MAX_VALUE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /**
     * 下一首预解析专用入口：填充 L1 与 Room 缓存，但绝不覆盖 `_currentActualQuality`，
     * 防止正在播放曲目的音质铭牌被下一首预取篡改。
     */
    suspend fun prefetchStreamUrl(
        songmid: String,
        mediaMid: String? = null,
    ): String? = resolveInternal(
        songmid = songmid,
        mediaMid = mediaMid,
        maxQualityOverride = null,
        bypassCache = false,
        updateCurrentQuality = false,
    )

    suspend fun getStreamUrl(
        songmid: String,
        mediaMid: String? = null,
        maxQualityOverride: AudioQuality? = null,
        bypassCache: Boolean = false,
        cacheUnderPreferredKey: Boolean = false,
    ): String? = resolveInternal(
        songmid = songmid,
        mediaMid = mediaMid,
        maxQualityOverride = maxQualityOverride,
        bypassCache = bypassCache,
        updateCurrentQuality = true,
        cacheUnderPreferredKey = cacheUnderPreferredKey,
    )

    private fun memoryKey(songmid: String, effectiveMediaMid: String, cacheQualityKey: String): String =
        "$songmid|$effectiveMediaMid|$cacheQualityKey"

    private suspend fun resolveInternal(
        songmid: String,
        mediaMid: String?,
        maxQualityOverride: AudioQuality?,
        bypassCache: Boolean,
        updateCurrentQuality: Boolean,
        cacheUnderPreferredKey: Boolean = false,
    ): String? {
        val cacheQualityKey = maxQualityOverride?.prefKey ?: prefs.audioQualityStateFlow.value
        val normalizedMediaMid = mediaMid?.takeIf { it.isNotBlank() }
        val effectiveMediaMid = normalizedMediaMid ?: songmid
        val memKey = memoryKey(songmid, effectiveMediaMid, cacheQualityKey)
        val now = System.currentTimeMillis()

        // 1. L1 内存缓存（0 SQLite I/O）
        if (!bypassCache && maxQualityOverride == null) {
            val memHit = synchronized(memoryCache) { memoryCache[memKey] }
            if (memHit != null && now - memHit.fetchedAt < STREAM_URL_CACHE_TTL_MS) {
                recordQualityHit(songmid, memHit.actualQuality, memHit.availableQualities, updateCurrentQuality)
                exhaustedFallbackBySongmid[songmid] = false
                maybeScheduleExpiredCleanup(now)
                return memHit.url
            }
        }

        // 2. L2 Room 缓存
        var cachedUrl: String? = null
        if (!bypassCache && maxQualityOverride == null) {
            val cached = dao.getStreamUrlCache(songmid, effectiveMediaMid, cacheQualityKey)
            if (cached != null && now - cached.fetchedAt < STREAM_URL_CACHE_TTL_MS) {
                cachedUrl = cached.url
                val actualQuality = AudioQuality.fromStreamUrl(cachedUrl) ?: AudioQuality.fromPrefKey(cacheQualityKey)
                synchronized(memoryCache) {
                    memoryCache[memKey] = MemoryCacheEntry(
                        url = cachedUrl,
                        actualQuality = actualQuality,
                        availableQualities = getAvailableQualities(songmid),
                        fetchedAt = cached.fetchedAt,
                    )
                }
                recordQualityHit(songmid, actualQuality, null, updateCurrentQuality)
                exhaustedFallbackBySongmid[songmid] = false
                maybeScheduleExpiredCleanup(now)
                return cachedUrl
            }
        }

        // 3. Single-Flight 网络解析（同键并发去重；bypassCache 时独立执行）
        val result: StreamResult = if (bypassCache) {
            streamProtocol.getStreamUrl(
                songmid = songmid,
                mediaMid = normalizedMediaMid,
                maxQualityOverride = maxQualityOverride,
            )
        } else {
            val newDeferred = CompletableDeferred<StreamResult>()
            val existing = inFlight.putIfAbsent(memKey, newDeferred)
            if (existing != null) {
                existing.await()
            } else {
                try {
                    val fetched = streamProtocol.getStreamUrl(
                        songmid = songmid,
                        mediaMid = normalizedMediaMid,
                        maxQualityOverride = maxQualityOverride,
                    )
                    newDeferred.complete(fetched)
                    fetched
                } catch (t: Throwable) {
                    newDeferred.completeExceptionally(t)
                    throw t
                } finally {
                    inFlight.remove(memKey, newDeferred)
                }
            }
        }

        val url = result.url
        val actualQuality = AudioQuality.fromStreamUrl(url) ?: result.quality
        exhaustedFallbackBySongmid[songmid] = result.exhaustedFallback && url == null
        recordQualityHit(songmid, actualQuality, result.availableQualities, updateCurrentQuality)

        if (url != null) {
            val fetchedNow = System.currentTimeMillis()
            synchronized(memoryCache) {
                val entry = MemoryCacheEntry(url, actualQuality, result.availableQualities, fetchedNow)
                memoryCache[memoryKey(songmid, effectiveMediaMid, actualQuality.prefKey)] = entry
                if (maxQualityOverride == null) {
                    memoryCache[memKey] = entry
                } else if (cacheUnderPreferredKey) {
                    memoryCache[memKey] = entry
                    val currentPrefKey = prefs.audioQualityStateFlow.value
                    memoryCache[memoryKey(songmid, effectiveMediaMid, currentPrefKey)] = entry
                }
            }
            dao.insertStreamUrl(
                StreamUrlCache(
                    songmid = songmid,
                    mediaMid = effectiveMediaMid,
                    url = url,
                    quality = actualQuality.prefKey,
                    fetchedAt = fetchedNow
                )
            )
            if (maxQualityOverride == null && cacheQualityKey != actualQuality.prefKey) {
                dao.insertStreamUrl(
                    StreamUrlCache(
                        songmid = songmid,
                        mediaMid = effectiveMediaMid,
                        url = url,
                        quality = cacheQualityKey,
                        fetchedAt = fetchedNow
                    )
                )
            }
        }

        maybeScheduleExpiredCleanup(now)
        return url
    }

    private fun recordQualityHit(
        songmid: String,
        actualQuality: AudioQuality,
        availableQualities: List<AudioQuality>?,
        updateCurrentQuality: Boolean,
    ) {
        synchronized(actualQualityBySongmid) { actualQualityBySongmid[songmid] = actualQuality }
        if (updateCurrentQuality) {
            _currentActualQuality.value = actualQuality
        }
        _qualityUpdates.tryEmit(songmid to actualQuality)
        if (availableQualities != null) {
            synchronized(availableQualitiesBySongmid) { availableQualitiesBySongmid[songmid] = availableQualities }
            _availableQualityUpdates.tryEmit(songmid to availableQualities)
        }
    }

    private fun maybeScheduleExpiredCleanup(now: Long) {
        val prev = lastCleanupAtMs.get()
        if (now - prev >= CLEANUP_INTERVAL_MS && lastCleanupAtMs.compareAndSet(prev, now)) {
            scope.launch {
                runCatching { dao.clearExpiredStreamUrls(now - STREAM_URL_CACHE_TTL_MS) }
            }
        }
    }
}
