package com.example.ianmusic.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.ianmusic.data.AppPreferences
import com.example.ianmusic.playback.MusicPlayerViewModel
import com.example.ianmusic.playback.PlaylistItem
import androidx.compose.ui.res.stringResource
import com.example.ianmusic.R
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import com.example.ianmusic.ui.components.LiquidButton
import com.example.ianmusic.ui.components.LiquidIconButton
import com.example.ianmusic.ui.components.bounceClick
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.example.ianmusic.ui.components.bounceClick

@Composable
fun LibraryPage(
    musicPlayerViewModel: MusicPlayerViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToPlaylist: (Long, String) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val recentSongs by musicPlayerViewModel.recentSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val favoriteSongs by musicPlayerViewModel.favoriteSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val customPlaylists by musicPlayerViewModel.customPlaylists.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importStatus by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }

    val tabs = listOf(stringResource(R.string.lib_recent), stringResource(R.string.lib_favorites), stringResource(R.string.lib_custom_playlists))

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .statusBarsPadding(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.nav_library),
                style = IanMusicTypography.LargeTitle,
                color = MaterialTheme.colorScheme.onBackground
            )
            LiquidIconButton(
                onClick = onNavigateToSettings,
                backdrop = LocalGlassBackdrop.current,
                size = 40.dp
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = IanMusicTheme.extendedColors.textSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Apple Music 风格胶囊分段控件
        AppleMusicSegmentedControl(
            tabs = tabs,
            selectedIndex = selectedTab,
            onTabSelected = { selectedTab = it }
        )

        Spacer(modifier = Modifier.height(8.dp))

        when (selectedTab) {
            0 -> RecentSongsList(
                songs = recentSongs,
                onSongClick = { song ->
                    musicPlayerViewModel.playSong(
                        title = song.title,
                        artist = song.artist,
                        albumUrl = song.albumUrl,
                        songmid = song.songmid
                    )
                },
                bottomPadding = bottomPadding
            )
            1 -> FavoriteSongsList(
                songs = favoriteSongs,
                onSongClick = { song ->
                    musicPlayerViewModel.playSong(
                        title = song.title,
                        artist = song.artist,
                        albumUrl = song.albumUrl,
                        songmid = song.songmid
                    )
                },
                bottomPadding = bottomPadding
            )
            2 -> CustomPlaylistsList(
                playlists = customPlaylists,
                onCreateClick = { showCreatePlaylistDialog = true },
                onImportClick = { showImportDialog = true },
                onPlaylistClick = { playlist ->
                    onNavigateToPlaylist(playlist.id, playlist.name)
                },
                onDeletePlaylist = { id ->
                    musicPlayerViewModel.deleteCustomPlaylist(id)
                    com.example.ianmusic.ui.components.AppToastManager.show("歌单已删除")
                },
                bottomPadding = bottomPadding
            )
        }

        if (showCreatePlaylistDialog) {
            var newPlaylistName by remember { mutableStateOf("") }
            Dialog(
                onDismissRequest = { showCreatePlaylistDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                val backdrop = LocalGlassBackdrop.current
                val isLightTheme = !androidx.compose.foundation.isSystemInDarkTheme()
                val containerColor =
                    if (isLightTheme) Color(0xFFFAFAFA).copy(0.6f)
                    else Color(0xFF121212).copy(0.4f)
                val textColor = if (isLightTheme) Color.Black else Color.White

                Box(
                    modifier = Modifier
                        .widthIn(max = 400.dp)
                        .padding(horizontal = 24.dp)
                        .then(
                            if (backdrop != null) {
                                Modifier.drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { RoundedCornerShape(24.dp) },
                                    effects = {
                                        colorControls(
                                            brightness = if (isLightTheme) 0.2f else 0f,
                                            saturation = 1.5f
                                        )
                                        blur(if (isLightTheme) 16f.dp.toPx() else 8f.dp.toPx())
                                        lens(24f.dp.toPx(), 48f.dp.toPx(), depthEffect = true)
                                    },
                                    highlight = { Highlight.Plain },
                                    onDrawSurface = { drawRect(containerColor) }
                                )
                            } else {
                                Modifier.background(IanMusicTheme.extendedColors.surfaceSecondary, RoundedCornerShape(24.dp))
                            }
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.lib_new_playlist),
                            style = IanMusicTypography.Title2.copy(fontWeight = FontWeight.Bold),
                            color = textColor,
                            modifier = Modifier.padding(bottom = 16.dp)
                        )
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(textColor.copy(alpha = 0.1f))
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = newPlaylistName,
                                onValueChange = { newPlaylistName = it },
                                singleLine = true,
                                textStyle = IanMusicTypography.Body.copy(color = textColor),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                decorationBox = { innerTextField ->
                                    if (newPlaylistName.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.lib_enter_playlist_name),
                                            style = IanMusicTypography.Body,
                                            color = textColor.copy(alpha = 0.6f)
                                        )
                                    }
                                    innerTextField()
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidButton(
                                onClick = { showCreatePlaylistDialog = false },
                                backdrop = backdrop,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    stringResource(R.string.action_cancel),
                                    style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                                    color = textColor
                                )
                            }
                            LiquidButton(
                                onClick = {
                                    if (newPlaylistName.isNotBlank()) {
                                        musicPlayerViewModel.createCustomPlaylist(newPlaylistName)
                                        showCreatePlaylistDialog = false
                                    }
                                },
                                backdrop = backdrop,
                                tint = IanMusicTheme.extendedColors.accent,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    stringResource(R.string.action_confirm),
                                    style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showImportDialog) {
            var importUrl by remember { mutableStateOf("") }
            Dialog(
                onDismissRequest = { if (!isImporting) showImportDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                val backdrop = LocalGlassBackdrop.current
                val isLightTheme = !androidx.compose.foundation.isSystemInDarkTheme()
                val containerColor =
                    if (isLightTheme) Color(0xFFFAFAFA).copy(0.6f)
                    else Color(0xFF121212).copy(0.4f)
                val textColor = if (isLightTheme) Color.Black else Color.White

                Box(
                    modifier = Modifier
                        .widthIn(max = 400.dp)
                        .padding(horizontal = 24.dp)
                        .then(
                            if (backdrop != null) {
                                Modifier.drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { RoundedCornerShape(24.dp) },
                                    effects = {
                                        colorControls(
                                            brightness = if (isLightTheme) 0.2f else 0f,
                                            saturation = 1.5f
                                        )
                                        blur(if (isLightTheme) 16f.dp.toPx() else 8f.dp.toPx())
                                        lens(24f.dp.toPx(), 48f.dp.toPx(), depthEffect = true)
                                    },
                                    highlight = { Highlight.Plain },
                                    onDrawSurface = { drawRect(containerColor) }
                                )
                            } else {
                                Modifier.background(IanMusicTheme.extendedColors.surfaceSecondary, RoundedCornerShape(24.dp))
                            }
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Text(
                            text = "导入 QQ 音乐歌单",
                            style = IanMusicTypography.Title2.copy(fontWeight = FontWeight.Bold),
                            color = textColor,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Text(
                            text = "粘贴 QQ 音乐歌单分享链接或歌单 ID",
                            style = IanMusicTypography.Footnote,
                            color = textColor.copy(alpha = 0.6f),
                            modifier = Modifier.padding(bottom = 16.dp)
                        )
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(textColor.copy(alpha = 0.1f))
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = importUrl,
                                onValueChange = { importUrl = it },
                                singleLine = false,
                                maxLines = 3,
                                textStyle = IanMusicTypography.Body.copy(color = textColor),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                decorationBox = { innerTextField ->
                                    if (importUrl.isEmpty()) {
                                        Text(
                                            text = "https://i.y.qq.com/... 或歌单 ID",
                                            style = IanMusicTypography.Body,
                                            color = textColor.copy(alpha = 0.6f)
                                        )
                                    }
                                    innerTextField()
                                }
                            )
                        }
                        if (importStatus.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val isSuccess = importStatus.startsWith("导入成功")
                                Icon(
                                    imageVector = if (isSuccess) Icons.Rounded.Check else Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = if (isSuccess) IanMusicTheme.extendedColors.accent else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = importStatus,
                                    style = IanMusicTypography.Footnote,
                                    color = if (isSuccess) IanMusicTheme.extendedColors.accent else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        if (isImporting) {
                            Spacer(modifier = Modifier.height(12.dp))
                            androidx.compose.material3.LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(4.dp)),
                                color = IanMusicTheme.extendedColors.accent,
                                trackColor = textColor.copy(alpha = 0.1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LiquidButton(
                                onClick = {
                                    if (!isImporting) {
                                        showImportDialog = false
                                        importStatus = ""
                                    }
                                },
                                backdrop = backdrop,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    "关闭",
                                    style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                                    color = textColor
                                )
                            }
                            LiquidButton(
                                onClick = {
                                    if (!isImporting && importUrl.isNotBlank()) {
                                        isImporting = true
                                        importStatus = ""
                                        musicPlayerViewModel.importQQPlaylist(importUrl) { name, count ->
                                            isImporting = false
                                            if (name != null && count > 0) {
                                                importStatus = "导入成功：「$name」，共 $count 首歌曲"
                                            } else {
                                                importStatus = "导入失败，请检查链接是否正确"
                                            }
                                        }
                                    }
                                },
                                backdrop = backdrop,
                                tint = IanMusicTheme.extendedColors.accent,
                                isInteractive = !isImporting && importUrl.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    "导入",
                                    style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomPlaylistsList(
    playlists: List<com.example.ianmusic.data.local.PlaylistWithCover>,
    onCreateClick: () -> Unit,
    onImportClick: () -> Unit,
    onPlaylistClick: (com.example.ianmusic.data.local.PlaylistEntity) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = 12.dp + bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bounceClick { onCreateClick() }
                    .background(IanMusicTheme.extendedColors.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(IanMusicTheme.extendedColors.accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, tint = IanMusicTheme.extendedColors.accent, modifier = Modifier.size(32.dp))
                }
                Spacer(modifier = Modifier.width(16.dp))
                Text(text = stringResource(R.string.lib_new_playlist), style = IanMusicTypography.Headline, color = IanMusicTheme.extendedColors.textPrimary)
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bounceClick { onImportClick() }
                    .background(IanMusicTheme.extendedColors.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(androidx.compose.material.icons.Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(32.dp))
                }
                Spacer(modifier = Modifier.width(16.dp))
                Text(text = "导入 QQ 音乐歌单", style = IanMusicTypography.Headline, color = IanMusicTheme.extendedColors.textPrimary)
            }
        }

        items(playlists, key = { it.playlist.id }) { item ->
            val playlist = item.playlist
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bounceClick { onPlaylistClick(playlist) }
                    .background(Color.Transparent, RoundedCornerShape(16.dp))
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(IanMusicTheme.extendedColors.surfaceVariant)
                        .border(0.5.dp, Color.Gray.copy(alpha = 0.1f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.coverUrl.isNullOrEmpty()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.List,
                            contentDescription = null,
                            tint = IanMusicTheme.extendedColors.textSecondary,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        AsyncImage(
                            model = item.coverUrl,
                            contentDescription = "Cover",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val displayPlaylistName = when (playlist.name) {
                        "Recent" -> "最近播放"
                        "Favorite" -> "我喜欢"
                        else -> playlist.name
                    }
                    Text(text = displayPlaylistName, style = IanMusicTypography.Headline, color = IanMusicTheme.extendedColors.textPrimary)
                }
                LiquidIconButton(
                    onClick = { onDeletePlaylist(playlist.id) },
                    backdrop = LocalGlassBackdrop.current,
                    size = 36.dp
                ) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Outlined.Delete,
                        contentDescription = "Delete",
                        tint = IanMusicTheme.extendedColors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentSongsList(
    songs: List<PlaylistItem>,
    onSongClick: (PlaylistItem) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    if (songs.isEmpty()) {
        EmptyState(message = "还没有播放记录\n去发现好音乐吧")
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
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

@Composable
private fun FavoriteSongsList(
    songs: List<PlaylistItem>,
    onSongClick: (PlaylistItem) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    if (songs.isEmpty()) {
        EmptyState(message = "还没有喜欢的歌曲\n点击 ♡ 收藏吧")
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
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

@Composable
private fun EmptyState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = IanMusicTypography.Subheadline,
            color = IanMusicTheme.extendedColors.textTertiary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LibrarySongItem(
    item: PlaylistItem,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick { onClick() }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = item.albumUrl,
            contentDescription = null,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(0.5.dp, Color.Gray.copy(alpha = 0.2f), RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = IanMusicTypography.Subheadline,
                color = IanMusicTheme.extendedColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.artist,
                style = IanMusicTypography.Caption1,
                color = IanMusicTheme.extendedColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Apple Music 风格的胶囊分段控件
 * 选中项有圆角胶囊背景，带滑动动画
 */
@Composable
private fun AppleMusicSegmentedControl(
    tabs: List<String>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.6f))
            .padding(3.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val itemWidth = maxWidth / tabs.size

            // 滑动胶囊指示器
            val animatedOffset by animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.75f,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "segmentIndicatorOffset"
            )

            Box(
                modifier = Modifier
                    .width(itemWidth)
                    .fillMaxHeight()
                    .offset(x = animatedOffset)
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        IanMusicTheme.extendedColors.surfaceTertiary.copy(alpha = 0.9f)
                    )
            )

            // Tab 文字
            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEachIndexed { index, title ->
                    val selected = index == selectedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (selected) IanMusicTheme.extendedColors.textPrimary else IanMusicTheme.extendedColors.textSecondary,
                        animationSpec = androidx.compose.animation.core.tween(durationMillis = 200),
                        label = "segmentTextColor"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onTabSelected(index) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            style = IanMusicTypography.Caption1,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = textColor
                        )
                    }
                }
            }
        }
    }
}

