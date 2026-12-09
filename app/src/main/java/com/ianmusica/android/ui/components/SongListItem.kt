package com.ianmusica.android.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanSmallArtworkLoadingSize
import com.ianmusica.android.domain.Song
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

/**
 * 统一歌曲列表行（对照 MeiloX `DetailTrackRow` / `HomeSongListRow`）：
 * 48dp 连续圆角封面 + 0.5dp 发丝边框、清晰双行排版、0.5dp 缩进底分割线，
 * 以及点击原地展开液态玻璃上下文菜单的 `...`（[SongMoreMenuButton]）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongListItem(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    @Suppress("UNUSED_PARAMETER") staggerIndex: Int = 0,
    onLongClick: (() -> Unit)? = null,
    onAddToPlaylistClick: (() -> Unit)? = null,
    onArtistClick: (() -> Unit)? = null,
    onRemoveClick: (() -> Unit)? = null,
    showMoreMenu: Boolean = true,
    titleColor: Color = LocalGlassColors.current.content,
    subtitleColor: Color = LocalGlassColors.current.secondaryContent,
    indexColor: Color = LocalGlassColors.current.secondaryContent,
    trailingIconColor: Color = LocalGlassColors.current.secondaryContent,
    showDivider: Boolean = true,
    showArtwork: Boolean = true,
    isPlaying: Boolean = false,
) {
    val colors = LocalGlassColors.current
    val artworkSize = 48.dp
    val artworkShape = remember { ContinuousRoundedRectangle(6.dp) }
    val rowInteractionSource = remember { MutableInteractionSource() }
    val rowPressed by rowInteractionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (rowPressed) 0.984f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "SongRowPressScale",
    )
    val dividerInset = if (showArtwork) {
        (if (index != null) 42.dp else 0.dp) + artworkSize + 12.dp + 16.dp
    } else {
        (if (index != null) 42.dp else 0.dp) + 12.dp + 16.dp
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .graphicsLayer {
                    val s = pressScaleState.value
                    scaleX = s
                    scaleY = s
                }
                .combinedClickable(
                    interactionSource = rowInteractionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (index != null) {
                Text(
                    text = "${index + 1}",
                    fontSize = 15.sp,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isPlaying) colors.accent else indexColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.widthIn(min = 34.dp),
                )
                Spacer(Modifier.width(8.dp))
            }

            if (showArtwork) {
                Box(
                    modifier = Modifier
                        .size(artworkSize)
                        .clip(artworkShape)
                        .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .homeArtworkBorder(artworkShape),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        symbol = SfSymbol.MusicNote,
                        contentDescription = null,
                        tint = colors.secondaryContent.copy(alpha = 0.45f),
                        size = 20.dp,
                    )
                    if (song.albumUrl.isNotBlank()) {
                        IanAsyncImage(
                            loadingSize = IanSmallArtworkLoadingSize,
                            model = song.albumUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isPlaying) colors.accent else titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = if (onArtistClick != null) colors.accent else subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (onArtistClick != null) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            role = Role.Button,
                            onClick = onArtistClick,
                        )
                    } else {
                        Modifier
                    },
                )
            }

            if (showMoreMenu) {
                Spacer(Modifier.width(4.dp))
                SongMoreMenuButton(
                    song = song,
                    tint = trailingIconColor,
                    onPlayNow = onClick,
                    onAddToPlaylistClick = onAddToPlaylistClick,
                    onArtistClick = onArtistClick,
                    onRemoveClick = onRemoveClick,
                )
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = dividerInset, end = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}
