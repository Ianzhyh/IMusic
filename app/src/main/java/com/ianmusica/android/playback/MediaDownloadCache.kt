package com.ianmusica.android.playback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 媒体下载缓存：以 @Singleton 形式持有 SimpleCache，替代原本 companion object 中的静态可变状态。
 * 由 Hilt 注入 ApplicationContext 保证生命周期与进程一致。
 */
@UnstableApi
@Singleton
class MediaDownloadCache @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val cacheDir = File(context.cacheDir, "media")
    private val databaseProvider = StandaloneDatabaseProvider(context)

    val cache: SimpleCache = SimpleCache(
        cacheDir,
        LeastRecentlyUsedCacheEvictor(DISK_CACHE_SIZE_BYTES),
        databaseProvider
    )

    companion object {
        private const val DISK_CACHE_SIZE_BYTES = 200L * 1024 * 1024
    }
}
