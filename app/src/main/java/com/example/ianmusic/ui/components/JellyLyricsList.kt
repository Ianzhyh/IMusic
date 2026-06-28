package com.example.ianmusic.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.example.ianmusic.R
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import com.example.ianmusic.network.LyricChar
import com.example.ianmusic.network.LyricLine
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography

/**
 * 逐字高亮歌词列表组件
 *
 * 实现卡拉OK式逐字高亮效果：
 * - 当前行根据 LyricChar 逐字时间信息，已播放部分用 accent 色，未播放部分用 textPrimary 色
 * - 无逐字信息时退化为整行高亮
 * - 非当前行根据距离递减透明度
 * - 自动滚动到当前行
 */
@Composable
fun JellyLyricsList(
    lyrics: List<LyricLine>,
    lyricsError: String? = null,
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
                text = stringResource(R.string.player_no_lyrics),
                style = IanMusicTypography.Title1,
                color = IanMusicTheme.extendedColors.textSecondary
            )
        }
        return
    }

    val listState = rememberLazyListState()
    val currentLineIndex = remember(lyrics, currentPositionMs) {
        if (lyrics.isEmpty()) 0 else {
            var low = 0
            var high = lyrics.size - 1
            var best = 0
            while (low <= high) {
                val mid = (low + high) / 2
                if (lyrics[mid].timeMs <= currentPositionMs) {
                    best = mid
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            best
        }
    }

    val density = LocalDensity.current
    val scrollOffsetPx = remember(density) {
        with(density) { 0.dp.roundToPx() }
    }

    // 延迟启用模糊效果，避免由于初次渲染和编译高斯模糊着色器导致的 AnimatedVisibility 进场卡顿
    var allowBlur by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(400) // 等待进场动画结束
        allowBlur = true
    }

    LaunchedEffect(currentLineIndex) {
        if (lyrics.isNotEmpty()) {
            listState.animateScrollToItem(index = currentLineIndex.coerceAtLeast(0), scrollOffset = scrollOffsetPx)
        }
    }

    val accentColor = Color.White
    val normalColor = Color.White.copy(alpha = 0.5f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, top = 60.dp, end = 24.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.Start
    ) {
        itemsIndexed(
            lyrics,
            key = { _, line -> line.timeMs }
        ) { index, line ->
            val isCurrentLine = index == currentLineIndex

            val targetAlpha = if (isCurrentLine) 1f else {
                val distance = kotlin.math.abs(index - currentLineIndex)
                (1f - distance * 0.15f).coerceIn(0.2f, 0.7f)
            }
            val animatedAlpha by animateFloatAsState(targetValue = targetAlpha, animationSpec = tween(400), label = "alpha")

            val targetBlur = if (isCurrentLine) 0.dp else {
                val distance = kotlin.math.abs(index - currentLineIndex)
                when (distance) {
                    1 -> 0.8.dp
                    2 -> 1.8.dp
                    3 -> 3.dp
                    4 -> 4.5.dp
                    else -> 6.dp
                }
            }
            // 只有当 allowBlur 激活时，才输出模糊半径，保证进场动画绝对丝滑
            val animatedBlur by animateDpAsState(targetValue = if (allowBlur) targetBlur else 0.dp, animationSpec = tween(400), label = "blur")

            val targetFontSize = if (isCurrentLine) 28f else 22f
            val animatedFontSize by animateFloatAsState(targetValue = targetFontSize, animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow), label = "fontSize")

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isCurrentLine) animatedAlpha else animatedAlpha * 0.8f)
                    .graphicsLayer {
                        clip = false
                    }
                    .then(
                        if (animatedBlur > 0.dp) Modifier.blur(animatedBlur, edgeTreatment = androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded)
                        else Modifier
                    )
                    .padding(vertical = 16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isCurrentLine) {
                        val nextLineTimeMs = lyrics.getOrNull(index + 1)?.timeMs ?: (line.timeMs + 5000L)
                        CurrentLyricLine(
                            line = line,
                            nextLineTimeMs = nextLineTimeMs,
                            currentPositionMs = currentPositionMs,
                            accentColor = accentColor,
                            normalColor = normalColor,
                            fontSize = animatedFontSize.sp,
                            onSeekTo = onSeekTo
                        )
                    } else {
                        val targetColor = Color.White.copy(alpha = 0.5f)
                        val animatedColor by animateColorAsState(targetValue = targetColor, animationSpec = tween(400), label = "color")

                        Text(
                            text = line.text,
                            style = IanMusicTypography.Title2.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = animatedFontSize.sp
                            ),
                            color = animatedColor,
                            textAlign = TextAlign.Start
                        )
                    }

                    if (line.trans != null && showTranslation) {
                        Text(
                            text = line.trans,
                            style = IanMusicTypography.Subheadline.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = Color.White.copy(alpha = if (isCurrentLine) 0.7f else 0.4f),
                            textAlign = TextAlign.Start
                        )
                    }
                }
            }
        }
    }
}

