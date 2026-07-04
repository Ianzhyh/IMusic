package com.ianmusica.android.ui.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ianmusica.android.domain.PlaylistItem

@Composable
internal fun FavoriteSongsList(
    songs: List<PlaylistItem>,
    onSongClick: (PlaylistItem) -> Unit,
    bottomPadding: Dp
) {
    if (songs.isEmpty()) {
        EmptyState(message = "还没有喜欢的歌曲\n点击 ♡ 收藏吧")
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = 4.dp + bottomPadding,
        )
    ) {
        items(songs, key = { it.songmid }) { song ->
            LibrarySongItem(
                item = song,
                onClick = { onSongClick(song) }
            )
        }
    }
}
