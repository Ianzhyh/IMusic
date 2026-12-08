package com.ianmusica.android.playback.vendor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import com.ianmusica.android.MainActivity
import com.ianmusica.android.R

/**
 * 魅族 Flyme 实况通知。
 *
 * 无官方 API，走隐藏 extras（`is_live` + `notification.live.*`），零门槛、零 SDK。
 * 形态：状态栏胶囊（`capsule` Bundle 的 RemoteViews）+ 点击展开的主卡片（contentView RemoteViews）。
 * 状态栏只显示最新一条。
 *
 * 枚举值域没有公开资料，所有取值与 `Flyme-Live-Notification-Demo` 的源码保持一致。
 */
@UnstableApi
class MeizuLiveAdapter(
    private val context: Context,
    private val notificationManager: NotificationManager,
) : VendorIslandAdapter {

    override val id = VendorId.MEIZU
    override val minIntervalMs = 1_000L

    private var channelReady = false
    private var lastKey = ""

    override fun isSupported(): Boolean = true

    override fun publish(snapshot: VendorIslandSnapshot) {
        if (snapshot.mediaId.isBlank()) return
        val fields = MeizuLivePayload.build(snapshot)
        val key = "${snapshot.mediaId}|${fields.capsuleText}|${fields.subtitle}|${snapshot.isPlaying}"
        if (key == lastKey) return
        ensureChannel()
        notificationManager.notify(VendorNotificationChannels.ID_MEIZU_LIVE, build(fields, snapshot))
        lastKey = key
    }

    override fun clear() {
        notificationManager.cancel(VendorNotificationChannels.ID_MEIZU_LIVE)
        lastKey = ""
    }

    private fun build(
        fields: MeizuLivePayload.Fields,
        snapshot: VendorIslandSnapshot,
    ): android.app.Notification {
        val capsuleView = RemoteViews(context.packageName, R.layout.meizu_live_capsule).apply {
            setImageViewResource(R.id.meizu_live_capsule_icon, R.drawable.ic_notification)
        }
        val cardView = RemoteViews(context.packageName, R.layout.meizu_live_card).apply {
            setImageViewResource(R.id.meizu_live_cover, R.drawable.ic_notification)
            setTextViewText(R.id.meizu_live_title, fields.title)
            setTextViewText(R.id.meizu_live_subtitle, fields.subtitle)
        }
        val extras = Bundle().apply {
            putBoolean(MeizuLivePayload.KEY_IS_LIVE, true)
            putInt(MeizuLivePayload.KEY_OPERATION, MeizuLivePayload.OPERATION_CREATE)
            putInt(MeizuLivePayload.KEY_TYPE, MeizuLivePayload.TYPE_LIVE)
            putBundle(
                MeizuLivePayload.KEY_CAPSULE,
                Bundle().apply {
                    putInt(MeizuLivePayload.KEY_CAPSULE_STATUS, MeizuLivePayload.CAPSULE_STATUS_SHOW)
                    putInt(MeizuLivePayload.KEY_CAPSULE_TYPE, MeizuLivePayload.CAPSULE_TYPE_DEFAULT)
                    putString(MeizuLivePayload.KEY_CAPSULE_CONTENT, fields.capsuleText)
                    putInt(MeizuLivePayload.KEY_CAPSULE_ICON, R.drawable.ic_notification)
                    putString(MeizuLivePayload.KEY_CAPSULE_BG_COLOR, fields.bgColor)
                    putString(MeizuLivePayload.KEY_CAPSULE_CONTENT_COLOR, fields.contentColor)
                    putParcelable(MeizuLivePayload.KEY_CAPSULE_REMOTE_VIEW, capsuleView)
                },
            )
        }
        return NotificationCompat.Builder(context, VendorNotificationChannels.MEIZU_LIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(fields.title)
            .setContentText(fields.subtitle)
            .setContentIntent(contentIntent())
            // 点击胶囊展开的主卡片布局
            .setCustomContentView(cardView)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setOngoing(snapshot.isPlaying)
            .setShowWhen(false)
            .setExtras(extras)
            .build()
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
        if (notificationManager.getNotificationChannel(VendorNotificationChannels.MEIZU_LIVE) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    VendorNotificationChannels.MEIZU_LIVE,
                    context.getString(R.string.notification_channel_vendor_meizu),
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
}
