package com.ianmusica.android.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.ianmusica.android.domain.PlaylistItem
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 从 [PlaybackStateStore] 恢复上次播放状态，并应用到 [Player]。
 *
 * 调用方负责在恢复成功后同步 UI 状态（例如调用 ViewModel.updateState()）。
 */
@Singleton
class PlaybackStateRestorer @Inject constructor(
    private val playbackStateStore: PlaybackStateStore
) {
    suspend fun restore(): PlaybackStateData? {
        return playbackStateStore.playbackStateFlow.firstOrNull()
    }

    /**
     * 把 [state] 应用到 [player]。
     *
     * @return true 表示成功恢复并应用了状态；false 表示状态为空，无需进一步处理。
     */
    fun applyTo(
        player: Player,
        state: PlaybackStateData,
        onPlaylistRestored: (List<PlaylistItem>) -> Unit,
        onPositionRestored: (Long) -> Unit
    ): Boolean {
        if (state.playlist.isEmpty()) return false
        onPlaylistRestored(state.playlist)
        onPositionRestored(state.positionMs)
        player.setMediaItems(state.playlist.map { it.toMediaItem() })
        player.prepare()
        if (state.positionMs > 0) {
            player.seekTo(state.currentIndex, state.positionMs)
        } else {
            player.seekToDefaultPosition(state.currentIndex)
        }
        return true
    }

    private fun PlaylistItem.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(songmid)
        .setUri(streamUrl)
        .setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(android.net.Uri.parse(albumUrl))
                .build()
        )
        .build()
}
