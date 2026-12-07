package com.ianmusica.android.util

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃日志写入与清理工具（Phase 1 基础设施）。
 *
 * 设计要点：
 * - 公开 API 接受 [Context]，运行时由 [IanMusicApplication] 注册的 UncaughtExceptionHandler 调用。
 * - 核心写入逻辑抽离为内部 [writeCrashLogToDir]（接受 [File]），便于单测直接用临时目录验证。
 * - 日志文件命名 `crash_yyyyMMdd_HHmmss.txt`，存放在 `filesDir/crash_logs/` 下。
 * - 自动清理超过 7 天的旧日志（在 Application 启动时调用）。
 * - 写入失败不影响崩溃流程：捕获所有异常记录 Log.e，让原 UncaughtExceptionHandler 继续生效，不吞崩溃。
 */
object CrashLogger {
    private const val TAG = "CrashLogger"
    private const val CRASH_DIR = "crash_logs"
    private const val DEFAULT_MAX_AGE_DAYS = 7L

    /**
     * 写入崩溃日志到 [context].filesDir/crash_logs/。
     * 内部捕获所有异常，避免 IO 失败影响默认闪退流程。
     */
    fun writeCrashLog(context: Context, thread: Thread, throwable: Throwable) {
        try {
            val crashDir = File(context.filesDir, CRASH_DIR)
            val packageInfo = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0)
            }.getOrNull()
            val versionCode = if (packageInfo != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    packageInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    packageInfo.versionCode.toLong()
                }
            } else null
            writeCrashLogToDir(
                crashDir = crashDir,
                thread = thread,
                throwable = throwable,
                appVersionName = packageInfo?.versionName,
                appVersionCode = versionCode
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write crash log", e)
        }
    }

    /**
     * 内部纯函数：向指定目录写入崩溃日志。便于单测用真实临时目录验证，无需 Context。
     *
     * 文件名格式 `crash_yyyyMMdd_HHmmss.txt`，包含：
     * - 设备信息（Brand、Model、SDK、Release）
     * - 应用版本（versionName (versionCode)）
     * - 线程名
     * - 时间
     * - 异常堆栈（PrintWriter 输出）
     */
    internal fun writeCrashLogToDir(
        crashDir: File,
        thread: Thread,
        throwable: Throwable,
        appVersionName: String?,
        appVersionCode: Long?
    ) {
        crashDir.mkdirs()
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(crashDir, "crash_$timestamp.txt")

        val sw = StringWriter()
        sw.append("=== Device Info ===\n")
        sw.append("Brand: ${Build.BRAND}\n")
        sw.append("Model: ${Build.MODEL}\n")
        sw.append("SDK: ${Build.VERSION.SDK_INT}\n")
        sw.append("Release: ${Build.VERSION.RELEASE}\n")
        sw.append("App Version: ${appVersionName ?: "unknown"} (${appVersionCode ?: 0})\n")
        sw.append("Thread: ${thread.name}\n")
        sw.append("Time: ${Date()}\n")
        sw.append("\n=== Stack Trace ===\n")
        throwable.printStackTrace(PrintWriter(sw))
        file.writeText(sw.toString())
    }

    /**
     * 清理超过 [maxAgeDays] 天的旧日志。默认 7 天。
     * 目录不存在时直接返回，不创建目录也不抛异常。
     */
    fun cleanOldLogs(context: Context, maxAgeDays: Long = DEFAULT_MAX_AGE_DAYS) {
        try {
            val crashDir = File(context.filesDir, CRASH_DIR)
            if (!crashDir.exists()) return
            val cutoff = System.currentTimeMillis() - maxAgeDays * 24L * 60L * 60L * 1000L
            crashDir.listFiles()?.forEach { f ->
                if (f.isFile && f.lastModified() < cutoff) {
                    f.delete()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clean old logs", e)
        }
    }

    /**
     * 列出所有崩溃日志文件，按修改时间倒序（最新在前）。
     * 目录不存在或为空时返回空列表。
     */
    fun listCrashLogs(context: Context): List<File> {
        val crashDir = File(context.filesDir, CRASH_DIR)
        if (!crashDir.exists()) return emptyList()
        return crashDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    /**
     * 是否存在崩溃日志。SettingsPage 用来决定是否显示"导出崩溃日志"按钮。
     */
    fun hasCrashLogs(context: Context): Boolean = listCrashLogs(context).isNotEmpty()
}
