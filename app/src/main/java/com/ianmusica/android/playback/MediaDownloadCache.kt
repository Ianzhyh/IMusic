package com.ianmusica.android.playback

import android.content.Context
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 媒体下载缓存：以 @Singleton 形式持有 SimpleCache，替代原本 companion object 中的静态可变状态。
 * 由 Hilt 注入 ApplicationContext 保证生命周期与进程一致。
 *
 * 构造 SimpleCache 时若发生 IOException（磁盘满、权限问题）或
 * IllegalStateException（SQLite 损坏），异常会被捕获并使 cache 为 null，
 * 避免作为 @Singleton 构造失败导致整个依赖链崩溃、应用启动崩溃。
 */
@UnstableApi
@Singleton
class MediaDownloadCache @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val cache: SimpleCache? = createCacheSafely {
        val databaseProvider = StandaloneDatabaseProvider(context)
        val cacheDir = File(context.cacheDir, "media")
        SimpleCache(
            cacheDir,
            LeastRecentlyUsedCacheEvictor(DISK_CACHE_SIZE_BYTES),
            databaseProvider
        )
    }

    /** 当前缓存占用字节数。 */
    fun sizeBytes(): Long = try {
        cache?.cacheSpace ?: 0L
    } catch (e: Exception) {
        Log.w(TAG, "读取缓存占用失败", e)
        0L
    }

    /**
     * 清空缓存内容，返回释放的字节数。
     *
     * **必须走 `Cache` 接口的 `removeResource`，不能直接删目录**：
     * SimpleCache 内部有一个打开的 SQLite 索引（位于 `cacheDir/media`），
     * 从文件系统层面 `deleteRecursively()` 会让索引指向已不存在的文件，
     * 之后播放读缓存时就会报错，甚至把缓存状态搞坏。
     */
    fun clearAll(): Long = clearCacheSafely(cache)

    companion object {
        private const val TAG = "MediaDownloadCache"
        private const val DISK_CACHE_SIZE_BYTES = 200L * 1024 * 1024

        /**
         * 用 try-catch 包裹 SimpleCache 的创建过程，任何异常都返回 null 而非传播，
         * 保证调用方不会因缓存初始化失败而崩溃。
         */
        internal fun createCacheSafely(factory: () -> SimpleCache): SimpleCache? {
            return try {
                factory()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create cache", e)
                null
            }
        }

        /**
         * 清空给定缓存，返回释放的字节数。
         *
         * 抽成静态函数是为了可测（可以直接喂一个 mock 的 [Cache]）。
         * 单个 key 移除失败不影响其余 key —— 一个坏条目不该让整次清理中断。
         */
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
