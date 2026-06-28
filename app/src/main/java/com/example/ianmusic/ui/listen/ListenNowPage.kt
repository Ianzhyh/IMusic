package com.example.ianmusic.ui.listen


import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ianmusic.domain.*
import com.example.ianmusic.domain.*
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import com.example.ianmusic.ui.components.LiquidButton
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import com.example.ianmusic.ui.components.SongListItem
import com.example.ianmusic.ui.components.ToplistCard
import com.example.ianmusic.ui.components.bounceClick
import com.example.ianmusic.ui.components.shimmerEffect
import com.example.ianmusic.utils.TimeUtils.formatInterval

@Composable
fun ListenNowPage(
    uiState: HomeUiState,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (Song, Long) -> Unit,
    customPlaylists: List<com.example.ianmusic.data.local.PlaylistWithCover>,
    onRetry: () -> Unit,
    onPlaylistClick: (String, String) -> Unit = { _, _ -> },
    onToplistClick: (Int, String, String) -> Unit = { _, _, _ -> },
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    var showAddToPlaylistDialog by remember { mutableStateOf<Song?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(36.dp)
    ) {
        // 标题
                item(contentType = "header") {
            Text(
                text = "现在就听",
                style = IanMusicTypography.LargeTitle,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .statusBarsPadding()
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        when (uiState) {
            is HomeUiState.Loading -> {
                // 骨架屏
                item(contentType = "shimmer") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        SectionHeader("推荐歌单")
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp)
                        ) { items(6) { ShimmerCard() } }
                    }
                }
                item(contentType = "shimmer") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        SectionHeader("热门歌曲")
                        Column {
                            repeat(8) { ShimmerListItem() }
                        }
                    }
                }
            }

            is HomeUiState.Success -> {
                // 1. 每日推荐模块（取第一首热门歌曲作为封面）
                if (uiState.hotSongs.isNotEmpty()) {
                    item(contentType = "daily_recommend") {
                        DailyRecommendBanner(
                            songs = uiState.hotSongs,
                            onPlayAll = { onPlayAll(uiState.hotSongs.shuffled(), 0) }
                        )
                    }
                }

                // 2. 推荐歌单（横向滚动）
                if (uiState.playlists.isNotEmpty()) {
                    item(contentType = "playlist_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader("推荐歌单")
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp)
                            ) {
                                itemsIndexed(
                                    items = uiState.playlists,
                                    key = { idx, pl -> pl.id.ifEmpty { "pl_$idx" } }
                                ) { _, playlist ->
                                    PlaylistCard(
                                        playlist = playlist,
                                        onClick = { onPlaylistClick(playlist.id, playlist.title) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. 排行榜（横向滚动卡片）
                if (uiState.toplists.isNotEmpty()) {
                    item(contentType = "toplist_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader("排行榜")
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp)
                            ) {
                                itemsIndexed(
                                    items = uiState.toplists.take(4),
                                    key = { idx, tl -> "tl_${tl.id}_$idx" }
                                ) { idx, toplist ->
                                    ToplistCard(
                                        toplist = toplist,
                                        staggerIndex = idx,
                                        onClick = { onToplistClick(toplist.id, toplist.title, toplist.coverUrl) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. 华语新歌（横向滚动小卡片）
                if (uiState.newSongsCn.isNotEmpty()) {
                    item(contentType = "new_songs_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeaderWithAction(
                                title = "华语新歌",
                                actionText = "播放全部",
                                onAction = {
                                    val songs = uiState.newSongsCn
                                    if (songs.isNotEmpty()) onPlayAll(songs, 0)
                                }
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp)
                            ) {
                                itemsIndexed(
                                    items = uiState.newSongsCn.take(10),
                                    key = { idx, song -> song.id.ifEmpty { "cn_$idx" } }
                                ) { _, track ->
                                    NewSongCard(
                                        track = track,
                                        onClick = { onSongClick(track) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. 欧美新歌（横向滚动小卡片）
                if (uiState.newSongsEn.isNotEmpty()) {
                    item(contentType = "new_songs_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeaderWithAction(
                                title = "欧美新歌",
                                actionText = "播放全部",
                                onAction = {
                                    val songs = uiState.newSongsEn
                                    if (songs.isNotEmpty()) onPlayAll(songs, 0)
                                }
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp)
                            ) {
                                itemsIndexed(
                                    items = uiState.newSongsEn.take(10),
                                    key = { idx, song -> song.id.ifEmpty { "cn_$idx" } }
                                ) { _, track ->
                                    NewSongCard(
                                        track = track,
                                        onClick = { onSongClick(track) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. 热门歌曲（纵向列表 - 限制显示数量避免性能问题）
                if (uiState.hotSongs.isNotEmpty()) {
                    item(contentType = "section_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeaderWithAction(
                                title = "热门歌曲",
                                actionText = "播放全部",
                                onAction = { onPlayAll(uiState.hotSongs, 0) }
                            )
                        }
                    }
                    itemsIndexed(
                        items = uiState.hotSongs.take(30),
                        key = { idx, song -> song.id.ifEmpty { "hot_$idx" } },
                        contentType = { _, _ -> "song" }
                    ) { index, song ->
                        SongListItem(
                            song = song,
                            index = index,
                            staggerIndex = index,
                            onClick = { onSongClick(song) },
                            onLongClick = { onPlayAll(uiState.hotSongs, index) },
                            onAddToPlaylistClick = { showAddToPlaylistDialog = song }
                        )
                    }
                }
            }

            is HomeUiState.Error -> {
                item(contentType = "error") {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(400.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = IanMusicTheme.extendedColors.textTertiary
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(uiState.message, style = IanMusicTypography.Subheadline, color = IanMusicTheme.extendedColors.textSecondary)
                            Spacer(modifier = Modifier.height(16.dp))
                            com.example.ianmusic.ui.components.LiquidButton(
                                onClick = onRetry,
                                backdrop = com.example.ianmusic.ui.components.LocalGlassBackdrop.current,
                                tint = IanMusicTheme.extendedColors.accent
                            ) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("重试")
                            }
                        }
                    }
                }
            }
        }
    }

    // 添加到歌单对话框
    if (showAddToPlaylistDialog != null) {
        val song = showAddToPlaylistDialog!!
        com.example.ianmusic.ui.components.AddToPlaylistDialog(
            playlists = customPlaylists,
            onDismiss = { showAddToPlaylistDialog = null },
            onPlaylistSelected = { playlistId ->
                onAddToPlaylist(song, playlistId)
                showAddToPlaylistDialog = null
            },
            backdrop = com.example.ianmusic.ui.components.LocalGlassBackdrop.current
        )
    }
}

// ========== 通用组件 ==========

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = IanMusicTypography.Title2,
        color = MaterialTheme.colorScheme.onBackground,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
    )
}

@Composable
private fun SectionHeaderWithAction(title: String, actionText: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = IanMusicTypography.Title2, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
        LiquidButton(
            onClick = onAction,
            backdrop = LocalGlassBackdrop.current
        ) {
            Text(
                text = actionText,
                style = IanMusicTypography.Caption1,
                color = IanMusicTheme.extendedColors.accent,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// ========== 推荐歌单卡片 ==========

@Composable
private fun PlaylistCard(playlist: PlaylistPreview, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(140.dp).bounceClick { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(0.5.dp, Color.Gray.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
        ) {
            AsyncImage(
                model = playlist.coverUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            // 播放量角标
                if (playlist.playCount > 0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(10.dp),
                        tint = Color.White
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = (if(playlist.playCount >= 10000) "${String.format("%.1f", playlist.playCount / 10000.0f)}万" else playlist.playCount.toString()),
                        style = IanMusicTypography.Caption2.copy(fontSize = 9.sp),
                        color = Color.White
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = playlist.title,
            style = IanMusicTypography.Caption1,
            color = IanMusicTheme.extendedColors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp
        )
    }
}

// ========== 每日推荐模块 ==========

@Composable
private fun DailyRecommendBanner(songs: List<Song>, onPlayAll: () -> Unit) {
    val firstSong = songs.firstOrNull()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(160.dp)
            .clip(RoundedCornerShape(16.dp))
            .bounceClick { onPlayAll() }
    ) {
        // 背景图
                if (firstSong != null) {
            AsyncImage(
                model = firstSong.albumUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
        // 渐变遮罩
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.1f),
                            Color.Black.copy(alpha = 0.7f)
                        )
                    )
                )
        )
        // 文字和按钮
                Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "每日推荐",
                style = IanMusicTypography.Title1.copy(fontSize = 28.sp),
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.2f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = Color.White
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "随机播放 ${songs.size} 首",
                    style = IanMusicTypography.Caption1,
                    color = Color.White,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

// ========== 新歌小卡片（横向滚动用） ==========

@Composable
private fun NewSongCard(
    track: Song,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.width(120.dp).bounceClick { onClick() }
    ) {
        AsyncImage(
            model = track.albumUrl,
            contentDescription = null,
            modifier = Modifier
                .size(120.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(0.5.dp, Color.Gray.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = track.title,
            style = IanMusicTypography.Caption1,
            color = IanMusicTheme.extendedColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            style = IanMusicTypography.Caption2,
            color = IanMusicTheme.extendedColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


// ========== 骨架屏==========

@Composable
private fun ShimmerCard() {
    Column(modifier = Modifier.width(140.dp)) {
        Box(modifier = Modifier.size(140.dp).clip(RoundedCornerShape(12.dp)).shimmerEffect().background(IanMusicTheme.extendedColors.surfaceVariant))
        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth(0.7f).height(14.dp).clip(RoundedCornerShape(4.dp)).shimmerEffect().background(IanMusicTheme.extendedColors.surfaceVariant))
        Spacer(modifier = Modifier.height(4.dp))
        Box(modifier = Modifier.fillMaxWidth(0.5f).height(12.dp).clip(RoundedCornerShape(4.dp)).shimmerEffect().background(IanMusicTheme.extendedColors.surfaceVariant))
    }
}

@Composable
private fun ShimmerListItem() {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.width(28.dp).height(14.dp).shimmerEffect().background(IanMusicTheme.extendedColors.surfaceVariant, RoundedCornerShape(4.dp)))
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).shimmerEffect().background(IanMusicTheme.extendedColors.surfaceVariant))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Box(modifier = Modifier.fillMaxWidth(0.6f).height(14.dp).clip(RoundedCornerShape(4.dp)).shimmerEffect().background(IanMusicTheme.extendedColors.surfaceVariant))
            Spacer(modifier = Modifier.height(4.dp))
            Box(modifier = Modifier.fillMaxWidth(0.4f).height(12.dp).clip(RoundedCornerShape(4.dp)).shimmerEffect().background(IanMusicTheme.extendedColors.surfaceVariant))
        }
    }
}

// ========== 工具方法 ==========

// removed local formatInter

