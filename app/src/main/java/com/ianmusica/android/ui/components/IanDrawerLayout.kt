package com.ianmusica.android.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 无回弹侧边抽屉。
 *
 * M3 的 `ModalNavigationDrawer` 内部用 spring 且不可配置，表现为"点了还有弹性"。
 * 这里换成 `AnchoredDraggable`：
 *
 * - 拖拽阶段跟手（`anchoredDraggable` 原生行为）；
 * - 松手 / 点击遮罩后一律走 [SnapSpec]（`tween(240, FastOutSlowInEasing)`），**零过冲**；
 * - 遮罩透明度跟抽屉位移同步，且用同一套 tween，不会单独跳一下。
 *
 * 与 `ModalNavigationDrawer` 的行为差异（都是有意的）：
 * - 没有"边缘滑动打开的阈值猜测"：只有内容区把它交给抽屉时才会拖；
 * - 遮罩层不参与 backdrop 录制（否则玻璃会糊到自己）。
 */
internal val DrawerSnapSpec = tween<Float>(durationMillis = 240, easing = FastOutSlowInEasing)

/** 打开态 / 关闭态，语义与 [DrawerValue] 对齐，方便逐步替换。 */
@Composable
fun rememberIanDrawerState(initialValue: DrawerValue = DrawerValue.Closed): IanDrawerState {
    val density = LocalDensity.current
    return remember {
        IanDrawerState(
            initialValue = initialValue,
            density = density.density
        )
    }
}

class IanDrawerState internal constructor(
    initialValue: DrawerValue,
    private val density: Float
) {
    internal val anchoredState = AnchoredDraggableState<DrawerValue>(
        initialValue = initialValue,
        positionalThreshold = { distance -> distance * 0.35f },
        velocityThreshold = { with(androidx.compose.ui.unit.Density(density, 1f)) { 900.dp.toPx() } },
        snapAnimationSpec = DrawerSnapSpec,
        decayAnimationSpec = androidx.compose.animation.core.exponentialDecay(),
    )

    /** 抽屉总宽，用于把像素偏移换算成 0..1 进度。 */
    internal var widthPx: Float = 0f
        private set

    fun onWidthChanged(px: Float) {
        if (px <= 0f || px == widthPx) return
        widthPx = px
        anchoredState.updateAnchors(
            DraggableAnchors {
                DrawerValue.Closed at -px
                DrawerValue.Open at 0f
            }
        )
    }

    val isOpen: Boolean get() = anchoredState.currentValue == DrawerValue.Open

    /** 0=全关，1=全开。 */
    val progress: Float
        get() {
            if (widthPx <= 0f) {
                return if (isOpen) 1f else 0f
            }
            val offset = anchoredState.offset
            if (offset.isNaN()) return if (isOpen) 1f else 0f
            return ((offset + widthPx) / widthPx).coerceIn(0f, 1f)
        }

    val currentOffsetPx: Float
        get() = if (anchoredState.offset.isNaN()) {
            if (isOpen) 0f else -widthPx
        } else anchoredState.offset

    suspend fun open() {
        anchoredState.animateTo(DrawerValue.Open)
    }

    suspend fun close() {
        anchoredState.animateTo(DrawerValue.Closed)
    }
}

/**
 * 无回弹抽屉容器。
 *
 * @param scrimColor 遮罩底色，透明度由 [IanDrawerState.progress] 驱动。
 * @param gesturesEnabled 是否允许从内容区拖开；关掉时只能点按钮。
 */
@Composable
fun IanDrawerLayout(
    state: IanDrawerState,
    drawerWidth: Dp = 320.dp,
    scrimColor: Color = Color.Black,
    scrimMaxAlpha: Float = 0.25f,
    gesturesEnabled: Boolean = true,
    drawerContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val scope: CoroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    LaunchedEffect(Unit) {
        state.onWidthChanged(with(density) { drawerWidth.toPx() })
    }

    Box(Modifier.fillMaxSize()) {
        // 内容层：抽屉打开时轻微右移（跟手），但**不做缩放/回弹**
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = (drawerWidth.toPx() * state.progress) * 0.06f
                }
        ) {
            content()
        }

        // 遮罩：透明度与进度线性同步，点击关闭走同一条 tween
        val scrimAlpha = state.progress * scrimMaxAlpha
        if (scrimAlpha > 0.001f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(scrimColor.copy(alpha = scrimAlpha))
                    .pointerInput(state.progress) {
                        detectTapGestures {
                            scope.launch { state.close() }
                        }
                    }
            )
        }

        // 抽屉层
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(drawerWidth)
                .onSizeChanged { if (state.widthPx <= 0f) state.onWidthChanged(it.width.toFloat()) }
                .offset { IntOffset(state.currentOffsetPx.roundToInt(), 0) }
                .then(
                    if (gesturesEnabled) {
                        Modifier.anchoredDraggable(state.anchoredState, Orientation.Horizontal)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            drawerContent()
        }
    }
}