package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.isLightThemeNow
import io.github.neoruaa.glasmio.glass.render.shadow.InnerShadow
import io.github.neoruaa.glasmio.glass.render.shadow.Shadow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Liquid Glass 风格滑动条。从 AndroidLiquidGlass-kmp 移植。
 * 拖动时滑块有液态弹簧形变 + 模糊/透镜效果。
 *
 * 关键实现：
 * - thumb 位置用 [Modifier.offset] 定位（移动 hit area），不使用 graphicsLayer.translationX
 * - 手势处理使用 **PointerEventPass.Initial** 在 LazyColumn 的 Main-pass 滚动检测之前
 *   先拦截并消费水平拖拽事件，彻底解决滚动容器抢夺手势的问题
 * - 外部 [value] 是单一真相，无内部 targetValue
 * - 按下/松开的形变由独立 [Animatable] 驱动
 */
@Composable
fun LiquidSlider(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val isLightTheme = isLightThemeNow()
    // 已填充部分用 App 主色，对齐桌面端滑块（`background: var(--color-primary)`）。
    // 之前用的是 iOS 系统蓝 #0088FF/#0091FF，跟全站靛蓝主色割裂。
    val accentColor = IanMusicTheme.primary
    // 未填充轨道对齐桌面 --color-range-track（深色 rgba(255,255,255,0.15) / 浅色 rgba(15,23,42,0.15)）
    val trackColor = IanMusicTheme.extendedColors.surfaceActive

    val trackBackdrop = rememberLayerBackdrop()
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()

    // 按下/松开的形变动画：pressProgress 0→1，scale 1→1.5
    val pressProgress = remember { Animatable(0f, 0.001f) }
    val scaleAnim = remember { Animatable(1f, 0.001f) }

    // 用 rememberUpdatedState 保证 pointerInput 内部拿到最新回调，无需重启手势流
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val currentValue by rememberUpdatedState(value)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(48.dp), // 足够大的触摸区域
        contentAlignment = Alignment.CenterStart
    ) {
        val trackWidth = constraints.maxWidth
        val density = LocalDensity.current
        val thumbWidthPx = with(density) { 40f.dp.toPx() }

        val start = valueRange.start
        val end = valueRange.endInclusive
        val v = value()
        // value 是单一真相：thumb 位置、activeTrack 宽度都直接根据 value 计算
        val progress = (if (isLtr) (v - start) / (end - start)
                        else (end - v) / (end - start))
            .coerceIn(0f, 1f)
        // thumb 左上角 x 坐标（px），用 offset 定位让 hit area 跟随移动
        val thumbX = (trackWidth * progress - thumbWidthPx / 2f)
            .coerceIn(0f, (trackWidth - thumbWidthPx).coerceAtLeast(0f))

        fun startPress() {
            animationScope.launch {
                launch { pressProgress.animateTo(1f, spring(1f, 1000f, 0.001f)) }
                launch { scaleAnim.animateTo(1.5f, spring(0.65f, 250f, 0.001f)) }
            }
        }

        fun startRelease() {
            animationScope.launch {
                launch { pressProgress.animateTo(0f, spring(1f, 1000f, 0.001f)) }
                launch { scaleAnim.animateTo(1f, spring(0.65f, 250f, 0.001f)) }
            }
        }

        // 轨道视觉层
        Box(Modifier.layerBackdrop(trackBackdrop)) {
            // inactive track
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(trackColor)
                    .height(6f.dp)
                    .fillMaxWidth()
            )

            // active track：宽度随 progress 变化
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(accentColor)
                    .height(6f.dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val width = (constraints.maxWidth * progress).fastRoundToInt().coerceAtLeast(0)
                        layout(width, placeable.height.coerceAtLeast(0)) {
                            placeable.place(0, 0)
                        }
                    }
            )
        }

        // Thumb 视觉层（仅渲染，offset 定位，glassSurface 渲染玻璃效果）
        Box(
            Modifier
                .offset { IntOffset(thumbX.fastRoundToInt(), 0) }
                .glassSurface(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
                        rememberBackdrop(trackBackdrop) { drawSource ->
                            val p = pressProgress.value
                            val sx = lerp(2f / 3f, 1f, p)
                            val sy = lerp(0f, 1f, p)
                            scale(sx, sy) {
                                drawSource()
                            }
                        }
                    ),
                    shape = CircleShape,
                    role = GlassRole.Control,
                    pressProgress = { pressProgress.value },
                    shadow = {
                        Shadow(
                            radius = 4f.dp,
                            color = Color.Black.copy(alpha = 0.05f)
                        )
                    },
                    innerShadow = {
                        val p = pressProgress.value
                        InnerShadow(
                            radius = 4f.dp * p,
                            alpha = p
                        )
                    },
                    layerBlock = {
                        scaleX = scaleAnim.value
                        scaleY = scaleAnim.value
                    },
                    onDrawSurfaceExtra = {
                        val p = pressProgress.value
                        drawRect(Color.White.copy(alpha = 1f - p))
                    }
                )
                .size(40f.dp, 24f.dp)
        )

        // 透明手势覆盖层：覆盖整条滑杆区域
        //
        // ★★★ 核心修复：使用 PointerEventPass.Initial ★★★
        //
        // Compose 手势事件传递顺序：Initial → Main → Final
        // LazyColumn 的 scrollable 在 Main pass 检测拖拽并取消子手势。
        // 我们在 Initial pass 抢先处理事件：
        //   - 检测到水平拖拽意图后立即 consume()，LazyColumn 在 Main pass 看不到这些事件
        //   - 检测到垂直拖拽时什么都不做，让 LazyColumn 正常滚动
        //
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(trackWidth, start, end, isLtr) {
                    awaitEachGesture {
                        // ── 第一步：在 Initial pass 等待手指按下 ──
                        // 不在 Main pass 等，避免 LazyColumn 提前干预
                        val firstEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val down = firstEvent.changes.firstOrNull { it.pressed }
                            ?: return@awaitEachGesture

                        val startX = down.position.x
                        val startY = down.position.y

                        // 立刻根据按下位置更新值（即时响应 tap）
                        val downFrac = (startX / trackWidth).coerceIn(0f, 1f)
                        val downVal = (if (isLtr) start + (end - start) * downFrac
                                      else end - (end - start) * downFrac)
                            .coerceIn(start, end)
                        currentOnValueChange(downVal)

                        // ── 第二步：在 Initial pass 判断手势方向 ──
                        // 仅当确认是水平拖拽时才消费事件，阻止 LazyColumn 在 Main pass 处理
                        val touchSlop = viewConfiguration.touchSlop
                        var isDragging = false
                        var lastX = startX

                        directionLoop@ while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }

                            // 手指抬起 → tap，已在第一步更新
                            // 轻点不会进入下方拖动分支，这里补一段按压渐入→松开，让触点柔光也生效；
                            // spring 参数沿用本文件既有值，不改变点击本身的行为。
                            if (change == null || !change.pressed) {
                                animationScope.launch {
                                    pressProgress.animateTo(1f, spring(1f, 1000f, 0.001f))
                                    pressProgress.animateTo(0f, spring(1f, 1000f, 0.001f))
                                }
                                animationScope.launch {
                                    scaleAnim.animateTo(1.5f, spring(0.65f, 250f, 0.001f))
                                    scaleAnim.animateTo(1f, spring(0.65f, 250f, 0.001f))
                                }
                                break@directionLoop
                            }

                            val dx = abs(change.position.x - startX)
                            val dy = abs(change.position.y - startY)

                            when {
                                dx > touchSlop && dx >= dy -> {
                                    // ✅ 水平拖拽确认：消费事件，LazyColumn 在 Main pass 看不到了
                                    change.consume()
                                    isDragging = true
                                    lastX = change.position.x
                                    break@directionLoop
                                }
                                dy > touchSlop && dy > dx -> {
                                    // 垂直移动：不消费，让 LazyColumn 正常滚动
                                    break@directionLoop
                                }
                                // 否则：手指还在 slop 范围内，继续等待
                            }
                        }

                        // ── 第三步：进入拖拽循环 ──
                        if (isDragging) {
                            startPress()
                            dragLoop@ while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }

                                if (change == null || !change.pressed) break@dragLoop

                                // 消费所有后续水平移动事件
                                change.consume()

                                val newX = change.position.x
                                val dragDeltaX = newX - lastX
                                lastX = newX

                                val delta = (end - start) * (dragDeltaX / trackWidth)
                                val newVal = (currentValue() + if (isLtr) delta else -delta)
                                    .coerceIn(start, end)
                                currentOnValueChange(newVal)
                            }
                            startRelease()
                            currentOnValueChangeFinished?.invoke()
                        }
                    }
                }
        )
    }
}
