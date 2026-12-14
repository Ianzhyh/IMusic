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
     * 注意：这里**刻意**使用占位 URI 而不是持久化的 [PlaylistItem.streamUrl]。
     * 腾讯 vkey 有有效期，上次退出时存下的地址在重启后通常已失效；
     * 占位 URI 会让 `ResolvingDataSource` 在真正读取时重新解析出可用地址。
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
        val targetIndex = state.currentIndex.coerceIn(0, state.playlist.lastIndex)
        val targetPos = state.positionMs.coerceAtLeast(0L)
        onPlaylistRestored(state.playlist)
        onPositionRestored(targetPos)
        // 直接带 startIndex 与 startPositionMs 一次性设置队列，杜绝先对第 0 首发起无效网络解析再 seek 的浪费
        player.setMediaItems(
            state.playlist.map { it.toMediaItem() },
            targetIndex,
            targetPos,
        )
        player.prepare()
        return true
    }

    private fun PlaylistItem.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(songmid)
        .setUri(restoreUriFor(this))
        .setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(android.net.Uri.parse(albumUrl))
                .setExtras(VivoMusicCardProtocol.metadataExtras())
                .build()
        )
        .build()

    /**
     * 恢复态下该条目应当使用的 URI。
     *
     * 单独抽出来是为了可测：`android.net.Uri.parse` 在 JVM 单测里是 stub（返回 null），
     * 因此无法从构造出的 [MediaItem] 上反查 URI，只能对这里的字符串决策做断言。
     */
    internal fun restoreUriFor(item: PlaylistItem): String =
        MediaUriResolver.playbackUriFor(item)
}
