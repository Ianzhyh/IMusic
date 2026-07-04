package com.ianmusica.android.ui.components


import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.luminance
import com.ianmusica.android.theme.IanMusicTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.domain.Song
import com.ianmusica.android.theme.IanMusicTypography

import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy

@Composable
fun PlaylistDetailTemplate(
    title: String,
    subtitle: String,
    coverUrl: String?,
    songs: List<Song>,
    isLoading: Boolean,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onAddAllToPlaylist: () -> Unit,
    onSongClick: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(bottom = 120.dp),
    modifier: Modifier = Modifier
) {
    val firstAlbumUrl = coverUrl ?: songs.firstOrNull()?.albumUrl
    val backdrop = rememberLayerBackdrop()
    val glassConfig = rememberGlassRenderConfig()
    val isThemeDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val textColor = MaterialTheme.colorScheme.onBackground
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Background layer - RECORD cover image to backdrop
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            if (firstAlbumUrl != null) {
                AsyncImage(
                    model = firstAlbumUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(radius = 24.dp, edgeTreatment = androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded),
                    contentScale = ContentScale.Crop
                )
                // Overlay for Contrast based on Theme
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isThemeDark) Color.Black.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.85f))
                )
            }
        }

        // Content - provide backdrop to children
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        // Header Bar (LiquidIconButton samples backdrop via LocalGlassBackdrop)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .zIndex(1f),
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

        // Scrollable Content
        Box(modifier = Modifier.fillMaxSize()) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = IanMusicTheme.extendedColors.accent
                )
            } else if (errorMessage != null) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = errorMessage,
                        style = IanMusicTypography.Body,
                        color = textColor.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                    if (onRetry != null) {
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IanMusicTheme.extendedColors.accent
                            )
                        ) {
                            Text("重试")
                        }
                    }
                }
            } else if (songs.isEmpty()) {
                Text(
                    text = "暂无歌曲",
                    style = IanMusicTypography.Body,
                    color = textColor.copy(alpha = 0.5f),
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    item {
                        // Top padding to account for the transparent top bar & status bar
                        Spacer(modifier = Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                        Spacer(modifier = Modifier.height(64.dp))

                        // Centered Square Cover
                        AsyncImage(
                            model = firstAlbumUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .size(240.dp)
                                .shadow(32.dp, RoundedCornerShape(16.dp), spotColor = Color.Black.copy(alpha=0.4f))
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        // Title & Subtitle
                        Text(
                            text = title,
                            style = IanMusicTypography.Title1.copy(fontWeight = FontWeight.Bold, fontSize = 24.sp),
                            color = textColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = subtitle,
                            style = IanMusicTypography.Headline,
                            color = textColor.copy(alpha = 0.8f),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "共 ${songs.size} 首歌",
                            style = IanMusicTypography.Caption1,
                            color = textColor.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        
                        // Action Buttons Row
                        Row(
                            modifier = Modifier.padding(horizontal = 32.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Shuffle
                            LiquidIconButton(
                                onClick = { onShuffleAll() },
                                backdrop = LocalGlassBackdrop.current,
                                surfaceColor = IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.5f),
                                size = 56.dp
                            ) {
                                Icon(
                                    Icons.Rounded.Shuffle,
                                    null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            // Play
                            com.ianmusica.android.ui.components.LiquidButton(
                                onClick = { onPlayAll() },
                                backdrop = com.ianmusica.android.ui.components.LocalGlassBackdrop.current,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp),
                                tint = IanMusicTheme.extendedColors.accent
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = IanMusicTheme.extendedColors.textPrimary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Play", style = IanMusicTypography.Headline.copy(fontWeight = FontWeight.Bold), color = IanMusicTheme.extendedColors.textPrimary)
                            }

                            // Add
                            LiquidIconButton(
                                onClick = { onAddAllToPlaylist() },
                                backdrop = LocalGlassBackdrop.current,
                                surfaceColor = IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.5f),
                                size = 56.dp
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(32.dp))
                    }

                    // Song List
                    itemsIndexed(
                        songs,
                        key = { _, song -> song.id }
                    ) { index, song ->
                        SongListItem(
                            song = song,
                            index = index,
                            staggerIndex = index,
                            onClick = { onSongClick(song) },
                            onAddToPlaylistClick = { onAddToPlaylist(song) },
                            titleColor = textColor,
                            subtitleColor = textColor.copy(alpha = 0.6f),
                            indexColor = textColor.copy(alpha = 0.4f),
                            trailingIconColor = textColor.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
        } // CompositionLocalProvider
    }
}
