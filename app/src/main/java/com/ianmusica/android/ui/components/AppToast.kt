package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.Backdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ToastMessage(
    val id: Long,
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val durationMs: Long = TOAST_DURATION_MS,
)

object AppToastManager {
    private val _message = MutableStateFlow<ToastMessage?>(null)
    val message: StateFlow<ToastMessage?> = _message.asStateFlow()

    private val counter = java.util.concurrent.atomic.AtomicLong(0L)

    fun show(msg: String) {
        _message.value = ToastMessage(counter.incrementAndGet(), msg)
    }

    fun showAction(
        msg: String,
        actionLabel: String,
        durationMs: Long = ACTION_TOAST_DURATION_MS,
        onAction: () -> Unit,
    ) {
        _message.value = ToastMessage(
            id = counter.incrementAndGet(),
            text = msg,
            actionLabel = actionLabel,
            onAction = onAction,
            durationMs = durationMs,
        )
    }

    fun clear() {
        _message.value = null
    }
}

@Composable
fun AppToastHost(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    topOffset: Dp = 68.dp,
) {
    val message by AppToastManager.message.collectAsStateWithLifecycle()
    var lastMessage by remember { mutableStateOf<ToastMessage?>(null) }
    val countdownAnim = remember { Animatable(1f) }
    val dragYAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 36.dp.toPx() }
    val maxDampPx = with(density) { 56.dp.toPx() }

    LaunchedEffect(message) {
        val current = message
        if (current != null) {
            lastMessage = current
            dragYAnim.snapTo(0f)
            countdownAnim.snapTo(1f)
            countdownAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(current.durationMs.toInt().coerceAtLeast(300), easing = LinearEasing),
            )
            AppToastManager.clear()
        }
    }

    val resolvedBackdrop = backdrop ?: LocalBlurBackdrop.current
    val colors = LocalGlassColors.current
    val display = message ?: lastMessage
    val hasAction = display?.actionLabel != null && display.onAction != null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = topOffset, start = 20.dp, end = 20.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = slideInVertically(
                animationSpec = SpringPresets.bouncy(),
                initialOffsetY = { -it / 2 },
            ) + scaleIn(
                animationSpec = SpringPresets.bouncy(),
                initialScale = 0.94f,
            ) + fadeIn(animationSpec = SpringPresets.bouncy()),
            exit = slideOutVertically(
                animationSpec = SpringPresets.standard(),
                targetOffsetY = { -it / 2 },
            ) + scaleOut(
                animationSpec = SpringPresets.standard(),
                targetScale = 0.96f,
            ) + fadeOut(animationSpec = SpringPresets.standard()),
        ) {
            val active = display ?: return@AnimatedVisibility
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val raw = dragYAnim.value
                        translationY = if (raw < 0f) {
                            -ColoredLiquidContactMath.dampedDragOffset(-raw, maxDampPx, sensitivity = 1.2f)
                        } else {
                            ColoredLiquidContactMath.dampedDragOffset(raw, maxDampPx * 0.45f, sensitivity = 0.8f)
                        }
                    }
                    .pointerInput(active.id) {
                        var totalDrag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onDragEnd = {
                                if (totalDrag < -dismissThresholdPx) {
                                    AppToastManager.clear()
                                } else {
                                    scope.launch {
                                        dragYAnim.animateTo(0f, SpringPresets.liquidDroplet())
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dragYAnim.animateTo(0f, SpringPresets.liquidDroplet())
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                totalDrag += dragAmount
                                scope.launch { dragYAnim.snapTo(totalDrag) }
                            },
                        )
                    },
            ) {
                if (hasAction) {
                    val actionColor = colors.accent
                    CompositionLocalProvider(
                        LocalIosToolbarActionGroup provides null,
                        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
                    ) {
                        BottomNavigationContact(
                            backdrop = resolvedBackdrop,
                            fillMaxWidth = false,
                        ) {
                            GlassSurface(
                                emphasis = GlassEmphasis.Regular,
                                style = GlassSurfaceStyle.Navigation,
                                shape = Capsule(),
                                backdrop = resolvedBackdrop,
                                nativeNavigationFlex = true,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 224.dp)
                                        .drawBehind {
                                            val progress = countdownAnim.value.coerceIn(0f, 1f)
                                            val trackWidth = (size.width - 32.dp.toPx()).coerceAtLeast(0f)
                                            if (trackWidth > 0f) {
                                                val barH = 1.5.dp.toPx()
                                                val barY = size.height - 4.5.dp.toPx()
                                                val startX = 16.dp.toPx()
                                                drawRoundRect(
                                                    color = actionColor.copy(alpha = 0.72f),
                                                    topLeft = Offset(startX, barY),
                                                    size = Size(trackWidth * progress, barH),
                                                    cornerRadius = CornerRadius(barH * 0.5f, barH * 0.5f),
                                                )
                                            }
                                        }
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = active.text,
                                        style = IosTypography.subheadline.copy(fontWeight = FontWeight.Medium),
                                        color = colors.content,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                            GlassSurface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val callback = active.onAction
                                    AppToastManager.clear()
                                    callback?.invoke()
                                },
                                emphasis = GlassEmphasis.Prominent,
                                style = GlassSurfaceStyle.Navigation,
                                shape = Capsule(),
                                navigationSurfaceColor = actionColor,
                                backdrop = resolvedBackdrop,
                                nativeNavigationFlex = true,
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = active.actionLabel.orEmpty(),
                                        style = IosTypography.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    GlassSurface(
                        backdrop = resolvedBackdrop,
                        shape = Capsule(),
                        style = GlassSurfaceStyle.Navigation,
                    ) {
                        Text(
                            text = active.text,
                            style = IosTypography.subheadline.copy(fontWeight = FontWeight.Medium),
                            color = colors.content,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

private const val TOAST_DURATION_MS = 3000L
private const val ACTION_TOAST_DURATION_MS = 5000L
