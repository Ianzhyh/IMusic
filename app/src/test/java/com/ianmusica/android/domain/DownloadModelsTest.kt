package com.ianmusica.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DownloadModelsTest {

    // ------------------------------------------------------------ 文件命名

    @Test
    fun `文件名基于 songmid`() {
        assertEquals("001Qu4I30eVFYb.audio", DownloadPaths.fileNameFor("001Qu4I30eVFYb"))
    }

    @Test
    fun `文件名里的非法字符被替换`() {
        // songmid 理论上不含这些字符，但本地曲目 id 形如 local:9，必须挡住
        val name = DownloadPaths.fileNameFor("local:9/../evil")
        assertFalse("不能出现路径分隔符", name.contains("/"))
        assertFalse(name.contains(":"))
        assertFalse(name.contains(".."))
    }

    @Test
    fun `文件路径落在 downloads 子目录`() {
        val dir = File("/data/files")
        val file = DownloadPaths.fileFor(dir, "abc")
        assertEquals(File(File(dir, "downloads"), "abc.audio").path, file.path)
    }

    @Test
    fun `fileUri 只加一次前缀`() {
        assertEquals("file:///a/b.audio", DownloadPaths.fileUriFor("/a/b.audio"))
        assertEquals("file:///a/b.audio", DownloadPaths.fileUriFor("file:///a/b.audio"))
    }

    // -------------------------------------------------------------- 进度

    @Test
    fun `进度按字节比例计算`() {
        assertEquals(0.5f, DownloadProgressMath.fraction(50, 100), 0.001f)
        assertEquals(1f, DownloadProgressMath.fraction(100, 100), 0.001f)
    }

    @Test
    fun `总长度未知时进度为 0 而不是 100%`() {
        // 服务端没给 Content-Length 时若返回 1，UI 会显示「已完成」但实际没下完
        assertEquals(0f, DownloadProgressMath.fraction(123, 0), 0.001f)
        assertEquals(0f, DownloadProgressMath.fraction(123, -1), 0.001f)
    }

    @Test
    fun `进度被夹在 0 到 1 之间`() {
        assertEquals(1f, DownloadProgressMath.fraction(999, 100), 0.001f)
        assertEquals(0f, DownloadProgressMath.fraction(0, 100), 0.001f)
        assertEquals(0f, DownloadProgressMath.fraction(-5, 100), 0.001f)
    }

    @Test
    fun `完成判定`() {
        assertTrue(DownloadProgressMath.isComplete(100, 100))
        assertTrue(DownloadProgressMath.isComplete(120, 100))
        assertFalse(DownloadProgressMath.isComplete(99, 100))
        assertFalse("总长未知不算完成", DownloadProgressMath.isComplete(100, 0))
    }

    // -------------------------------------------------------------- 体积

    @Test
    fun `体积格式化`() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("1.0 MB", formatBytes(1024L * 1024))
        assertEquals("2.5 MB", formatBytes((2.5 * 1024 * 1024).toLong()))
        assertEquals("1.0 GB", formatBytes(1024L * 1024 * 1024))
    }

    @Test
    fun `负体积不崩溃`() {
        assertEquals("0 B", formatBytes(-1))
    }

    // -------------------------------------------------- 播放指向本地文件

    private fun item(streamUrl: String = "") = PlaylistItem(
        songmid = "s1",
        title = "t",
        artist = "a",
        albumUrl = "",
        streamUrl = streamUrl
    )

    @Test
    fun `已下载时队列条目指向本地文件`() {
        val result = item("https://dl.stream.qqmusic.qq.com/x.m4a?vkey=OLD")
            .withLocalFileIfDownloaded("/data/downloads/s1.audio")

        assertEquals("file:///data/downloads/s1.audio", result.streamUrl)
        // 交给 MediaUriResolver 判定为本地路径，从而绕开网络与流媒体缓存
        assertTrue(
            com.ianmusica.android.playback.MediaUriResolver.isLocalUri(result.streamUrl)
        )
    }

    @Test
    fun `未下载时保持原样`() {
        val original = item("https://dl.stream.qqmusic.qq.com/x.m4a?vkey=OLD")
        assertEquals(original, original.withLocalFileIfDownloaded(null))
        assertEquals(original, original.withLocalFileIfDownloaded(""))
        assertEquals(original, original.withLocalFileIfDownloaded("   "))
    }

    // -------------------------------------------------- 自选下载音质

    @Test
    fun `下载音质策略解析支持每次询问、跟随播放与固定档位按声道裁剪`() {
        assertEquals(
            com.ianmusica.android.ui.components.DirectDownloadDecision.Ask,
            com.ianmusica.android.ui.components.resolveDirectDownloadPreference(null, 2),
        )
        assertEquals(
            com.ianmusica.android.ui.components.DirectDownloadDecision.Ask,
            com.ianmusica.android.ui.components.resolveDirectDownloadPreference(
                com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK,
                2,
            ),
        )
        assertEquals(
            com.ianmusica.android.ui.components.DirectDownloadDecision.FollowPlayback,
            com.ianmusica.android.ui.components.resolveDirectDownloadPreference(
                com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_FOLLOW_PLAYBACK,
                2,
            ),
        )
        assertEquals(
            com.ianmusica.android.ui.components.DirectDownloadDecision.Fixed(AudioQuality.LOSSLESS),
            com.ianmusica.android.ui.components.resolveDirectDownloadPreference(AudioQuality.LOSSLESS.prefKey, 2),
        )
        // 2 声道设备选 7.1 时应安全裁剪到不高于 7.1 的最高支持档位（全景声 5.1）
        val clamped = com.ianmusica.android.ui.components.resolveDirectDownloadPreference(
            AudioQuality.ATMOS_71.prefKey,
            deviceOutputChannels = 2,
        )
        assertTrue(clamped is com.ianmusica.android.ui.components.DirectDownloadDecision.Fixed)
        assertFalse((clamped as com.ianmusica.android.ui.components.DirectDownloadDecision.Fixed).quality == AudioQuality.ATMOS_71)
    }

    @Test
    fun `下载音质候选按高到低排序并过滤 2 声道不支持的 7_1 档位`() {
        val stereoOptions = com.ianmusica.android.ui.components.resolveDownloadQualityOptions(
            deviceOutputChannels = 2,
            knownAvailable = null,
        )
        assertFalse("2 声道设备不应展示 7.1 空间音频", AudioQuality.ATMOS_71 in stereoOptions)
        assertTrue(stereoOptions.first().level >= stereoOptions.last().level)

        val probedOnly = com.ianmusica.android.ui.components.resolveDownloadQualityOptions(
            deviceOutputChannels = 2,
            knownAvailable = setOf(AudioQuality.STANDARD, AudioQuality.LOSSLESS),
        )
        assertEquals(listOf(AudioQuality.LOSSLESS, AudioQuality.STANDARD), probedOnly)
        probedOnly.forEach { q ->
            assertTrue(com.ianmusica.android.ui.components.downloadQualitySpecLabel(q).isNotBlank())
        }
    }
}
