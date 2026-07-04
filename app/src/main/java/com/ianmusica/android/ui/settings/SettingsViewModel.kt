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
    private val appPreferences: AppPreferences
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

    /** 背景流动速度倍率（0=静止, 1=默认, 2=两倍速） */
    val bgDriftSpeed: StateFlow<Float> = appPreferences.bgDriftSpeedFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1f)

    /** 背景色块强度倍率（0=几乎无色, 1=默认, 1.5=浓郁） */
    val bgColorIntensity: StateFlow<Float> = appPreferences.bgColorIntensityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1f)

    /** 浮动圆球模式开关，默认 false */
    val floatingOrbEnabled: StateFlow<Boolean> = appPreferences.floatingOrbEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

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
}
