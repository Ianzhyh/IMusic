package com.ianmusica.android.playback.vendor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import com.ianmusica.android.MainActivity
import com.ianmusica.android.R

/**
 * Android 16 Live Updates（原生 promoted ongoing 通知）。
 *
 * 覆盖原生 Android 16、三星 One UI 8 的 Now Bar、ColorOS 16（双兼容 Live Updates）、
 * 一加 / realme。**MediaStyle 不在允许提升的样式列表里**，所以这里另发一条
 * `ProgressStyle` 通知，媒体通知保持 Media3 默认不动。
 *
 * 提升条件（缺一不可）：ongoing、有 contentTitle、无 customContentView、
 * 非 group summary、非 colorized、渠道非 IMPORTANCE_MIN、声明 POST_PROMOTED_NOTIFICATIONS。
 */
@UnstableApi
class LiveUpdateAdapter(
    private val context: Context,
    private val notificationManager: NotificationManager,
) : VendorIslandAdapter {

    override val id = VendorId.AOSP_LIVE_UPDATE
    override val minIntervalMs = 1_000L

    private var channelReady = false
    private var lastKey = ""
    private var pausedAt = 0L

    override fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

    override fun publish(snapshot: VendorIslandSnapshot) {
        if (snapshot.mediaId.isBlank()) return
        val now = SystemClock.elapsedRealtime()
        if (!snapshot.isPlaying) {
            if (pausedAt == 0L) pausedAt = now
            // 暂停后由 App 自己收起，系统超时只作兜底；给 30 秒宽限，避免用户暂停一下卡片就消失
            if (now - pausedAt > PAUSED_GRACE_MS) {
                clear()
                return
            }
        } else {
            pausedAt = 0L
        }
        val key = "${snapshot.mediaId}|${snapshot.isPlaying}|${snapshot.currentLyric}|${snapshot.progressPercent}"
        if (key == lastKey) return
        ensureChannel()
        notificationManager.notify(VendorNotificationChannels.ID_LIVE_UPDATE, build(snapshot))
        lastKey = key
        VendorLog.d(id, "已发布 progress=${snapshot.progressPercent} playing=${snapshot.isPlaying}")
    }

    override fun clear() {
        notificationManager.cancel(VendorNotificationChannels.ID_LIVE_UPDATE)
        lastKey = ""
        pausedAt = 0L
    }

    private fun build(snapshot: VendorIslandSnapshot): android.app.Notification {
        val fallback = snapshot.title.ifBlank { snapshot.artist }.ifBlank { context.getString(R.string.app_name) }
        val lyric = snapshot.currentLyric.ifBlank { fallback }
        val content = when {
            snapshot.title.isNotBlank() && snapshot.artist.isNotBlank() -> "${snapshot.title} · ${snapshot.artist}"
            else -> fallback
        }
        val builder = NotificationCompat.Builder(context, VendorNotificationChannels.LIVE_UPDATE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(lyric)
            .setContentText(content)
            .setContentIntent(contentIntent())
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            // 提升为 Live Update 的硬性条件：必须 ongoing
            .setOngoing(true)
            .setShowWhen(true)
            .setUsesChronometer(snapshot.isPlaying)
            .setWhen(System.currentTimeMillis() - snapshot.positionMs)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            applyLiveUpdate(builder, snapshot)
        }
        return builder.build()
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private fun applyLiveUpdate(builder: NotificationCompat.Builder, snapshot: VendorIslandSnapshot) {
        builder
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(LiveUpdatePayload.shortCriticalText(snapshot.currentLyric))
            .setStyle(
                NotificationCompat.ProgressStyle()
                    .setProgress(snapshot.progressPercent)
                    .setStyledByProgress(true)
            )
    }

    private fun contentIntent(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun ensureChannel() {
        if (channelReady) return
        if (notificationManager.getNotificationChannel(VendorNotificationChannels.LIVE_UPDATE) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    VendorNotificationChannels.LIVE_UPDATE,
                    context.getString(R.string.notification_channel_vendor_live_update),
                    // 不能是 IMPORTANCE_MIN，否则永远无法被提升
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
        }
        channelReady = true
    }

    companion object {
        private const val PAUSED_GRACE_MS = 30_000L
    }
}
