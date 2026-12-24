package com.ianmusica.android.ui.listen

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.Song
import com.ianmusica.android.ui.components.PlaylistDetailTemplate
import com.ianmusica.android.ui.main.DynamicCoverVideoLayer
import com.ianmusica.android.ui.settings.canSaveAlbumToCloud

/**
 * 专辑详情页：复用 [PlaylistDetailTemplate] 的封面取色背景与 MeiloX 英雄布局。
 */
@Composable
fun AlbumDetailPage(
    albummid: String,
    albumName: String,
    viewModel: AlbumArtistViewModel,
    onBack: () -> Unit,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
    onAddAllToPlaylist: (List<Song>) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    /** 点击曲目行内的歌手名 → 跳转歌手页。 */
    onOpenArtist: (String, String) -> Unit = { _, _ -> },
    /** 智能多歌手跳转回调（优先于 [onOpenArtist]，合作曲弹出多歌手选择浮层）。 */
    onOpenSongArtists: ((Song) -> Unit)? = null,
    /** 当前专辑是否已被收藏至 QQ 音乐云端。 */
    isSaved: Boolean = false,
    /** 云端收藏 / 取消收藏专辑回调（参数为数字 albumId 与目标收藏状态）。 */
    onToggleSaveAlbum: ((Long, Boolean) -> Unit)? = null,
    /** 联动外观「全幅沉浸封面」设置。 */
    fullBleedImmersive: Boolean = false,
    /** 打开专辑评论（参数为数字 albumId 字符串与专辑标题）。 */
    onOpenComments: ((String, String) -> Unit)? = null,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(albummid) { viewModel.loadAlbum(albummid) }
    val state by viewModel.albumState.collectAsStateWithLifecycle()
    val albumDynamicCover by viewModel.albumDynamicCover.collectAsStateWithLifecycle()
    var albumDynamicCoverFailed by remember(albummid, albumDynamicCover?.uri) { mutableStateOf(false) }

    val retryFailedText = stringResource(R.string.album_load_failed)
    val albumLabel = stringResource(R.string.album_label)

    when (val s = state) {
        is AlbumUiState.Loading -> PlaylistDetailTemplate(
            title = albumName,
            subtitle = albumLabel,
            coverUrl = null,
            songs = emptyList(),
            isLoading = true,
            onBack = onBack,
            onPlayAll = {},
            onShuffleAll = {},
            onAddAllToPlaylist = {},
            onSongClick = {},
            onAddToPlaylist = {},
            contentPadding = PaddingValues(bottom = bottomPadding),
            modifier = modifier,
        )

        is AlbumUiState.Error -> PlaylistDetailTemplate(
            title = albumName,
            subtitle = albumLabel,
            coverUrl = null,
            songs = emptyList(),
            isLoading = false,
            errorMessage = s.message.ifEmpty { retryFailedText },
            onRetry = { viewModel.loadAlbum(albummid) },
            onBack = onBack,
            onPlayAll = {},
            onShuffleAll = {},
            onAddAllToPlaylist = {},
            onSongClick = {},
            onAddToPlaylist = {},
            contentPadding = PaddingValues(bottom = bottomPadding),
            modifier = modifier,
        )

        is AlbumUiState.Success -> {
            val detail = s.detail
            val subtitle = buildString {
                append(detail.artist.ifEmpty { albumLabel })
                if (detail.date.isNotEmpty()) append(" · ").append(detail.date)
                if (detail.company.isNotEmpty()) append(" · ").append(detail.company)
            }
            val toggleSaveCallback = if (canSaveAlbumToCloud(detail.numericAlbumId, onToggleSaveAlbum != null)) {
                { onToggleSaveAlbum?.invoke(detail.numericAlbumId, !isSaved) ?: Unit }
            } else null
            PlaylistDetailTemplate(
                title = detail.name.ifEmpty { albumName },
                subtitle = subtitle,
                coverUrl = detail.coverUrl,
                songs = detail.songs,
                isLoading = false,
                onBack = onBack,
                onPlayAll = { onPlayAll(detail.songs, 0) },
                onShuffleAll = { onShuffleAll(detail.songs.shuffled()) },
                onAddAllToPlaylist = { onAddAllToPlaylist(detail.songs) },
                isSaved = isSaved,
                onToggleSavePlaylist = toggleSaveCallback,
                onSongClick = onSongClick,
                onAddToPlaylist = onAddToPlaylist,
                shareUrl = com.ianmusica.android.utils.ShareLinkParser.buildAlbumShareUrl(albummid),
                deepLinkUrl = com.ianmusica.android.utils.ShareLinkParser.buildAlbumDeepLink(albummid),
                onArtistClick = { song ->
                    if (onOpenSongArtists != null) {
                        onOpenSongArtists(song)
                    } else {
                        val artistId = song.artistId.ifEmpty { detail.artistId }
                        if (artistId.isNotEmpty()) {
                            onOpenArtist(artistId, song.artist.ifEmpty { detail.artist })
                        }
                    }
                },
                coverOverlay = if (albumDynamicCover != null && !albumDynamicCoverFailed) {
                    {
                        DynamicCoverVideoLayer(
                            cover = albumDynamicCover,
                            isPlaying = true,
                            isVisible = true,
                            onPlaybackFailed = { albumDynamicCoverFailed = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else null,
                fullBleedImmersive = fullBleedImmersive,
                onOpenComments = if (onOpenComments != null && detail.numericAlbumId > 0L) {
                    { onOpenComments(detail.numericAlbumId.toString(), detail.name.ifEmpty { albumName }) }
                } else null,
                contentPadding = PaddingValues(bottom = bottomPadding),
                modifier = modifier,
            )
        }
    }
}
