package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import com.kyant.capsule.ContinuousRoundedRectangle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.R
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.playback.RepeatMode
import com.ianmusica.android.utils.TimeUtils.formatIntervalMs
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * 全屏播放器主控区（对照 Apple Music / MeiloX）：
 * 纯净 SF Symbols 控件 + 物理弹簧按压缩放 + 轻量激活圆底。
 */
@Composable
fun PlayerControls(
    uiState: PlaybackUiState,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit = {},
    onToggleRepeat: () -> Unit = {},
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val modeButtonSize = if (compact) 36.dp else 44.dp
    val modeIconSize = if (compact) 17.dp else 20.dp
    val skipButtonSize = if (compact) 44.dp else 56.dp
    val skipIconSize = if (compact) 23.dp else 30.dp
    val playButtonSize = if (compact) 58.dp else 76.dp
    val playIconSize = if (compact) 34.dp else 44.dp
    val bufferIndicatorSize = if (compact) 26.dp else 32.dp

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Shuffle
        PlayerModeToggleButton(
            systemName = "shuffle",
            contentDescription = stringResource(R.string.action_shuffle),
            active = uiState.shuffleMode,
            buttonSize = modeButtonSize,
            iconSize = modeIconSize,
            onClick = onToggleShuffle,
        )

        // Skip Previous
        PlayerTransportButton(
            onClick = onSkipPrevious,
            size = skipButtonSize,
            contentDescription = stringResource(R.string.player_previous),
        ) {
            SfIcon(
                systemName = "backward.fill",
                contentDescription = null,
                tint = Color.White,
                size = skipIconSize,
            )
        }

        // Play / Pause（纯净悬浮图标，静态无灰底圆，仅按压时轻反馈）
        PlayerTransportButton(
            onClick = onPlayPause,
            size = playButtonSize,
            highlightCircle = false,
            contentDescription = stringResource(
                if (uiState.isPlaying) R.string.player_pause else R.string.player_play,
            ),
        ) {
            AnimatedContent(
                targetState = uiState.isBuffering to uiState.isPlaying,
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    ((scaleIn(spring(dampingRatio = 0.72f, stiffness = 560f), initialScale = 0.78f) + fadeIn(tween(120)))
                        .togetherWith(scaleOut(tween(90), targetScale = 0.78f) + fadeOut(tween(90))))
                        .using(SizeTransform(clip = false))
                },
                label = "PlayPauseMorph",
            ) { (buffering, playing) ->
                if (buffering) {
                    IanProgressIndicator(
                        color = Color.White,
                        size = bufferIndicatorSize,
                    )
                } else {
                    SfIcon(
                        systemName = if (playing) "pause.fill" else "play.fill",
                        contentDescription = null,
                        tint = Color.White,
                        size = playIconSize,
                        modifier = Modifier.offset(x = if (playing) 0.dp else 2.dp),
                    )
                }
            }
        }

        // Skip Next
        PlayerTransportButton(
            onClick = onSkipNext,
            size = skipButtonSize,
            contentDescription = stringResource(R.string.player_next),
        ) {
            SfIcon(
                systemName = "forward.fill",
                contentDescription = null,
                tint = Color.White,
                size = skipIconSize,
            )
        }

        // Repeat
        PlayerModeToggleButton(
            systemName = if (uiState.repeatMode == RepeatMode.ONE) "repeat.1" else "repeat",
            contentDescription = null,
            active = uiState.repeatMode != RepeatMode.OFF,
            buttonSize = modeButtonSize,
            iconSize = modeIconSize,
            onClick = onToggleRepeat,
        )
    }
}

