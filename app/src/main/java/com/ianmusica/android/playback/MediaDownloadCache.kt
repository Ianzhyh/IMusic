package com.ianmusica.android.playback

import android.content.Context
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.AudioQuality
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.TreeSet
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 可在运行时动态调整上限的 LRU 缓存淘汰器：
 * 用户在设置页更改「在线音频缓存上限」（200MB / 512MB / 1GB / 2GB）时，
 * 立即更新阈值并按最近最少使用顺序淘汰超限分片，无需重启应用或重建 SimpleCache。
 */
@UnstableApi
internal class DynamicLruCacheEvictor(initialMaxBytes: Long) : CacheEvictor {

    @Volatile
    private var maxBytes: Long = initialMaxBytes.coerceAtLeast(MIN_CACHE_BYTES)

    private val leastRecentlyUsed = TreeSet<CacheSpan> { lhs, rhs ->
        val diff = lhs.lastTouchTimestamp - rhs.lastTouchTimestamp
        if (diff == 0L) lhs.compareTo(rhs) else if (diff < 0L) -1 else 1
    }
    private var currentSize: Long = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() = Unit

    @Synchronized
    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != androidx.media3.common.C.LENGTH_UNSET.toLong()) {
            evictCache(cache, length)
        }
    }

    @Synchronized
    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        leastRecentlyUsed.add(span)
        currentSize += span.length
        evictCache(cache, 0L)
    }

    @Synchronized
    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        if (leastRecentlyUsed.remove(span)) {
            currentSize = (currentSize - span.length).coerceAtLeast(0L)
        }
    }

    @Synchronized
    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    /** 运行时更新最大字节上限并立刻回收超出的旧分片（不在持锁期间回调 SimpleCache，避免 AB-BA 死锁）。 */
    fun updateMaxBytes(newMaxBytes: Long, cache: Cache?) {
        val targetLimit = newMaxBytes.coerceAtLeast(MIN_CACHE_BYTES)
        synchronized(this) {
            maxBytes = targetLimit
        }
        if (cache == null) return
        val attempted = HashSet<CacheSpan>()
        while (true) {
            val oldest = synchronized(this) {
                if (currentSize <= maxBytes) return
                leastRecentlyUsed.firstOrNull { it !in attempted }
            } ?: return
            attempted.add(oldest)
            try {
                cache.removeSpan(oldest)
            } catch (_: Exception) {
                synchronized(this) {
                    if (leastRecentlyUsed.remove(oldest)) {
                        currentSize = (currentSize - oldest.length).coerceAtLeast(0L)
                    }
                }
            }
        }
    }

    fun currentMaxBytes(): Long = maxBytes

    private fun evictCache(cache: Cache, requiredSpace: Long) {
        val limit = maxBytes
        while (currentSize + requiredSpace > limit && leastRecentlyUsed.isNotEmpty()) {
            val oldest = leastRecentlyUsed.first()
            try {
                cache.removeSpan(oldest)
            } catch (_: Exception) {
                // 防止单个坏 span 导致死循环
                leastRecentlyUsed.remove(oldest)
                currentSize = (currentSize - oldest.length).coerceAtLeast(0L)
            }
        }
    }

    companion object {
        private const val MIN_CACHE_BYTES = 50L * 1024L * 1024L
    }
}

/**
 * 媒体下载缓存：以 @Singleton 形式持有 SimpleCache 与可动态调节上限的 [DynamicLruCacheEvictor]。
 *
 * - 默认上限 512MB，随 [AppPreferences.audioCacheLimitMbFlow] 实时调整；
 * - 提供确定性 [buildCacheKey] 杜绝第三方解析 URL（如 `/audio.mp3?id=...`）的 `lastPathSegment` 碰撞串歌；
 * - 提供按 `songmid` / `key` 精准清理损坏缓存的能力。
 */
