package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.R
import com.ianmusica.android.domain.LyricChar
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import kotlinx.coroutines.launch

private const val LAST_LINE_DISPLAY_DURATION_MS = 5000L
private const val ACTIVE_SCALE = 1.25f
private const val WAVE_ROW_DELAY_MS = 40L
private const val WAVE_ROW_COUNT = 9
private val WAVE_AMPLITUDES_DP = floatArrayOf(24f, 19f, 15f, 11f, 8f, 5f, 3f, 2f, 1f)

@Composable
fun JellyLyricsList(
    lyrics: List<LyricLine>,
    lyricsError: String? = null,
    isLoading: Boolean = false,
    currentPositionMs: Long,
    onSeekTo: (Long) -> Unit,
    showTranslation: Boolean = true,
    bottomPadding: androidx.compose.ui.unit.Dp = 200.dp,
    modifier: Modifier = Modifier
) {
    if (lyricsError != null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = lyricsError,
                style = IanMusicTypography.Footnote,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(32.dp)
            )
        }
        return
    }

    if (lyrics.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isLoading) stringResource(R.string.player_lyrics_loading)
                       else stringResource(R.string.player_no_lyrics),
                style = IanMusicTypography.Title1,
                color = IanMusicTheme.extendedColors.textSecondary
            )
        }
        return
    }

    // Capture position in a state to avoid recomposing the entire list on every frame
    val positionState = rememberUpdatedState(currentPositionMs)

    val listState = rememberLazyListState()
    
    // Only recompute current line index when lyrics change or position crosses a boundary
    val currentLineIndex by remember(lyrics) {
        derivedStateOf {
            if (lyrics.isEmpty()) 0 else {
                val pos = positionState.value
                var low = 0; var high = lyrics.size - 1; var best = 0
                while (low <= high) {
                    val mid = (low + high) / 2
                    if (lyrics[mid].timeMs <= pos) { best = mid; low = mid + 1 }
                    else high = mid - 1
                }
                best
            }
        }
    }

    LaunchedEffect(currentLineIndex) {
        if (lyrics.isNotEmpty()) {
            listState.animateScrollToItem(index = currentLineIndex.coerceAtLeast(0), scrollOffset = 0)
        }
    }

    val waveAnimatables = remember { List(WAVE_ROW_COUNT) { Animatable(0f) } }

    LaunchedEffect(currentLineIndex) {
        waveAnimatables.forEachIndexed { i, anim ->
            launch {
                kotlinx.coroutines.delay(i * WAVE_ROW_DELAY_MS)
                anim.snapTo(1f)
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        // Smoother, less Q-bounce for a more premium liquid feel
                        dampingRatio = (0.7f + i * 0.02f).coerceAtMost(0.95f),
                        stiffness    = (280f - i * 15f).coerceAtLeast(100f)
                    )
                )
            }
        }
    }

    val accentColor = Color.White
    val normalColor = Color.White.copy(alpha = 0.5f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, top = 40.dp, end = 24.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        itemsIndexed(lyrics, key = { _, line -> line.timeMs }) { index, line ->
            LyricItem(
                index = index,
                line = line,
                currentLineIndex = currentLineIndex,
                positionState = positionState,
                waveAnimatables = waveAnimatables,
                accentColor = accentColor,
                normalColor = normalColor,
                showTranslation = showTranslation,
                onSeekTo = onSeekTo,
                lyrics = lyrics
            )
        }
    }
}

