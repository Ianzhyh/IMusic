package com.ianmusica.android.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.AppPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val audioEffectsController: com.ianmusica.android.playback.AudioEffectsController,
    private val mediaDownloadCache: com.ianmusica.android.playback.MediaDownloadCache
) : ViewModel() {

    val savedCookie: StateFlow<String> = appPreferences.cookieFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val themeMode: StateFlow<String> = appPreferences.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "system")

    val audioQuality: StateFlow<String> = appPreferences.audioQualityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "high")

    
    val showTranslation: StateFlow<Boolean> = appPreferences.showTranslationFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val gaplessPlayback: StateFlow<Boolean> = appPreferences.gaplessPlaybackFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    /** 自动电台 / 相似歌曲无限续播，默认开启 */
    val radioMode: StateFlow<Boolean> = appPreferences.radioModeStateFlow

    /** 背景流动速度倍率（0=静止, 1=默认, 2=两倍速） */
    val bgDriftSpeed: StateFlow<Float> = appPreferences.bgDriftSpeedFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1f)

    /** 背景色块强度倍率（0=几乎无色, 1=默认, 1.5=浓郁） */
    val bgColorIntensity: StateFlow<Float> = appPreferences.bgColorIntensityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1f)

    /** 浮动圆球模式开关，默认 false */
    val floatingOrbEnabled: StateFlow<Boolean> = appPreferences.floatingOrbEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** 底部导航栏是否显示「设置」入口，默认 true */
    val showSettingsTab: StateFlow<Boolean> = appPreferences.showSettingsTabFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    /** 歌词外观设置（含样式选择、字号、字重、动画开关、阅读位置）。 */
    val lyricSettings: StateFlow<com.ianmusica.android.domain.LyricSettings> =
        appPreferences.lyricSettingsStateFlow

    /** 播放器背景样式（经典封面渐变 / 网格漂移 / 动态封面）。 */
    val playerBackgroundStyle: StateFlow<com.ianmusica.android.domain.PlayerBackgroundStyle> =
        appPreferences.playerBackgroundStyleStateFlow

    /** 动态封面是否仅在 Wi-Fi / 非计量网络下加载。 */
    val dynamicCoverWifiOnly: StateFlow<Boolean> =
        appPreferences.dynamicCoverWifiOnlyStateFlow

    /** 全局玻璃效果档位（通透 / 默认 / 高斯模糊 / 实心）。 */
    val glassEffectMode: StateFlow<com.ianmusica.android.domain.GlassEffectMode> =
        appPreferences.glassEffectModeStateFlow

    /** 各厂商灵动岛 / 实况通知的开关与调试选项。 */
    val vendorIslandSettings: StateFlow<com.ianmusica.android.domain.VendorIslandSettings> =
        appPreferences.vendorIslandSettingsStateFlow

    fun saveVendorIslandSettings(settings: com.ianmusica.android.domain.VendorIslandSettings) {
        viewModelScope.launch { appPreferences.saveVendorIslandSettings(settings) }
    }

    fun saveLyricSettings(settings: com.ianmusica.android.domain.LyricSettings) {
        viewModelScope.launch { appPreferences.saveLyricSettings(settings) }
    }

    fun savePlayerBackgroundStyle(style: com.ianmusica.android.domain.PlayerBackgroundStyle) {
        viewModelScope.launch { appPreferences.savePlayerBackgroundStyle(style) }
    }

    fun saveDynamicCoverWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch { appPreferences.saveDynamicCoverWifiOnly(wifiOnly) }
    }

    fun saveRadioMode(enabled: Boolean) {
        viewModelScope.launch { appPreferences.saveRadioMode(enabled) }
    }

    fun saveGlassEffectMode(mode: com.ianmusica.android.domain.GlassEffectMode) {
        viewModelScope.launch { appPreferences.saveGlassEffectMode(mode) }
    }

    // ---- 音效（均衡器 / 低音增强 / 声场 / 响度）----

    /** 持久化的音效设置。 */
    val audioEffects: StateFlow<com.ianmusica.android.domain.AudioEffectSettings> =
        appPreferences.audioEffectsStateFlow

    /**
     * 设备实际支持的均衡器频段（由 [com.ianmusica.android.playback.AudioEffectsController]
     * 在绑定 audio session 后填入）。空表示尚未绑定或设备不支持。
     */
    val effectBands: StateFlow<List<com.ianmusica.android.playback.AudioEffectsController.BandInfo>> =
        audioEffectsController.supportedBands

    val effectsAvailable: StateFlow<Boolean> = audioEffectsController.available

    fun updateAudioEffects(settings: com.ianmusica.android.domain.AudioEffectSettings) {
        audioEffectsController.update(settings)
    }

    /** 缓存占用（含媒体缓存），字节。 */
    fun cacheSizeBytes(): Long = mediaDownloadCache.sizeBytes()

    /**
     * 清缓存。
     *
     * 走 [com.ianmusica.android.playback.MediaDownloadCache.clearAll]（Cache API）。
     * **不能**直接删 `cacheDir`：那会把正在使用的 SimpleCache 目录连同它的
     * SQLite 索引一起删掉，之后播放读缓存就会出错。
     */
    fun clearCache() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            mediaDownloadCache.clearAll()
        }
    }

    fun saveShowTranslation(enabled: Boolean) {
        viewModelScope.launch {
            appPreferences.saveShowTranslation(enabled)
        }
    }

    fun saveGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch {
            appPreferences.saveGaplessPlayback(enabled)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            appPreferences.clearSearchHistory()
        }
    }

    fun saveCookie(cookie: String) {
        viewModelScope.launch {
            appPreferences.saveCookie(cookie)
        }
    }

    fun saveThemeMode(mode: String) {
        viewModelScope.launch {
            appPreferences.saveThemeMode(mode)
        }
    }

    fun saveAudioQuality(qualityId: String) {
        viewModelScope.launch {
            appPreferences.saveAudioQuality(qualityId)
        }
    }

    fun saveBgDriftSpeed(speed: Float) {
        viewModelScope.launch {
            appPreferences.saveBgDriftSpeed(speed)
        }
    }

    fun saveBgColorIntensity(intensity: Float) {
        viewModelScope.launch {
            appPreferences.saveBgColorIntensity(intensity)
        }
    }

    fun saveFloatingOrbEnabled(enabled: Boolean) {
        viewModelScope.launch {
            appPreferences.saveFloatingOrbEnabled(enabled)
        }
    }

    fun saveShowSettingsTab(show: Boolean) {
        viewModelScope.launch {
            appPreferences.saveShowSettingsTab(show)
        }
    }
}
