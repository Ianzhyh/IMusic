package com.ianmusica.android.data.repository

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.data.local.StreamUrlCache
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.network.AudioStreamCandidate
import com.ianmusica.android.network.StreamProtocol
import com.ianmusica.android.network.StreamResult
import com.ianmusica.android.network.StreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongFieldUpdater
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
        /** 前台起播/切档时暂时让预加载退出，避免同曲或新曲争抢主源与后备配额。 */
        internal const val FOREGROUND_PREFETCH_YIELD_MS = 1_200L
        private val foregroundBusyUntilMsUpdater = AtomicLongFieldUpdater.newUpdater(StreamUrlCacheRepository::class.java, "foregroundBusyUntilMs")
        /** 实际没有播放器的单独预加载（下载/测试等）也要能在窗口后继续，不因无人再次调度而搁置。 */
        private const val PREFETCH_WAIT_MAX_MS = 2_500L
        private const val PREFETCH_WAIT_POLL_MS = 80L
    }

    private data class MemoryCacheEntry(
        val url: String,
        val actualQuality: AudioQuality,
        val availableQualities: List<AudioQuality>?,
        val fetchedAt: Long,
        val durationMs: Long = 0L,
    )

    /**
     * 独立于调用方的共享取流任务。预加载被切歌取消时只减引用计数；
     * 还有播放/下载在等同曲结果时继续运行，只有最后一个等待者离开才取消上游请求。
     */
    private class InFlightResolution {
        val deferred = CompletableDeferred<StreamResult>()
        /** 在发布到 inFlight 之前就拥有创建者的这一份引用，避免与后来加入者发生计数丢失。 */
        val waiters = AtomicInteger(1)
        @Volatile var job: Job? = null
    }

    /** 返回当前输出设备支持的声道数（立体声手机返回 2，HDMI/多声道外设返回 ≥12）。 */
    fun currentOutputChannels(): Int = streamProtocol.currentOutputChannels()

    private val memoryCache = object : LinkedHashMap<String, MemoryCacheEntry>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MemoryCacheEntry>?): Boolean =
            size > MAX_MEMORY_CACHE_ENTRIES
    }

    /** 并发同键请求合并（key -> 进行中的共享解析任务）。 */
    private val inFlight = ConcurrentHashMap<String, InFlightResolution>()
    /** 引用计数的取得、释放与表项移除必须原子，避免最后一个等待者取消时和新的加入者竞态。 */
    private val inFlightLock = Any()

    /** 最近一次解析是否已穷尽全部可降级档位（供播放错误恢复判断是否跳过重复降级）。 */
    private val exhaustedFallbackBySongmid = ConcurrentHashMap<String, Boolean>()
    /** 仅本次进程诊断用：结果携带来源与是否命中试听，不回写歌曲历史。 */
    private val lastResultBySongmid = ConcurrentHashMap<String, StreamResult>()

    private val lastCleanupAtMs = AtomicLong(0L)
    /** 当前正在为首屏取流的曲目；预解析看到同一首或主源刚忙过时主动让路。 */
    private val foregroundResolutionCount = AtomicInteger(0)
    @Volatile private var foregroundBusyUntilMs: Long = 0L

    // 最近一次解析的音质与按 songmid 精确索引的真实音质
    private val _currentActualQuality = MutableStateFlow(AudioQuality.LOSSLESS)
    val currentActualQuality: StateFlow<AudioQuality> = _currentActualQuality.asStateFlow()

    private val actualQualityBySongmid = object : LinkedHashMap<String, AudioQuality>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AudioQuality>?): Boolean =
            size > 256
    }
    private val _qualityUpdates = MutableSharedFlow<Pair<String, AudioQuality>>(extraBufferCapacity = 16)
    val qualityUpdates: SharedFlow<Pair<String, AudioQuality>> = _qualityUpdates.asSharedFlow()

    /** 当前曲目的流状态：只用于让界面知道“正在换档”，不会把目标档位冒充成已播放的实际档位。 */
    data class ActualQualitySnapshot(
        val songmid: String,
        val quality: AudioQuality,
        val actualUrl: String?,
    )

    /** 以 StateFlow 保存最近一次真实命中：不丢失、也不会把下一首的结果当作当前曲。 */
    private val _actualQualitySnapshots = MutableStateFlow<ActualQualitySnapshot?>(null)
    val actualQualitySnapshots: StateFlow<ActualQualitySnapshot?> = _actualQualitySnapshots.asStateFlow()

    /** songmid → 这首歌实际支持的档位（由上游文件尺寸推导）。 */
    private val availableQualitiesBySongmid = object : LinkedHashMap<String, List<AudioQuality>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<AudioQuality>>?): Boolean =
            size > 256
    }
    private val _availableQualityUpdates =
        MutableSharedFlow<Pair<String, List<AudioQuality>>>(extraBufferCapacity = 16)

    fun getActualQuality(songmid: String): AudioQuality? =
        synchronized(actualQualityBySongmid) { actualQualityBySongmid[songmid] }

    fun getActualStreamUrl(songmid: String): String? =
        synchronized(lastResultBySongmid) { lastResultBySongmid[songmid]?.url }

    fun getAvailableQualities(songmid: String): List<AudioQuality>? =
        synchronized(availableQualitiesBySongmid) { availableQualitiesBySongmid[songmid] }

    /** 最近一次解析该曲目时上游是否已跑完所有降级档位仍无可用地址。 */
    fun wasFallbackExhausted(songmid: String): Boolean = exhaustedFallbackBySongmid[songmid] == true

    fun lastResultFor(songmid: String): StreamResult? = lastResultBySongmid[songmid]

    /**
     * 播放器取流、切档或刚缓冲完成后的短窗口内，让下一首预解析主动让路；
     * 主线程只读 volatile/原子计数，不阻塞播放；窗口过后正常后台预取。
     */
    fun claimPrefetchLead(): Boolean =
        foregroundResolutionCount.get() == 0 && System.currentTimeMillis() >= foregroundBusyUntilMs

    /** 可用音质变化的通知流（songmid → 档位列表），供 UI 就地刷新菜单。 */
    val availableQualityUpdates: SharedFlow<Pair<String, List<AudioQuality>>> =
        _availableQualityUpdates.asSharedFlow()

    /** 播放失败或音质降级前清除该曲目的流地址缓存，避免重试命中同一条坏链接。 */
    suspend fun invalidateCache(songmid: String) {
        if (songmid.isBlank()) return
        cancelInFlight { key -> key.startsWith("$songmid|") }
        synchronized(memoryCache) {
            val iter = memoryCache.keys.iterator()
            while (iter.hasNext()) {
                if (iter.next().startsWith("$songmid|")) iter.remove()
            }
        }
        synchronized(actualQualityBySongmid) { actualQualityBySongmid.remove(songmid) }
        if (_actualQualitySnapshots.value?.songmid == songmid) _actualQualitySnapshots.value = null
        synchronized(availableQualitiesBySongmid) { availableQualitiesBySongmid.remove(songmid) }
        exhaustedFallbackBySongmid.remove(songmid)
        lastResultBySongmid.remove(songmid)
        try {
            dao.deleteStreamUrlCacheForSong(songmid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** 登录、登出或 VIP 状态变化时清空全部流地址缓存，避免旧权限下的试听/低质链接继续残留 15 分钟。 */
    suspend fun clearAllUrlCache() {
        cancelInFlight { true }
        synchronized(memoryCache) { memoryCache.clear() }
        synchronized(actualQualityBySongmid) { actualQualityBySongmid.clear() }
        _actualQualitySnapshots.value = null
        synchronized(availableQualitiesBySongmid) { availableQualitiesBySongmid.clear() }
        exhaustedFallbackBySongmid.clear()
        lastResultBySongmid.clear()
        streamProtocol.clearMetaCache()
        try {
            dao.clearExpiredStreamUrls(Long.MAX_VALUE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private fun cancelInFlight(predicate: (String) -> Boolean) {
        val removed = synchronized(inFlightLock) {
            val iterator = inFlight.entries.iterator()
            val toCancel = ArrayList<InFlightResolution>()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (!predicate(entry.key)) continue
                iterator.remove()
                toCancel += entry.value
            }
            toCancel
        }
        removed.forEach { it.job?.cancel(); it.deferred.cancel() }
    }

    /**
     * 下一首预解析专用入口：填充 L1 与 Room 缓存，但绝不覆盖 `_currentActualQuality`，
     * 防止正在播放曲目的音质铭牌被下一首预取篡改。
     */
    suspend fun prefetchStreamUrl(
        songmid: String,
        mediaMid: String? = null,
    ): String? {
        // 等前台起播窗口结束后再开始预取；等待本身可取消，不会占源站配额。
        val deadlineNs = System.nanoTime() + PREFETCH_WAIT_MAX_MS * 1_000_000L
        while (!claimPrefetchLead()) {
            if (System.nanoTime() >= deadlineNs) return null
            kotlinx.coroutines.delay(PREFETCH_WAIT_POLL_MS)
        }
        return resolveInternal(
            songmid = songmid,
            mediaMid = mediaMid,
            maxQualityOverride = null,
            bypassCache = false,
            updateCurrentQuality = false,
        )
    }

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

    /** 手动换档必须真实取到目标 URL：允许同档位磁盘缓存复用，但只按实际 URL 核验，不把旧档位/未知扩展名冒充目标。 */
    internal suspend fun getExactQualityStreamUrl(
        songmid: String,
        targetQuality: AudioQuality,
        mediaMid: String? = null,
    ): String? {
        // 手动选择必须重新取得同档位的新鲜签名 URL，并保留真实 durationMs；不把旧缓存标签当作已命中目标档。
        // 播放器缓存清理由 ViewModel 同步执行；这里只做严格取流，避免拿回旧 AAC/旧码率。
        val resolved = streamProtocol.getStreamUrl(
            songmid = songmid,
            mediaMid = mediaMid?.takeIf { it.isNotBlank() },
            maxQualityOverride = targetQuality,
            strictTarget = true,
        )
        val url = resolved.url
        val accepted = url != null && resolved.source != StreamSource.NONE && !resolved.trialRejected &&
            resolved.quality == targetQuality && AudioQuality.fromStreamUrl(url) == targetQuality &&
            (resolved.source == StreamSource.OFFICIAL ||
                AudioStreamCandidate.acceptsCandidate(url, requireOfficialHost = true).accepted)
        if (!accepted || url == null) {
            // 换档失败保留当前正在播放的 URL 与真实档位；失败只记录在返回值里，不能污染当前曲目状态或触发降级跳歌。
            return null
        }
        val now = System.currentTimeMillis()
        val normalizedMediaMid = mediaMid?.takeIf { it.isNotBlank() }
        val effectiveMediaMid = normalizedMediaMid ?: songmid
        val actual = targetQuality
        recordQualityHit(songmid, actual, resolved.availableQualities, updateCurrentQuality = true, actualUrl = url)
        lastResultBySongmid[songmid] = resolved.copy(url = url, quality = targetQuality, trialRejected = false, exhaustedFallback = false)
        exhaustedFallbackBySongmid[songmid] = false
        val entry = MemoryCacheEntry(url, actual, resolved.availableQualities, now)
        synchronized(memoryCache) {
            memoryCache[memoryKey(songmid, effectiveMediaMid, actual.prefKey)] = entry
            val activePrefKey = runCatching { prefs.activeAudioQualityFlow.value }.getOrNull()
                ?: prefs.audioQualityStateFlow.value
            if (!AudioQuality.isAutoPreference(activePrefKey) && activePrefKey == actual.prefKey) {
                memoryCache[memoryKey(songmid, effectiveMediaMid, activePrefKey)] = entry
            }
        }
        dao.insertStreamUrl(StreamUrlCache(songmid, effectiveMediaMid, url, actual.prefKey, now))
        maybeScheduleExpiredCleanup(now)
        return url
    }

    data class ResolvedDownloadStream(
        val url: String,
        val actualQuality: AudioQuality,
        val fellBack: Boolean,
    )

    /**
     * 离线下载专用取流入口：
     * - 支持指定目标音质 [preferredQuality]（未指定时复用常规播放音质偏好）；
     * - 指定目标音质时采用 `strictTarget = false`，优先尝试目标档并在曲目/账号不支持时自动回退至不高于目标的最高可用档；
     * - 全程不写入 `_currentActualQuality`，绝不污染当前正在播放歌曲的音质铭牌。
     */
    suspend fun resolveForDownload(
        songmid: String,
        mediaMid: String? = null,
        preferredQuality: AudioQuality? = null,
    ): ResolvedDownloadStream? {
        if (songmid.isBlank()) return null
        val normalizedMediaMid = mediaMid?.takeIf { it.isNotBlank() }
        if (preferredQuality != null) {
            val resolved = streamProtocol.getStreamUrl(
                songmid = songmid,
                mediaMid = normalizedMediaMid,
                maxQualityOverride = preferredQuality,
                strictTarget = false,
            )
            val url = resolved.url ?: return null
            val accepted = resolved.source != StreamSource.NONE && !resolved.trialRejected &&
                (resolved.source == StreamSource.OFFICIAL ||
                    AudioStreamCandidate.acceptsCandidate(url, requireOfficialHost = true).accepted)
            if (!accepted) return null
            val actual = AudioQuality.fromStreamUrl(url) ?: resolved.quality
            return ResolvedDownloadStream(
                url = url,
                actualQuality = actual,
                fellBack = actual != preferredQuality,
            )
        }
        val url = resolveInternal(
            songmid = songmid,
            mediaMid = normalizedMediaMid,
            maxQualityOverride = null,
            bypassCache = false,
            updateCurrentQuality = false,
        ) ?: return null
        val actual = AudioQuality.fromStreamUrl(url)
            ?: getActualQuality(songmid)
            ?: AudioQuality.fromPrefKey(prefs.audioQualityStateFlow.value)
        return ResolvedDownloadStream(
            url = url,
            actualQuality = actual,
            fellBack = false,
        )
    }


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
        // 用户点击后立即切到新选择；DataStore 回显晚到不能把本次强制取流又归到旧音质。
        // 不直接读 optional activeAudioQualityFlow：部分测试以 relaxed mock 构造仓库，未桩接的 StateFlow 返回 null 会导致拆箱异常。
        val activeQuality = runCatching { prefs.activeAudioQualityFlow.value }.getOrNull()
        val cacheQualityKey = maxQualityOverride?.prefKey ?: activeQuality ?: prefs.audioQualityStateFlow.value
        val normalizedMediaMid = mediaMid?.takeIf { it.isNotBlank() }
        val effectiveMediaMid = normalizedMediaMid ?: songmid
        val memKey = memoryKey(songmid, effectiveMediaMid, cacheQualityKey)
        val now = System.currentTimeMillis()
        val foreground = updateCurrentQuality
        if (foreground) {
            foregroundResolutionCount.incrementAndGet()
            foregroundBusyUntilMs = now + FOREGROUND_PREFETCH_YIELD_MS
        }
        try {
            return resolveWithCacheAndSingleFlight(
                songmid, maxQualityOverride, bypassCache, updateCurrentQuality, cacheUnderPreferredKey,
                cacheQualityKey, normalizedMediaMid, effectiveMediaMid, memKey, now,
            )
        } finally {
            if (foreground) {
                foregroundResolutionCount.decrementAndGet()
                // 等待共享解析时其它前台取流可能刚开始，不能用一个已结束请求的完成时刻缩短或覆盖仍在进行的窗口。
                val yieldUntil = System.currentTimeMillis() + FOREGROUND_PREFETCH_YIELD_MS
                var previous: Long
                do {
                    previous = foregroundBusyUntilMs
                    if (previous >= yieldUntil) break
                } while (!foregroundBusyUntilMsUpdater.compareAndSet(this, previous, yieldUntil))
            }
        }
    }

    private suspend fun resolveWithCacheAndSingleFlight(
        songmid: String,
        maxQualityOverride: AudioQuality?,
        bypassCache: Boolean,
        updateCurrentQuality: Boolean,
        cacheUnderPreferredKey: Boolean,
        cacheQualityKey: String,
        normalizedMediaMid: String?,
        effectiveMediaMid: String,
        memKey: String,
        now: Long,
    ): String? {
        // 1. L1 内存缓存（0 SQLite I/O）
        if (!bypassCache && maxQualityOverride == null) {
            val memHit = synchronized(memoryCache) { memoryCache[memKey] }
            if (memHit != null && now - memHit.fetchedAt < STREAM_URL_CACHE_TTL_MS) {
                // L1 命中保留校验时长与实际 URL，避免复用缓存时丢失 AAC 高品质铭牌或实际流地址。
                if (memHit.durationMs > 0L) {
                    lastResultBySongmid[songmid] = StreamResult(
                        url = memHit.url, quality = memHit.actualQuality,
                        availableQualities = memHit.availableQualities ?: AudioQuality.SELECTABLE_TIERS,
                        source = lastResultBySongmid[songmid]?.takeIf { it.url == memHit.url }?.source ?: StreamSource.OTHER,
                        durationMs = memHit.durationMs,
                    )
                } else {
                    lastResultBySongmid[songmid] = StreamResult(
                        url = memHit.url, quality = memHit.actualQuality,
                        availableQualities = memHit.availableQualities ?: AudioQuality.SELECTABLE_TIERS,
                        source = lastResultBySongmid[songmid]?.takeIf { it.url == memHit.url }?.source ?: StreamSource.OTHER,
                    )
                }
                recordQualityHit(songmid, memHit.actualQuality, memHit.availableQualities, updateCurrentQuality, memHit.url)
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
                lastResultBySongmid[songmid] = StreamResult(
                    url = cachedUrl,
                    quality = actualQuality,
                    availableQualities = getAvailableQualities(songmid) ?: AudioQuality.SELECTABLE_TIERS,
                    source = StreamSource.OTHER,
                )
                recordQualityHit(songmid, actualQuality, null, updateCurrentQuality, cachedUrl)
                exhaustedFallbackBySongmid[songmid] = false
                maybeScheduleExpiredCleanup(now)
                return cachedUrl
            }
        }

        // 3. Single-Flight 网络解析（同键并发去重；bypassCache 时独立执行）。
        // 共享任务在 application scope 中运行：取消预加载或某个调用方不会取消正在为播放器取流的任务。
        val result: StreamResult = if (bypassCache) {
            streamProtocol.getStreamUrl(
                songmid = songmid,
                mediaMid = normalizedMediaMid,
                maxQualityOverride = maxQualityOverride,
            )
        } else {
            // 创建时引用计数已为 1；取得引用与发布/移除在同一把锁内完成，不会丢失等待者或遗留孤立任务。
            val shared = synchronized(inFlightLock) {
                val existing = inFlight[memKey]
                if (existing != null) {
                    existing.waiters.incrementAndGet()
                    existing
                } else {
                    val fresh = InFlightResolution()
                    inFlight[memKey] = fresh
                    val job = scope.launch(start = CoroutineStart.LAZY) {
                        try {
                            val fetched = streamProtocol.getStreamUrl(
                                songmid = songmid,
                                mediaMid = normalizedMediaMid,
                                maxQualityOverride = maxQualityOverride,
                            )
                            fresh.deferred.complete(fetched)
                        } catch (t: Throwable) {
                            fresh.deferred.completeExceptionally(t)
                        } finally {
                            synchronized(inFlightLock) {
                                if (inFlight[memKey] === fresh) inFlight.remove(memKey)
                            }
                        }
                    }
                    fresh.job = job
                    job.invokeOnCompletion { cause ->
                        if (!fresh.deferred.isCompleted) {
                            fresh.deferred.completeExceptionally(
                                cause ?: CancellationException("stream resolution cancelled"),
                            )
                        }
                    }
                    job.start()
                    fresh
                }
            }
            try {
                shared.deferred.await()
            } finally {
                val cancelOrphan = synchronized(inFlightLock) {
                    if (shared.waiters.decrementAndGet() == 0 && !shared.deferred.isCompleted) {
                        if (inFlight[memKey] === shared) inFlight.remove(memKey)
                        true
                    } else false
                }
                if (cancelOrphan) {
                    shared.job?.cancel()
                    shared.deferred.cancel()
                }
            }
        }

        val url = result.url
        val acceptedUrl = url?.takeIf {
            result.source == StreamSource.OFFICIAL || AudioStreamCandidate.acceptsCandidate(it, requireOfficialHost = true).accepted
        }
        if (url != null && acceptedUrl == null) {
            val trial = AudioStreamCandidate.isTrialFile(url)
            lastResultBySongmid[songmid] = StreamResult(null, result.quality, exhaustedFallback = true, trialRejected = trial, source = StreamSource.NONE)
            exhaustedFallbackBySongmid[songmid] = true
            return null
        }
        val actualQuality = AudioQuality.fromStreamUrl(acceptedUrl) ?: result.quality
        exhaustedFallbackBySongmid[songmid] = result.exhaustedFallback && acceptedUrl == null
        if (acceptedUrl == null && url == null && result.trialRejected) {
            lastResultBySongmid[songmid] = result.copy(url = null, trialRejected = true)
        } else if (acceptedUrl != null) {
            // 保存真实可播地址供界面读取实际音质（AAC 高品质等），不能把下一首预取的结果当成当前曲。
            lastResultBySongmid[songmid] = result.copy(url = acceptedUrl, quality = actualQuality, trialRejected = false)
        } else {
            lastResultBySongmid.remove(songmid)
        }
        recordQualityHit(songmid, actualQuality, result.availableQualities, updateCurrentQuality, acceptedUrl)

        if (acceptedUrl != null) {
            val fetchedNow = System.currentTimeMillis()
            synchronized(memoryCache) {
                val entry = MemoryCacheEntry(
                    acceptedUrl, actualQuality, result.availableQualities, fetchedNow,
                    durationMs = result.durationMs,
                )
                memoryCache[memoryKey(songmid, effectiveMediaMid, actualQuality.prefKey)] = entry
                if (maxQualityOverride == null) {
                    memoryCache[memKey] = entry
                } else if (cacheUnderPreferredKey) {
                    memoryCache[memKey] = entry
                    val currentPrefKey = runCatching { prefs.activeAudioQualityFlow.value }.getOrNull()
                        ?: prefs.audioQualityStateFlow.value
                    memoryCache[memoryKey(songmid, effectiveMediaMid, currentPrefKey)] = entry
                }
            }
            dao.insertStreamUrl(
                StreamUrlCache(
                    songmid = songmid,
                    mediaMid = effectiveMediaMid,
                    url = acceptedUrl,
                    quality = actualQuality.prefKey,
                    fetchedAt = fetchedNow
                )
            )
            if (maxQualityOverride == null && cacheQualityKey != actualQuality.prefKey) {
                dao.insertStreamUrl(
                    StreamUrlCache(
                        songmid = songmid,
                        mediaMid = effectiveMediaMid,
                        url = acceptedUrl,
                        quality = cacheQualityKey,
                        fetchedAt = fetchedNow
                    )
                )
            }
        }

        maybeScheduleExpiredCleanup(now)
        return acceptedUrl
    }

    private fun recordQualityHit(
        songmid: String,
        actualQuality: AudioQuality,
        availableQualities: List<AudioQuality>?,
        updateCurrentQuality: Boolean,
        actualUrl: String? = lastResultBySongmid[songmid]?.url,
    ) {
        synchronized(actualQualityBySongmid) { actualQualityBySongmid[songmid] = actualQuality }
        if (updateCurrentQuality) {
            _currentActualQuality.value = actualQuality
            // 仅在真正服务当前播放曲目（而非下一首预取）时更新全局当前音质快照，避免预取覆盖正在播放的音质徽章。
            _qualityUpdates.tryEmit(songmid to actualQuality)
            _actualQualitySnapshots.value = ActualQualitySnapshot(
                songmid = songmid, quality = actualQuality, actualUrl = actualUrl,
            )
        }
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
