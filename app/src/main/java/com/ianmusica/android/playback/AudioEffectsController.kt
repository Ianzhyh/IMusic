package com.ianmusica.android.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AudioEffectDefaults
import com.ianmusica.android.domain.AudioEffectSettings
import com.ianmusica.android.domain.clampBandGain
import com.ianmusica.android.domain.dbToMillibel
import com.ianmusica.android.domain.percentToEffectStrength
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 音效控制器：把 [AudioEffectSettings] 应用到系统的 `android.media.audiofx` 效果链上。
 *
 * 设计要点：
 * - 效果必须绑定到**播放器的 audio session**，因此由 [IanMusicService] 在
 *   `onAudioSessionIdChanged` 时调用 [attach]。
 * - 部分设备/ROM 不支持某些效果，创建时会抛异常；这里全部 try-catch 并降级为
 *   [available] = false，绝不因为音效失败影响播放。
 * - 均衡器频段数量由设备决定（常见 5 段），预设曲线按设备频段中心频率插值得到。
 */
@Singleton
class AudioEffectsController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appPreferences: AppPreferences,
    @com.ianmusica.android.di.ApplicationScope private val scope: CoroutineScope
) {

    data class BandInfo(val index: Int, val centerHz: Int)

    companion object {
        private const val TAG = "AudioEffects"
    }

    private val _settings = MutableStateFlow(AudioEffectSettings())
    val settings: StateFlow<AudioEffectSettings> = _settings.asStateFlow()

    private val _supportedBands = MutableStateFlow<List<BandInfo>>(emptyList())
    val supportedBands: StateFlow<List<BandInfo>> = _supportedBands.asStateFlow()

    /** 设备是否成功挂上了均衡器。false 时 UI 应提示不支持。 */
    private val _available = MutableStateFlow(false)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudness: LoudnessEnhancer? = null

    private var sessionId: Int = 0
    private var bandLevelRangeMillibel: IntArray = intArrayOf(-1500, 1500)

    init {
        scope.launch {
            appPreferences.audioEffectsFlow.collect { stored ->
                _settings.value = stored
                apply(stored)
            }
        }
    }

    /** 绑定播放器 audio session。session 变化时会重建效果链。 */
    fun attach(newSessionId: Int) {
        if (newSessionId <= 0 || newSessionId == sessionId) return
        release()
        sessionId = newSessionId
        buildEffects()
        apply(_settings.value)
    }

    fun release() {
        listOf(equalizer, bassBoost, virtualizer, loudness).forEach { effect ->
            try {
                effect?.enabled = false
                effect?.release()
            } catch (e: Exception) {
                Log.w(TAG, "释放音效失败", e)
            }
        }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudness = null
        _available.value = false
        _supportedBands.value = emptyList()
        sessionId = 0
    }

    /** 更新并落盘。立即生效，避免连点滑条时等待 DataStore 回流。 */
    fun update(newSettings: AudioEffectSettings) {
        _settings.value = newSettings
        apply(newSettings)
        scope.launch { appPreferences.saveAudioEffects(newSettings) }
    }

    private fun buildEffects() {
        try {
            val eq = Equalizer(0, sessionId)
            equalizer = eq
            // getBandLevelRange() 返回 ShortArray（millibel）
            bandLevelRangeMillibel = (eq.bandLevelRange ?: shortArrayOf(-1500, 1500))
                .map { it.toInt() }
                .toIntArray()

            val count = eq.numberOfBands.toInt()
            val bands = (0 until count).map { i ->
                // 注意：getCenterFreq 返回的是**毫赫兹**，要除以 1000 才是 Hz
                BandInfo(index = i, centerHz = eq.getCenterFreq(i.toShort()) / 1000)
            }
            _supportedBands.value = bands
            _available.value = true
        } catch (e: Exception) {
            Log.w(TAG, "该设备不支持均衡器，音效功能将不可用", e)
            equalizer = null
            _available.value = false
            _supportedBands.value = emptyList()
        }

        bassBoost = try {
            BassBoost(0, sessionId).takeIf { it.strengthSupported }
        } catch (e: Exception) {
            Log.w(TAG, "该设备不支持低音增强", e)
            null
        }

        virtualizer = try {
            Virtualizer(0, sessionId).takeIf { it.strengthSupported }
        } catch (e: Exception) {
            Log.w(TAG, "该设备不支持声场扩展", e)
            null
        }

        loudness = try {
            LoudnessEnhancer(sessionId)
        } catch (e: Exception) {
            Log.w(TAG, "该设备不支持响度增强", e)
            null
        }
    }

    /** 把设置应用到效果链。全部操作失败安全。 */
    private fun apply(settings: AudioEffectSettings) {
        val eq = equalizer
        if (eq != null) {
            try {
                eq.enabled = settings.enabled
                if (settings.enabled) {
                    val bands = _supportedBands.value
                    val gains = if (settings.preset == com.ianmusica.android.domain.EqPreset.CUSTOM &&
                        settings.customBandGainsDb.size == bands.size
                    ) {
                        settings.customBandGainsDb
                    } else {
                        AudioEffectDefaults.gainsFor(
                            settings.preset,
                            bands.map { it.centerHz }.toIntArray()
                        )
                    }
                    bands.forEachIndexed { index, band ->
                        val db = clampBandGain(gains.getOrElse(index) { 0f })
                        val millibel = dbToMillibel(db)
                            .coerceIn(bandLevelRangeMillibel[0], bandLevelRangeMillibel[1])
                        eq.setBandLevel(band.index.toShort(), millibel.toShort())
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "应用均衡器设置失败", e)
            }
        }

        try {
            bassBoost?.let { bb ->
                bb.enabled = settings.enabled && settings.bassBoostPercent > 0
                if (bb.enabled) bb.setStrength(percentToEffectStrength(settings.bassBoostPercent).toShort())
            }
        } catch (e: Exception) {
            Log.w(TAG, "应用低音增强失败", e)
        }

        try {
            virtualizer?.let { vz ->
                vz.enabled = settings.enabled && settings.virtualizerPercent > 0
                if (vz.enabled) vz.setStrength(percentToEffectStrength(settings.virtualizerPercent).toShort())
            }
        } catch (e: Exception) {
            Log.w(TAG, "应用声场扩展失败", e)
        }

        try {
            loudness?.let { ln ->
                ln.enabled = settings.enabled && settings.loudnessEnabled
                if (ln.enabled) ln.setTargetGain(600) // +6dB，与桌面端「响度均衡」意图一致
            }
        } catch (e: Exception) {
            Log.w(TAG, "应用响度增强失败", e)
        }
    }
}
