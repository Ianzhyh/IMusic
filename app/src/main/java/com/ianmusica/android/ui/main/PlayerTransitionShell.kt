package com.ianmusica.android.ui.main

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.RoundedCorner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.rememberGlassMorphRenderer
import io.github.neoruaa.glasmio.glass.render.Backdrop

internal const val PlayerBackgroundHandoffEnd = 0.99f
internal const val PlayerMiniContentFadeEnd = 0.80f
internal const val PlayerContentAppearStart = 0.30f
internal const val PlayerContentAppearEnd = 0.90f

internal fun playerEaseInCubic(value: Float): Float =
    value.coerceIn(0f, 1f).let { it * it * it }

internal fun playerEaseOutCubic(value: Float): Float =
    1f - playerEaseInCubic(1f - value)

/**
 * 播放页流光背景淡入曲线（`easeInCubic(p / 0.99f)`）：
 * 展开前段保持极低不透明度，让底层真实折射液态玻璃壳体完整展现并丝滑拉伸，
 * 随后流光背景渐次沁满整个容器，彻底杜绝黑/灰实心块闪烁。
 */
internal fun playerBackgroundAlpha(progress: Float): Float =
    playerEaseInCubic(progress / PlayerBackgroundHandoffEnd)

/** Mini 播放器内容层淡出曲线（`1 - easeOutCubic(p / 0.80f)`）。 */
internal fun playerMiniContentAlpha(progress: Float): Float =
    1f - playerEaseOutCubic(progress / PlayerMiniContentFadeEnd)

/** 全屏播放器前景控件淡入曲线（`0.30..0.90` 区间 `easeInCubic`，避免与 Mini 文案重叠重影）。 */
internal fun playerContentAlpha(progress: Float): Float =
    playerEaseInCubic(
        (progress - PlayerContentAppearStart) / (PlayerContentAppearEnd - PlayerContentAppearStart),
    )

internal fun playerContainerRect(source: Rect, target: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    return Rect(
        left = lerp(source.left, target.left, p),
        top = lerp(source.top, target.top, p),
        right = lerp(source.right, target.right, p),
        bottom = lerp(source.bottom, target.bottom, p),
    )
}

internal fun playerContainerCornerRadius(
    sourceRadius: Float,
    screenRadius: Float,
    progress: Float,
): Float = if (progress >= 0.998f) 0f else lerp(sourceRadius, screenRadius, progress.coerceIn(0f, 1f))

/** 锚定 Mini 播放器内层内容与外框的实测边距，随液态壳体平移不漂移、不重影。 */
internal fun playerMiniContentOrigin(
    contentBounds: Rect,
    sourceContainer: Rect,
    currentContainer: Rect,
): Offset = Offset(
    x = contentBounds.left + currentContainer.left - sourceContainer.left,
    y = contentBounds.top + currentContainer.top - sourceContainer.top,
)

/**
 * 容器锚定 Shared Hero 专辑封面轨迹：
 * 封面起点相对胶囊左/顶内边距锁定，随容器展开平滑过渡至全屏封面目标位置，
 * 杜绝起飞阶段横向漂移压住歌曲标题文字。
 */
internal fun playerContainerAnchoredArtworkRect(
    sourceArtwork: Rect,
    targetArtwork: Rect,
    sourceContainer: Rect,
    targetContainer: Rect,
    progress: Float,
): Rect {
    val p = progress.coerceIn(0f, 1f)
    val container = playerContainerRect(sourceContainer, targetContainer, p)
    val left = container.left + lerp(
        sourceArtwork.left - sourceContainer.left,
        targetArtwork.left - targetContainer.left,
        p,
    )
    val top = container.top + lerp(
        sourceArtwork.top - sourceContainer.top,
        targetArtwork.top - targetContainer.top,
        p,
    )
    val width = lerp(sourceArtwork.width, targetArtwork.width, p)
    val height = lerp(sourceArtwork.height, targetArtwork.height, p)
    return Rect(left, top, left + width, top + height)
}

internal fun Rect.isUsableBounds(): Boolean = width > 0.5f && height > 0.5f

/**
 * 基于 Glasmio 原生 GPU [rememberGlassMorphRenderer] 的真实液态玻璃变形壳体：
 * 展开/收起过渡期间实时折射下层页面内容（带边缘透镜高光与柔影），绝不使用实心暗色矩形占位。
 */
