package com.ianmusica.android.playback

import com.ianmusica.android.domain.AudioEffectDefaults
import com.ianmusica.android.domain.AudioEffectSettings
import com.ianmusica.android.domain.EqPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

/**
 * 十段均衡器的系数与曲线单测。
 *
 * 重点验证 biquad 系数是否**真的在目标频段产生指定增益**：
 * 系数公式写错一个符号，听感上就是「调了没反应」或「声音变怪」，
 * 这两种问题在真机上极难定位，必须靠数值断言钉住。
 *
 * 同时验证与领域层 [AudioEffectDefaults] 的对接：频段频率、预设曲线、
 * 手动增益、预增益计算都必须一致，否则「设置页看起来对了但声音不对」。
 */
class TenBandEqualizerTest {

    private val sampleRate = 44_100

    /** 用传递函数 H(z) 计算 biquad 在给定频率的幅度响应（dB）。 */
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
        assertEquals(
            BiquadCoefficients.Passthrough,
            BiquadCoefficients.peaking(1000.0, 0f, sampleRate),
        )
    }

    @Test
    fun `频率超出奈奎斯特时返回直通`() {
        // 16kHz 在 32kHz 采样率下已到奈奎斯特边界，必须直通避免混叠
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
            val measured = magnitudeDb(BiquadCoefficients.peaking(1_000.0, gain, sampleRate), 1_000.0)
            assertTrue(
                "1kHz 处应约 ${gain}dB，实测 ${"%.2f".format(measured)}",
                abs(measured - gain) < 0.5,
            )
        }
    }

    @Test
    fun `正增益提升 负增益衰减且对称`() {
        val boost = magnitudeDb(BiquadCoefficients.peaking(1_000.0, 6f, sampleRate), 1_000.0)
        val cut = magnitudeDb(BiquadCoefficients.peaking(1_000.0, -6f, sampleRate), 1_000.0)
        assertTrue("提升应为正", boost > 0)
        assertTrue("衰减应为负", cut < 0)
        assertTrue("对称性：|boost| ≈ |cut|", abs(boost + cut) < 0.5)
    }

    @Test
    fun `远离中心频率时接近 0dB`() {
        val c = BiquadCoefficients.peaking(1_000.0, 9f, sampleRate)
        assertTrue("60Hz 侧应接近 0dB", abs(magnitudeDb(c, 60.0)) < 3.0)
        assertTrue("16kHz 侧应接近 0dB", abs(magnitudeDb(c, 16_000.0)) < 3.0)
    }

    @Test
    fun `每个频段在自己中心频率处增益正确`() {
        EqualizerCurve.frequencies.forEach { hz ->
            val c = BiquadCoefficients.peaking(hz.toDouble(), 6f, sampleRate)
            val measured = magnitudeDb(c, hz.toDouble())
            val tolerance = if (hz > 10_000) 2.0 else 0.6
            assertTrue(
                "${hz}Hz 处应约 6dB，实测 ${"%.2f".format(measured)}",
                abs(measured - 6.0) < tolerance,
            )
        }
    }

    @Test
    fun `不同采样率下系数自适应`() {
        listOf(22_050, 44_100, 48_000, 96_000).forEach { sr ->
            val measured = magnitudeDb(
                BiquadCoefficients.peaking(1_000.0, 6f, sr),
                1_000.0,
                sr,
            )
            assertTrue(
                "采样率 $sr 下 1kHz 仍应为 6dB，实测 ${"%.2f".format(measured)}",
                abs(measured - 6.0) < 0.6,
            )
        }
    }

    // ==================== 与领域层曲线对接 ====================

    @Test
    fun `频段频率与领域层定义一致`() {
        assertEquals(
            AudioEffectDefaults.CURVE_FREQUENCIES.toList(),
            EqualizerCurve.frequencies.toList(),
        )
        assertEquals(10, EqualizerCurve.frequencies.size)
    }

    @Test
    fun `FLAT 预设解析为全零增益与零预增益`() {
        val settings = AudioEffectSettings(enabled = true, preset = EqPreset.FLAT)
        val gains = EqualizerCurve.resolveGains(settings)
        assertEquals(10, gains.size)
        assertTrue("FLAT 应全为 0", gains.all { abs(it) < 0.001f })
        assertEquals("无提升就不该衰减", 0f, EqualizerCurve.resolvePreampDb(gains), 0.001f)
    }

    @Test
    fun `BASS_BOOST 预设的低频段被提升`() {
        val settings = AudioEffectSettings(enabled = true, preset = EqPreset.BASS_BOOST)
        val gains = EqualizerCurve.resolveGains(settings)
        assertTrue("31Hz 应明显提升，实际 ${gains[0]}", gains[0] > 5f)
        assertTrue("16kHz 应基本不动，实际 ${gains[9]}", abs(gains[9]) < 1f)
    }

    @Test
    fun `预增益抵消最大提升以避免削波`() {
        val settings = AudioEffectSettings(enabled = true, preset = EqPreset.BASS_BOOST)
        val gains = EqualizerCurve.resolveGains(settings)
        val preamp = EqualizerCurve.resolvePreampDb(gains)
        val maxBoost = gains.max()
        assertEquals(
            "预增益应为最大提升的相反数",
            (-maxBoost).coerceIn(-12f, 0f),
            preamp,
            0.001f,
        )
        assertTrue("预增益不得为正（不额外放大）", preamp <= 0f)
    }

    @Test
    fun `CUSTOM 且有完整手动值时优先使用手动值`() {
        val manual = List(10) { (it - 5).toFloat() } // -5..4
        val settings = AudioEffectSettings(
            enabled = true,
            preset = EqPreset.CUSTOM,
            customBandGainsDb = manual,
        )
        assertEquals(manual, EqualizerCurve.resolveGains(settings))
    }

    @Test
    fun `CUSTOM 但手动值数量不对时回退到预设曲线`() {
        val settings = AudioEffectSettings(
            enabled = true,
            preset = EqPreset.ROCK,
            customBandGainsDb = listOf(1f, 2f), // 数量不足
        )
        val gains = EqualizerCurve.resolveGains(settings)
        assertEquals(10, gains.size)
        // ROCK 曲线在 31Hz 是 +5dB
        assertTrue("应使用 ROCK 曲线，实际 ${gains[0]}", gains[0] > 4f)
    }

    @Test
    fun `增益被夹到领域层的上下限`() {
        val extreme = List(10) { 99f }
        val settings = AudioEffectSettings(
            enabled = true,
            preset = EqPreset.CUSTOM,
            customBandGainsDb = extreme,
        )
        val gains = EqualizerCurve.resolveGains(settings)
        assertTrue(
            "应夹到 ${AudioEffectDefaults.MAX_BAND_GAIN_DB}",
            gains.all { it == AudioEffectDefaults.MAX_BAND_GAIN_DB },
        )
    }

    @Test
    fun `所有预设都能解析出十段增益`() {
        EqPreset.entries.forEach { preset ->
            val gains = EqualizerCurve.resolveGains(
                AudioEffectSettings(enabled = true, preset = preset),
            )
            assertEquals("$preset 应解析出 10 段", 10, gains.size)
        }
    }

    // ==================== 状态容器 ====================

    @Test
    fun `EqualizerState 默认关闭且平直`() {
        val config = EqualizerState().snapshot()
        assertFalse(config.enabled)
        assertEquals(EqPreset.FLAT, config.preset)
    }

    @Test
    fun `EqualizerState 更新后可立即读到`() {
        val state = EqualizerState()
        state.update(
            AudioEffectSettings(enabled = true, preset = EqPreset.BASS_BOOST),
        )
        val config = state.snapshot()
        assertTrue(config.enabled)
        assertEquals(EqPreset.BASS_BOOST, config.preset)
    }

    @Test
    fun `实时调节频段增益时不清空延迟线避免波形跳变爆音`() {
        val state = EqualizerState()
        state.update(
            AudioEffectSettings(
                enabled = true,
                preset = EqPreset.CUSTOM,
                customBandGainsDb = listOf(4f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            ),
        )
        val processor = TenBandEqualizerProcessor(state)
        processor.configure(
            androidx.media3.common.audio.AudioProcessor.AudioFormat(
                44_100,
                1,
                androidx.media3.common.C.ENCODING_PCM_FLOAT,
            ),
        )
        processor.flush()

        // 喂一段直流/低频正弦稳态信号，使 biquad 延迟线充入状态
        fun feedBlock(startIdx: Int, count: Int): FloatArray {
            val buf = java.nio.ByteBuffer.allocate(count * 4).order(java.nio.ByteOrder.nativeOrder())
            for (i in 0 until count) {
                val sample = (0.4 * sin(2.0 * Math.PI * 60.0 * (startIdx + i) / 44_100.0)).toFloat()
                buf.putFloat(sample)
            }
            buf.flip()
            processor.queueInput(buf)
            val out = processor.output
            val result = FloatArray(out.remaining() / 4)
            for (i in result.indices) result[i] = out.float
            return result
        }

        val first = feedBlock(0, 512)
        // 微调 31Hz 增益 4dB -> 4.5dB（模拟拖动滑块）
        state.update(
            AudioEffectSettings(
                enabled = true,
                preset = EqPreset.CUSTOM,
                customBandGainsDb = listOf(4.5f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            ),
        )
        val second = feedBlock(512, 64)
        val discontinuity = abs(second.first() - first.last())
        assertTrue(
            "微调滑块首样本不应因清零延迟线产生大跳变，实际跳变=$discontinuity",
            discontinuity < 0.08f,
        )
    }
}
