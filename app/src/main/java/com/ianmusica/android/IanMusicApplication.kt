package com.ianmusica.android

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.ianmusica.android.util.CrashLogger
import dagger.hilt.android.HiltAndroidApp
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.text.Collator
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher

@HiltAndroidApp
class IanMusicApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        setupCrashHandler()
        // 后台低优先级线程：清理旧崩溃日志 + 预热 Coil 磁盘索引 / JCA AES-GCM / 中文拼音 Collator，
        // 消除冷启动首次切图、首次签名请求、首次曲库排序的主线程/IO 顿卡。
        Thread({
            runCatching { CrashLogger.cleanOldLogs(this, 7) }
            runCatching { Coil.imageLoader(this) }
            runCatching { Cipher.getInstance("AES/GCM/NoPadding") }
            runCatching { Collator.getInstance(Locale.CHINA) }
        }, "cold-start-prewarm").apply {
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    /**
     * 注册全局未捕获异常处理器：
     * - 捕获异常时通过 [CrashLogger.writeCrashLog] 写入崩溃日志到 filesDir/crash_logs/
     * - 调用原 Handler 让默认闪退行为生效（不吞掉异常，避免静默失败）
     */
    private fun setupCrashHandler() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            CrashLogger.writeCrashLog(this, thread, throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun newImageLoader(): ImageLoader {
        val isLowRam = (getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.isLowRamDevice == true
        val imageDispatcher = Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 12
        }
        val imageHttpClient = OkHttpClient.Builder()
            .dispatcher(imageDispatcher)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(imageHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (isLowRam) 0.18 else 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(if (isLowRam) 100L * 1024 * 1024 else 150L * 1024 * 1024)
                    .build()
            }
            // 保留 32-bit ARGB_8888 保障大画幅封面与柔光渐变无 16-bit 色带断层
            .allowRgb565(false)
            // 全站 30 处 AsyncImage 都吃这个默认值。原来 200ms 淡入意味着
            // 列表里每张缩略图滚动时都多叠一层动画，长列表滚动明显掉帧。
            // 需要淡入的地方（封面 hero / 播放页）在调用点显式 crossfade。
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }
}
