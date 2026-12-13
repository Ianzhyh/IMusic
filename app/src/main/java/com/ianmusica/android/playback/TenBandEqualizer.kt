package com.ianmusica.android.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.ianmusica.android.domain.AudioEffectDefaults
import com.ianmusica.android.domain.AudioEffectSettings
import com.ianmusica.android.domain.EqPreset
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * 十段参量均衡器（AudioProcessor 实现）。
 *
 * 为什么不用系统 `android.media.audiofx.Equalizer`：
 * 系统 EQ 绑定在 AudioTrack 会话上，与 ExoPlayer 的 AudioSink 生命周期难以对齐，
 * 切歌 / 重采样时会失效；而且多数手机只暴露 5 段，正是 [AudioEffectSettings]
 * 注释里提到的「频段数量由设备决定」这一限制。在 PCM 上直接做 biquad 滤波
 * 就没有这些约束：固定 10 段、与采样率无关、行为完全可控。
 *
 * 信号链：preamp（线性增益）→ 10 个串联 peaking biquad → 输出。
 * 全部系数在配置变化时重算；音频线程只做乘加，无锁无分配。
 *
 * 频段与预设**复用** [AudioEffectDefaults]，与设置页 / 桌面端曲线保持一致，
 * 不再另立一套枚举。
 */

/**
 * 音频线程与 UI 线程之间的配置交换点。
 *
 * 用 [AtomicReference] 而非锁：音频线程每个 buffer 只读一次快照，
 * 绝不能因为等 UI 线程的锁而卡住（会直接表现为爆音/卡顿）。
 */
@javax.inject.Singleton
class EqualizerState @javax.inject.Inject constructor() {
    private val current = AtomicReference(AudioEffectSettings())

    fun snapshot(): AudioEffectSettings = current.get()

    fun update(settings: AudioEffectSettings) {
        current.set(settings)
    }
}

/** 二阶 biquad 系数。 */
internal data class BiquadCoefficients(
    val b0: Float,
    val b1: Float,
    val b2: Float,
    val a1: Float,
    val a2: Float,
) {
    companion object {
        /** 直通（增益为 0 或频率越界时使用）。 */
        val Passthrough = BiquadCoefficients(1f, 0f, 0f, 0f, 0f)

        /**
         * peaking EQ 系数（RBJ Audio EQ Cookbook）。
         *
         * @param q 品质因数，1.4 对应约一个倍频程带宽，接近常见十段 EQ 的听感
         */
        fun peaking(
            centerFrequency: Double,
            gain: Float,
            sampleRate: Int,
            q: Double = 1.4,
        ): BiquadCoefficients {
            if (sampleRate <= 0 || centerFrequency <= 0 ||
                centerFrequency >= sampleRate * 0.49 || abs(gain) < 0.0001f
            ) {
                return Passthrough
            }
            val amplitude = 10.0.pow(gain / 40.0)
            val angularFrequency = 2.0 * PI * centerFrequency / sampleRate
            val alpha = sin(angularFrequency) / (2.0 * q)
            val cosine = cos(angularFrequency)
            val a0 = 1.0 + alpha / amplitude
            return BiquadCoefficients(
                b0 = ((1.0 + alpha * amplitude) / a0).toFloat(),
                b1 = ((-2.0 * cosine) / a0).toFloat(),
                b2 = ((1.0 - alpha * amplitude) / a0).toFloat(),
                a1 = ((-2.0 * cosine) / a0).toFloat(),
                a2 = ((1.0 - alpha / amplitude) / a0).toFloat(),
            )
        }
    }
}

/**
 * 把 [AudioEffectSettings] 解析成「每段增益（dB）+ 预增益」。
 *
 * - [EqPreset.CUSTOM] 且有 10 个手动值时用手动值；
 * - 其余情况按预设曲线在各中心频率上取值；
 * - 预增益取「最大提升量的相反数」，保证多段同时提升后不削波
 *   （比固定 -6dB 更合理：FLAT 不需要衰减，BASS_BOOST 才需要）。
 */
internal object EqualizerCurve {

    /** 十段中心频率，直接沿用领域层的定义，避免两处漂移。 */
    val frequencies: IntArray get() = AudioEffectDefaults.CURVE_FREQUENCIES

    fun resolveGains(settings: AudioEffectSettings): List<Float> {
        val bands = frequencies.size
        val manual = settings.customBandGainsDb
        val gains = if (settings.preset == EqPreset.CUSTOM && manual.size == bands) {
            manual
        } else {
            AudioEffectDefaults.gainsFor(settings.preset, frequencies)
        }
        return gains.map {
            it.coerceIn(AudioEffectDefaults.MIN_BAND_GAIN_DB, AudioEffectDefaults.MAX_BAND_GAIN_DB)
        }
    }

    /**
     * 预增益（dB）：抵消最大提升量，避免削波。
     *
     * 上限 0dB（从不放大），下限 -12dB（再低会明显变小）。
     */
    fun resolvePreampDb(gains: List<Float>): Float {
        val maxBoost = gains.maxOrNull() ?: 0f
        if (maxBoost <= 0f) return 0f
        return (-maxBoost).coerceIn(-12f, 0f)
    }
}

