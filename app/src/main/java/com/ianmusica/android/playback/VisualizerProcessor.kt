package com.ianmusica.android.playback

import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.ianmusica.android.di.ApplicationScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

@Immutable
data class AudioSpectrum(
    val bass: Float = 0f,    // 20-250Hz
    val mid: Float = 0f,     // 250-4000Hz
    val treble: Float = 0f,  // 4000-20000Hz
    val energy: Float = 0f   // 整体 RMS 能量
)

/**
 * 多频段 FFT 频谱分析引擎：
 * 拦截底层 PCM 音频缓冲区，使用 Cooley-Tukey 基2 FFT 实时计算
 * 低/中/高三频段能量及整体 RMS。
 * 完全无需麦克风权限即可实现音频律动。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Singleton
class VisualizerProcessor @Inject constructor(
    @ApplicationScope scope: CoroutineScope
) : TeeAudioProcessor.AudioBufferSink {

    companion object {
        private const val FFT_SIZE = 4096
        private const val HALF_FFT = FFT_SIZE / 2  // 2048 个有效频率 bin
    }

    // 复用 ApplicationScope 的 SupervisorJob，FFT 平滑循环在 Default 调度器上跑
    private val processorScope = CoroutineScope(scope.coroutineContext + Dispatchers.Default)

    private val _audioSpectrum = MutableStateFlow(AudioSpectrum())
    val audioSpectrum: StateFlow<AudioSpectrum> = _audioSpectrum.asStateFlow()

    /** 兼容旧调用，取 energy 值 */
    private val _rhythmEnergy = MutableStateFlow(0f)
    val rhythmEnergy: StateFlow<Float> = _rhythmEnergy.asStateFlow()

    @Volatile
    private var encoding = C.ENCODING_INVALID
    @Volatile
    private var sampleRateHz = 44100
    @Volatile
    private var channelCount = 2
    @Volatile
    private var active = false

    // 环形缓冲区与复用 FFT 工作区（全在 ExoPlayer 音频线程独占使用，零每帧堆分配）
    private val ringBuffer = FloatArray(FFT_SIZE)
    private val fftReal = FloatArray(FFT_SIZE)
    private val fftImag = FloatArray(FFT_SIZE)
    private val magnitudes = FloatArray(HALF_FFT)
    private var ringWritePos = 0
    private var ringFilled = 0

    // Hann 窗（预计算）
    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * Math.PI * i / (FFT_SIZE - 1)))).toFloat()
    }

    // 位反转查表（预计算）
    private val bitReverseTable = IntArray(FFT_SIZE).apply {
        var j = 0
        for (i in 0 until FFT_SIZE) {
            this[i] = j
            var k = FFT_SIZE shr 1
            while (k in 1..j) {
                j -= k
                k = k shr 1
            }
            j += k
        }
    }

    // Cooley-Tukey 旋转因子查表（W_N^k = cos(-2*pi*k/N) + j*sin(-2*pi*k/N)，消除音频线程三角函数开销）
    private val twiddleCos = FloatArray(HALF_FFT) { k ->
        cos(-2.0 * Math.PI * k / FFT_SIZE).toFloat()
    }
    private val twiddleSin = FloatArray(HALF_FFT) { k ->
        sin(-2.0 * Math.PI * k / FFT_SIZE).toFloat()
    }

    // 平滑处理（音频线程写、平滑协程读，声明 @Volatile 保证可见性）
    @Volatile
    private var targetBass = 0f
    @Volatile
    private var targetMid = 0f
    @Volatile
    private var targetTreble = 0f
    @Volatile
    private var targetEnergy = 0f

    private var smoothingJob: kotlinx.coroutines.Job? = null
    private val tickIntervalMs = 33L

    private fun hasActiveConsumers(): Boolean =
        _audioSpectrum.subscriptionCount.value > 0 || _rhythmEnergy.subscriptionCount.value > 0

    /** 由 [IanMusicService] 在播放状态变化时调用；重复调用安全。 */
    fun setActive(active: Boolean) {
        this.active = active
        if (active) startSmoothing() else stopSmoothing()
    }

    private fun startSmoothing() {
        if (smoothingJob?.isActive == true) return
        smoothingJob = processorScope.launch {
            while (true) {
                delay(tickIntervalMs)
                if (!hasActiveConsumers()) continue
                val current = _audioSpectrum.value

                fun smooth(currentVal: Float, targetVal: Float): Float {
                    val diff = targetVal - currentVal
                    val factor = if (diff > 0) 0.15f else 0.04f
                    return currentVal + diff * factor
                }

                val newBass = smooth(current.bass, targetBass)
                val newMid = smooth(current.mid, targetMid)
                val newTreble = smooth(current.treble, targetTreble)
                val newEnergy = smooth(current.energy, targetEnergy)

                _audioSpectrum.value = AudioSpectrum(
                    bass = newBass,
                    mid = newMid,
                    treble = newTreble,
                    energy = newEnergy
                )
                _rhythmEnergy.value = newEnergy

                // 目标值自身随时间缓慢回落
                targetBass = (targetBass - 0.015f).coerceAtLeast(0f)
                targetMid = (targetMid - 0.015f).coerceAtLeast(0f)
                targetTreble = (targetTreble - 0.015f).coerceAtLeast(0f)
                targetEnergy = (targetEnergy - 0.015f).coerceAtLeast(0f)
            }
        }
    }

    private fun stopSmoothing() {
        smoothingJob?.cancel()
        smoothingJob = null
        // 停下时把谱线归零，避免暂停后画面停在最后一帧的峰值上
        _audioSpectrum.value = AudioSpectrum()
        _rhythmEnergy.value = 0f
        targetBass = 0f
        targetMid = 0f
        targetTreble = 0f
        targetEnergy = 0f
    }

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        this.encoding = encoding
        this.sampleRateHz = sampleRateHz.coerceAtLeast(8000)
        this.channelCount = channelCount.coerceAtLeast(1)
        ringWritePos = 0
        ringFilled = 0
        ringBuffer.fill(0f)
        targetBass = 0f
        targetMid = 0f
        targetTreble = 0f
        targetEnergy = 0f
        _audioSpectrum.value = AudioSpectrum()
        _rhythmEnergy.value = 0f
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        // 无 UI 订阅者或未处于播放状态时完全跳过 FFT（后台/熄屏 0 CPU 占用）
        if (!active || !hasActiveConsumers() || buffer.remaining() == 0) return

        val enc = encoding
        val channels = channelCount
        val position = buffer.position()
        val remaining = buffer.remaining()

        when (enc) {
            C.ENCODING_PCM_16BIT -> {
                val bytesPerFrame = channels * 2
                if (bytesPerFrame <= 0) return
                val frameCount = remaining / bytesPerFrame
                val invScale = 1.0f / (32768.0f * channels)
                for (f in 0 until frameCount) {
                    var sum = 0f
                    val frameOffset = position + f * bytesPerFrame
                    for (c in 0 until channels) {
                        sum += buffer.getShort(frameOffset + c * 2).toInt()
                    }
                    ringBuffer[ringWritePos] = sum * invScale
                    ringWritePos = (ringWritePos + 1) and (FFT_SIZE - 1)
                    if (ringFilled < FFT_SIZE) ringFilled++
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val bytesPerFrame = channels * 4
                if (bytesPerFrame <= 0) return
                val frameCount = remaining / bytesPerFrame
                val invChannels = 1.0f / channels
                for (f in 0 until frameCount) {
                    var sum = 0f
                    val frameOffset = position + f * bytesPerFrame
                    for (c in 0 until channels) {
                        sum += buffer.getFloat(frameOffset + c * 4)
                    }
                    ringBuffer[ringWritePos] = (sum * invChannels).coerceIn(-1f, 1f)
                    ringWritePos = (ringWritePos + 1) and (FFT_SIZE - 1)
                    if (ringFilled < FFT_SIZE) ringFilled++
                }
            }
            else -> return
        }

        // 累积够 FFT_SIZE 个单声道帧时执行 FFT
        if (ringFilled >= FFT_SIZE) {
            performFFT()
            ringFilled = 0
        }
    }

    private fun performFFT() {
        // 从环形缓冲区按写入顺序拷贝，加 Hann 窗，复用预分配工作区（0 堆分配）
        val readStart = ringWritePos
        val mask = FFT_SIZE - 1
        var sumSquare = 0.0
        for (i in 0 until FFT_SIZE) {
            val sample = ringBuffer[(readStart + i) and mask]
            sumSquare += sample.toDouble() * sample.toDouble()
            fftReal[i] = sample * hannWindow[i]
            fftImag[i] = 0f
        }

        // Cooley-Tukey 基2 FFT（就地查表计算）
        fft(fftReal, fftImag, FFT_SIZE)

        // 计算幅度谱（只用前 HALF_FFT 个 bin）
        for (i in 0 until HALF_FFT) {
            val r = fftReal[i]
            val im = fftImag[i]
            magnitudes[i] = sqrt(r * r + im * im)
        }

        // 频段映射
        val binHz = sampleRateHz.toFloat() / FFT_SIZE

        val bassStartBin = max(1, (20f / binHz).toInt())
        val bassEndBin = min(HALF_FFT - 1, (250f / binHz).toInt())
        val midEndBin = min(HALF_FFT - 1, (4000f / binHz).toInt())
        val trebleEndBin = min(HALF_FFT - 1, (20000f / binHz).toInt())

        val bassRms = bandRms(magnitudes, bassStartBin, bassEndBin)
        val midRms = bandRms(magnitudes, bassEndBin + 1, midEndBin)
        val trebleRms = bandRms(magnitudes, midEndBin + 1, trebleEndBin)
        val overallRms = sqrt(sumSquare / FFT_SIZE).toFloat()

        // 缩放并 clamp
        val scaledBass = (bassRms * 5.0f).coerceIn(0f, 1f)
        val scaledMid = (midRms * 6.0f).coerceIn(0f, 1f)
        val scaledTreble = (trebleRms * 8.0f).coerceIn(0f, 1f)
        val scaledEnergy = (overallRms * 6.0f).coerceIn(0f, 1f)

        // 顶起目标值
        if (scaledBass > targetBass) targetBass = scaledBass
        if (scaledMid > targetMid) targetMid = scaledMid
        if (scaledTreble > targetTreble) targetTreble = scaledTreble
        if (scaledEnergy > targetEnergy) targetEnergy = scaledEnergy
    }

    /** 计算指定频率 bin 范围内的 RMS */
    private fun bandRms(magnitudes: FloatArray, startBin: Int, endBin: Int): Float {
        if (startBin > endBin || startBin < 0 || endBin >= magnitudes.size) return 0f
        var sumSq = 0.0
        val count = endBin - startBin + 1
        for (i in startBin..endBin) {
            val m = magnitudes[i]
            sumSq += m.toDouble() * m.toDouble()
        }
        return sqrt(sumSq / count).toFloat()
    }

    /**
     * Cooley-Tukey 基2 FFT 就地计算（使用预计算位反转与旋转因子 LUT，零三角函数开销）
     */
    private fun fft(real: FloatArray, imag: FloatArray, n: Int) {
        // 位反转排列
        for (i in 0 until n) {
            val j = bitReverseTable[i]
            if (i < j) {
                val tmpR = real[i]; real[i] = real[j]; real[j] = tmpR
                val tmpI = imag[i]; imag[i] = imag[j]; imag[j] = tmpI
            }
        }

        // Butterfly 运算
        var length = 2
        while (length <= n) {
            val halfLen = length shr 1
            val twiddleStep = n / length
            for (i in 0 until halfLen) {
                val twIdx = i * twiddleStep
                val wReal = twiddleCos[twIdx]
                val wImag = twiddleSin[twIdx]

                var k = i
                while (k < n) {
                    val partner = k + halfLen
                    val tReal = wReal * real[partner] - wImag * imag[partner]
                    val tImag = wReal * imag[partner] + wImag * real[partner]

                    real[partner] = real[k] - tReal
                    imag[partner] = imag[k] - tImag
                    real[k] += tReal
                    imag[k] += tImag

                    k += length
                }
            }
            length = length shl 1
        }
    }
}
