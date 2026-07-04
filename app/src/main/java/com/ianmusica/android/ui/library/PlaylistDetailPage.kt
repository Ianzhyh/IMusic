package com.ianmusica.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.ianmusica.android.ui.components.LiquidIconButton
import com.ianmusica.android.ui.components.bounceClick
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

@Composable
fun PlaylistDetailPage(
    playlistId: Long,
    playlistName: String,
    libraryViewModel: LibraryViewModel,
    onSongClick: (PlaylistItem) -> Unit,
    onPlayAll: (List<PlaylistItem>, Int) -> Unit,
    onBack: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    var songsFlow by remember { mutableStateOf<Flow<List<PlaylistItem>>>(emptyFlow()) }

    LaunchedEffect(playlistId) {
        songsFlow = libraryViewModel.getSongsInPlaylistFlow(playlistId)
    }

    val songs by songsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    // 从歌曲列表中找到第一个有封面的歌曲
    val coverUrl = songs.map { it.albumUrl }.firstOrNull { it.isNotBlank() }
    val isDark = isSystemInDarkTheme()
    val textColor = MaterialTheme.colorScheme.onBackground

    val displayPlaylistName = when (playlistName) {
        "Favorites" -> "本地喜欢"
        "Recent" -> "最近播放"
        else -> playlistName
    }

    val backdrop = rememberLayerBackdrop()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 背景层 - 录制封面图到 backdrop
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).layerBackdrop(backdrop)) {
            // 全屏模糊背景（和播放器一致的效果）
            if (!coverUrl.isNullOrBlank()) {
                val colorMatrix = remember { androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(1.5f) } }
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(radius = 100.dp, edgeTreatment = androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded)
                        .graphicsLayer {
                            alpha = 1.0f
                            scaleX = 1.5f
                            scaleY = 1.5f
                        },
                    contentScale = ContentScale.Crop,
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(colorMatrix)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isDark) Color.Black.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.7f))
                )
            }
        }

        // content - provide backdrop to children
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        // 顶部返回栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidIconButton(
                onClick = onBack,
                backdrop = LocalGlassBackdrop.current,
                size = 40.dp
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = textColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // 可滚动内容
        if (songs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "歌单还是空的\n快去添加歌曲吧",
                    style = IanMusicTypography.Subheadline,
                    color = textColor.copy(alpha = 0.5f),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = bottomPadding
                ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    // 为顶部栏留出空间
                    Spacer(modifier = Modifier.height(100.dp))

                    // 封面图
                    if (!coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .size(240.dp)
                                .shadow(32.dp, RoundedCornerShape(16.dp), spotColor = Color.Black.copy(alpha = 0.4f))
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(240.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(IanMusicTheme.extendedColors.surfaceSecondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MusicNote,
                                contentDescription = null,
                                tint = IanMusicTheme.extendedColors.textTertiary,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // 歌单名
                    Text(
                        text = displayPlaylistName,
                        style = IanMusicTypography.Title1.copy(fontWeight = FontWeight.Bold, fontSize = 24.sp),
                        color = textColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "共 ${songs.size} 首歌曲",
                        style = IanMusicTypography.Caption1,
                        color = textColor.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))

                    // 播放按钮行
                    Row(
                        modifier = Modifier.padding(horizontal = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 随机播放
                        LiquidIconButton(
                            onClick = {
                                val shuffled = songs.shuffled()
                                onPlayAll(shuffled, 0)
                            },
                            backdrop = LocalGlassBackdrop.current,
                            surfaceColor = Color.White.copy(0.3f),
                            size = 56.dp
                        ) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                null,
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        // 全部播放
                        com.ianmusica.android.ui.components.LiquidButton(
                            onClick = { onPlayAll(songs, 0) },
                            backdrop = com.ianmusica.android.ui.components.LocalGlassBackdrop.current,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                            tint = IanMusicTheme.extendedColors.accent
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "全部播放",
                                style = IanMusicTypography.Headline.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(32.dp))
                }

                // 歌曲列表
                items(songs, key = { it.songmid }) { song ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bounceClick {
                                onPlayAll(songs, songs.indexOf(song))
                            }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = song.albumUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                style = IanMusicTypography.Subheadline,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = song.artist,
                                style = IanMusicTypography.Caption1,
                                color = textColor.copy(alpha = 0.6f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        } // CompositionLocalProvider
    }
}