@Composable
private fun PlayerTransportButton(
    onClick: () -> Unit,
    size: Dp,
    contentDescription: String?,
    highlightCircle: Boolean = false,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "PlayerTransportScale",
    )
    val bgAlphaState = animateFloatAsState(
        targetValue = when {
            pressed -> 0.24f
            highlightCircle -> 0.14f
            else -> 0f
        },
        animationSpec = tween(140),
        label = "PlayerTransportBg",
    )

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .drawBehind {
                val a = bgAlphaState.value
                if (a > 0.001f) drawRect(Color.White.copy(alpha = a))
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun PlayerModeToggleButton(
    systemName: String,
    contentDescription: String?,
    active: Boolean,
    buttonSize: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "PlayerModeScale",
    )
    val bgColorState = animateColorAsState(
        targetValue = if (pressed) Color.White.copy(alpha = 0.14f) else Color.Transparent,
        animationSpec = tween(140),
        label = "PlayerModeBg",
    )
    val tint by animateColorAsState(
        targetValue = if (active) Color.White else Color.White.copy(alpha = 0.46f),
        animationSpec = tween(180),
        label = "PlayerModeTint",
    )
    val dotAlphaState = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(180),
        label = "PlayerModeDotAlpha",
    )

    Box(
        modifier = Modifier
            .size(buttonSize)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .drawBehind {
                val c = bgColorState.value
                if (c.alpha > 0.001f) drawRect(c)
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = contentDescription,
            tint = tint,
            size = iconSize,
            weight = FontWeight.Medium,
        )
        // 激活态仅以精致纯白微圆点提示，摒弃灰底方块，保持画面通透纯净
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 3.dp)
                .size(4.dp)
                .graphicsLayer { alpha = dotAlphaState.value }
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/**
 * Apple Music 风格弹簧展开进度条（移植自 MeiloX `AppleMusicProgressSlider.kt`）：
 * - 静态 7dp 精致胶囊轨；按住或拖动时以弹簧展开至 12dp + 轻微横向放大 + 亮度提升；
 * - 无拇指设计，激活段在单次胶囊裁切内平口结束；
 * - 位置读取收敛在此组件内，不连累父层每帧重组。
 */
@Composable
fun ProgressSection(
    uiState: PlaybackUiState,
    positionState: State<Long>,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val durationMs = uiState.durationMs.coerceAtLeast(0L)
    val durationValid = durationMs > 0L
    val seekEnabled = durationValid
    val onSeekUpdated by rememberUpdatedState(onSeek)
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current

    var dragFraction by remember(uiState.currentSongmid) { mutableStateOf<Float?>(null) }
    var pointerPressed by remember(uiState.currentSongmid) { mutableStateOf(false) }
    var pendingSeekMs by remember(uiState.currentSongmid) { mutableStateOf<Long?>(null) }

    LaunchedEffect(pendingSeekMs) {
        if (pendingSeekMs != null) {
            delay(1000L)
            pendingSeekMs = null
        }
    }

    val pressed = seekEnabled && (pointerPressed || dragFraction != null)
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 1.035f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 220f),
        label = "ProgressRailScale",
    )
    val trackAlphaState = animateFloatAsState(
        targetValue = if (pressed) 0.90f else 0.66f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 220f),
        label = "ProgressRailAlpha",
    )
    val labelAlphaState = animateFloatAsState(
        targetValue = if (pressed) 0.78f else 0.52f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 220f),
        label = "ProgressLabelAlpha",
    )
    val thicknessState = animateDpAsState(
        targetValue = if (pressed) 12.dp else 7.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 220f),
        label = "ProgressRailThickness",
    )
    val outlinePath = remember { Path() }

    // 1Hz 离散秒级派生状态：只有秒数真的变化时才触发左右时间文本重组（从 60Hz 降至 1Hz）
    val displaySecState = remember(durationMs, durationValid) {
        derivedStateOf {
            if (!durationValid) return@derivedStateOf 0L
            val livePos = positionState.value.coerceAtLeast(0L)
            val waitingFraction = pendingSeekMs?.takeIf { abs(livePos - it) > 1000L }
                ?.let { it.toFloat() / durationMs }
            val activeFrac = dragFraction ?: waitingFraction
            val posMs = (activeFrac?.let { (it * durationMs.toDouble()).roundToLong() } ?: livePos)
                .coerceIn(0L, durationMs)
            posMs / 1000L
        }
    }

    fun commitSeek(targetFraction: Float) {
        if (!durationValid) return
        val targetMs = (targetFraction.coerceIn(0f, 1f) * durationMs.toDouble())
            .roundToLong()
            .coerceIn(0L, durationMs)
        pendingSeekMs = targetMs
        onSeekUpdated(targetMs)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .pointerInput(uiState.currentSongmid, seekEnabled) {
                    if (!seekEnabled) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        pointerPressed = true
                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                            } while (event.changes.any { it.pressed })
                        } finally {
                            pointerPressed = false
                        }
                    }
                }
                .pointerInput(uiState.currentSongmid, seekEnabled, isRtl) {
                    if (!seekEnabled) return@pointerInput
                    detectTapGestures { offset ->
                        val f = computeRailFraction(offset.x, size.width.toFloat(), isRtl)
                        commitSeek(f)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                .pointerInput(uiState.currentSongmid, seekEnabled, isRtl) {
                    if (!seekEnabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            pendingSeekMs = null
                            dragFraction = computeRailFraction(start.x, size.width.toFloat(), isRtl)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = computeRailFraction(change.position.x, size.width.toFloat(), isRtl)
                        },
                        onDragEnd = {
                            dragFraction?.let { finalFraction ->
                                commitSeek(finalFraction)
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .graphicsLayer {
                        val s = scaleState.value
                        scaleX = s
                        scaleY = s
                        alpha = trackAlphaState.value.coerceIn(0f, 1f)
                    },
            ) {
                if (size.width <= 1f || size.height <= 1f) return@Canvas
                val livePos = positionState.value.coerceAtLeast(0L)
                val waitingFraction = pendingSeekMs?.takeIf { abs(livePos - it) > 1000L }
                    ?.let { if (durationValid) it.toFloat() / durationMs else null }
                val fraction = if (durationValid) {
                    (dragFraction ?: waitingFraction ?: (livePos.toDouble() / durationMs).toFloat()).coerceIn(0f, 1f)
                } else 0f

                val trackHeight = thicknessState.value.toPx().coerceIn(1f, size.height.coerceAtLeast(1f))
                val top = (size.height - trackHeight) / 2f
                val radius = trackHeight / 2f
                val activeWidth = size.width * fraction
                val activeLeft = if (isRtl) size.width - activeWidth else 0f
                outlinePath.rewind()
                outlinePath.addRoundRect(
                    RoundRect(
                        Rect(0f, top, size.width, top + trackHeight),
                        CornerRadius(radius),
                    ),
                )
                clipPath(outlinePath) {
                    drawRect(
                        color = Color.White.copy(alpha = 0.36f),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, trackHeight),
                    )
                    if (activeWidth > 0f) {
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(activeLeft, top),
                            size = Size(activeWidth, trackHeight),
                        )
                    }
                }
            }
        }

        val tightMetricStyle = remember {
            TextStyle(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Bold,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            )
        }
        val qualityBadgeStyle = remember {
            TextStyle(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            )
        }
        ProgressTimeRow(
            displaySecState = displaySecState,
            durationMs = durationMs,
            durationValid = durationValid,
            audioQualityLabel = uiState.audioQualityLabel,
            tightMetricStyle = tightMetricStyle,
            qualityBadgeStyle = qualityBadgeStyle,
            scaleState = scaleState,
            labelAlphaState = labelAlphaState,
        )
    }
}

