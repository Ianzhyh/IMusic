package com.ianmusica.android.ui.library

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.localcrypto.EncryptedLibrary
import com.ianmusica.android.data.localcrypto.EncryptedMediaStore
import com.ianmusica.android.data.localcrypto.TrackNeed
import com.ianmusica.android.data.localcrypto.asSong
import com.ianmusica.android.data.repository.LocalMusicRepository
import com.ianmusica.android.data.repository.LocalTrackEnrichmentRepository
import com.ianmusica.android.domain.Song
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 本地音乐列表：普通本地音频与加密音频（流式即时解密）合并为同一份列表，并自动补齐高清封面与歌词映射。 */
@HiltViewModel
class LocalMusicViewModel @Inject constructor(
    private val repository: LocalMusicRepository,
    private val encryptedLibrary: EncryptedLibrary,
    private val encryptedStore: EncryptedMediaStore,
    private val enrichmentRepository: LocalTrackEnrichmentRepository,
    @ApplicationContext context: Context,
) : ViewModel() {

    private val _localSongs = MutableStateFlow<List<Song>>(emptyList())

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _permissionGranted = MutableStateFlow(
        context.checkSelfPermission(LocalMusicRepository.requiredPermission(Build.VERSION.SDK_INT)) == PackageManager.PERMISSION_GRANTED
    )
    val permissionGranted: StateFlow<Boolean> = _permissionGranted.asStateFlow()

    init {
        // 加密音频扫描完成后自动触发后台封面与歌词元数据匹配
        viewModelScope.launch {
            encryptedStore.index.collect { tracks ->
                val songs = tracks.filter { it.need != TrackNeed.UNSUPPORTED }.map { it.asSong() }
                if (songs.isNotEmpty()) {
                    enrichmentRepository.enrichBatchInBackground(songs, force = false)
                }
            }
        }
    }

    /** 普通本地歌曲与加密歌曲统一列表（自动叠合在线高清封面与专辑信息）；加密歌曲点播后由播放器边读边解。 */
    val songs: StateFlow<List<Song>> = combine(
        _localSongs,
        encryptedStore.index,
        enrichmentRepository.enrichments,
    ) { local, encrypted, enrichmentMap ->
        val encryptedSongs = encrypted
            .filter { it.need != TrackNeed.UNSUPPORTED }
            .map { track ->
                val base = track.asSong()
                enrichmentRepository.applyEnrichment(base, enrichmentMap[base.id], hasEmbeddedArt = false)
            }
        val enrichedLocal = local.map { song ->
            enrichmentRepository.applyEnrichment(song, enrichmentMap[song.id])
        }
        val combined = if (encryptedSongs.isEmpty()) enrichedLocal else enrichedLocal + encryptedSongs
        combined.sortedBy { it.title.lowercase() }
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun onPermissionResult(granted: Boolean) {
        val wasGranted = _permissionGranted.value
        _permissionGranted.value = granted
        // 首次拿到音频权限后重扫一次，让系统媒体库里的加密歌曲出现在列表里。
        if (granted && !wasGranted) encryptedLibrary.refresh()
    }

    fun load() {
        if (_loading.value) return
        viewModelScope.launch {
            _loading.value = true
            val withPaths = repository.queryLocalSongsWithPaths()
            val plainSongs = withPaths.map { (song, path) ->
                enrichmentRepository.registerLocalTrack(song, path)
                song
            }
            _localSongs.value = plainSongs
            _loading.value = false
            enrichmentRepository.enrichBatchInBackground(plainSongs, force = false)
        }
    }

    /** 手动重新匹配所有本地歌曲的高清封面与 QRC 歌词（忽略 12 小时负向冷却）。 */
    fun rematchAllMetadata() {
        viewModelScope.launch {
            val allBase = buildList {
                addAll(_localSongs.value)
                encryptedStore.index.value
                    .filter { it.need != TrackNeed.UNSUPPORTED }
                    .mapTo(this) { it.asSong() }
            }
            if (allBase.isEmpty()) return@launch
            enrichmentRepository.clearAllMatches()
            enrichmentRepository.enrichBatchInBackground(allBase, force = true)
            AppToastManager.show("正在为 ${allBase.size} 首本地歌曲自动匹配封面与歌词…")
        }
    }

    companion object {
        fun requiredPermission(sdkInt: Int): String = LocalMusicRepository.requiredPermission(sdkInt)
    }
}