/**
 * 当前行歌词渲染 - 支持逐字高亮
 *
 * 根据 LyricChar 时间信息，将每个字分为已播放（accent色）和未播放（normal色）两部分。
 * 如果某个字正在播放中，则按比例拆分为已播放和未播放两个 SpanStyle。
 * 无逐字信息时退化为整行 accent 色。
 */
@Composable
private fun CurrentLyricLine(
    line: LyricLine,
    nextLineTimeMs: Long,
    currentPositionMs: Long,
    accentColor: Color,
    normalColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    onSeekTo: (Long) -> Unit
) {
    val chars = line.chars
    val textStyle = IanMusicTypography.Title1.copy(
        fontWeight = FontWeight.ExtraBold,
        fontSize = fontSize
    )

    if (chars.isNullOrEmpty()) {
        val fillFractionTarget = when {
            currentPositionMs >= nextLineTimeMs -> 1f
            currentPositionMs <= line.timeMs -> 0f
            else -> (currentPositionMs - line.timeMs).toFloat() / (nextLineTimeMs - line.timeMs).coerceAtLeast(1).toFloat()
        }
        val fillFraction by androidx.compose.animation.core.animateFloatAsState(
            targetValue = fillFractionTarget,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 500, easing = androidx.compose.animation.core.LinearEasing),
            label = "fillFraction"
        )
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .clickable { onSeekTo(line.timeMs) }
                .fillMaxWidth()
        ) {
            Text(
                text = line.text,
                style = textStyle,
                color = normalColor,
                textAlign = TextAlign.Start
            )
            Text(
                text = line.text,
                style = textStyle,
                color = accentColor,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .drawWithContent {
                        clipRect(right = size.width * fillFraction) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )
        }
    } else {
        FlowRow(
            modifier = Modifier
                .clickable { onSeekTo(line.timeMs) }
                .fillMaxWidth()
        ) {
            for (lyricChar in chars) {
                val charEnd = lyricChar.startMs + lyricChar.durationMs
                val charProgressTarget = when {
                    currentPositionMs >= charEnd -> 1f
                    currentPositionMs <= lyricChar.startMs -> 0f
                    else -> (currentPositionMs - lyricChar.startMs).toFloat() / lyricChar.durationMs.coerceAtLeast(1).toFloat()
                }
                val charProgress by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = charProgressTarget,
                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 200, easing = androidx.compose.animation.core.LinearEasing),
                    label = "charProgress"
                )

                Box(contentAlignment = Alignment.CenterStart) {
                    Text(
                        text = lyricChar.text,
                        style = textStyle,
                        color = normalColor,
                        textAlign = TextAlign.Start
                    )
                    Text(
                        text = lyricChar.text,
                        style = textStyle,
                        color = accentColor,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.drawWithContent {
                            clipRect(right = size.width * charProgress) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    )
                }
            }
        }
    }
}
