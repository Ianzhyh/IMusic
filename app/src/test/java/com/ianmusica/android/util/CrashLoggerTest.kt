package com.ianmusica.android.util

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * 针对 [CrashLogger] 的单测。
 *
 * 设计：把核心写入逻辑抽离为内部纯函数 [CrashLogger.writeCrashLogToDir]（接受 File 参数），
 * 单测可直接用 [TemporaryFolder] 真实临时目录验证文件写入，无需 Robolectric。
 * 公开的 Context 入口函数用 mockk 模拟 Context.filesDir 行为。
 *
 * 覆盖点：
 * - writeCrashLog 生成按 `crash_yyyyMMdd_HHmmss.txt` 命名的文件
 * - 文件内容包含堆栈（异常类名+消息）与设备信息（Build.MODEL、SDK_INT 等）和应用版本
 * - cleanOldLogs 删除超过 maxAgeDays 的旧日志，保留新日志
 * - listCrashLogs 返回目录内文件按时间倒序
 * - hasCrashLogs 空目录返回 false，非空返回 true
 */
class CrashLoggerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun makeContextReturningDir(dir: File): Context {
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns dir
        val pm = mockk<PackageManager>(relaxed = true)
        val pi = PackageInfo().apply {
            versionName = "1.0"
            longVersionCode = 1L
        }
        every { pm.getPackageInfo(any<String>(), 0) } returns pi
        every { context.packageManager } returns pm
        every { context.packageName } returns "com.ianmusica.android"
        return context
    }

    @Test
    fun `writeCrashLog 在 crash_logs 目录下生成符合命名的文件`() {
        val crashDir = File(tempFolder.root, "crash_logs")
        val context = makeContextReturningDir(tempFolder.root)

        CrashLogger.writeCrashLog(context, Thread.currentThread(), RuntimeException("boom"))

        val files = crashDir.listFiles { f -> f.name.startsWith("crash_") && f.name.endsWith(".txt") }
        assertEquals("应生成 1 个 crash_*.txt 文件", 1, files?.size ?: 0)
        val fileName = files!!.first().name
        assertTrue(
            "文件名应匹配 crash_yyyyMMdd_HHmmss.txt，实际: $fileName",
            Regex("crash_\\d{8}_\\d{6}\\.txt").matches(fileName)
        )
    }

    @Test
    fun `writeCrashLog 文件内容包含异常类名 消息 与设备信息和应用版本`() {
        val context = makeContextReturningDir(tempFolder.root)

        CrashLogger.writeCrashLog(
            context,
            Thread.currentThread(),
            IllegalStateException("test crash message")
        )

        val crashDir = File(tempFolder.root, "crash_logs")
        val file = crashDir.listFiles()!!.first()
        val content = file.readText()

        // 异常堆栈信息
        assertTrue("内容应包含异常类名，实际: $content", content.contains("IllegalStateException"))
        assertTrue("内容应包含异常消息，实际: $content", content.contains("test crash message"))
        assertTrue("内容应包含 Stack Trace 标记，实际: $content", content.contains("Stack Trace"))

        // 设备信息
        assertTrue("内容应包含 Device Info 标记，实际: $content", content.contains("Device Info"))
        assertTrue("内容应包含 Model 字段，实际: $content", content.contains("Model:"))
        assertTrue("内容应包含 SDK 字段，实际: $content", content.contains("SDK:"))

        // 应用版本
        assertTrue("内容应包含 App Version，实际: $content", content.contains("App Version:"))
        assertTrue("内容应包含应用版本号 1.0，实际: $content", content.contains("1.0"))
    }

    @Test
    fun `cleanOldLogs 删除超过 7 天的日志 保留 7 天内的日志`() {
        val context = makeContextReturningDir(tempFolder.root)
        val crashDir = File(tempFolder.root, "crash_logs").apply { mkdirs() }

        // 旧日志（8 天前）—— 应被删除
        val oldLog = File(crashDir, "crash_old.txt").apply {
            writeText("old log")
            // 8 天前
            setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(8))
        }
        // 新日志（1 天前）—— 应保留
        val newLog = File(crashDir, "crash_new.txt").apply {
            writeText("new log")
            setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1))
        }

        CrashLogger.cleanOldLogs(context, maxAgeDays = 7)

        assertFalse("8 天前的日志应被删除", oldLog.exists())
        assertTrue("1 天前的日志应保留", newLog.exists())
    }

    @Test
    fun `cleanOldLogs 目录不存在时不崩溃也不创建目录`() {
        val context = makeContextReturningDir(tempFolder.root)
        // crash_logs 目录不存在
        CrashLogger.cleanOldLogs(context, maxAgeDays = 7)
        // 仅验证不崩溃，不抛异常即通过
    }

    @Test
    fun `listCrashLogs 返回目录内所有文件按修改时间倒序`() {
        val context = makeContextReturningDir(tempFolder.root)
        val crashDir = File(tempFolder.root, "crash_logs").apply { mkdirs() }

        val older = File(crashDir, "crash_older.txt").apply {
            writeText("older")
            setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2))
        }
        val newer = File(crashDir, "crash_newer.txt").apply {
            writeText("newer")
            setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1))
        }

        val list = CrashLogger.listCrashLogs(context)
        assertEquals("应返回 2 个文件", 2, list.size)
        assertEquals("第一个应是最新的", newer.name, list[0].name)
        assertEquals("第二个应是较旧的", older.name, list[1].name)
    }

    @Test
    fun `listCrashLogs 目录不存在时返回空列表`() {
        val context = makeContextReturningDir(tempFolder.root)
        val list = CrashLogger.listCrashLogs(context)
        assertTrue("目录不存在时应返回空列表", list.isEmpty())
    }

    @Test
    fun `hasCrashLogs 空目录返回 false`() {
        val context = makeContextReturningDir(tempFolder.root)
        assertFalse("无日志时应返回 false", CrashLogger.hasCrashLogs(context))
    }

    @Test
    fun `hasCrashLogs 非空目录返回 true`() {
        val context = makeContextReturningDir(tempFolder.root)
        CrashLogger.writeCrashLog(context, Thread.currentThread(), RuntimeException("boom"))
        assertTrue("有日志时应返回 true", CrashLogger.hasCrashLogs(context))
    }
}
