package com.ianmusica.android.playback.vendor

import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession

/**
 * 反射拿到平台 `android.media.session.MediaSession` 及其 controller。
 *
 * 为什么必须反射：Media3 只在换歌时推一次平台 metadata，ColorOS 的逐行歌词需要
 * 在播放中持续更新，而 Media3 没有公开「更新平台 metadata」的接口。
 *
 * 反射链（本地核对 media3-session 1.6.0 的 class 可见性）：
 * 1 跳 `MediaSession.getSessionCompat()`（package-private）→ `MediaSessionCompat`；
 * 失败退 2 跳 `MediaSession.getImpl()` → `MediaSessionImpl.getSessionCompat()`（public）；
 * 再 `MediaSessionCompat.getMediaSession()`（public）→ 平台会话。
 *
 * R8 下依赖 `proguard-rules.pro` 里的窄范围 keep；一旦反射失败，调用方应禁用 ColorOS adapter。
 */
@UnstableApi
object PlatformSessionBridge {

    /** 拿到可写会话；设备 / 版本不支持时返回 null。 */
    fun obtain(session: MediaSession): PlatformHandle? {
        val compat = sessionCompatOf(session) ?: run {
            VendorLog.w(VendorId.OPLUS_LOCK_SCREEN_LYRICS, "反射未拿到 MediaSessionCompat")
            return null
        }
        return PlatformHandle(compat)
    }

    private fun sessionCompatOf(session: MediaSession): Any? {
        invokeNoArg(session, "getSessionCompat")?.let { return it }
        val impl = invokeNoArg(session, "getImpl") ?: return null
        return invokeNoArg(impl, "getSessionCompat")
    }

    private fun invokeNoArg(target: Any, name: String): Any? {
        return try {
            val method = target.javaClass.getDeclaredMethod(name).apply { isAccessible = true }
            method.invoke(target)
        } catch (e: Exception) {
            null
        }
    }
}

/** 平台会话的薄封装，所有失败都返回 false / null，不抛给调用方。 */
@UnstableApi
class PlatformHandle internal constructor(private val sessionCompat: Any) {

    private val platformSession: android.media.session.MediaSession? by lazy {
        try {
            sessionCompat.javaClass.getMethod("getMediaSession").invoke(sessionCompat)
                as? android.media.session.MediaSession
        } catch (e: Exception) {
            null
        }
    }

    /** 平台 controller，用来读回 Media3 刚推上来的 metadata。 */
    fun controller(): android.media.session.MediaController? = platformSession?.controller

    fun readMetadata(): android.media.MediaMetadata? =
        runCatching { controller()?.metadata }.getOrNull()

    fun setMetadata(metadata: android.media.MediaMetadata): Boolean {
        val session = platformSession ?: return false
        return try {
            session.setMetadata(metadata)
            true
        } catch (e: Exception) {
            VendorLog.w(VendorId.OPLUS_LOCK_SCREEN_LYRICS, "平台 setMetadata 失败", e)
            false
        }
    }
}
