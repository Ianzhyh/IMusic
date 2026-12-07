package com.ianmusica.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音效设置：预设曲线插值、序列化与钳制。
 *
 * 曲线插值必须用**对数频率**——按 Hz 线性插值会让低频段严重失真，
 * 这是这段逻辑唯一真正容易写错的地方。
 */
class AudioEffectSettingsTest {

    // ------------------------------------------------------------ 预设曲线

    @Test
    fun `FLAT 预设所有频段都是 0dB`() {
        AudioEffectDefaults.CURVE_FREQUENCIES.forEach { hz ->
            assertEquals("${hz}Hz 应为 0dB", 0f, AudioEffectDefaults.gainAt(EqPreset.FLAT, hz), 0.001f)
        }
    }

    @Test
    fun `曲线端点直接返回端点值`() {
        val low = AudioEffectDefaults.CURVE_FREQUENCIES.first()
        val high = AudioEffectDefaults.CURVE_FREQUENCIES.last()

        assertEquals(
            AudioEffectDefaults.gainAt(EqPreset.BASS_BOOST, low),
            AudioEffectDefaults.gainAt(EqPreset.BASS_BOOST, low / 2),
            0.001f
        )
        assertEquals(
            AudioEffectDefaults.gainAt(EqPreset.ROCK, high),
            AudioEffectDefaults.gainAt(EqPreset.ROCK, high * 2),
            0.001f
        )
    }

    @Test
    fun `BASS_BOOST 在低频为正、高频接近零`() {
        assertTrue(AudioEffectDefaults.gainAt(EqPreset.BASS_BOOST, 62) > 5f)
        assertEquals(0f, AudioEffectDefaults.gainAt(EqPreset.BASS_BOOST, 16_000), 0.001f)
    }

    @Test
    fun `VOCAL 在中频为正、两端为负`() {
        val mid = AudioEffectDefaults.gainAt(EqPreset.VOCAL, 1_000)
        val low = AudioEffectDefaults.gainAt(EqPreset.VOCAL, 31)
        val high = AudioEffectDefaults.gainAt(EqPreset.VOCAL, 16_000)

        assertTrue("中频应提升", mid > 3f)
        assertTrue("低频应衰减", low < 0f)
        assertTrue("高频应衰减", high < 0f)
    }

    @Test
    fun `插值结果落在相邻端点之间`() {
        // VOCAL 在 250Hz=2dB、500Hz=4dB；取几何中点 354Hz，对数插值应约为 3dB
        val mid = kotlin.math.sqrt(250.0 * 500.0).toInt() // 353
        val v = AudioEffectDefaults.gainAt(EqPreset.VOCAL, mid)

        assertTrue("插值应落在端点之间，实际 $v", v > 2f && v < 4f)
        assertEquals("几何中点应对应两端中值", 3f, v, 0.05f)
    }

    @Test
    fun `对数插值的中点更接近几何中点而非算术中点`() {
        // ROCK 在 500Hz=-1、1kHz=-1，这一段是平的，改用 1kHz(-1) → 2kHz(1) 验证
        val geometricMid = 1414 // sqrt(1000*2000)
        val arithmeticMid = 1500
        val gGeometric = AudioEffectDefaults.gainAt(EqPreset.ROCK, geometricMid)
        val gArithmetic = AudioEffectDefaults.gainAt(EqPreset.ROCK, arithmeticMid)

        // 对数插值下几何中点应正好在两端中点 (0dB)
        assertEquals(0f, gGeometric, 0.02f)
        // 算术中点偏高频，因此值应大于几何中点
        assertTrue(gArithmetic > gGeometric)
    }

    @Test
    fun `gainsFor 按设备频段数返回对应条数`() {
        val fiveBand = intArrayOf(60, 230, 910, 3600, 14000)
        val gains = AudioEffectDefaults.gainsFor(EqPreset.ROCK, fiveBand)

        assertEquals(5, gains.size)
        assertTrue("低频应提升", gains[0] > 0f)
    }

