package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.playback.RepeatMode
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.ui.components.bounceClick
import com.ianmusica.android.utils.TimeUtils.formatIntervalMs

@Composable
fun PlayerControls(
    uiState: PlaybackUiState,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit = {},
    onToggleRepeat: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Shuffle
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .bounceClick { onToggleShuffle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (uiState.shuffleMode) Color.White else Color.White.copy(alpha = 0.6f)
            )
        }
        // Skip Previous — Transparent
        LiquidIconButton(
            onClick = onSkipPrevious,
            backdrop = null,
            size = 64.dp
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = Color.White
            )
        }
        // Play/Pause — Surface
        LiquidIconButton(
            onClick = onPlayPause,
            backdrop = LocalGlassBackdrop.current,
            surfaceColor = Color.White.copy(alpha = 0.3f),
            size = 88.dp
        ) {
            if (uiState.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    strokeWidth = 3.dp,
                    color = Color.White
                )
            } else {
                AnimatedContent(
                    targetState = uiState.isPlaying,
                    transitionSpec = {
                        (scaleIn(tween(200)) + fadeIn(tween(200))).togetherWith(scaleOut(tween(200)) + fadeOut(tween(200)))
                    },
                    label = "PlayPauseMorph"
                ) { isPlaying ->
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(52.dp),
                        tint = Color.White
                    )
                }
            }
        }
        // Skip Next — Transparent
        LiquidIconButton(
            onClick = onSkipNext,
            backdrop = null,
            size = 64.dp
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = Color.White
            )
        }
        // Repeat — Transparent, RoundedCornerShape(8.dp)
        LiquidIconButton(
            onClick = onToggleRepeat,
            backdrop = null,
            shape = RoundedCornerShape(8.dp),
            size = 48.dp
        ) {
            Icon(
                imageVector = when (uiState.repeatMode) {
                    RepeatMode.ONE -> Icons.Rounded.RepeatOne
                    else -> Icons.Rounded.Repeat
                },
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (uiState.repeatMode != RepeatMode.OFF) Color.White else Color.White.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun ProgressSection(
    uiState: PlaybackUiState,
    currentPositionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var sliderPosition by remember { mutableStateOf<Long?>(null) }
    val currentPos = sliderPosition ?: currentPositionMs

    // Using remember updated state for duration fallback
    val duration = if (uiState.durationMs > 0) uiState.durationMs else 1L

    val progress = if (uiState.durationMs > 0) {
        (currentPos.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(modifier = modifier.fillMaxWidth()) {
        IanMusicSlider(
            value = progress,
            onValueChange = { fraction ->
                sliderPosition = (fraction * duration).toLong()
            },
            onValueChangeFinished = {
                sliderPosition?.let { pos ->
                    onSeek(pos)
                }
                sliderPosition = null
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = uiState.durationMs > 0, // Enabled only if we have a valid duration
            trackHeight = 6.dp,
            thumbRadius = 0.dp,
            activeColor = Color.White,
            inactiveColor = Color.White.copy(alpha = 0.2f),
            thumbColor = Color.Transparent
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp), // Reverted back to 4.dp because custom slider aligns perfectly without internal padding
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatIntervalMs(currentPos),
                style = IanMusicTypography.Caption2,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = uiState.audioQualityLabel,
                    style = IanMusicTypography.Caption2.copy(fontSize = 8.sp),
                    color = Color.White.copy(alpha = 0.7f)
                )
            }

            Text(
                text = if (uiState.durationMs > 0) "-${formatIntervalMs(uiState.durationMs - currentPos)}" else "0:00",
                style = IanMusicTypography.Caption2,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 11.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