/** 独立收敛 1Hz 离散秒数读取：仅重组左右两个时间 Text，不连累进度条 Canvas 与手势修饰符。 */
@Composable
private fun ProgressTimeRow(
    displaySecState: State<Long>,
    durationMs: Long,
    durationValid: Boolean,
    audioQualityLabel: String,
    tightMetricStyle: TextStyle,
    qualityBadgeStyle: TextStyle,
    scaleState: State<Float>,
    labelAlphaState: State<Float>,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .padding(horizontal = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        val displayPosMs = displaySecState.value * 1000L
        Text(
            text = formatIntervalMs(displayPosMs),
            style = tightMetricStyle,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                    alpha = labelAlphaState.value.coerceIn(0f, 1f)
                },
        )

        if (audioQualityLabel.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(ContinuousRoundedRectangle(6.dp))
                    .background(Color(0x1EFFFFFF))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = audioQualityLabel,
                    style = qualityBadgeStyle,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Text(
            text = if (durationValid) "-${formatIntervalMs((durationMs - displayPosMs).coerceAtLeast(0L))}" else "-:--",
            style = tightMetricStyle,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                    alpha = labelAlphaState.value.coerceIn(0f, 1f)
                },
        )
    }
}

internal fun computeRailFraction(x: Float, width: Float, isRtl: Boolean): Float {
    if (width <= 0f || !width.isFinite() || !x.isFinite()) return 0f
    val raw = (x / width).coerceIn(0f, 1f)
    return if (isRtl) 1f - raw else raw
}
