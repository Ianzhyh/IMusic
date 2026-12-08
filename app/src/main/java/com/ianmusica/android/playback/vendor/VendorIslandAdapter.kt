package com.ianmusica.android.playback.vendor

/**
 * 一家厂商的岛适配器。
 *
 * 契约：
 * - adapter **不读播放器、不读歌词**，只把 [VendorIslandSnapshot] 转成厂商负载发出去；
 * - 节流由 [VendorIslandCoordinator] 统一负责（按 [minIntervalMs]），adapter 每次被调用都应发布；
 * - [isSupported] 是能力探测，返回 false 时 coordinator 会跳过并打日志，绝不盲发；
 * - [clear] 必须幂等，且只取消自己的通知 id——**严禁波及 Media3 的媒体通知**。
 */
interface VendorIslandAdapter {

    val id: VendorId

    /** 两次发布的同曲最小间隔；换曲时 coordinator 会绕过节流立即发一次。 */
    val minIntervalMs: Long

    fun isSupported(): Boolean

    fun publish(snapshot: VendorIslandSnapshot)

    fun clear()
}