/**
 * 十段均衡器 AudioProcessor。
 *
 * 支持 [C.ENCODING_PCM_16BIT] 与 [C.ENCODING_PCM_FLOAT]；其他编码抛
 * [AudioProcessor.UnhandledAudioFormatException]，由 ExoPlayer 回落到
 * 不使用该 processor 的路径，而不是静默输出噪音。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TenBandEqualizerProcessor(
    private val state: EqualizerState,
) : BaseAudioProcessor() {

    private companion object {
        const val BYPASS_EPSILON = 0.0001f
    }

    private val bandCount = EqualizerCurve.frequencies.size

    private var sampleRate = 0
    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var lastSettings: AudioEffectSettings? = null
    private var appliedSignature: Triple<Boolean, List<Float>, Float>? = null
    private var bypassed = true
    private var preampMultiplier = 1f

    private val b0 = FloatArray(bandCount)
    private val b1 = FloatArray(bandCount)
    private val b2 = FloatArray(bandCount)
    private val a1 = FloatArray(bandCount)
    private val a2 = FloatArray(bandCount)

    private var firstDelays = FloatArray(0)
    private var secondDelays = FloatArray(0)
    private var channelCursor = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        firstDelays = FloatArray(channelCount * bandCount)
        secondDelays = FloatArray(channelCount * bandCount)
        channelCursor = 0
        lastSettings = null
        appliedSignature = null
        bypassed = true
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 可能在没有 PCM 数据时 queue 空 buffer；
        // BaseAudioProcessor 此时复用同一个 buffer，整体拷贝会变成自我拷贝。
        if (!inputBuffer.hasRemaining()) return

        val output = replaceOutputBuffer(inputBuffer.remaining()).order(ByteOrder.nativeOrder())
        inputBuffer.order(ByteOrder.nativeOrder())
        refreshConfiguration()
        if (bypassed) {
            output.put(inputBuffer)
            output.flip()
            return
        }
        when (encoding) {
            C.ENCODING_PCM_FLOAT -> while (inputBuffer.remaining() >= Float.SIZE_BYTES) {
                output.putFloat(process(inputBuffer.float, channelCursor))
                channelCursor = (channelCursor + 1) % channelCount
            }

            C.ENCODING_PCM_16BIT -> while (inputBuffer.remaining() >= Short.SIZE_BYTES) {
                val sample = inputBuffer.short / Short.MAX_VALUE.toFloat()
                val rendered =
                    (process(sample, channelCursor).coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                output.putShort(rendered)
                channelCursor = (channelCursor + 1) % channelCount
            }
        }
        output.flip()
    }

    override fun onFlush() {
        firstDelays.fill(0f)
        secondDelays.fill(0f)
        channelCursor = 0
    }

    override fun onReset() {
        sampleRate = 0
        channelCount = 0
        encoding = C.ENCODING_INVALID
        lastSettings = null
        appliedSignature = null
        bypassed = true
        preampMultiplier = 1f
        firstDelays = FloatArray(0)
        secondDelays = FloatArray(0)
        channelCursor = 0
    }

    /**
     * 配置变化时重算系数。
     *
     * 1. 先做引用判等快路径（`settings === lastSettings`），稳态播放每 buffer 零堆分配。
     * 2. 只比较「增益列表 + preamp」，忽略低音增强 / 声场等无关字段。
     * 3. 实时调滑块时**保留** biquad 延迟线状态以防波形跳变咔嗒爆音，仅在 bypass ↔ active 切换时清零。
     */
    private fun refreshConfiguration() {
        val settings = state.snapshot()
        if (settings === lastSettings) return
        lastSettings = settings

        val gains = EqualizerCurve.resolveGains(settings)
        val preampDb = EqualizerCurve.resolvePreampDb(gains)
        val signature = Triple(settings.enabled, gains, preampDb)
        if (signature == appliedSignature) return
        appliedSignature = signature

        val wasBypassed = bypassed
        val allBypassed = !settings.enabled ||
            (abs(preampDb) < BYPASS_EPSILON && gains.all { abs(it) < BYPASS_EPSILON })
        bypassed = allBypassed
        preampMultiplier = if (bypassed) 1f else 10f.pow(preampDb / 20f)

        for (band in 0 until bandCount) {
            val coefficient = if (bypassed) {
                BiquadCoefficients.Passthrough
            } else {
                BiquadCoefficients.peaking(
                    EqualizerCurve.frequencies[band].toDouble(),
                    gains.getOrElse(band) { 0f },
                    sampleRate,
                )
            }
            b0[band] = coefficient.b0
            b1[band] = coefficient.b1
            b2[band] = coefficient.b2
            a1[band] = coefficient.a1
            a2[band] = coefficient.a2
        }

        if (wasBypassed != allBypassed) {
            firstDelays.fill(0f)
            secondDelays.fill(0f)
        }
    }

    /** 单个采样点依次过 10 个 biquad。 */
    private fun process(input: Float, channel: Int): Float {
        var sample = input * preampMultiplier
        var band = 0
        while (band < bandCount) {
            val delayIndex = band * channelCount + channel
            val output = b0[band] * sample + firstDelays[delayIndex]
            firstDelays[delayIndex] = b1[band] * sample - a1[band] * output + secondDelays[delayIndex]
            secondDelays[delayIndex] = b2[band] * sample - a2[band] * output
            sample = output
            band++
        }
        return sample
    }
}
