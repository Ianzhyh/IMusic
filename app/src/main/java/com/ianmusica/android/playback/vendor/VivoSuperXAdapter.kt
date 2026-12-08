package com.ianmusica.android.playback.vendor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import com.ianmusica.android.MainActivity
import com.ianmusica.android.R

/**
 * vivo OriginOS 原子通知 SuperX。
 *
 * 独立通知 + 本地 `notification.superx.*` extras，不依赖 vivo 推送通道。
 * 三条硬规则（来自 origin-isle 的真机实测，缺一条卡片会被静默丢弃）：
 * 1. channel 必须是 `IMPORTANCE_HIGH`；
 * 2. 标题 / 正文必须非空，且**不要** `setSilent(true)`；
 * 3. `island.superx.forceShow = true` 且 `displays` 掩码非 0。
 *
 * 下岛必须「无条件 cancel + 补发 operation=2」，否则进程被杀后岛上会残留。
 */
@UnstableApi
class VivoSuperXAdapter(
    private val context: Context,
    private val notificationManager: NotificationManager,
) : VendorIslandAdapter {

    override val id = VendorId.VIVO_SUPERX
    override val minIntervalMs = 10_000L

    private var lastMediaId = ""
    private var lastKey = ""
    private var channelReady = false

    override fun isSupported(): Boolean = true

    override fun publish(snapshot: VendorIslandSnapshot) {
        if (snapshot.mediaId.isBlank()) return
        val key = "${snapshot.mediaId}|${snapshot.isPlaying}|${snapshot.currentLyric}|${snapshot.progressPercent}"
        if (key == lastKey) return
        ensureChannel()
        val operation = if (snapshot.mediaId == lastMediaId) {
            VivoSuperXPayload.OPERATION_UPDATE
        } else {
            VivoSuperXPayload.OPERATION_CREATE
        }
        val posting = operation == VivoSuperXPayload.OPERATION_CREATE
        notificationManager.notify(
            VendorNotificationChannels.ID_VIVO_SUPERX,
            buildNotification(VivoSuperXPayload.build(snapshot, operation), snapshot.isPlaying, withPayload = true),
        )
        lastMediaId = snapshot.mediaId
        lastKey = key
        VendorLog.i(id, if (posting) "上岛 mediaId=${snapshot.mediaId}" else "更新岛 progress=${snapshot.progressPercent}")
    }

    override fun clear() {
        if (lastMediaId.isBlank()) return
        // 先无条件取消：进程被杀后岛上仍可能残留旧卡片
        notificationManager.cancel(VendorNotificationChannels.ID_VIVO_SUPERX)
        runCatching {
            notificationManager.notify(
                VendorNotificationChannels.ID_VIVO_SUPERX,
                buildNotification(VivoSuperXPayload.remove(), isPlaying = false, withPayload = false),
            )
        }
        lastMediaId = ""
        lastKey = ""
    }

    private fun buildNotification(
        fields: VivoSuperXPayload.Fields,
        isPlaying: Boolean,
        withPayload: Boolean,
    ): android.app.Notification {
        val removing = fields.operation == VivoSuperXPayload.OPERATION_REMOVE
        val clickIntent = contentIntent()
        val extras = Bundle().apply {
            putInt(VivoSuperXPayload.KEY_OPERATION, fields.operation)
            putBoolean(VivoSuperXPayload.KEY_SHOW_NOTIFY, fields.showNotify)
            putInt(VivoSuperXPayload.KEY_TEMPLATE, fields.template)
            putString(VivoSuperXPayload.KEY_SCENE, fields.scene)
            putInt(VivoSuperXPayload.KEY_DISPLAYS, fields.displays)
            putBundle(
                VivoSuperXPayload.KEY_ISLAND,
                Bundle().apply { putBoolean(VivoSuperXPayload.KEY_ISLAND_FORCE_SHOW, fields.forceShow) },
            )
            if (withPayload) {
                putParcelable(VivoSuperXPayload.KEY_CLICK_RESP, clickIntent)
                putBundle(
                    VivoSuperXPayload.KEY_BASE_INFOS,
                    Bundle().apply {
                        putParcelable(
                            VivoSuperXPayload.KEY_BASE_ICON,
                            Icon.createWithResource(context, R.drawable.ic_notification),
                        )
                        putCharSequence(VivoSuperXPayload.KEY_BASE_TITLE, fields.title)
                        putCharSequence(VivoSuperXPayload.KEY_BASE_CONTENT, fields.content)
                    },
                )
            }
        }
        return NotificationCompat.Builder(context, VendorNotificationChannels.VIVO_SUPERX)
            .setSmallIcon(R.drawable.ic_notification)
            // 硬规则：标题 / 正文必须非空，空白内容会被当作无效载荷丢弃
            .setContentTitle(fields.title.ifBlank { context.getString(R.string.app_name) })
            .setContentText(fields.content.ifBlank { context.getString(R.string.app_name) })
            .setContentIntent(clickIntent)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setShowWhen(false)
            .setOngoing(!removing && isPlaying)
            .setProgress(100, fields.progressPercent, false)
            .setTimeoutAfter(if (removing) REMOVE_TIMEOUT_MS else MAX_DURATION_MS)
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
        if (notificationManager.getNotificationChannel(VendorNotificationChannels.VIVO_SUPERX) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    VendorNotificationChannels.VIVO_SUPERX,
                    context.getString(R.string.notification_channel_vendor_vivo),
                    NotificationManager.IMPORTANCE_HIGH,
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
        private const val REMOVE_TIMEOUT_MS = 5_000L
        private const val MAX_DURATION_MS = 8L * 60L * 60L * 1_000L
    }
}
