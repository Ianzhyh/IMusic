package com.ianmusica.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [DownloadResume] 的纯逻辑单测。
 *
 * 断点续传最容易出错的地方不是 IO，而是「本地残片和远端是否还是同一个文件」的判断：
 * 判错会把两个不同文件的字节拼在一起，产出一个能播但内容是垃圾的文件。
 */
class DownloadResumeTest {

    private fun validators(etag: String = "", lastModified: String = "", total: Long = 0L) =
        DownloadResume.Validators(etag = etag, lastModified = lastModified, totalBytes = total)

    // ==================== decide ====================

    @Test
    fun `无残片时从头下载`() {
        val decision = DownloadResume.decide(
            local = DownloadResume.LocalState(bytesOnDisk = 0L),
            remote = validators(total = 1000L),
            rangeSupported = true,
        )
        assertEquals(DownloadResume.Decision.Restart, decision)
    }

    @Test
    fun `远端不支持 Range 时从头下载`() {
        val decision = DownloadResume.decide(
            local = DownloadResume.LocalState(bytesOnDisk = 300L),
            remote = validators(total = 1000L),
            rangeSupported = false,
        )
        assertEquals("不支持 Range 时发起 206 请求必然失败，应提前判重下", DownloadResume.Decision.Restart, decision)
    }

    @Test
    fun `残片小于远端总长且校验一致时续传`() {
        val v = validators(etag = "\"abc\"", total = 1000L)
        val decision = DownloadResume.decide(
            local = DownloadResume.LocalState(bytesOnDisk = 300L, validators = v),
            remote = v,
            rangeSupported = true,
        )
        assertTrue(decision is DownloadResume.Decision.Resume)
        assertEquals(300L, (decision as DownloadResume.Decision.Resume).offset)
    }

    @Test
    fun `ETag 变化时残片作废`() {
        val decision = DownloadResume.decide(
            local = DownloadResume.LocalState(
                bytesOnDisk = 300L,
                validators = validators(etag = "\"old\"", total = 1000L),
            ),
            remote = validators(etag = "\"new\"", total = 1000L),
            rangeSupported = true,
        )
        assertEquals("远端文件已换版本，拼接会导致坏文件", DownloadResume.Decision.Restart, decision)
    }

    @Test
    fun `Last-Modified 变化时残片作废`() {
        val decision = DownloadResume.decide(
            local = DownloadResume.LocalState(
                bytesOnDisk = 300L,
                validators = validators(lastModified = "Mon, 01 Jan 2020 00:00:00 GMT", total = 1000L),
            ),
            remote = validators(lastModified = "Tue, 02 Jan 2024 00:00:00 GMT", total = 1000L),
            rangeSupported = true,
        )
        assertEquals(DownloadResume.Decision.Restart, decision)
    }

    @Test
    fun `远端总长变化时残片作废`() {
        val decision = DownloadResume.decide(
            local = DownloadResume.LocalState(
                bytesOnDisk = 300L,
                validators = validators(total = 1000L),
            ),
            remote = validators(total = 2000L),
            rangeSupported = true,
        )
        assertEquals(DownloadResume.Decision.Restart, decision)
    }

    @Test
    fun `残片已达到或超过远端总长时从头下载`() {
        val v = validators(total = 1000L)
        // 恰好等于
        assertEquals(
            DownloadResume.Decision.Restart,
            DownloadResume.decide(DownloadResume.LocalState(1000L, v), v, rangeSupported = true),
        )
        // 比远端还大（远端被换成更短版本）
        assertEquals(
            DownloadResume.Decision.Restart,
            DownloadResume.decide(DownloadResume.LocalState(1200L, v), v, rangeSupported = true),
        )
    }

    @Test
    fun `本地没有校验记录但有残片时保守续传`() {
        // 老版本留下的 .part 没有 validators：远端也无法校验身份，
        // 此时续传比清空重下更省流量，风险由 If-Range 兜底。
        val decision = DownloadResume.decide(
            local = DownloadResume.LocalState(bytesOnDisk = 300L, validators = validators()),
            remote = validators(),
            rangeSupported = true,
        )
        assertTrue(decision is DownloadResume.Decision.Resume)
    }

    // ==================== validators ====================

    @Test
    fun `ifRangeValue 优先 ETag 再退回 Last-Modified`() {
        assertEquals("\"abc\"", validators(etag = "\"abc\"", lastModified = "x").ifRangeValue)
        assertEquals("x", validators(lastModified = "x").ifRangeValue)
        assertEquals("", validators().ifRangeValue)
        assertTrue(validators().isEmpty)
        assertFalse(validators(etag = "\"e\"").isEmpty)
    }

    // ==================== Content-Range ====================

    @Test
    fun `isContentRangeAligned 校验起始偏移一致`() {
        assertTrue(DownloadResume.isContentRangeAligned("bytes 200-999/1000", 200L))
        assertFalse("服务端从 0 开始返回，说明忽略了 Range", DownloadResume.isContentRangeAligned("bytes 0-999/1000", 200L))
        assertFalse(DownloadResume.isContentRangeAligned(null, 200L))
        assertFalse(DownloadResume.isContentRangeAligned("garbage", 200L))
    }

    @Test
    fun `totalFromContentRange 解析总长并处理未知`() {
        assertEquals(1000L, DownloadResume.totalFromContentRange("bytes 200-999/1000"))
        assertEquals(0L, DownloadResume.totalFromContentRange("bytes 200-999/*"))
        assertEquals(0L, DownloadResume.totalFromContentRange(null))
        assertEquals(0L, DownloadResume.totalFromContentRange("bytes */1000"))
    }

    @Test
    fun `isAlreadyComplete 只在残片恰等于远端总长时为 true`() {
        assertTrue(DownloadResume.isAlreadyComplete(1000L, "bytes */1000"))
        assertFalse("残片比总长小，需要继续续传", DownloadResume.isAlreadyComplete(999L, "bytes */1000"))
        assertFalse(DownloadResume.isAlreadyComplete(0L, "bytes */1000"))
        assertFalse(DownloadResume.isAlreadyComplete(1000L, null))
        assertFalse(DownloadResume.isAlreadyComplete(1000L, "bytes 0-999/1000"))
    }
}
