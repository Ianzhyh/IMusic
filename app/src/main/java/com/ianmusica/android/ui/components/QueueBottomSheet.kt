package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    queue: List<PlaylistItem>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onPlayNext: (Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val listState = rememberLazyListState()

    LaunchedEffect(currentIndex) {
        if (currentIndex in queue.indices) {
            listState.animateScrollToItem(currentIndex)
        }
    }

    val primaryTextColor = IanMusicTheme.extendedColors.textPrimary
    val secondaryTextColor = IanMusicTheme.extendedColors.textSecondary
    val isLightTheme = primaryTextColor.luminance() < 0.5f
    val sheetBgColor = IanMusicTheme.extendedColors.glassBgHeavy.copy(alpha = 0.85f)
    val dragHandleColor = if (isLightTheme) Color.Black.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.3f)
    val (recordLuminance, luminanceState) = rememberAdaptiveLuminance()
    val contentBackdrop = rememberLayerBackdrop()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // 玻璃背景层:采样 contentBackdrop(内容层),应用 adaptive luminance colorControls
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBackdrop(
                        backdrop = contentBackdrop,
                        shape = { RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) },
                        effects = {
                            val params = adaptiveLuminanceParams(luminanceState.value, 8f.dp.toPx())
                            colorControls(brightness = params.brightness, contrast = params.contrast, saturation = 1.5f)
                            if (!isLightTheme) vibrancy()
                            blur(params.blurPx)
                            lens(24f.dp.toPx(), 24f.dp.toPx())
                        },
                        onDrawBackdrop = { drawBackdrop ->
                            drawBackdrop()
                            recordLuminance(IntSize(size.width.toInt(), size.height.toInt())) { drawBackdrop() }
                        },
                        onDrawSurface = { drawRect(sheetBgColor) }
                    )
            )

            // 内容层:被 contentBackdrop 录制
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .layerBackdrop(contentBackdrop)
                    .navigationBarsPadding()
            ) {
                // Drag handle moved inside content
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(dragHandleColor)
                    )
                }

                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(
                    text = "待播清单",
                    style = IanMusicTypography.Title2,
                    fontWeight = FontWeight.Bold,
                    color = primaryTextColor,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(
                        queue,
                        key = { _, item -> item.songmid }
                    ) { index, item ->
                        val isPlaying = index == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isPlaying) primaryTextColor.copy(alpha = 0.08f) else Color.Transparent)
                                .clickable {
                                    onPlayNext(index)
                                    onDismiss()
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = item.albumUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = IanMusicTypography.Body,
                                    color = if (isPlaying) IanMusicTheme.extendedColors.accent else primaryTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(
                                    text = item.artist,
                                    style = IanMusicTypography.Caption1,
                                    color = secondaryTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                }
            }
        }
    }
}
