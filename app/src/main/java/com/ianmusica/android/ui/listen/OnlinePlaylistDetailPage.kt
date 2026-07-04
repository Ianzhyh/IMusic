package com.ianmusica.android.ui.listen

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ianmusica.android.domain.*
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.PlaylistDetailTemplate

@Composable
fun OnlinePlaylistDetailPage(
    title: String,
    subtitle: String = "发现更多好音乐",
    fetchKey: Any,
    onLoad: PlaylistDetailViewModel.() -> Unit,
    coverUrl: String? = null,
    addToPlaylistToastText: String = "歌单已保存到资料库",
    onBack: () -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onPlaySong: (Song) -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onImportSongsToNewPlaylist: (String, List<PlaylistItem>) -> Unit,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
    viewModel: PlaylistDetailViewModel = hiltViewModel()
) {
    LaunchedEffect(fetchKey) {
        viewModel.onLoad()
    }

    val uiState by viewModel.uiState.collectAsState()
    val songs = (uiState as? PlaylistDetailUiState.Success)?.songs ?: emptyList()
    val isLoading = uiState is PlaylistDetailUiState.Loading
    val errorMessage = (uiState as? PlaylistDetailUiState.Error)?.message

    val resolvedCoverUrl = coverUrl ?: songs.firstOrNull()?.albumUrl ?: ""

    PlaylistDetailTemplate(
        title = title,
        subtitle = subtitle,
        coverUrl = resolvedCoverUrl,
        songs = songs,
        isLoading = isLoading,
        onBack = onBack,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = bottomPadding
        ),
        onPlayAll = { onPlaySongs(songs, 0) },
        onShuffleAll = { onPlaySongs(songs.shuffled(), 0) },
        onAddAllToPlaylist = {
            val playlistItems = songs.map { it.toPlaylistItem() }
            onImportSongsToNewPlaylist(title, playlistItems)
            AppToastManager.show(addToPlaylistToastText)
        },
        onSongClick = { song ->
            onPlaySong(song)
        },
        onAddToPlaylist = onAddToPlaylist,
        errorMessage = errorMessage,
        onRetry = { viewModel.retry() },
        modifier = modifier
    )
}
