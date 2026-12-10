package com.ianmusica.android.audio

import com.ianmusica.android.domain.AudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 按设备输出声道数判断音质可用性的单测。
 *
 * 实测依据：臻品全景声 7.1(`Q003`) 的文件是 **12 声道 / 44100Hz Ogg Vorbis**
 * （从真实 CDN 下载 26.5MB 文件后解析 Vorbis identification header 得到
 * `channels = 0x0C = 12`）。手机/平板的音频 HAL 只有 2 声道
 * （`dumpsys media.audio_flinger` → `Channel count: 2`），12→2 降混会出杂音。
 *
 * 因此不能用「永久禁用 7.1」糊过去 —— 那样接了 HDMI 功放的场景也一起没了。
 * 正确做法是按运行时的真实输出能力判断。
 */
class AudioQualityChannelCapabilityTest {

    @Test
    fun `7点1 需要 12 声道`() {
        assertEquals("实测 Q003 文件为 12 声道", 12, AudioQuality.ATMOS_71.channels)
        assertEquals("Q001 是 6 声道 flac", 6, AudioQuality.ATMOS.channels)
    }

    @Test
    fun `立体声设备不支持 7点1 但支持 5点1 与常规档`() {
        val stereo = OutputChannelProbe.DEFAULT_CHANNELS // 2
        assertFalse(
            "2 声道设备放 12 声道文件会出杂音",
            AudioQuality.isSupportedByOutputChannels(AudioQuality.ATMOS_71, stereo),
        )
        assertFalse(
            "5.1 是 6 声道，2 声道设备同样不足",
            AudioQuality.isSupportedByOutputChannels(AudioQuality.ATMOS, stereo),
        )
        assertTrue(AudioQuality.isSupportedByOutputChannels(AudioQuality.MASTER, stereo))
        assertTrue(AudioQuality.isSupportedByOutputChannels(AudioQuality.LOSSLESS, stereo))
        assertTrue(AudioQuality.isSupportedByOutputChannels(AudioQuality.HIGH, stereo))
    }

    @Test
    fun `多声道设备可用 7点1`() {
        assertTrue(AudioQuality.isSupportedByOutputChannels(AudioQuality.ATMOS_71, 12))
        assertTrue(AudioQuality.isSupportedByOutputChannels(AudioQuality.ATMOS, 6))
        // 8 声道不足以承载 12 声道源，仍需降级
        assertFalse(AudioQuality.isSupportedByOutputChannels(AudioQuality.ATMOS_71, 8))
        assertTrue("12 声道设备当然也能放 5.1", AudioQuality.isSupportedByOutputChannels(AudioQuality.ATMOS, 12))
    }

    @Test
    fun `不可解码与加密档在任何声道下都不支持`() {
        listOf(2, 6, 12, 24).forEach { ch ->
            assertFalse("DTS_X 是 dtsx 专有编码，无法解码", AudioQuality.isSupportedByOutputChannels(AudioQuality.DTS_X, ch))
            assertFalse("杜比全景声同样不可解码", AudioQuality.isSupportedByOutputChannels(AudioQuality.ATMOS_DB, ch))
            assertFalse("NAC 是私有编码", AudioQuality.isSupportedByOutputChannels(AudioQuality.NAC, ch))
            assertFalse("加密档一律不支持", AudioQuality.isSupportedByOutputChannels(AudioQuality.LOSSLESS_ENC, ch))
        }
    }

    @Test
    fun `立体声设备选 7点1 时夹到能力范围内的最高档`() {
        val clamped = AudioQuality.clampToDeviceCapability(AudioQuality.ATMOS_71, 2)
        assertNotEquals7Point1(clamped)
        assertTrue("夹取结果必须可播放", clamped.playable && !clamped.encrypted)
        // 2 声道下，12 声道(7.1) 与 6 声道(5.1) 都不可用；
        // 在 <= ATMOS_71.level(8) 的可用档里取最高 → HIRES(4)。
        // 注意 MASTER(level 9) 比 ATMOS_71(8) 更高，不属于「降级」候选。
        assertEquals(AudioQuality.HIRES, clamped)
    }

    @Test
    fun `立体声设备选 5点1 时夹到 HIRES`() {
        // 5.1 是 6 声道，2 声道设备放不了；降到 <= level 7 的最高可用档
        assertEquals(AudioQuality.HIRES, AudioQuality.clampToDeviceCapability(AudioQuality.ATMOS, 2))
    }

    @Test
    fun `多声道设备选 5点1 时原样保留`() {
        assertEquals(AudioQuality.ATMOS, AudioQuality.clampToDeviceCapability(AudioQuality.ATMOS, 6))
    }

    @Test
    fun `多声道设备选 7点1 时原样保留`() {
        assertEquals(
            AudioQuality.ATMOS_71,
            AudioQuality.clampToDeviceCapability(AudioQuality.ATMOS_71, 12),
        )
    }

    @Test
    fun `低档位不会被夹取抬高`() {
        // 用户主动选 128k，不应因为设备支持 12 声道就给他升到高档
        assertEquals(
            AudioQuality.HIGH,
            AudioQuality.clampToDeviceCapability(AudioQuality.HIGH, 12),
        )
    }

    private fun assertNotEquals7Point1(actual: AudioQuality) {
        assertFalse("2 声道设备不该继续用 7.1", actual == AudioQuality.ATMOS_71)
    }
}