@UnstableApi
@Singleton
class MediaDownloadCache @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appPreferences: AppPreferences,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val evictor = DynamicLruCacheEvictor(
        appPreferences.audioCacheLimitMbStateFlow.value.toLong() * MB_BYTES,
    )

    private val cacheDelegate = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        createCacheSafely {
            val databaseProvider = StandaloneDatabaseProvider(context)
            val cacheDir = File(context.cacheDir, "media")
            SimpleCache(cacheDir, evictor, databaseProvider)
        }
    }

    val cache: SimpleCache?
        get() = cacheDelegate.value

    init {
        scope.launch(Dispatchers.IO) {
            // 后台 IO 线程预热 SimpleCache / SQLite 索引，冷启动 Frame 0 零主线程磁盘扫描
            cache
            appPreferences.audioCacheLimitMbFlow.collect { limitMb ->
                updateMaxSizeMb(limitMb)
            }
        }
    }

    /** 实时调整缓存上限（MB）并立刻淘汰超限分片。 */
    fun updateMaxSizeMb(limitMb: Int) {
        val bytes = limitMb.toLong().coerceAtLeast(50L) * MB_BYTES
        val initializedCache = if (cacheDelegate.isInitialized()) cache else null
        runCatching { evictor.updateMaxBytes(bytes, initializedCache) }
            .onFailure { Log.w(TAG, "调整音频缓存上限失败: ${limitMb}MB", it) }
    }

    /** 当前缓存占用字节数。 */
    fun sizeBytes(): Long = try {
        cache?.cacheSpace ?: 0L
    } catch (e: Exception) {
        Log.w(TAG, "读取缓存占用失败", e)
        0L
    }

    /** 按歌曲 `songmid` 移除其对应的全部磁盘缓存分片（播放失败或坏链接重试前调用）。 */
    fun evictBySongmid(songmid: String) {
        val c = cache ?: return
        if (songmid.isBlank()) return
        runCatching {
            val prefix = "song:$songmid:"
            c.keys.toList()
                .filter { it.startsWith(prefix) }
                .forEach { key -> runCatching { c.removeResource(key) } }
        }.onFailure { Log.w(TAG, "移除单曲缓存失败: $songmid", it) }
    }

    /** 清空缓存内容，返回释放的字节数。 */
    fun clearAll(): Long = clearCacheSafely(cache)

    companion object {
        private const val TAG = "MediaDownloadCache"
        private const val MB_BYTES = 1024L * 1024L

        /**
         * 为在线音频生成确定性、抗碰撞的磁盘缓存键：
         * - 丢弃 QQ 每次变化的 `vkey` / `guid` / `uin` 查询参数，让同一曲目+同音质跨会话稳定命中；
         * - 始终绑定 `songmid` 与识别到的音质档位（或规范化路径摘要），彻底杜绝第三方解析 URL
         *   （如 `https://host/play?id=A` 与 `https://host/play?id=B`）因 `lastPathSegment` 相同而播放串歌。
         */
        @JvmStatic
        fun buildCacheKey(songmid: String, resolvedUrl: String): String {
            val cleanMid = songmid.trim()
            val quality = AudioQuality.fromStreamUrl(resolvedUrl)
            val parsed = runCatching { URI(resolvedUrl) }.getOrNull()
            val lastSeg = parsed?.path?.substringAfterLast('/').orEmpty()
            if (cleanMid.isNotEmpty() && quality != null) {
                val filePrefix = lastSeg.take(4).uppercase()
                    .takeIf { it.length == 4 && it[0].isLetter() && it.all(Char::isLetterOrDigit) }
                return if (filePrefix != null) {
                    "song:$cleanMid:${quality.prefKey}:$filePrefix"
                } else {
                    "song:$cleanMid:${quality.prefKey}"
                }
            }
            if (cleanMid.isNotEmpty()) {
                val ext = lastSeg.substringAfterLast('.', "").lowercase()
                    .takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) }
                    ?: "bin"
                val hostPathHash = shortHash("${parsed?.host.orEmpty()}/${parsed?.path.orEmpty()}")
                return "song:$cleanMid:$ext:$hostPathHash"
            }
            // 无 songmid 兜底（不应发生在占位 URI 路径）：使用完整去参路径 + 摘要
            return if (lastSeg.isNotBlank() && quality != null) {
                lastSeg
            } else {
                "url:${shortHash(resolvedUrl)}"
            }
        }

        private fun shortHash(text: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(12)
            for (i in 0 until 6) {
                val b = bytes[i].toInt() and 0xFF
                sb.append(HEX[b ushr 4]).append(HEX[b and 0x0F])
            }
            return sb.toString()
        }

        private const val HEX = "0123456789abcdef"

        internal fun createCacheSafely(factory: () -> SimpleCache): SimpleCache? {
            return try {
                factory()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create cache", e)
                null
            }
        }

        internal fun clearCacheSafely(cache: Cache?): Long {
            if (cache == null) return 0L
            return try {
                val freed = cache.cacheSpace
                cache.keys.toList().forEach { key ->
                    runCatching { cache.removeResource(key) }
                        .onFailure { Log.w(TAG, "移除缓存项失败: $key", it) }
                }
                freed
            } catch (e: Exception) {
                Log.w(TAG, "清空缓存失败", e)
                0L
            }
        }
    }
}
