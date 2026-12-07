package com.ianmusica.android.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.repository.LocalMusicRepository
import com.ianmusica.android.domain.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 本地音乐（MediaStore）列表。 */
@HiltViewModel
class LocalMusicViewModel @Inject constructor(
    private val repository: LocalMusicRepository
) : ViewModel() {

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _permissionGranted = MutableStateFlow(false)
    val permissionGranted: StateFlow<Boolean> = _permissionGranted.asStateFlow()

    fun onPermissionResult(granted: Boolean) {
        _permissionGranted.value = granted
    }

    fun load() {
        if (_loading.value) return
        viewModelScope.launch {
            _loading.value = true
            _songs.value = repository.queryLocalSongs()
            _loading.value = false
        }
    }

    companion object {
        fun requiredPermission(sdkInt: Int): String = LocalMusicRepository.requiredPermission(sdkInt)
    }
}
