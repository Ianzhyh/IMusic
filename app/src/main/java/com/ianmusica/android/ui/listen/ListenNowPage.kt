package com.ianmusica.android.ui.listen

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.domain.*
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.ui.components.LiquidButton
import com.ianmusica.android.ui.components.LiquidIconButton
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ianmusica.android.ui.components.SongListItem
import com.ianmusica.android.ui.components.ToplistCard
import com.ianmusica.android.ui.components.bounceClick
import com.ianmusica.android.ui.components.shimmerEffect

@Composable
fun ListenNowPage(
    uiState: HomeUiState,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (Song, Long) -> Unit,
    customPlaylists: List<com.ianmusica.android.domain.PlaylistCard>,
    onRetry: () -> Unit,
    onPlaylistClick: (String, String) -> Unit = { _, _ -> },
    onToplistClick: (Int, String, String) -> Unit = { _, _, _ -> },
    onSearchClick: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    var showAddToPlaylistDialog by remember { mutableStateOf<Song?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
                // 固定在顶部的标题与导航区
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .statusBarsPadding(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidIconButton(
                        onClick = onOpenDrawer,
                        backdrop = LocalGlassBackdrop.current,
                        size = 40.dp
                    ) {
                        Icon(
                            Icons.Rounded.Menu, 
                            contentDescription = "Menu", 
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    
                    Text(
                        text = "精选",
                        style = IanMusicTypography.Headline.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    
                    LiquidIconButton(
                        onClick = onSearchClick,
                        backdrop = LocalGlassBackdrop.current,
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = IanMusicTheme.extendedColors.textSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(top = 16.dp, bottom = bottomPadding),
                    // 匀速:24dp 间距 + item 内 10dp 间距双层叠加节奏不均,降到 16dp 更紧凑
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {

                when (uiState) {
                    is HomeUiState.Loading -> {
                        item(key = "shimmer_playlists", contentType = "shimmer") {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                SectionHeader("推荐歌单 >")
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                    contentPadding = PaddingValues(horizontal = 20.dp)
                                ) { items(6) { ShimmerCard() } }
                            }
                        }
                        item(key = "shimmer_hot", contentType = "shimmer") {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                SectionHeader("热门歌曲 >")
                                Column {
                                    repeat(3) { ShimmerListItem() }
                                }
                            }
                        }
                    }
                    is HomeUiState.Success -> {
                        // 1. 每日推荐 Banner Carousel
                        if (uiState.hotSongs.isNotEmpty()) {
                            item(key = "daily_recommend", contentType = "daily_recommend") {
                                BannerCarousel(
                                    songs = uiState.hotSongs,
                                    onPlayAll = { onPlayAll(uiState.hotSongs, 0) }
                                )
                            }
                        }
                        
                        // VIP 广告占位已移除

                        // 2. 推荐歌单（横向滚动）
                        if (uiState.playlists.isNotEmpty()) {
                            item(key = "playlist_row", contentType = "playlist_row") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader("推荐歌单 >")
                                    val playlistState = rememberLazyListState()
                                    LazyRow(
                                        state = playlistState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = playlistState),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                        contentPadding = PaddingValues(horizontal = 20.dp)
                                    ) {
                                        itemsIndexed(
                                            items = uiState.playlists,
                                            key = { _, pl -> pl.id }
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
                        
                        // 6. 热门歌曲 (3 rows horizontal grid)
                        if (uiState.hotSongs.isNotEmpty()) {
                            item(key = "hot_songs_grid", contentType = "hot_songs_grid") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader("根据你常听的歌单推荐 >")
                                    val chunkedSongs = uiState.hotSongs.take(30).chunked(3)
                                    val hotSongsState = rememberLazyListState()
                                    LazyRow(
                                        state = hotSongsState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = hotSongsState),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        contentPadding = PaddingValues(horizontal = 20.dp)
                                    ) {
                                        itemsIndexed(
                                            items = chunkedSongs,
                                            key = { idx, _ -> "chunk_$idx" }
                                        ) { chunkIdx, chunk ->
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                chunk.forEachIndexed { innerIdx, song ->
                                                    val actualIndex = chunkIdx * 3 + innerIdx
                                                    Box(modifier = Modifier.width(300.dp)) {
                                                        CompactSongItem(
                                                            song = song,
                                                            onClick = { onSongClick(song) }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        
                        // 3. 排行榜（横向滚动卡片）
                        if (uiState.toplists.isNotEmpty()) {
                            item(key = "toplist_row", contentType = "toplist_row") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader("排行榜 >")
                                    val toplistState = rememberLazyListState()
                                    LazyRow(
                                        state = toplistState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = toplistState),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                        contentPadding = PaddingValues(horizontal = 20.dp)
                                    ) {
                                        itemsIndexed(
                                            items = uiState.toplists.take(6),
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
                            item(key = "new_songs_row", contentType = "new_songs_row") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader("懂你的新歌 >")
                                    val newSongsState = rememberLazyListState()
                                    LazyRow(
                                        state = newSongsState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = newSongsState),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                        contentPadding = PaddingValues(horizontal = 20.dp)
                                    ) {
                                        itemsIndexed(
                                            items = uiState.newSongsCn,
                                            key = { _, song -> song.id }
                                        ) { _, song ->
                                            NewSongCard(
                                                track = song,
                                                onClick = { onSongClick(song) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        
                        // 5. 编辑严选 (More playlists)
                        if (uiState.playlists.isNotEmpty()) {
                            item(key = "editor_picks_row", contentType = "editor_picks_row") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader("编辑严选 >")
                                    val playlistState2 = rememberLazyListState()
                                    LazyRow(
                                        state = playlistState2,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = playlistState2),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                        contentPadding = PaddingValues(horizontal = 20.dp)
                                    ) {
                                        itemsIndexed(
                                            items = uiState.playlists.reversed(),
                                            key = { _, pl -> pl.id + "_2" }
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

                        // 6. 你的雷达 (More Hot Songs grid)
                        if (uiState.hotSongs.isNotEmpty()) {
                            item(key = "radar_grid", contentType = "radar_grid") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader("你的雷达 >")
                                    val chunkedSongs = uiState.hotSongs.reversed().take(30).chunked(3)
                                    val radarState = rememberLazyListState()
                                    LazyRow(
                                        state = radarState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = radarState),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        contentPadding = PaddingValues(horizontal = 20.dp)
                                    ) {
                                        itemsIndexed(
                                            items = chunkedSongs,
                                            key = { idx, _ -> "radar_chunk_$idx" }
                                        ) { chunkIdx, chunk ->
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                chunk.forEachIndexed { innerIdx, song ->
                                                    Box(modifier = Modifier.width(300.dp)) {
                                                        CompactSongItem(
                                                            song = song,
                                                            onClick = { onSongClick(song) }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        
                        // 7. 新碟上架 (More new songs)
                        if (uiState.newSongsCn.isNotEmpty()) {
                            item(key = "new_releases_row", contentType = "new_releases_row") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SectionHeader("新碟上架 >")
                                    val newReleasesState = rememberLazyListState()
                                    LazyRow(
                                        state = newReleasesState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = newReleasesState),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                        contentPadding = PaddingValues(horizontal = 20.dp)
                                    ) {
                                        itemsIndexed(
                                            items = uiState.newSongsCn.reversed(),
                                            key = { _, song -> song.id + "_2" }
                                        ) { _, song ->
                                            NewSongCard(
                                                track = song,
                                                onClick = { onSongClick(song) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is HomeUiState.Error -> {
                        item(key = "error", contentType = "error") {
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
                                    LiquidButton(
                                        onClick = onRetry,
                                        backdrop = LocalGlassBackdrop.current,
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
        }
            if (showAddToPlaylistDialog != null) {
                val song = showAddToPlaylistDialog!!
                com.ianmusica.android.ui.components.AddToPlaylistDialog(
                    playlists = customPlaylists,
                    onDismiss = { showAddToPlaylistDialog = null },
                    onPlaylistSelected = { playlistId ->
                        onAddToPlaylist(song, playlistId)
                        showAddToPlaylistDialog = null
                    },
                    backdrop = LocalGlassBackdrop.current
                )
        }
    }
}

// ========== 组件 ==========

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = IanMusicTypography.Title3.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 20.dp)
    )
}


@Composable
private fun BannerCarousel(songs: List<Song>, onPlayAll: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { 2 })
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(horizontal = 20.dp),
        pageSpacing = 12.dp
    ) { page ->
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .clip(RoundedCornerShape(12.dp))
                .bounceClick { onPlayAll() }
        ) {
            val bgSong = if (page == 0) songs.firstOrNull() else songs.getOrNull(1) ?: songs.firstOrNull()
            if (bgSong != null) {
                AsyncImage(
                    model = bgSong.albumUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.4f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.5f)
                        )
                    )
            )
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = if (page == 0) "每日新歌" else "雷达歌单",
                    style = IanMusicTypography.Title3.copy(fontSize = 20.sp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "今日为你精选",
                    style = IanMusicTypography.Caption1.copy(fontWeight = FontWeight.Normal),
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .size(28.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.Black)
            }
        }
    }
}

@Composable
private fun PlaylistCard(playlist: PlaylistPreview, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(130.dp).bounceClick { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(130.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(0.5.dp, IanMusicTheme.extendedColors.borderImage, RoundedCornerShape(12.dp))
        ) {
            AsyncImage(
                model = playlist.coverUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            if (playlist.playCount > 0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(10.dp), tint = Color.White)
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = (if(playlist.playCount >= 10000) "${String.format("%.1f", playlist.playCount / 10000.0f)}万" else playlist.playCount.toString()),
                        style = IanMusicTypography.Caption2.copy(fontSize = 9.sp),
                        color = Color.White
                    )
                }
            }
            Icon(
                Icons.Rounded.PlayArrow, 
                contentDescription = null, 
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(24.dp)
                    .background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(12.dp)).padding(4.dp),
                tint = Color.Black
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = playlist.title,
            style = IanMusicTypography.Footnote,
            color = IanMusicTheme.extendedColors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun NewSongCard(
    track: Song,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.width(110.dp).bounceClick { onClick() }
    ) {
        AsyncImage(
            model = track.albumUrl,
            contentDescription = null,
            modifier = Modifier
                .size(110.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(0.5.dp, IanMusicTheme.extendedColors.borderImage, RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = track.title,
            style = IanMusicTypography.Footnote,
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

@Composable
private fun ShimmerCard() {
    Column(modifier = Modifier.width(130.dp)) {
        Box(modifier = Modifier.size(130.dp).clip(RoundedCornerShape(12.dp)).shimmerEffect().background(IanMusicTheme.extendedColors.surfaceVariant))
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

@Composable
fun CompactSongItem(song: Song, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .bounceClick { onClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = song.albumUrl,
            contentDescription = null,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = IanMusicTypography.Footnote.copy(fontWeight = FontWeight.Medium),
                color = IanMusicTheme.extendedColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = song.artist,
                style = IanMusicTypography.Caption2,
                color = IanMusicTheme.extendedColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = IanMusicTheme.extendedColors.textSecondary
        )
    }
}
