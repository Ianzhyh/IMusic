package com.ianmusica.android.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.domain.DownloadedSong
import com.ianmusica.android.domain.Song
import com.ianmusica.android.playback.SongDownloadManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 离线下载列表（对齐桌面端 `DownloadPanel`）。 */
@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val musicDao: MusicDao,
    private val downloadManager: SongDownloadManager
) : ViewModel() {

    /** 已完成的下载。 */
    val downloads: StateFlow<List<DownloadedSong>> = musicDao.getDownloadedSongsFlow()
        .map { list ->
            list.map {
                DownloadedSong(
                    songmid = it.songmid,
                    title = it.title,
                    artist = it.artist,
                    albumUrl = it.albumUrl,
                    mediaMid = it.mediaMid,
                    filePath = it.filePath,
                    sizeBytes = it.sizeBytes,
                    downloadedAt = it.downloadedAt
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 进行中的下载。 */
    val active: StateFlow<Map<String, SongDownloadManager.ActiveDownload>> = downloadManager.active

    /**
     * 已下载总占用。
     *
     * 从 [downloads] **派生**而不是单独维护一份状态：
     * 之前它是独立的一次性快照，只在自己 delete/clear 时刷新，
     * 页面打开期间有新下载完成时显示的数字就是旧的。
     */
    val totalSize: StateFlow<Long> = downloads
        .map { list -> list.sumOf { it.sizeBytes } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    fun delete(songmid: String) {
        viewModelScope.launch { downloadManager.delete(songmid) }
    }

    fun clearAll() {
        viewModelScope.launch { downloadManager.clearAll() }
    }

    fun cancel(songmid: String) = downloadManager.cancel(songmid)

    /** 已下载条目转成可播放的 [Song]（带本地 URI）。 */
    fun toPlayableSong(download: DownloadedSong): Song = Song(
        id = download.songmid,
        title = download.title,
        artist = download.artist,
        albumUrl = download.albumUrl,
        mediaMid = download.mediaMid,
        localUri = com.ianmusica.android.domain.DownloadPaths.fileUriFor(download.filePath)
    )
}
