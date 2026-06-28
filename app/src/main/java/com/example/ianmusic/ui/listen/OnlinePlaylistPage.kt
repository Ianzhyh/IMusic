package com.example.ianmusic.ui.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ianmusic.domain.*
import com.example.ianmusic.playback.MusicPlayerViewModel
import com.example.ianmusic.ui.components.PlaylistDetailTemplate
import com.example.ianmusic.ui.components.AppToastManager
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext

@Composable
fun OnlinePlaylistPage(
    dissId: String,
    title: String,
    musicPlayerViewModel: MusicPlayerViewModel,
    onBack: () -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    fetchData: suspend () -> List<Song>,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(dissId) {
        isLoading = true
        val tracks = fetchData()
        songs = tracks
        isLoading = false
    }

    val firstAlbumUrl = songs.firstOrNull()?.albumUrl ?: ""

    PlaylistDetailTemplate(
        title = title,
        subtitle = "发现更多好音乐",
        coverUrl = firstAlbumUrl,
        songs = songs,
        isLoading = isLoading,
        onBack = onBack,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = bottomPadding
        ),
        onPlayAll = {
            val playlistItems = songs.map {
                com.example.ianmusic.playback.PlaylistItem(songmid = it.id, title = it.title,
                    artist = it.artist, albumUrl = it.albumUrl
                )
            }
            musicPlayerViewModel.playPlaylist(playlistItems, 0)
        },
        onShuffleAll = {
            val playlistItems = songs.shuffled().map {
                com.example.ianmusic.playback.PlaylistItem(songmid = it.id, title = it.title,
                    artist = it.artist, albumUrl = it.albumUrl
                )
            }
            musicPlayerViewModel.playPlaylist(playlistItems, 0)
        },
        onAddAllToPlaylist = {
            val playlistItems = songs.map { song ->
                com.example.ianmusic.playback.PlaylistItem(songmid = song.id,
                    title = song.title,
                    artist = song.artist,
                    albumUrl = song.albumUrl,
                    streamUrl = ""
                )
            }
            musicPlayerViewModel.importSongsToNewPlaylist(title, playlistItems)
            AppToastManager.show("歌单已保存到资料库")
        },
        onSongClick = { song ->
            musicPlayerViewModel.playSong(
                song.title,
                song.artist,
                song.albumUrl,
                song.id,
                song.mediaMid
            )
        },
        onAddToPlaylist = onAddToPlaylist,
        modifier = modifier
    )
}

