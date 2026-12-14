package com.ianmusica.android.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AudioEffectDefaults
import com.ianmusica.android.domain.AudioEffectSettings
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
 * 辅助音效控制器：把低音增强 / 声场扩展 / 响度增强应用到系统 `android.media.audiofx` 效果链上。
 *
 * 设计要点：
 * - 十段均衡器已完全交由 ExoPlayer 管线内的软件 [TenBandEqualizerProcessor] 处理，
 *   这里**严禁**再挂系统 `android.media.audiofx.Equalizer`，否则同一音频流会被双重 EQ 叠加造成削波失真。
 * - 辅助硬件效果仍绑定到播放器的 audio session，由 [IanMusicService] 在 `onAudioSessionIdChanged` 时调用 [attach]。
 * - 部分设备/ROM 不支持辅助效果，创建失败时安全降级，绝不影响播放与软件十段均衡器可用性。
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
        private val SOFTWARE_BANDS: List<BandInfo> = AudioEffectDefaults.CURVE_FREQUENCIES.mapIndexed { idx, hz ->
            BandInfo(index = idx, centerHz = hz)
        }
    }

    private val _settings = MutableStateFlow(AudioEffectSettings())
    val settings: StateFlow<AudioEffectSettings> = _settings.asStateFlow()

    private val _supportedBands = MutableStateFlow(SOFTWARE_BANDS)
    val supportedBands: StateFlow<List<BandInfo>> = _supportedBands.asStateFlow()

    /** 软件十段均衡器（TenBandEqualizerProcessor）全设备通用，恒为 true。 */
    private val _available = MutableStateFlow(true)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    private val lock = Any()
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudness: LoudnessEnhancer? = null

    private var sessionId: Int = 0

    init {
        scope.launch {
            appPreferences.audioEffectsFlow.collect { stored ->
                synchronized(lock) {
                    _settings.value = stored
                    ensureBuiltIfNeededLocked(stored)
                    applyLocked(stored)
                }
            }
        }
    }

    /** 绑定播放器 audio session。session 变化时会重建效果链（仅当用户开启辅助音效时懒创建，避免空耗 AudioFlinger 槽位）。 */
    fun attach(newSessionId: Int) {
        synchronized(lock) {
            if (newSessionId <= 0 || newSessionId == sessionId) return
            releaseLocked()
            sessionId = newSessionId
            val current = _settings.value
            ensureBuiltIfNeededLocked(current)
            applyLocked(current)
        }
    }

    fun release() {
        synchronized(lock) {
            releaseLocked()
        }
    }

    private fun releaseLocked() {
        listOf(bassBoost, virtualizer, loudness).forEach { effect ->
            try {
                effect?.enabled = false
                effect?.release()
            } catch (e: Exception) {
                Log.w(TAG, "释放音效失败", e)
            }
        }
        bassBoost = null
        virtualizer = null
        loudness = null
        sessionId = 0
    }

    /** 更新并落盘。立即生效，避免连点滑条时等待 DataStore 回流。 */
    fun update(newSettings: AudioEffectSettings) {
        synchronized(lock) {
            _settings.value = newSettings
            ensureBuiltIfNeededLocked(newSettings)
            applyLocked(newSettings)
        }
        scope.launch { appPreferences.saveAudioEffects(newSettings) }
    }

    private fun needsAuxEffects(settings: AudioEffectSettings): Boolean =
        settings.enabled && (settings.bassBoostPercent > 0 || settings.virtualizerPercent > 0 || settings.loudnessEnabled)

    private fun ensureBuiltIfNeededLocked(settings: AudioEffectSettings) {
        if (sessionId <= 0 || !needsAuxEffects(settings)) return
        if (bassBoost == null && settings.bassBoostPercent > 0) {
            bassBoost = try {
                val effect = BassBoost(0, sessionId)
                if (effect.strengthSupported) {
                    effect
                } else {
                    effect.release()
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "该设备不支持低音增强", e)
                null
            }
        }

        if (virtualizer == null && settings.virtualizerPercent > 0) {
            virtualizer = try {
                val effect = Virtualizer(0, sessionId)
                if (effect.strengthSupported) {
                    effect
                } else {
                    effect.release()
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "该设备不支持声场扩展", e)
                null
            }
        }

        if (loudness == null && settings.loudnessEnabled) {
            loudness = try {
                LoudnessEnhancer(sessionId)
            } catch (e: Exception) {
                Log.w(TAG, "该设备不支持响度增强", e)
                null
            }
        }
    }

    /** 把辅助效果设置应用到系统效果链（EQ 由软件 TenBandEqualizerProcessor 独占）。 */
    private fun applyLocked(settings: AudioEffectSettings) {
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
