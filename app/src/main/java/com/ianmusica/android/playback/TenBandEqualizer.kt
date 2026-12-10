package com.ianmusica.android.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * 十段均衡器（对照 MeiloX 的 TenBandEqualizer 实现）。
 *
 * 为什么自己写 AudioProcessor 而不用 `android.media.audiofx.Equalizer`：
 * 系统 Equalizer 绑定在 AudioTrack 会话上，与 ExoPlayer 的 AudioSink 生命周期
 * 难以对齐，切歌/重采样时会失效；而且大多数设备只暴露 5 段。
 * 这里直接在 PCM 上做 biquad 滤波，与采样率/声道数无关，行为完全可控。
 *
 * 信号链：preamp（线性增益）→ 10 个串联 peaking biquad → 输出。
 * 全部系数在配置变化时重算，音频线程只做乘加，无锁无分配。
 */

/** 十个频段的中心频率。 */
enum class EqualizerBand(val centerFrequency: Double, val title: String) {
    Hz31(31.25, "31 Hz"),
    Hz62(62.5, "62 Hz"),
    Hz125(125.0, "125 Hz"),
    Hz250(250.0, "250 Hz"),
    Hz500(500.0, "500 Hz"),
    Khz1(1_000.0, "1 kHz"),
    Khz2(2_000.0, "2 kHz"),
    Khz4(4_000.0, "4 kHz"),
    Khz8(8_000.0, "8 kHz"),
    Khz16(16_000.0, "16 kHz"),
}

/**
 * 预设。
 *
 * [preamp] 为负值是刻意的：提升多个频段后总能量会超过 0dB，
 * 不做衰减就会削波失真。各预设的 preamp 大致与其提升量相抵。
 */
enum class EqualizerPreset(val preamp: Float, val gains: List<Float>) {
    Flat(0f, listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    Acoustic(-4f, listOf(4f, 3f, 2f, 1f, 0f, 1f, 2f, 3f, 4f, 3f)),
    BassBoost(-6f, listOf(7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f)),
    Classical(-4f, listOf(5f, 4f, 3f, 0f, -2f, -2f, 0f, 3f, 4f, 5f)),
    Dance(-6f, listOf(6f, 5f, 2f, 0f, 0f, -3f, -4f, -4f, 0f, 0f)),
    Electronic(-5f, listOf(5f, 4f, 1f, 0f, -2f, 2f, 1f, 2f, 5f, 6f)),
    HipHop(-5f, listOf(6f, 5f, 2f, 3f, -1f, -1f, 2f, -1f, 2f, 3f)),
    Jazz(-4f, listOf(4f, 3f, 2f, 2f, -2f, -2f, 0f, 2f, 3f, 4f)),
    Pop(-5f, listOf(-1f, 2f, 4f, 5f, 2f, -2f, -2f, -2f, -1f, -1f)),
    Rock(-5f, listOf(5f, 3f, -1f, -3f, -2f, 1f, 3f, 5f, 5f, 5f)),
    SpokenWord(-3f, listOf(-6f, -5f, -3f, 0f, 3f, 5f, 5f, 3f, 0f, -2f)),
    TrebleBoost(-6f, listOf(0f, 0f, 0f, 0f, 0f, 1f, 3f, 5f, 6f, 7f)),
    Vocal(-4f, listOf(-2f, -3f, -3f, 1f, 4f, 5f, 4f, 2f, 0f, -2f)),
    Custom(0f, emptyList()),
}

/** 均衡器的完整配置快照（不可变，供音频线程无锁读取）。 */
data class EqualizerConfiguration(
    val enabled: Boolean = false,
    val preset: EqualizerPreset = EqualizerPreset.Flat,
    val preamp: Float = 0f,
    val gains: List<Float> = EqualizerPreset.Flat.gains,
) {
    companion object {
        /** 增益上下限：超过 ±12dB 极易削波，也超出多数人听感可接受范围。 */
        const val MIN_GAIN = -12f
        const val MAX_GAIN = 12f

        const val MIN_PREAMP = -12f
        const val MAX_PREAMP = 6f

        /** 校验并夹取外部输入（DataStore 里的历史值可能越界）。 */
        fun sanitize(
            enabled: Boolean,
            preset: EqualizerPreset,
            preamp: Float,
            gains: List<Float>,
        ): EqualizerConfiguration {
            val normalized = if (gains.size == EqualizerBand.entries.size) {
                gains.map { it.coerceIn(MIN_GAIN, MAX_GAIN) }
            } else {
                preset.gains.takeIf { it.isNotEmpty() } ?: EqualizerPreset.Flat.gains
            }
            return EqualizerConfiguration(
                enabled = enabled,
                preset = preset,
                preamp = preamp.coerceIn(MIN_PREAMP, MAX_PREAMP),
                gains = normalized,
            )
        }
    }
}

/**
 * 音频线程与 UI 线程之间的配置交换点。
 *
 * 用 [AtomicReference] 而非锁：音频线程每个 buffer 只读一次快照，
 * 绝不能因为等 UI 线程的锁而卡住（会直接表现为爆音/卡顿）。
 */
@javax.inject.Singleton
class EqualizerState @javax.inject.Inject constructor() {
    private val current = AtomicReference(EqualizerConfiguration())

