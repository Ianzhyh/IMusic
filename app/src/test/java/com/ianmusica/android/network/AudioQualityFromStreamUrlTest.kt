package com.ianmusica.android.network

import com.ianmusica.android.domain.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [AudioQuality.fromStreamUrl] 的档位识别单测。
 *
 * 背景（真实 bug）：旧实现用「前缀长度降序 + startsWith 取第一个」，
 * 导致 `Q003004FR5Rf0t4hbM.ogg`（臻品全景声 7.1）被判成 `DTS_X`，
 * 缓存里出现了 `dts_x|...Q003...ogg` 这种自相矛盾的记录，音质判断全被带偏。
 *
 * 这里用**真实抓到的 URL 形态**钉住：前缀之后紧跟 mediaMid（数字/字母），
 * 必须精确命中该档位，不能串档。
 */
class AudioQualityFromStreamUrlTest {

    // 真实地址形态：http://aqqmusic.tc.qq.com/{prefix}{mediaMid}.{ext}?guid=...
    private fun url(file: String) =
        "http://aqqmusic.tc.qq.com/$file?guid=6899426307&vkey=ABC&uin=1&fromtag=120000"

    @Test
    fun `Q003 识别为 ATMOS_71 而不是 DTS_X`() {
        assertEquals(
            "Q003 是臻品全景声 7.1，曾被 DT03 串档误判为 DTS:X",
            AudioQuality.ATMOS_71,
            AudioQuality.fromStreamUrl(url("Q003004FR5Rf0t4hbM.ogg")),
        )
    }

    @Test
    fun `各档位前缀精确命中`() {
        val cases = mapOf(
            "AI000020nZLg0DjwL2.flac" to AudioQuality.MASTER,
            "Q001002XdyHy1SWWV5.flac" to AudioQuality.ATMOS,
            "Q003002XdyHy1SWWV5.ogg" to AudioQuality.ATMOS_71,
            "D004002XdyHy1SWWV5.mp4" to AudioQuality.ATMOS_DB,
            "DT03002XdyHy1SWWV5.mp4" to AudioQuality.DTS_X,
            "TL01002XdyHy1SWWV5.nac" to AudioQuality.NAC,
            "RS01002XdyHy1SWWV5.flac" to AudioQuality.HIRES,
            "O801002XdyHy1SWWV5.ogg" to AudioQuality.OGG_640,
            "F000002XdyHy1SWWV5.flac" to AudioQuality.LOSSLESS,
            "M800002XdyHy1SWWV5.mp3" to AudioQuality.VERY_HIGH,
            "M500002XdyHy1SWWV5.mp3" to AudioQuality.HIGH,
            "C400002XdyHy1SWWV5.m4a" to AudioQuality.STANDARD,
            "C200002XdyHy1SWWV5.m4a" to AudioQuality.LOW,
        )
        cases.forEach { (file, expected) ->
            assertEquals("文件 $file 应识别为 $expected", expected, AudioQuality.fromStreamUrl(url(file)))
        }
    }

    @Test
    fun `加密格式按前缀正确区分`() {
        assertEquals(AudioQuality.VINYL, AudioQuality.fromStreamUrl(url("V0M0002XdyHy.mflac")))
        assertEquals(AudioQuality.MASTER_ENC, AudioQuality.fromStreamUrl(url("AIM0002XdyHy.mflac")))
        assertEquals(AudioQuality.ATMOS_71_ENC, AudioQuality.fromStreamUrl(url("Q0M3002XdyHy.mgg")))
        assertEquals(AudioQuality.ATMOS_ENC, AudioQuality.fromStreamUrl(url("Q0M1002XdyHy.mflac")))
        assertEquals(AudioQuality.LOSSLESS_ENC, AudioQuality.fromStreamUrl(url("F0M0002XdyHy.mflac")))
        assertEquals(AudioQuality.OGG_640_ENC, AudioQuality.fromStreamUrl(url("O8M1002XdyHy.mgg")))
    }

    @Test
    fun `同长度前缀不串档`() {
        // F000(无损) vs F0M0(加密无损)：只差一位，必须各自命中
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.fromStreamUrl(url("F000abc.flac")))
        assertEquals(AudioQuality.LOSSLESS_ENC, AudioQuality.fromStreamUrl(url("F0M0abc.mflac")))
        // O801(OGG640) vs O8M1(加密)
        assertEquals(AudioQuality.OGG_640, AudioQuality.fromStreamUrl(url("O801abc.ogg")))
        assertEquals(AudioQuality.OGG_640_ENC, AudioQuality.fromStreamUrl(url("O8M1abc.mgg")))
    }

    @Test
    fun `无前缀时按编码保守判断不猜高档`() {
        // 认不出前缀的 ogg / mp3 一律按 HIGH，不臆断成高档位
        assertEquals(AudioQuality.HIGH, AudioQuality.fromStreamUrl(url("random.ogg")))
        assertEquals(AudioQuality.HIGH, AudioQuality.fromStreamUrl(url("random.mp3")))
        assertEquals(AudioQuality.STANDARD, AudioQuality.fromStreamUrl(url("random.m4a")))
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.fromStreamUrl(url("random.flac")))
    }

    @Test
    fun `本地 file 路径与空值`() {
        assertEquals(
            AudioQuality.LOSSLESS,
            AudioQuality.fromStreamUrl("file:///data/user/0/app/files/downloads/F000abc.flac"),
        )
        assertNull(AudioQuality.fromStreamUrl(null))
        assertNull(AudioQuality.fromStreamUrl(""))
        assertNull(AudioQuality.fromStreamUrl("https://cdn.example.com/"))
    }
}
