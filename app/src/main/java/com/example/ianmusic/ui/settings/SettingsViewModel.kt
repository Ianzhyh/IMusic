package com.example.ianmusic.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ianmusic.data.AppPreferences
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
}
