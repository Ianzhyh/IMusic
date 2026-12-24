package com.ianmusica.android.playback.vendor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import com.ianmusica.android.R
import com.xzakota.hyper.notification.focus.FocusNotification
import com.xzakota.hyper.notification.focus.util.FocusUtils
import com.xzakota.hyper.notification.island.model.ImageTextInfo
import com.xzakota.hyper.notification.island.model.TextInfo

/**
 * 小米 HyperOS 焦点通知（V2）/ 超级岛（V3）。
 *
 * 三条硬规则：
 * 1. 只有 HyperOS 3（`notification_focus_protocol == 3`）才有超级岛，V2 只能发焦点通知；
 * 2. **普通 `notify()` 发的焦点负载会被当作普通通知**，必须走独立前台服务 `startForeground`；
 * 3. channel 必须是 `IMPORTANCE_HIGH`，且 id 带版本后缀（importance 创建后不可改）。
 *
 * 白名单：澎湃 OS 对焦点通知有白名单限制，未开通时 `hasFocusPermission` 为 false，
 * 此时 `filterWhenNoPermission` 保持默认 false，焦点负载会让位给普通通知，不会崩。
 */
@UnstableApi
class XiaomiFocusAdapter(
    private val context: Context,
    private val notificationManager: NotificationManager,
) : VendorIslandAdapter {

    override val id = VendorId.XIAOMI
    override val minIntervalMs = 1_000L

    private var protocolVersion = -1
    private var islandSupported = false
    private var hasFocusPermission = false
    private var lastLoggedStatus = ""
    private var channelReady = false
    private var lastKey = ""

    override fun isSupported(): Boolean {
        if (protocolVersion < 0) {
            protocolVersion = runCatching { FocusUtils.getFocusProtocolVersion(context) }.getOrDefault(0)
            islandSupported = runCatching { FocusUtils.isSupportIsland() }.getOrDefault(false)
        }
        hasFocusPermission = runCatching { FocusUtils.hasFocusPermission(context) }.getOrDefault(false)
        val status = "焦点通知协议=$protocolVersion 超级岛=$islandSupported 焦点权限=$hasFocusPermission"
        if (status != lastLoggedStatus) {
            lastLoggedStatus = status
            VendorLog.i(id, status)
        }
        return isFocusAvailable(protocolVersion, hasFocusPermission)
    }

    override fun publish(snapshot: VendorIslandSnapshot) {
        if (snapshot.mediaId.isBlank()) return
        val model = XiaomiFocusPayload.build(snapshot)
        val key = "${snapshot.mediaId}|${model.ticker}|${model.progressPercent}|${snapshot.isPlaying}"
        if (key == lastKey) return
        ensureChannel()
        val notification = if (protocolVersion >= 3 && islandSupported) {
            buildV3(model)
        } else {
            buildV2(model)
        }
        XiaomiFocusService.publish(context, notification)
        lastKey = key
    }

    override fun clear() {
        XiaomiFocusService.stop(context)
        lastKey = ""
    }

    private fun buildV2(model: XiaomiFocusPayload.Model): android.app.Notification {
        val extras = FocusNotification.buildV2 {
            enableFloat = false
            updatable = true
            ticker = model.ticker
            aodTitle = model.aodTitle
            chatInfo {
                title = model.chatTitle
                content = model.chatContent
                appIconPkg = context.packageName
            }
            progressInfo {
                progress = model.progressPercent
                colorProgress = ACCENT
                colorProgressEnd = ACCENT
            }
        }
        return baseBuilder(model).addExtras(extras).build()
    }

    private fun buildV3(model: XiaomiFocusPayload.Model): android.app.Notification {
        val extras = FocusNotification.buildV3 {
            business = XiaomiFocusPayload.BUSINESS
            enableFloat = false
            updatable = true
            islandFirstFloat = false
            isShowNotification = true
            sequence = model.sequence
            ticker = model.ticker
            aodTitle = model.aodTitle
            chatInfo {
                title = model.chatTitle
                content = model.chatContent
                appIconPkg = context.packageName
            }
            progressInfo {
                progress = model.progressPercent
                colorProgress = ACCENT
                colorProgressEnd = ACCENT
            }
            island {
                islandProperty = 1
                bigIslandArea {
                    imageTextInfoLeft = ImageTextInfo().apply {
                        type = 1
                        textInfo = TextInfo().apply { title = model.islandCurrent }
                    }
                    textInfo = TextInfo().apply { title = model.islandNext }
                }
                smallIslandArea {
                    combinePicInfo {
                        progressInfo {
                            progress = model.progressPercent
                            colorReach = ACCENT
                            colorUnReach = UNREACH
                        }
                    }
                }
            }
        }
        return baseBuilder(model).addExtras(extras).build()
    }

    private fun baseBuilder(model: XiaomiFocusPayload.Model): NotificationCompat.Builder =
        NotificationCompat.Builder(context, VendorNotificationChannels.XIAOMI_FOCUS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(model.chatTitle)
            .setContentText(model.chatContent)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setShowWhen(false)
            .setOngoing(true)
            .setProgress(100, model.progressPercent, false)

    private fun ensureChannel() {
        if (channelReady) return
        if (notificationManager.getNotificationChannel(VendorNotificationChannels.XIAOMI_FOCUS) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    VendorNotificationChannels.XIAOMI_FOCUS,
                    context.getString(R.string.notification_channel_vendor_xiaomi),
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
        private const val ACCENT = "#FF757575"
        private const val UNREACH = "#333333"

        /**
         * 只有协议版本 >= 2 且系统授予焦点通知权限（白名单 / 模块放行）时才启用小米通道；
         * 否则通知会被 FocusPlugin 移出焦点队列，不如直接让位给 Android 16 Live Updates。
         */
        fun isFocusAvailable(protocolVersion: Int, hasFocusPermission: Boolean): Boolean =
            protocolVersion >= 2 && hasFocusPermission
    }
}
