package com.ianmusica.android.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.LocalTrackIds
import com.ianmusica.android.domain.PlaylistItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 下一首智能预加载器：
 * 1. **全网预解析下一首流地址**：切歌稳定 400ms 后在后台静默解析下一曲直链并写入 L1+Room 缓存
 *   （不覆盖当前正在播放曲目的音质铭牌），手动点「下一首」时 0 API RTT；
 * 2. **仅 Wi-Fi 预缓冲下一首前 ~1.5MB 音频头**：在非计量 Wi-Fi 环境下，利用 Media3 [CacheWriter]
 *   将下一首开头 1.5MB 写入共享 [MediaDownloadCache]（使用与 [IanMusicService] 完全一致的缓存键），
 *   手动切歌时直接命中磁盘实现 < 50ms 秒出声，同时绝不消耗蜂窝流量。
 */
@UnstableApi
@Singleton
class NextTrackPreloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamUrlCacheRepository: StreamUrlCacheRepository,
    private val mediaDownloadCache: MediaDownloadCache,
    @ApplicationScope private val scope: CoroutineScope,
) {
    companion object {
        private const val TAG = "NextTrackPreloader"
        /** 稳定切歌 150ms 后启动预解析；切歌瞬间直接取消上一条，不再多等 400ms。 */
        internal const val PRELOAD_DEBOUNCE_MS = 150L
        /** 前台取流或切档窗口内等待让路，窗口结束后继续预解析下一首。 */
        internal const val PRELOAD_LEAD_WAIT_MS = 1_800L
        internal const val PRELOAD_LEAD_POLL_MS = 80L
        /** Wi-Fi 下预缓冲下一首前 1.5MB（约覆盖 320k 35 秒或无损 FLAC 12 秒，足以秒开）。 */
        private const val WIFI_HEAD_PREFETCH_BYTES = 1536L * 1024L
        private const val CACHE_FRAGMENT_SIZE_BYTES = 512L * 1024L
        private const val AUDIO_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }

    /** 独立无 Cookie 的音频预缓冲客户端（共享连接池与 HTTP/2，不向第三方 CDN 透传 QQ Cookie）。 */
    private val prefetchOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var activeCancelFlag: AtomicBoolean? = null

    @Volatile
    private var lastPreloadedKey: String = ""

    /** 安排预加载下一曲；连续快速切歌会自动取消上一次任务。 */
    fun scheduleNext(item: PlaylistItem?) {
        cancel()
        if (item == null) return
        val songmid = item.songmid.trim()
        if (songmid.isEmpty() || LocalTrackIds.isLocalTrackId(songmid)) return
        if (MediaUriResolver.isLocalUri(item.streamUrl)) return

        val mediaMid = item.mediaMid?.takeIf { it.isNotBlank() }
        val key = "$songmid|${mediaMid.orEmpty()}"
        val cancelFlag = AtomicBoolean(false)
        activeCancelFlag = cancelFlag
        activeJob = scope.launch(Dispatchers.IO) {
            delay(PRELOAD_DEBOUNCE_MS)
            if (cancelFlag.get()) return@launch
            // 前台正在起播/切档时先让路；当前曲目出链并稳定后，再继续预解析下一首，不放弃预热机会。
            val leadDeadlineNs = System.nanoTime() + PRELOAD_LEAD_WAIT_MS * 1_000_000L
            while (!streamUrlCacheRepository.claimPrefetchLead()) {
                if (cancelFlag.get()) return@launch
                if (System.nanoTime() >= leadDeadlineNs) return@launch
                delay(PRELOAD_LEAD_POLL_MS)
            }
            try {
                // 1. 全网预解析下一首流地址（不覆盖当前播放曲目的音质铭牌）
                val resolvedUrl = streamUrlCacheRepository.prefetchStreamUrl(songmid, mediaMid)
                if (resolvedUrl.isNullOrBlank() || cancelFlag.get()) return@launch
                if (MediaUriResolver.isLocalUri(resolvedUrl)) return@launch

                // 2. 仅 Wi-Fi / 非计量网络预缓冲前 1.5MB 音频头到 SimpleCache
                if (isWifiOrUnmetered() && key != lastPreloadedKey) {
                    preloadHeadBytes(songmid, resolvedUrl, cancelFlag)
                    if (!cancelFlag.get()) {
                        lastPreloadedKey = key
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "下一首预加载跳过 songmid=$songmid: ${e.message}")
            }
        }
    }

    fun cancel() {
        activeCancelFlag?.set(true)
        activeCancelFlag = null
        activeJob?.cancel()
        activeJob = null
    }

    /** 实际进入播放缓冲时让出带宽：取消预取，未完成的共享取流仍可继续为当前曲目服务。 */
    fun yieldForForegroundPlayback() {
        cancel()
    }

    private suspend fun preloadHeadBytes(
        songmid: String,
        resolvedUrl: String,
        cancelFlag: AtomicBoolean,
    ) = withContext(Dispatchers.IO) {
        val cache = mediaDownloadCache.cache ?: return@withContext
        val cacheKey = MediaDownloadCache.buildCacheKey(songmid, resolvedUrl)
        // 若该曲目开头已缓存 >= 512KB，直接跳过，避免重复请求
        val cachedBytes = runCatching { cache.getCachedBytes(cacheKey, 0L, WIFI_HEAD_PREFETCH_BYTES) }
            .getOrDefault(0L)
        if (cachedBytes >= CACHE_FRAGMENT_SIZE_BYTES) {
            return@withContext
        }

        val upstream = OkHttpDataSource.Factory(prefetchOkHttpClient)
            .setUserAgent(AUDIO_USER_AGENT)
        val cacheDataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setCacheWriteDataSinkFactory(
                CacheDataSink.Factory()
                    .setCache(cache)
                    .setFragmentSize(CACHE_FRAGMENT_SIZE_BYTES),
            )
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()

        val dataSpec = DataSpec.Builder()
            .setUri(Uri.parse(resolvedUrl))
            .setPosition(0L)
            .setLength(WIFI_HEAD_PREFETCH_BYTES)
            .setKey(cacheKey)
            .build()

        val writer = CacheWriter(
            cacheDataSource,
            dataSpec,
            ByteArray(32 * 1024),
            null,
        )
        try {
            if (cancelFlag.get()) return@withContext
            // 协程取消时主动调用 writer.cancel() 打断阻塞读
            val cancelHook = kotlinx.coroutines.currentCoroutineContext()[Job]?.invokeOnCompletion {
                cancelFlag.set(true)
                writer.cancel()
            }
            try {
                writer.cache()
                Log.d(TAG, "Wi-Fi 预缓冲下一首头部完成: $cacheKey")
            } finally {
                cancelHook?.dispose()
            }
        } catch (e: CancellationException) {
            writer.cancel()
            throw e
        } catch (e: Exception) {
            if (!cancelFlag.get()) {
                Log.d(TAG, "Wi-Fi 预缓冲中断 $cacheKey: ${e.message}")
            }
        }
    }

    private fun isWifiOrUnmetered(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