@Composable
internal fun PlayerTransitionGlassShell(
    backdrop: Backdrop,
    active: Boolean,
    progressProvider: () -> Float,
    containerBoundsProvider: () -> Rect,
    cornerRadiusProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val renderer = rememberGlassMorphRenderer(
        backdrop = backdrop,
        active = active,
        blurRadius = 5.dp,
        renderScale = 0.5f,
        isDark = colors.isDark,
    )
    val coordsHolder = remember(renderer) { TransitionCoordinatesHolder() }
    val outlineCache = remember(renderer) { TransitionOutlineCache() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordsHolder.coordinates = it },
    ) {
        if (!active) return@Canvas
        val coordinates = coordsHolder.coordinates ?: return@Canvas
        if (!coordinates.isAttached) return@Canvas
        val p = progressProvider().coerceIn(0f, 1f)
        val bgAlpha = playerBackgroundAlpha(p)
        if (bgAlpha >= 0.999f) return@Canvas

        val bounds = containerBoundsProvider()
        if (!bounds.isUsableBounds()) return@Canvas
        val radius = cornerRadiusProvider().coerceIn(0f, bounds.size.minDimension / 2f)
        val shape = ContinuousRoundedRectangle(radius.toDp())
        val outlinePath = outlineCache.resolve(this, bounds, shape)
        val viewport = Rect(coordinates.positionInRoot(), size)

        renderer.draw(
            scope = this,
            coordinates = coordinates,
            viewport = viewport,
            origin = viewport.topLeft,
            bounds = bounds,
            radius = radius,
            shape = shape,
            outlinePath = outlinePath,
            tint = colors.container,
            navigationMaterial = true,
            dropShadowAlpha = (1f - bgAlpha).coerceIn(0f, 1f),
            isDark = colors.isDark,
            highlightAlpha = 1f,
        )
    }
}

/**
 * 在不触发全屏播放器逐帧重新测量的前提下，将其绘制与命中区域精确裁剪至当前连续圆角形变壳体：
 * - 命中裁剪走轻量原生 `RoundRect`，杜绝过渡中隐藏区域误吞页面点击；
 * - 绘制裁剪复用单个 `Path` 实例执行 G2 `ContinuousRoundedRectangle`，与 [PlayerTransitionGlassShell] 亚像素齐平。
 */
/** 复用形变容器的裁剪 Shape，避免 120Hz 过渡帧在 graphicsLayer 中每帧分配匿名 Shape 对象。 */
private class MutableMorphRoundRectShape : Shape {
    var bounds: Rect = Rect.Zero
    var radius: Float = 0f

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rounded(RoundRect(bounds, CornerRadius(radius)))
}

@Composable
internal fun Modifier.clipPlayerMorphContainer(
    activeProvider: () -> Boolean,
    boundsProvider: () -> Rect,
    cornerRadiusProvider: () -> Float,
): Modifier {
    val outlineCache = remember { TransitionOutlineCache() }
    val clipShape = remember { MutableMorphRoundRectShape() }
    return graphicsLayer {
        val active = activeProvider()
        clip = active
        if (active) {
            val bounds = boundsProvider()
            val radius = cornerRadiusProvider().coerceIn(0f, bounds.size.minDimension / 2f)
            clipShape.bounds = bounds
            clipShape.radius = radius
            shape = clipShape
        }
    }.drawWithContent {
        if (!activeProvider()) {
            drawContent()
        } else {
            val bounds = boundsProvider()
            if (!bounds.isUsableBounds()) return@drawWithContent
            val radius = cornerRadiusProvider().coerceIn(0f, bounds.size.minDimension / 2f)
            val path = outlineCache.resolve(this, bounds, ContinuousRoundedRectangle(radius.toDp()))
            clipPath(path) {
                this@drawWithContent.drawContent()
            }
        }
    }
}

@Composable
internal fun rememberPlayerScreenCornerRadius(hostSizeKey: Any): Float {
    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    return remember(context, view, hostSizeKey, configuration.screenWidthDp, configuration.screenHeightDp) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@remember 0f
        val activity = context.findHostActivity()
        if (activity == null || activity.isInMultiWindowMode || activity.isInPictureInPictureMode) {
            0f
        } else {
            val current = activity.windowManager.currentWindowMetrics.bounds
            val maximum = activity.windowManager.maximumWindowMetrics.bounds
            if (current.width() < maximum.width() || current.height() < maximum.height()) {
                0f
            } else {
                val insets = view.rootWindowInsets
                listOf(
                    RoundedCorner.POSITION_TOP_LEFT,
                    RoundedCorner.POSITION_TOP_RIGHT,
                    RoundedCorner.POSITION_BOTTOM_LEFT,
                    RoundedCorner.POSITION_BOTTOM_RIGHT,
                ).mapNotNull { insets?.getRoundedCorner(it)?.radius }.maxOrNull()?.toFloat() ?: 0f
            }
        }
    }
}

private class TransitionCoordinatesHolder {
    var coordinates: LayoutCoordinates? = null
}

private class TransitionOutlineCache {
    private val path = Path()
    private var cachedBounds: Rect? = null
    private var cachedShape: Shape? = null
    private var cachedDensity = Float.NaN
    private var cachedDirection: LayoutDirection? = null

    fun resolve(density: Density, bounds: Rect, shape: Shape): Path {
        if (cachedBounds == bounds && cachedShape == shape &&
            cachedDensity == density.density && cachedDirection == LayoutDirection.Ltr
        ) {
            return path
        }
        path.rewind()
        when (val outline = shape.createOutline(bounds.size, LayoutDirection.Ltr, density)) {
            is Outline.Rectangle -> path.addRect(outline.rect)
            is Outline.Rounded -> path.addRoundRect(outline.roundRect)
            is Outline.Generic -> path.addPath(outline.path)
        }
        path.translate(bounds.topLeft)
        cachedBounds = bounds
        cachedShape = shape
        cachedDensity = density.density
        cachedDirection = LayoutDirection.Ltr
        return path
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
