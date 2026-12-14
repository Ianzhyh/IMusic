package com.ianmusica.android.playback.floating

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * 悬浮窗桌面歌词权限工具（兼容原生「显示在其他应用上层」与小米/红米/Poco 后台弹出界面 op 10021）。
 */
object FloatingLyricsPermission {

    fun hasOverlayPermission(context: Context): Boolean =
        runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    fun isXiaomiFamilyDevice(): Boolean = Build.MANUFACTURER.let { m ->
        m.equals("Xiaomi", ignoreCase = true) ||
            m.equals("Redmi", ignoreCase = true) ||
            m.equals("Poco", ignoreCase = true)
    }

    fun hasXiaomiBackgroundPopupPermission(context: Context): Boolean {
        if (!isXiaomiFamilyDevice()) return true
        return runCatching {
            val checkOpNoThrow = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
            )
            checkOpNoThrow.invoke(
                context.getSystemService(AppOpsManager::class.java),
                10021,
                Process.myUid(),
                context.packageName,
            ) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(true)
    }

    fun overlayPermissionIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openOverlayPermissionSettings(context: Context): Boolean =
        runCatching { context.startActivity(overlayPermissionIntent(context)) }.isSuccess ||
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess

    fun openXiaomiPermissionEditor(context: Context): Boolean =
        runCatching {
            context.startActivity(
                Intent("miui.intent.action.APP_PERM_EDITOR")
                    .setPackage("com.miui.securitycenter")
                    .putExtra("extra_pkgname", context.packageName)
                    .putExtra("extra_package_uid", Process.myUid())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess || openOverlayPermissionSettings(context)
}
