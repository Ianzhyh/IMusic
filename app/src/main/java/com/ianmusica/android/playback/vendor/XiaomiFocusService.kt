package com.ianmusica.android.playback.vendor

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.ianmusica.android.R

/**
 * 承载小米焦点通知的独立前台服务。
 *
 * HyperOS 会把普通 `notify()` 带的 `miui.focus.param` 当作普通通知处理，
 * 只有通过 `startForeground` 交出去的通知才会进焦点通知 / 超级岛。
 *
 * 通知对象走进程内静态字段传递（可能带图，不走 Intent）。后台启动被拒时
 * 降级为普通 `notify`，保证至少有一条普通通知，不会因为 FGS 限制直接丢通知。
 */
@UnstableApi
class XiaomiFocusService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = synchronized(lock) {
            current = pending
            pending
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        if (notification == null) {
            // startForegroundService() 已下发，必须先调 startForeground 再立即移除停止，
            // 否则 Android 8–15 会抛出 ForegroundServiceDidNotStartInTimeException。
            val placeholder = NotificationCompat.Builder(this, VendorNotificationChannels.XIAOMI_FOCUS)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .build()
            runCatching {
                ServiceCompat.startForeground(
                    this,
                    VendorNotificationChannels.XIAOMI_FOCUS_SERVICE_NOTIFICATION_ID,
                    placeholder,
                    type,
                )
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                VendorNotificationChannels.XIAOMI_FOCUS_SERVICE_NOTIFICATION_ID,
                notification,
                type,
            )
        }.onFailure { error ->
            VendorLog.w(VendorId.XIAOMI, "startForeground 被拒，降级为普通通知", error)
            runCatching {
                NotificationManagerCompat.from(this)
                    .notify(VendorNotificationChannels.XIAOMI_FOCUS_SERVICE_NOTIFICATION_ID, notification)
            }
        }.isSuccess
        running = started
        if (!started) stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    companion object {
        private val lock = Any()
        private var pending: Notification? = null
        private var current: Notification? = null

        @Volatile
        private var running = false

        fun publish(context: Context, notification: Notification) {
            val alreadyRunning = synchronized(lock) {
                pending = notification
                if (running && current != null) {
                    current = notification
                    true
                } else {
                    false
                }
            }
            if (alreadyRunning) {
                // 已在前台，同 id 更新即可（更新的是前台通知，焦点负载仍生效）
                runCatching {
                    NotificationManagerCompat.from(context)
                        .notify(VendorNotificationChannels.XIAOMI_FOCUS_SERVICE_NOTIFICATION_ID, notification)
                }
                return
            }
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, XiaomiFocusService::class.java),
                )
            }.onFailure { error ->
                VendorLog.w(VendorId.XIAOMI, "无法启动焦点通知服务，降级为普通通知", error)
                runCatching {
                    NotificationManagerCompat.from(context)
                        .notify(VendorNotificationChannels.XIAOMI_FOCUS_SERVICE_NOTIFICATION_ID, notification)
                }
            }
        }

        fun stop(context: Context) {
            synchronized(lock) {
                pending = null
                current = null
            }
            runCatching { context.stopService(Intent(context, XiaomiFocusService::class.java)) }
        }
    }
}
