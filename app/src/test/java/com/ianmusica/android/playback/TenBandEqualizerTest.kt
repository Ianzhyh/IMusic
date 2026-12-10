package com.ianmusica.android.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * 十段均衡器的系数与配置单测。
 *
 * 重点验证 biquad 系数是否**真的在目标频段产生指定增益**：
 * 系数公式写错一个符号，听感上就是「调了没反应」或「声音变怪」，
 * 而这两种问题在真机上极难定位，必须靠数值断言钉住。
 */
class TenBandEqualizerTest {

    private val sampleRate = 44_100

    /**
     * 计算 biquad 在给定频率的幅度响应（dB）。
     *
     * 传递函数 H(z) = (b0 + b1·z⁻¹ + b2·z⁻²) / (1 + a1·z⁻¹ + a2·z⁻²)
     * 代入 z = e^{jω}。
     */
    private fun magnitudeDb(c: BiquadCoefficients, freq: Double, sr: Int = sampleRate): Double {
        val w = 2.0 * Math.PI * freq / sr
        val cosw = kotlin.math.cos(w)
        val sinw = sin(w)
        val cos2w = kotlin.math.cos(2 * w)
        val sin2w = sin(2 * w)

        val numRe = c.b0 + c.b1 * cosw + c.b2 * cos2w
        val numIm = -(c.b1 * sinw + c.b2 * sin2w)
        val denRe = 1.0 + c.a1 * cosw + c.a2 * cos2w
        val denIm = -(c.a1 * sinw + c.a2 * sin2w)

        val numMag = kotlin.math.sqrt(numRe * numRe + numIm * numIm)
        val denMag = kotlin.math.sqrt(denRe * denRe + denIm * denIm)
        if (denMag < 1e-12) return 0.0
        return 20.0 * log10(numMag / denMag)
    }

    // ==================== 系数正确性 ====================

    @Test
    fun `零增益返回直通系数`() {
        val c = BiquadCoefficients.peaking(1000.0, 0f, sampleRate)
        assertEquals(BiquadCoefficients.Passthrough, c)
    }

    @Test
    fun `频率超出奈奎斯特时返回直通`() {
        // 16kHz 在 32kHz 采样率下已超奈奎斯特（16k），必须直通而不是产生混叠
        assertEquals(
            BiquadCoefficients.Passthrough,
            BiquadCoefficients.peaking(16_000.0, 6f, 32_000),
        )
        assertEquals(
            BiquadCoefficients.Passthrough,
            BiquadCoefficients.peaking(1_000.0, 6f, 0),
        )
    }

    @Test
    fun `peaking 在中心频率处增益符合设定值`() {
        listOf(-9f, -6f, -3f, 3f, 6f, 9f).forEach { gain ->
            val c = BiquadCoefficients.peaking(1_000.0, gain, sampleRate)
            val measured = magnitudeDb(c, 1_000.0)
            assertTrue(
                "1kHz 处应约为 ${gain}dB，实测 ${"%.2f".format(measured)}",
                abs(measured - gain) < 0.5,
            )
        }
    }

    @Test
    fun `peaking 远离中心频率时接近 0dB`() {
        val c = BiquadCoefficients.peaking(1_000.0, 9f, sampleRate)
        // 10 倍频程外基本无影响
        val at100 = magnitudeDb(c, 60.0)
        val at16k = magnitudeDb(c, 16_000.0)
        assertTrue("低频侧应接近 0dB，实测 $at100", abs(at100) < 3.0)
        assertTrue("高频侧应接近 0dB，实测 $at16k", abs(at16k) < 3.0)
    }

    @Test
    fun `正增益在中心频率提升 负增益衰减`() {
        val boost = magnitudeDb(BiquadCoefficients.peaking(1_000.0, 6f, sampleRate), 1_000.0)
        val cut = magnitudeDb(BiquadCoefficients.peaking(1_000.0, -6f, sampleRate), 1_000.0)
        assertTrue("提升应为正", boost > 0)
        assertTrue("衰减应为负", cut < 0)
        assertTrue("对称性：|boost| ≈ |cut|", abs(boost + cut) < 0.5)
    }