@Composable
private fun LyricItem(
    index: Int,
    line: LyricLine,
    currentLineIndex: Int,
    positionState: State<Long>,
    waveAnimatables: List<Animatable<Float, AnimationVector1D>>,
    accentColor: Color,
    normalColor: Color,
    showTranslation: Boolean,
    onSeekTo: (Long) -> Unit,
    lyrics: List<LyricLine>
) {
    val isCurrentLine = index == currentLineIndex
    val signedDistance = index - currentLineIndex
    val density = LocalDensity.current

    val targetAlpha = if (isCurrentLine) 1f else {
        when (kotlin.math.abs(signedDistance)) {
            1    -> 0.50f
            2    -> 0.28f
            3    -> 0.13f
            else -> 0.05f
        }
    }
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 300),
        label = "alpha_$index"
    )

    val targetScale = if (isCurrentLine) ACTIVE_SCALE else 1f
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 300f),
        label = "scale_$index"
    )

    val targetShiftDp = when {
        signedDistance < 0 -> (signedDistance.coerceIn(-3, -1) * 8).toFloat()
        signedDistance > 0 -> (signedDistance.coerceIn( 1,  4) *  8).toFloat()
        else -> 0f
    }
    val animatedShiftDp by animateFloatAsState(
        targetValue = targetShiftDp,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 280f),
        label = "shift_$index"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .graphicsLayer {
                clip  = false
                alpha = animatedAlpha

                val waveDisplacement = when {
                    signedDistance in 1..WAVE_ROW_COUNT -> {
                        val bucket = signedDistance - 1
                        waveAnimatables[bucket].value * WAVE_AMPLITUDES_DP[bucket]
                    }
                    signedDistance in -WAVE_ROW_COUNT..-1 -> {
                        val bucket = (-signedDistance - 1).coerceAtMost(WAVE_ROW_COUNT - 1)
                        -waveAnimatables[bucket].value * WAVE_AMPLITUDES_DP[bucket] * 0.25f
                    }
                    else -> 0f
                }
                translationY = with(density) { (animatedShiftDp + waveDisplacement).dp.toPx() }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(if (isCurrentLine) 1f / ACTIVE_SCALE else 1f)
                .graphicsLayer {
                    clip             = false
                    scaleX           = animatedScale
                    scaleY           = animatedScale
                    transformOrigin  = TransformOrigin(0f, 0.5f)
                }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isCurrentLine) {
                    val nextLineTimeMs = lyrics.getOrNull(index + 1)?.timeMs
                        ?: (line.timeMs + LAST_LINE_DISPLAY_DURATION_MS)
                    CurrentLyricLine(
                        line             = line,
                        nextLineTimeMs   = nextLineTimeMs,
                        positionState    = positionState,
                        accentColor      = accentColor,
                        normalColor      = normalColor,
                        fontSize         = 20.sp,
                        onSeekTo         = onSeekTo
                    )
                } else {
                    Text(
                        text  = line.text,
                        style = IanMusicTypography.Title2.copy(
                            fontWeight  = FontWeight.Bold,
                            fontSize    = 20.sp,
                            textMotion  = TextMotion.Animated
                        ),
                        color     = Color.White,
                        textAlign = TextAlign.Start
                    )
                }

                if (line.trans != null && showTranslation) {
                    Text(
                        text  = line.trans,
                        style = IanMusicTypography.Subheadline.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize   = 13.sp
                        ),
                        color     = Color.White.copy(alpha = if (isCurrentLine) 0.65f else 0.35f),
                        textAlign = TextAlign.Start
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CurrentLyricLine(
    line: LyricLine,
    nextLineTimeMs: Long,
    positionState: State<Long>,
    accentColor: Color,
    normalColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    onSeekTo: (Long) -> Unit
) {
    val chars = line.chars
    val textStyle = IanMusicTypography.Title1.copy(
        fontWeight = FontWeight.ExtraBold,
        fontSize   = fontSize,
        textMotion = TextMotion.Animated
    )

    if (chars.isNullOrEmpty()) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.clickable { onSeekTo(line.timeMs) }.fillMaxWidth()
        ) {
            Text(text = line.text, style = textStyle, color = normalColor, textAlign = TextAlign.Start)
            Text(
                text = line.text, style = textStyle, color = accentColor, textAlign = TextAlign.Start,
                modifier = Modifier.drawWithContent {
                    val currentPos = positionState.value
                    val fillFraction = when {
                        currentPos >= nextLineTimeMs -> 1f
                        currentPos <= line.timeMs    -> 0f
                        else -> (currentPos - line.timeMs).toFloat() /
                                (nextLineTimeMs - line.timeMs).coerceAtLeast(1).toFloat()
                    }
                    clipRect(
                        top = -100f,
                        bottom = size.height + 100f,
                        right = size.width * fillFraction
                    ) { this@drawWithContent.drawContent() }
                }
            )
        }
    } else {
        FlowRow(
            modifier = Modifier.clickable { onSeekTo(line.timeMs) }.fillMaxWidth()
        ) {
            for (lyricChar in chars) {
                val charEnd = lyricChar.startMs + lyricChar.durationMs
                Box(contentAlignment = Alignment.CenterStart) {
                    Text(text = lyricChar.text, style = textStyle, color = normalColor)
                    Text(
                        text = lyricChar.text, style = textStyle, color = accentColor,
                        modifier = Modifier.drawWithContent {
                            val currentPos = positionState.value
                            val charProgress = when {
                                currentPos >= charEnd               -> 1f
                                currentPos <= lyricChar.startMs     -> 0f
                                else -> (currentPos - lyricChar.startMs).toFloat() /
                                        lyricChar.durationMs.coerceAtLeast(1).toFloat()
                            }
                            clipRect(
                                top = -100f,
                                bottom = size.height + 100f,
                                right = size.width * charProgress
                            ) { this@drawWithContent.drawContent() }
                        }
                    )
                }
            }
        }
    }
}
