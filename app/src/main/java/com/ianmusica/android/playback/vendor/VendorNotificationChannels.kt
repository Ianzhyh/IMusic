package com.ianmusica.android.playback.vendor

/**
 * 厂商通知的渠道与通知 id。
 *
 * 渠道 id 一律带 `.v1` 后缀：Android 不允许修改已创建渠道的 importance，
 * 而小米焦点通知要求 `IMPORTANCE_HIGH`。将来要调档只能新建 `.v2` 并删掉 `.v1`，
 * 复用旧 id 会让 importance 永远卡在首次创建时的档位。
 *
 * 通知 id 与 Media3 的 `DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID`（1000）错开，
 * 且清理时只按 id 取消——**严禁 `cancelAll()`**，那会把媒体通知一起杀掉。
 */
object VendorNotificationChannels {

    const val XIAOMI_FOCUS = "com.ianmusica.android.vendor.xiaomi_focus.v1"
    const val VIVO_SUPERX = "com.ianmusica.android.vendor.vivo_superx.v1"
    const val MEIZU_LIVE = "com.ianmusica.android.vendor.meizu_live.v1"
    const val LIVE_UPDATE = "com.ianmusica.android.vendor.live_update.v1"

    const val ID_XIAOMI_FOCUS = 4101
    const val ID_VIVO_SUPERX = 4102
    const val ID_MEIZU_LIVE = 4103
    const val ID_LIVE_UPDATE = 4104

    /** 小米超级岛必须走前台服务，HyperOS 会把普通 notify() 发的焦点负载当普通通知。 */
    const val XIAOMI_FOCUS_SERVICE_NOTIFICATION_ID = ID_XIAOMI_FOCUS

    /** 厂商通知推送的最小间隔，Android 16 Live Updates 要求自己按秒推进 ProgressStyle。 */
    const val TICK_INTERVAL_MS = 1_000L
}