    fun snapshot(): EqualizerConfiguration = current.get()

    fun update(configuration: EqualizerConfiguration) {
        current.set(configuration)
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
         * @param q 品质因数，1.4 对应约 1 个倍频程带宽，接近常见十段 EQ 的听感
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
 * 十段均衡器 AudioProcessor。
 *
 * 支持 [C.ENCODING_PCM_16BIT] 与 [C.ENCODING_PCM_FLOAT]；
 * 其他编码（如 32bit int）直接抛 [AudioProcessor.UnhandledAudioFormatException]，
 * 由 ExoPlayer 回落到不使用该 processor 的路径，而不是静默输出噪音。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TenBandEqualizerProcessor(
    private val state: EqualizerState,
) : BaseAudioProcessor() {

    private companion object {
        const val BYPASS_EPSILON = 0.0001f
        val BAND_COUNT = EqualizerBand.entries.size
    }

    private var sampleRate = 0
    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var appliedConfiguration: EqualizerConfiguration? = null
    private var bypassed = true
    private var preampMultiplier = 1f

    // 每个频段一组系数
    private val b0 = FloatArray(BAND_COUNT)
    private val b1 = FloatArray(BAND_COUNT)
    private val b2 = FloatArray(BAND_COUNT)
    private val a1 = FloatArray(BAND_COUNT)
    private val a2 = FloatArray(BAND_COUNT)

    // 每个「频段 × 声道」的两级延迟线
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
        firstDelays = FloatArray(channelCount * BAND_COUNT)
        secondDelays = FloatArray(channelCount * BAND_COUNT)
        channelCursor = 0
        appliedConfiguration = null
        bypassed = true
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 可能在没有 PCM 数据时 queue 一个空 buffer；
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
        appliedConfiguration = null
        bypassed = true
        preampMultiplier = 1f
        firstDelays = FloatArray(0)
        secondDelays = FloatArray(0)
        channelCursor = 0
    }

    /**
     * 配置变化时重算系数。
     *
     * 只在配置真的变了才重算（[appliedConfiguration] 比较），
     * 避免每个 buffer 都做 10 次三角函数。
     */
    private fun refreshConfiguration() {
        val configuration = state.snapshot()
        if (configuration == appliedConfiguration) return
        appliedConfiguration = configuration

        var allBypassed = !configuration.enabled || abs(configuration.preamp) < BYPASS_EPSILON
        var band = 0
        while (configuration.enabled && band < BAND_COUNT && allBypassed) {
            if (abs(configuration.gains.getOrElse(band) { 0f }) >= BYPASS_EPSILON) {
                allBypassed = false
            }
            band++
        }

        bypassed = allBypassed
        preampMultiplier = if (bypassed) 1f else 10f.pow(configuration.preamp / 20f)

        band = 0
        while (band < BAND_COUNT) {
            val coefficient = if (bypassed) {
                BiquadCoefficients.Passthrough
            } else {
                BiquadCoefficients.peaking(
                    EqualizerBand.entries[band].centerFrequency,
                    configuration.gains.getOrElse(band) { 0f },
                    sampleRate,
                )
            }
            b0[band] = coefficient.b0
            b1[band] = coefficient.b1
            b2[band] = coefficient.b2
            a1[band] = coefficient.a1
            a2[band] = coefficient.a2
            band++
        }

        firstDelays.fill(0f)
        secondDelays.fill(0f)
    }

    /** 对单个采样点依次过 10 个 biquad。 */
    private fun process(input: Float, channel: Int): Float {
        var sample = input * preampMultiplier
        var band = 0
        while (band < BAND_COUNT) {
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
