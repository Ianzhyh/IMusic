package com.ianmusica.android.playback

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

    private var encoding = C.ENCODING_INVALID
    private var sampleRateHz = 44100

    // 环形缓冲区
    private val ringBuffer = FloatArray(FFT_SIZE)
    private var ringWritePos = 0
    private var ringFilled = 0

    // Hann 窗（预计算）
    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * Math.PI * i / (FFT_SIZE - 1)))).toFloat()
    }

    // 平滑处理
    private var targetBass = 0f
    private var targetMid = 0f
    private var targetTreble = 0f
    private var targetEnergy = 0f

    // 平滑循环只在「有消费者 + 正在播放」时跑。
    //
    // 旧实现是 init 里直接 while(true) + delay(16)：只要 Service 建起来就常驻 60fps
    // 唤醒 + 两个 StateFlow 每秒 120 次写。即便没人读 audioSpectrumFlow、
    // 即便播放已暂停，也照跑不误 —— 冷启动时这段是纯浪费的 CPU 唤醒源。
    private var smoothingJob: kotlinx.coroutines.Job? = null
    private val tickIntervalMs = 33L

    /** 由 [IanMusicService] 在播放状态变化时调用；重复调用安全。 */
    fun setActive(active: Boolean) {
        if (active) startSmoothing() else stopSmoothing()
    }

    private fun startSmoothing() {
        if (smoothingJob?.isActive == true) return
        smoothingJob = processorScope.launch {
            while (true) {
                delay(tickIntervalMs)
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
        this.sampleRateHz = sampleRateHz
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
        if (buffer.remaining() == 0 || encoding != C.ENCODING_PCM_16BIT) return

        val position = buffer.position()
        val remaining = buffer.remaining()
        val sampleCount = remaining / 2

        // 归一化 PCM 样本并追加到环形缓冲区
        for (i in 0 until sampleCount) {
            val sample = buffer.getShort(position + i * 2).toInt()
            val normalized = sample / 32768.0f
            ringBuffer[ringWritePos] = normalized
            ringWritePos = (ringWritePos + 1) % FFT_SIZE
            ringFilled = min(ringFilled + 1, FFT_SIZE)
        }

        // 累积够 FFT_SIZE 个样本时执行 FFT
        if (ringFilled >= FFT_SIZE) {
            performFFT()
            // 执行后重置计数，下次需重新累积满一圈
            ringFilled = 0
        }
    }

    private fun performFFT() {
        // 从环形缓冲区按写入顺序拷贝，加 Hann 窗
        val real = FloatArray(FFT_SIZE)
        val imag = FloatArray(FFT_SIZE)
        val readStart = ringWritePos // ringWritePos 指向最旧样本的下一个位置
        for (i in 0 until FFT_SIZE) {
            val idx = (readStart + i) % FFT_SIZE
            real[i] = ringBuffer[idx] * hannWindow[i]
            imag[i] = 0f
        }

        // Cooley-Tukey 基2 FFT（就地计算）
        fft(real, imag, FFT_SIZE)

        // 计算幅度谱（只用前 HALF_FFT 个 bin）
        val magnitudes = FloatArray(HALF_FFT)
        for (i in 0 until HALF_FFT) {
            val r = real[i]
            val im = imag[i]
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

        // 整体 RMS（从全缓冲区直接计算，与旧逻辑一致）
        var sumSquare = 0.0
        for (i in 0 until FFT_SIZE) {
            sumSquare += ringBuffer[i].toDouble() * ringBuffer[i].toDouble()
        }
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
     * Cooley-Tukey 基2 FFT 就地计算
     * real/imag 数组长度必须为 n，n 必须为 2 的幂
     */
    private fun fft(real: FloatArray, imag: FloatArray, n: Int) {
        // 位反转排列
        var j = 0
        for (i in 0 until n - 1) {
            if (i < j) {
                val tmpR = real[i]; real[i] = real[j]; real[j] = tmpR
                val tmpI = imag[i]; imag[i] = imag[j]; imag[j] = tmpI
            }
            var k = n shr 1
            while (k <= j) {
                j -= k
                k = k shr 1
            }
            j += k
        }

        // Butterfly 运算
        var length = 2
        while (length <= n) {
            val halfLen = length shr 1
            val angleStep = -2.0 * Math.PI / length
            for (i in 0 until halfLen) {
                val angle = angleStep * i
                val wReal = cos(angle).toFloat()
                val wImag = sin(angle).toFloat()

                var k = i
                while (k < n) {
                    val tReal = wReal * real[k + halfLen] - wImag * imag[k + halfLen]
                    val tImag = wReal * imag[k + halfLen] + wImag * real[k + halfLen]

                    real[k + halfLen] = real[k] - tReal
                    imag[k + halfLen] = imag[k] - tImag
                    real[k] += tReal
                    imag[k] += tImag

                    k += length
                }
            }
            length = length shl 1
        }
    }
}
