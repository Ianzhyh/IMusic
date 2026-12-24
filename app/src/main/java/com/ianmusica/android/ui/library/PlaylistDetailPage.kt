package com.ianmusica.android.ui.library

import androidx.compose.foundation.layout.PaddingValues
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
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.Song
import com.ianmusica.android.ui.components.PlaylistDetailTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * 本地自定义歌单详情页：
 * 直接复用 [PlaylistDetailTemplate]，与在线歌单/榜单/专辑保持 100% 统一的视觉语言、
 * 顶栏浮层搜索（MeiloX 同款）、歌曲右侧 `...` 液态玻璃菜单与批量管理能力。
 */
@Composable
fun PlaylistDetailPage(
    playlistId: Long,
    playlistName: String,
    libraryViewModel: LibraryViewModel,
    onSongClick: (PlaylistItem) -> Unit,
    onPlayAll: (List<PlaylistItem>, Int) -> Unit,
    onBack: () -> Unit,
    fullBleedImmersive: Boolean = false,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
    onRemoveSongs: (List<String>) -> Unit = {},
) {
    var songsFlow by remember { mutableStateOf<Flow<List<PlaylistItem>>>(emptyFlow()) }

    LaunchedEffect(playlistId) {
        songsFlow = libraryViewModel.getSongsInPlaylistFlow(playlistId)
    }

    val playlistItems by songsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val songs = remember(playlistItems) {
        playlistItems.map { item ->
            Song(
                id = item.songmid,
                title = item.title,
                artist = item.artist,
                albumUrl = item.albumUrl,
                mediaMid = item.songmid,
            )
        }
    }
    val coverUrl = playlistItems.map { it.albumUrl }.firstOrNull { it.isNotBlank() }

    val displayPlaylistName = when (playlistName) {
        "Favorites" -> stringResource(R.string.lib_local_favorites)
        "Recent" -> stringResource(R.string.lib_recent)
        else -> playlistName
    }

    PlaylistDetailTemplate(
        title = displayPlaylistName,
        subtitle = stringResource(R.string.lib_custom_playlists),
        coverUrl = coverUrl,
        songs = songs,
        isLoading = false,
        onBack = onBack,
        onPlayAll = { onPlayAll(playlistItems, 0) },
        onShuffleAll = { onPlayAll(playlistItems.shuffled(), 0) },
        onAddAllToPlaylist = null,
        onSongClick = { song ->
            val origIndex = playlistItems.indexOfFirst { it.songmid == song.id }
            if (origIndex >= 0) {
                onPlayAll(playlistItems, origIndex)
            } else {
                playlistItems.firstOrNull { it.songmid == song.id }?.let(onSongClick)
            }
        },
        enableSelectionMode = true,
        onRemoveSelected = onRemoveSongs,
        onRemoveSong = { song -> onRemoveSongs(listOf(song.id)) },
        showTrackIndex = true,
        fullBleedImmersive = fullBleedImmersive,
        onReorderTracks = if (playlistName != "Favorites" && playlistName != "Recent" && songs.size > 1) {
            { reordered -> libraryViewModel.reorderLocalPlaylist(playlistId, reordered) }
        } else null,
        emptyMessage = stringResource(R.string.playlist_empty_hint),
        contentPadding = PaddingValues(bottom = bottomPadding),
        modifier = modifier,
    )
}