    @Test
    fun `CUSTOM 预设曲线为全零`() {
        AudioEffectDefaults.CURVE_FREQUENCIES.forEach { hz ->
            assertEquals(0f, AudioEffectDefaults.gainAt(EqPreset.CUSTOM, hz), 0.001f)
        }
    }

    // -------------------------------------------------------------- 序列化

    @Test
    fun `JSON 往返保持全部字段`() {
        val original = AudioEffectSettings(
            enabled = true,
            preset = EqPreset.ROCK,
            customBandGainsDb = listOf(3f, -2f, 1.5f),
            bassBoostPercent = 60,
            virtualizerPercent = 30,
            loudnessEnabled = true
        )

        val restored = parseAudioEffectSettings(original.toJson())

        assertEquals(original, restored)
    }

    @Test
    fun `空或损坏的 JSON 回落默认值`() {
        assertEquals(AudioEffectSettings(), parseAudioEffectSettings(null))
        assertEquals(AudioEffectSettings(), parseAudioEffectSettings(""))
        assertEquals(AudioEffectSettings(), parseAudioEffectSettings("{oops"))
        assertEquals(AudioEffectSettings(), parseAudioEffectSettings("[]"))
    }

    @Test
    fun `越界数值被钳制`() {
        val json = """
            {"enabled":true,"preset":"ROCK","bands":[999,-999],"bass":500,"virtualizer":-20}
        """.trimIndent()

        val s = parseAudioEffectSettings(json)

        assertEquals(AudioEffectDefaults.MAX_BAND_GAIN_DB, s.customBandGainsDb[0], 0.001f)
        assertEquals(AudioEffectDefaults.MIN_BAND_GAIN_DB, s.customBandGainsDb[1], 0.001f)
        assertEquals(AudioEffectDefaults.MAX_PERCENT, s.bassBoostPercent)
        assertEquals(AudioEffectDefaults.MIN_PERCENT, s.virtualizerPercent)
    }

    @Test
    fun `非法预设名回落 FLAT`() {
        assertEquals(
            EqPreset.FLAT,
            parseAudioEffectSettings("""{"preset":"NOT_A_PRESET"}""").preset
        )
    }

    // ------------------------------------------------------------ 单位换算

    @Test
    fun `百分比换算成 0 到 1000 强度`() {
        assertEquals(0, percentToEffectStrength(0))
        assertEquals(500, percentToEffectStrength(50))
        assertEquals(1000, percentToEffectStrength(100))
        // 越界也钳制
        assertEquals(1000, percentToEffectStrength(999))
        assertEquals(0, percentToEffectStrength(-5))
    }

    @Test
    fun `dB 与 millibel 互转`() {
        assertEquals(300, dbToMillibel(3f))
        assertEquals(-250, dbToMillibel(-2.5f))
        assertEquals(3f, millibelToDb(300), 0.001f)
    }

    @Test
    fun `频段标签格式`() {
        assertEquals("62Hz", formatFrequencyLabel(62))
        assertEquals("1kHz", formatFrequencyLabel(1000))
        assertEquals("16kHz", formatFrequencyLabel(16000))
    }

    @Test
    fun `clamp 辅助函数`() {
        assertEquals(AudioEffectDefaults.MAX_BAND_GAIN_DB, clampBandGain(99f), 0.001f)
        assertEquals(AudioEffectDefaults.MIN_BAND_GAIN_DB, clampBandGain(-99f), 0.001f)
        assertEquals(AudioEffectDefaults.MAX_PERCENT, clampPercent(999))
        assertEquals(AudioEffectDefaults.MIN_PERCENT, clampPercent(-1))
    }

    @Test
    fun `默认设置是关闭且 FLAT`() {
        val s = AudioEffectSettings()
        assertFalse(s.enabled)
        assertEquals(EqPreset.FLAT, s.preset)
        assertTrue(s.customBandGainsDb.isEmpty())
        assertEquals(0, s.bassBoostPercent)
        assertEquals(0, s.virtualizerPercent)
        assertFalse(s.loudnessEnabled)
    }
}
