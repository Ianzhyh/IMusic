package com.ianmusica.android.ui.listen

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ianmusica.android.R
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.PlaylistDetailTemplate

@Composable
fun OnlinePlaylistDetailPage(
    title: String,
    subtitle: String = "",
    fetchKey: Any,
    onLoad: PlaylistDetailViewModel.() -> Unit,
    coverUrl: String? = null,
    addToPlaylistToastText: String = "",
    onBack: () -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onPlaySong: (Song) -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onImportSongsToNewPlaylist: (String, List<PlaylistItem>) -> Unit,
    isSaved: Boolean = false,
    onToggleSavePlaylist: (() -> Unit)? = null,
    onBatchAddToPlaylist: ((List<Song>) -> Unit)? = null,
    onBatchDownload: ((List<Song>) -> Unit)? = null,
    onBatchPlayNext: ((List<Song>) -> Unit)? = null,
    enableSelectionMode: Boolean = true,
    shareUrl: String? = null,
    deepLinkUrl: String? = null,
    fullBleedImmersive: Boolean = false,
    onOpenComments: (() -> Unit)? = null,
    onReorderTracks: ((List<Song>, onDone: (Boolean) -> Unit) -> Unit)? = null,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
    viewModel: PlaylistDetailViewModel = hiltViewModel(),
) {
    val defaultSubtitle = stringResource(R.string.online_playlist_default_subtitle)
    val defaultAddToPlaylistToast = stringResource(R.string.online_playlist_saved_to_library)
    val effectiveSubtitle = subtitle.ifEmpty { defaultSubtitle }
    val effectiveAddToPlaylistToast = addToPlaylistToastText.ifEmpty { defaultAddToPlaylistToast }

    LaunchedEffect(fetchKey) {
        viewModel.onLoad()
    }

    val uiState by viewModel.uiState.collectAsState()
    val successState = uiState as? PlaylistDetailUiState.Success
    val songs = successState?.songs ?: emptyList()
    val isLoading = uiState is PlaylistDetailUiState.Loading
    val errorMessage = (uiState as? PlaylistDetailUiState.Error)?.message

    val resolvedCoverUrl = coverUrl?.takeIf { it.isNotBlank() }
        ?: successState?.coverUrl?.takeIf { it.isNotBlank() }
        ?: songs.firstOrNull()?.albumUrl

    PlaylistDetailTemplate(
        title = title,
        subtitle = effectiveSubtitle,
        coverUrl = resolvedCoverUrl,
        songs = songs,
        isLoading = isLoading,
        onBack = onBack,
        contentPadding = PaddingValues(bottom = bottomPadding),
        onPlayAll = { onPlaySongs(songs, 0) },
        onShuffleAll = { onPlaySongs(songs.shuffled(), 0) },
        isSaved = isSaved,
        onToggleSavePlaylist = onToggleSavePlaylist,
        onRefresh = { viewModel.onLoad() },
        onAddAllToPlaylist = {
            val playlistItems = songs.map { it.toPlaylistItem() }
            onImportSongsToNewPlaylist(title, playlistItems)
            AppToastManager.show(effectiveAddToPlaylistToast)
        },
        onSongClick = onPlaySong,
        onAddToPlaylist = onAddToPlaylist,
        enableSelectionMode = enableSelectionMode,
        shareUrl = shareUrl,
        deepLinkUrl = deepLinkUrl,
        onBatchAddToPlaylist = onBatchAddToPlaylist,
        onBatchDownload = onBatchDownload,
        onBatchPlayNext = onBatchPlayNext,
        fullBleedImmersive = fullBleedImmersive,
        onOpenComments = onOpenComments,
        onReorderTracks = onReorderTracks?.let { reorder ->
            { reordered ->
                reorder(reordered) { ok ->
                    if (ok) viewModel.onLoad()
                }
            }
        },
        errorMessage = errorMessage,
        onRetry = { viewModel.retry() },
        modifier = modifier,
    )
}
