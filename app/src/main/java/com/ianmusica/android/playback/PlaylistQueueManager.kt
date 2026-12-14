package com.ianmusica.android.playback

import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.PlaylistItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 管理播放队列状态（[playlist]）并同步到 [MediaController]。
 *
 * 调用方通过 [setPlaylist] 设置初始队列，通过 [playFromPlaylist] / [removeFromPlaylist] /
 * [moveInPlaylist] / [addToPlaylist] 操作队列。队列状态由本类持有，调用方通过 [playlist]
 * 观察变化。
 */
@Singleton
class PlaylistQueueManager @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope
) {
    private val _playlist = MutableStateFlow<List<PlaylistItem>>(emptyList())
    val playlist: StateFlow<List<PlaylistItem>> = _playlist.asStateFlow()

    fun setPlaylist(items: List<PlaylistItem>) {
        _playlist.value = items
    }

    fun playFromPlaylist(controller: MediaController, index: Int) {
        if (index !in _playlist.value.indices) return
        controller.prepare()
        controller.seekToDefaultPosition(index)
        controller.playWhenReady = true
    }

    fun removeFromPlaylist(controller: MediaController, index: Int) {
        val current = _playlist.value
        if (index !in current.indices) return
        _playlist.value = current.toMutableList().apply { removeAt(index) }
        controller.removeMediaItem(index)
    }

    fun moveInPlaylist(controller: MediaController, fromIndex: Int, toIndex: Int) {
        val current = _playlist.value
        if (fromIndex !in current.indices || toIndex !in current.indices) return
        _playlist.value = current.toMutableList().apply {
            val item = removeAt(fromIndex)
            add(toIndex, item)
        }
        controller.moveMediaItem(fromIndex, toIndex)
    }

    fun addToPlaylist(controller: MediaController, songs: List<PlaylistItem>, index: Int) {
        val current = _playlist.value
        val insertAt = index.coerceIn(0, current.size)
        val newPlaylist = current.toMutableList().also { it.addAll(insertAt, songs) }
        _playlist.value = newPlaylist
        controller.addMediaItems(insertAt, songs.map { it.toMediaItem() })
    }

    private fun PlaylistItem.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(songmid)
        // 本地文件直接用原 URI；在线歌曲用占位 URI 交给数据源层按 TTL 解析
        .setUri(MediaUriResolver.playbackUriFor(this))
        .setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(android.net.Uri.parse(albumUrl))
                .setExtras(VivoMusicCardProtocol.metadataExtras())
                .build()
        )
        .build()
}