    @Test
    fun `各频段中心频率在自身处增益正确`() {
        EqualizerBand.entries.forEach { band ->
            val c = BiquadCoefficients.peaking(band.centerFrequency, 6f, sampleRate)
            val measured = magnitudeDb(c, band.centerFrequency)
            // 16kHz 距奈奎斯特较近，容许更大误差
            val tolerance = if (band.centerFrequency > 10_000) 2.0 else 0.6
            assertTrue(
                "${band.title} 处应约 6dB，实测 ${"%.2f".format(measured)}",
                abs(measured - 6.0) < tolerance,
            )
        }
    }

    @Test
    fun `不同采样率下系数自适应`() {
        listOf(22_050, 44_100, 48_000, 96_000).forEach { sr ->
            val c = BiquadCoefficients.peaking(1_000.0, 6f, sr)
            val measured = magnitudeDb(c, 1_000.0, sr)
            assertTrue(
                "采样率 $sr 下 1kHz 仍应为 6dB，实测 ${"%.2f".format(measured)}",
                abs(measured - 6.0) < 0.6,
            )
        }
    }

    // ==================== 配置 ====================

    @Test
    fun `sanitize 夹取越界增益与 preamp`() {
        val config = EqualizerConfiguration.sanitize(
            enabled = true,
            preset = EqualizerPreset.Custom,
            preamp = 99f,
            gains = List(10) { 99f },
        )
        assertEquals(EqualizerConfiguration.MAX_PREAMP, config.preamp)
        assertTrue(config.gains.all { it == EqualizerConfiguration.MAX_GAIN })

        val low = EqualizerConfiguration.sanitize(
            enabled = true,
            preset = EqualizerPreset.Custom,
            preamp = -99f,
            gains = List(10) { -99f },
        )
        assertEquals(EqualizerConfiguration.MIN_PREAMP, low.preamp)
        assertTrue(low.gains.all { it == EqualizerConfiguration.MIN_GAIN })
    }

    @Test
    fun `sanitize 对错误长度的增益数组回退到预设`() {
        val config = EqualizerConfiguration.sanitize(
            enabled = true,
            preset = EqualizerPreset.Rock,
            preamp = 0f,
            gains = listOf(1f, 2f), // 长度不对
        )
        assertEquals(EqualizerPreset.Rock.gains, config.gains)
    }

    @Test
    fun `每个预设的增益数组长度都是 10（Custom 除外）`() {
        EqualizerPreset.entries.filter { it != EqualizerPreset.Custom }.forEach { preset ->
            assertEquals(
                "${preset.name} 应有 ${EqualizerBand.entries.size} 段",
                EqualizerBand.entries.size,
                preset.gains.size,
            )
        }
    }

    @Test
    fun `预设有负 preamp 以避免削波`() {
        // 有任一频段提升的预设，preamp 必须 <= 0
        EqualizerPreset.entries
            .filter { it != EqualizerPreset.Custom && it != EqualizerPreset.Flat }
            .forEach { preset ->
                val maxBoost = preset.gains.maxOrNull() ?: 0f
                if (maxBoost > 0f) {
                    assertTrue(
                        "${preset.name} 有 +${maxBoost}dB 提升，preamp 应 <= 0 防止削波，实际 ${preset.preamp}",
                        preset.preamp <= 0f,
                    )
                }
            }
    }

    // ==================== 状态容器 ====================

    @Test
    fun `EqualizerState 默认为关闭且平直`() {
        val state = EqualizerState()
        val config = state.snapshot()
        assertFalse(config.enabled)
        assertEquals(EqualizerPreset.Flat.gains, config.gains)
        assertEquals(0f, config.preamp)
    }

    @Test
    fun `EqualizerState 更新后可立即读到`() {
        val state = EqualizerState()
        state.update(
            EqualizerConfiguration(
                enabled = true,
                preset = EqualizerPreset.BassBoost,
                preamp = -6f,
                gains = EqualizerPreset.BassBoost.gains,
            ),
        )
        val config = state.snapshot()
        assertTrue(config.enabled)
        assertEquals(EqualizerPreset.BassBoost, config.preset)
    }

    @Test
    fun `十个频段覆盖 31Hz 到 16kHz`() {
        assertEquals(10, EqualizerBand.entries.size)
        assertEquals(31.25, EqualizerBand.entries.first().centerFrequency, 0.01)
        assertEquals(16_000.0, EqualizerBand.entries.last().centerFrequency, 0.01)
        // 频率必须严格递增，否则滤波器串联顺序会失真
        EqualizerBand.entries.zipWithNext().forEach { (a, b) ->
            assertTrue("${a.title} 应低于 ${b.title}", a.centerFrequency < b.centerFrequency)
        }
    }
}
