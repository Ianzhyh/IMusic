package com.ianmusica.android.ui.components

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.PixelCopy
import kotlinx.coroutines.yield
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorMatrixColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.layer.drawLayer
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.ianmusica.android.theme.Corners
import com.ianmusica.android.theme.LocalMelodixExtendedColors
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.theme.isLightThemeNow
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.BackdropEffectScope
import io.github.neoruaa.glasmio.glass.render.drawBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur
import io.github.neoruaa.glasmio.glass.render.effects.colorFilter
import io.github.neoruaa.glasmio.glass.render.effects.lens
import io.github.neoruaa.glasmio.glass.render.effects.vibrancy
import io.github.neoruaa.glasmio.glass.render.highlight.Highlight
import io.github.neoruaa.glasmio.glass.render.shadow.InnerShadow
import io.github.neoruaa.glasmio.glass.render.shadow.Shadow
import io.github.neoruaa.glasmio.glass.NavigationGlassMaterial
import io.github.neoruaa.glasmio.glass.regularGlassFace
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 全应用唯一光感入口（玻璃路径 + 扁平路径）。
 *
 * 色值统一由 LocalMelodixExtendedColors 提供，深浅色由 Theme 层自动切换。
 *
 * - [thinGlass]：纯半透明背景叠加的材质。
 * - 玻璃表面唯一入口：[glassSurface]（按 [GlassRole] 四档统一 blur / 折射 / 底色 / 高光 / 兜底）。
 * - 光感统一入口：[rememberGlassHighlight]（玻璃面边缘光）、[glassPressGlow]（触点柔光）、
 *   [flatGlassLight]（扁平控件边缘柔光）、[rememberPressPosition]（触点定位）。
 */

// ── Thin Glass ───────────────────────────────────────────────────────────────
// 用途：列表项 hover/pressed 态、卡片
// 桌面端 `--glass-2`：background rgba(255,255,255,0.05)（浅色 rgba(0,0,0,0.04)）

/**
 * Thin Glass — 纯半透明背景色叠加。
 */
@Composable
fun Modifier.thinGlass(
    cornerRadius: Dp = Corners.md,
): Modifier {
    val colors = LocalMelodixExtendedColors.current
    return this
        .background(colors.surfaceHover, RoundedCornerShape(cornerRadius))
}

// ── 光感统一入口 ─────────────────────────────────────────────────────────────
// 玻璃路径：drawBackdrop 的 highlight lambda（rememberGlassHighlight）
// 扁平路径：无 backdrop 的扁平半透明控件（flatGlassLight）
// 点击沉浸光感：玻璃 / 扁平控件通用（glassPressGlow）

/**
 * 全应用光感强度令牌。深浅两档由 [isLightThemeNow] 判定后取用。
 */
object GlassHighlightTokens {
    /** Ambient 基色白 alpha（与 kyant 默认一致）。 */
    const val edgeBaseAlpha = 0.38f

    /** 深色主题静态边缘光（layer alpha，乘在基色上）。 */
    const val idleAlphaDark = 0.7f

    /** 浅色主题静态边缘光。 */
    const val idleAlphaLight = 0.45f

    /** 按压态边缘光。 */
    const val pressedAlpha = 1f

    /** 深色触点柔光中心 alpha（低强度）。 */
    const val pressGlowDark = 0.22f

    /** 浅色触点柔光中心 alpha。 */
    const val pressGlowLight = 0.14f

    /** 柔光半径 = 元素最长边 × 该系数。 */
    const val pressGlowRadiusFactor = 0.85f

    /** 扁平柔光描边宽。 */
    val flatStrokeWidth = 1.dp

    /** 扁平柔光模糊半径。 */
    val flatBlurRadius = 2.dp
}

/**
 * 玻璃背板的色彩控制（brightness / contrast / saturation）。
 *
 * Glasmio 只公开 `BackdropEffectScope.colorFilter(ColorFilter)` 与 `opacity()`，
 * 原先 kyant 的 `colorControls(...)` 已不存在。这里用 ColorMatrix 还原同一配方，
 * 把它拼成一次 [ColorMatrixColorFilter] 提交，效果等价且只多走一次 render effect 链。
 *
 * 组合顺序沿用 kyant：brightness → contrast → saturation，
 * 与 Android RenderEffect.createColorFilterEffect 的矩阵语义一致。
 */
private fun BackdropEffectScope.colorControls(
    brightness: Float = 0f,
    contrast: Float = 1f,
    saturation: Float = 1f,
): Unit = colorFilter(
    ColorMatrixColorFilter(
        ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        ).apply {
            // brightness：0f 为原样，正值提亮（等价于 0..2 的缩放偏移）
            if (brightness != 0f) {
                val b = brightness * 255f
                timesAssign(
                    ColorMatrix(
                        floatArrayOf(
                            1f, 0f, 0f, 0f, b,
                            0f, 1f, 0f, 0f, b,
                            0f, 0f, 1f, 0f, b,
                            0f, 0f, 0f, 1f, 0f,
                        )
                    )
                )
            }
            // contrast：以 128 为轴心缩放
            if (contrast != 1f) {
                val c = contrast
                val t = (1f - c) * 128f
                timesAssign(
                    ColorMatrix(
                        floatArrayOf(
                            c, 0f, 0f, 0f, t,
                            0f, c, 0f, 0f, t,
                            0f, 0f, c, 0f, t,
                            0f, 0f, 0f, 1f, 0f,
                        )
                    )
                )
            }
            if (saturation != 1f) setToSaturation(saturation)
        }
    )
)

// ── 玻璃用途分档（全应用唯一配方） ────────────────────────────────────────────

/**
 * 玻璃用途分档。按「元素层级 + 面积」决定模糊强度与底色，全应用只允许这四档，
 * 禁止组件内自调 blur 半径 / 饱和度 / 底色 alpha —— 那是"假玻璃"和割裂感的来源。
 *
 * 依据（Apple HIG 材质分层 + 2025/2026 glassmorphism 实践共识）：
 * - 面积越大、停留越久的浮层，模糊越强、底色越实；
 * - 小控件只做轻模糊，避免一屏出现十几种玻璃；
 * - 模糊会让颜色发灰，统一提饱和度补回来；
 * - 文字可读性靠"底色 + 随背景明暗自适应"保证，不靠调透明度。
 *
 * - [Panel]：侧边栏、大面板 —— 所在窗口内的强模糊 + 自适应亮度
 * - [Sheet]：底部弹层、对话框、Toast —— 背板由**主窗口快照**负责（[rememberModalSheetBackdrop]），
 *   本档只出底色 / 边缘光 / 阴影；设备拿不到系统模糊时退回快照兜底（[ModalBackdropBlurOverlay]）
 * - [Bar]：底部导航、迷你播放条、搜索条 —— 常驻横条，中等模糊
 * - [Control]：按钮、开关、滑杆、悬浮球 —— 小控件，轻模糊
 */
enum class GlassRole(
    /** 模糊半径（自适应档位的基础值）。 */
    val blurRadius: Dp,
    /** 折射范围（横向）。 */
    val lensX: Dp,
    /** 折射范围（纵向）。 */
    val lensY: Dp,
    /** 是否启用深度折射（大面板专用）。 */
    val lensDepth: Boolean,
    /** 是否按背景明暗自动调整亮度/模糊（只对**同窗口**可采样的浮层有意义）。 */
    val usesAdaptiveLuminance: Boolean,
    /** 暗背景下允许的模糊下限（× blurRadius）；Panel 沿用原行为，Sheet 不允许变弱。 */
    val minBlurFactor: Float = 1f,
    /**
     * 扁平兜底路径的外阴影高度（backdrop == null 时用）。
     * 玻璃路径由 kyant 的 [Shadow] 负责；兜底路径必须自己补一层，否则弹层会"贴"在背景上。
     */
    val flatShadowElevation: Dp = 0.dp
) {
    Panel(24.dp, 24.dp, 32.dp, true, true, 0.25f, 16.dp),
    // Sheet 的背板在**别的窗口**里，Compose 采不到，所以自适应亮度对它永远是自欺欺人，
    // 关掉（顺带省掉每秒一次的整层 GPU 回读 + 常驻重绘）。
    Sheet(24.dp, 24.dp, 24.dp, false, false, 1f, 10.dp),
    Bar(12.dp, 16.dp, 24.dp, false, false),
    Control(8.dp, 12.dp, 24.dp, false, false);

    /** 模糊会让颜色发灰，统一提一档饱和度。 */
    val saturation: Float get() = 1.5f

    /**
     * 该档位的默认表面底色（叠在模糊之上，保证对比度）。
     * 只有大浮层（Panel/Sheet）给默认底色；横条与小控件保持裸玻璃，
     * 需要底色的调用方显式传 [glassSurface] 的 tint 参数。
     */
    fun defaultSurface(isLight: Boolean): Color? = when (this) {
        Panel -> (if (isLight) MelodixColors.LightGlassBgHeavy else MelodixColors.GlassBgHeavy)
            .copy(alpha = 0.8f)

        // Sheet 的背板是"系统糊好的背景"，底色只做文字对比度，不能把它盖死：
        // 以前 0.85 实际接近不透明（GlassBgHeavy 本身已经是 0.4 的深色），
        // 背后糊得再狠也只剩 15% 透上来，看起来就是一块死灰板。
        Sheet -> (if (isLight) MelodixColors.LightGlassBgHeavy else MelodixColors.GlassBgHeavy)
            .copy(alpha = if (isLight) 0.6f else 0.5f)

        Bar, Control -> null
    }
}

/**
 * 玻璃表面唯一入口：全应用所有"模糊玻璃"都必须走这里。
 *
 * 统一负责：blur / 折射 / 饱和度 / 表面底色 / 边缘高光 / 触点柔光 / 无 backdrop 兜底。
 * 调用方只声明 [role] 与形状，不得再自己写 colorControls、blur 半径或底色 alpha。
 *
 * @param backdrop 采样层（LocalGlassBackdrop 或页面自己的录制层）；null 时自动走扁平兜底。
 *   **跨窗口浮层（ModalBottomSheet / Dialog）必须传 null**：Compose 的 GraphicsLayer 画不进
 *   别的窗口，传了也采不到（实测只剩底色）；这类浮层的背板交给 [rememberModalSheetBackdrop]。
 *   **也禁止传"自己被 layerBackdrop 录下来的那一层"**：那等于糊自己，会得到一圈内容残影。
 * @param role 用途分档（决定模糊强度与底色）
 * @param pressProgress 按压进度（0f = 静置）；不传即静态浮层
 * @param pressPosition 触点位置；为空时柔光以元素中心展开
 * @param tint 自定义表面底色；null = 使用 [GlassRole] 默认底色
 * @param edgeLight 是否绘制边缘高光（要求"无边框"的控件可关掉）
 * @param layerBlock 形变层（按钮/药丸的按压缩放）
 * @param shadow 外阴影（按压浮起用）；null = 沿用 kyant 默认阴影
 * @param innerShadow 内阴影（按压凹陷用）；null = 不绘制
 * @param blurOverride 模糊半径覆盖；null = 用 [GlassRole] 默认。
 *   仅供"透镜类元素"使用（如底导滑动药丸：透视放大内容、不做模糊），常规控件不要传
 * @param onDrawSurfaceExtra 表面额外绘制（如按钮的色相混色），先于 [tint] 绘制
 */
@Composable
fun Modifier.glassSurface(
    backdrop: Backdrop?,
    shape: Shape,
    role: GlassRole,
    pressProgress: () -> Float = { 0f },
    pressPosition: () -> Offset? = { null },
    tint: Color? = null,
    edgeLight: Boolean = true,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    shadow: (() -> Shadow?)? = null,
    innerShadow: (() -> InnerShadow)? = null,
    blurOverride: Dp? = null,
    onDrawSurfaceExtra: (DrawScope.() -> Unit)? = null
): Modifier {
    val isLight = isLightThemeNow()
    val surface = tint ?: role.defaultSurface(isLight)
    val highlight = if (edgeLight) rememberGlassHighlight(pressProgress) else null
    val glow = Modifier.glassPressGlow(shape, pressProgress, pressPosition)

    if (backdrop == null) {
        // 无采样层（弹层在自己的窗口里 / 低端机 / 页面未录制）：同配方的扁平兜底，不留"无光"孤岛。
        // 玻璃路径的阴影由 kyant 的 drawBackdrop 画，这条路径得自己补一层，否则弹层会"贴"在背景上。
        return this
            .then(
                if (role.flatShadowElevation > 0.dp && shadow == null) {
                    Modifier.shadow(
                        elevation = role.flatShadowElevation,
                        shape = shape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.12f),
                        spotColor = Color.Black.copy(alpha = 0.12f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .then(if (surface != null) Modifier.background(surface, shape) else Modifier)
            .then(if (edgeLight) Modifier.flatGlassLight(shape, pressProgress) else Modifier)
            .then(glow)
    }

    val surfaceDraw: DrawScope.() -> Unit = {
        onDrawSurfaceExtra?.invoke(this)
        surface?.let { drawRect(it) }
    }
    val glassAppearance = LocalGlassAppearance.current
    // Glasmio 的原生材质配方：RegularMedium 是 iOS 27 正则玻璃的面层（frost 5pt + 自适应明暗），
    // 取代原先"vibrancy + 手调 brightness/contrast"这套近似。
    // 缩略图/大面板等大块浮层用 Clear 档（面层几乎透明、靠折射出形）。
    val nativeMaterial = if (role == GlassRole.Control || role == GlassRole.Bar) {
        NavigationGlassMaterial.Clear
    } else {
        NavigationGlassMaterial.RegularMedium
    }
    // darkFraction 是 0..1 的明暗占比；只有 Panel 走自适应采样，其余按主题直接给 0/1。
    val darkFraction = when {
        role.usesAdaptiveLuminance -> 0.5f
        isLight -> 0f
        else -> 1f
    }

    return if (role.usesAdaptiveLuminance) {
        val (recordLuminance, luminanceState) = rememberAdaptiveLuminance()
        this.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                // ① 原生材质的色彩响应（亮度卷落 + 白色/黑色平衡 + 弥散）
                regularGlassFace(
                    darkFraction = darkFraction,
                    glassDiffusion = glassAppearance.resolvedGlassDiffusion,
                )
                // ② 折射：Clear 档靠它成像，Panel 档加深度
                lens(role.lensX.toPx(), role.lensY.toPx(), depthEffect = role.lensDepth)
                // ③ 背板模糊（原生 frost 之外的额外柔化，让大面板下的文字彻底融掉）
                val minBlurPx = role.blurRadius.toPx() * role.minBlurFactor
                blur(blurOverride?.toPx() ?: maxOf(role.blurRadius.toPx(), minBlurPx))
            },
            highlight = highlight,
            layerBlock = layerBlock,
            shadow = shadow ?: { Shadow.Default },
            innerShadow = innerShadow,
            onDrawBackdrop = { draw ->
                draw()
                recordLuminance(IntSize(size.width.toInt(), size.height.toInt())) { draw() }
            },
            onDrawSurface = surfaceDraw
        ).then(glow)
    } else {
        this.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                regularGlassFace(
                    darkFraction = darkFraction,
                    glassDiffusion = glassAppearance.resolvedGlassDiffusion,
                )
                lens(role.lensX.toPx(), role.lensY.toPx(), depthEffect = role.lensDepth)
                blur(blurOverride?.toPx() ?: role.blurRadius.toPx())
            },
            highlight = highlight,
            layerBlock = layerBlock,
            shadow = shadow ?: { Shadow.Default },
            innerShadow = innerShadow,
            onDrawSurface = surfaceDraw
        ).then(glow)
    }
}

/**
 * 玻璃面边缘光唯一入口。
 *
 * 返回的 lambda 每次调用时读取最新的按压进度，得到沿形状边缘的描边环。
 * @param pressProgress 按压进度提供者（0f=静置，1f=按下）。
 */
@Composable
fun rememberGlassHighlight(
    pressProgress: () -> Float = { 0f }
): () -> Highlight? {
    val isLight = isLightThemeNow()
    val currentPressProgress = rememberUpdatedState(pressProgress)
    return remember(isLight) {
        val idle = if (isLight) GlassHighlightTokens.idleAlphaLight else GlassHighlightTokens.idleAlphaDark
        {
            val layerAlpha = lerp(
                idle,
                GlassHighlightTokens.pressedAlpha,
                currentPressProgress.value().coerceIn(0f, 1f)
            )
            Highlight.Ambient.copy(
                alpha = layerAlpha,
                // API<33 没有 AGSL shader，加宽模糊避免硬白圈（有意降级）。
                blurRadius = if (Build.VERSION.SDK_INT >= 33) Highlight.Ambient.blurRadius else 1.dp
            )
        }
    }
}

/**
 * 触点柔光（点击沉浸光感），玻璃 / 扁平控件通用。
 *
 * 用径向渐变在按压点绘制一团柔光；光被裁剪在 [shape] 内，位于玻璃面之上、内容之下。
 * @param pressProgress 按压进度提供者，<=0 时完全不绘制。
 * @param pressPosition 触点位置提供者（元素本地坐标），为空时取元素中心。
 */
@Composable
fun Modifier.glassPressGlow(
    shape: Shape,
    pressProgress: () -> Float,
    pressPosition: () -> Offset? = { null }
): Modifier {
    val isLight = isLightThemeNow()
    val currentPressProgress = rememberUpdatedState(pressProgress)
    val currentPressPosition = rememberUpdatedState(pressPosition)
    val drawBlock: ContentDrawScope.() -> Unit = remember(isLight, shape) {
        {
            val progress = currentPressProgress.value().coerceIn(0f, 1f)
            if (progress > 0f) {
                val glowAlpha =
                    (if (isLight) GlassHighlightTokens.pressGlowLight else GlassHighlightTokens.pressGlowDark) * progress
                if (glowAlpha > 0f) {
                    val center = currentPressPosition.value() ?: Offset(size.width / 2f, size.height / 2f)
                    val radius = size.maxDimension * GlassHighlightTokens.pressGlowRadiusFactor
                    clipPath(shapePath(shape, size, layoutDirection, this)) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = glowAlpha), Color.Transparent),
                                center = center,
                                radius = radius
                            ),
                            radius = radius,
                            center = center
                        )
                    }
                }
            }
            drawContent()
        }
    }
    return drawWithContent(drawBlock)
}

/**
 * 扁平柔光：给无 backdrop 的扁平半透明控件与玻璃组件兜底路径使用的同 token 边缘柔光。
 *
 * 沿 [shape] 的 outline 画一圈白色柔和描边，并被裁剪在形状内避免溢出控件边界。
 * @param pressProgress 按压进度提供者（0f=静置，1f=按下）。
 */
@Composable
fun Modifier.flatGlassLight(
    shape: Shape,
    pressProgress: () -> Float = { 0f }
): Modifier {
    val isLight = isLightThemeNow()
    val currentPressProgress = rememberUpdatedState(pressProgress)
    val drawBlock: ContentDrawScope.() -> Unit = remember(isLight, shape) {
        val paint = Paint().apply { style = PaintingStyle.Stroke }
        val shapeClipPath = Path()
        val block: ContentDrawScope.() -> Unit = {
            drawContent()
            val progress = currentPressProgress.value().coerceIn(0f, 1f)
            val idle = if (isLight) GlassHighlightTokens.idleAlphaLight else GlassHighlightTokens.idleAlphaDark
            val layerAlpha =
                lerp(idle, GlassHighlightTokens.pressedAlpha, progress) * GlassHighlightTokens.edgeBaseAlpha
            if (layerAlpha > 0f) {
                val outline = shape.createOutline(size, layoutDirection, this)
                paint.color = Color.White.copy(alpha = layerAlpha)
                paint.strokeWidth = GlassHighlightTokens.flatStrokeWidth.toPx()
                val blurRadius = GlassHighlightTokens.flatBlurRadius.toPx()
                paint.asFrameworkPaint().maskFilter =
                    if (blurRadius > 0f) {
                        BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
                    } else {
                        null
                    }
                // Glasmio 的 Canvas.clipOutline 是 internal，这里用等价的公开绘制路径：
                // 把 outline 写进复用的 Path 后 clipPath —— Rectangle / Rounded / Generic 三种
                // outline 的裁剪结果与 clipOutline 完全一致。
                writeOutlinePath(shapeClipPath, outline)
                drawIntoCanvas { canvas ->
                    canvas.save()
                    canvas.clipPath(shapeClipPath)
                    canvas.drawOutline(outline, paint)
                    canvas.restore()
                }
            }
        }
        block
    }
    return drawWithContent(drawBlock)
}

/**
 * 返回该 interactionSource 最近一次 [PressInteraction.Press] 的 pressPosition（元素本地坐标）。
 *
 * Release / Cancel 时**不清空**，保证淡出期间光位置不跳变；从未按压过则为 null。
 */
@Composable
fun rememberPressPosition(source: MutableInteractionSource): Offset? {
    var position by remember(source) { mutableStateOf<Offset?>(null) }
    LaunchedEffect(source) {
        source.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) {
                position = interaction.pressPosition
            }
        }
    }
    return position
}

/** 把形状 outline 转成 [Path]，用于把绘制裁剪在形状内。 */
private fun shapePath(
    shape: Shape,
    size: Size,
    layoutDirection: LayoutDirection,
    density: Density
): Path = Path().apply {
    writeOutlinePath(this, shape.createOutline(size, layoutDirection, density))
}

/**
 * 把 [Outline] 写进已有的 [Path]（复用 path 时不会累积旧形状）。
 *
 * 等价于 Glasmio 内部 `Canvas.clipOutline` 的形状归一化：
 * Rectangle → 矩形，Rounded → 圆角矩形，Generic → 直接拷贝路径。
 */
private fun writeOutlinePath(path: Path, outline: Outline) {
    path.rewind()
    when (outline) {
        is Outline.Rectangle -> path.addRect(outline.rect)
        is Outline.Rounded -> path.addRoundRect(outline.roundRect)
        is Outline.Generic -> path.addPath(outline.path)
    }
}

// ── 跨窗口浮层的背景模糊（BottomSheet / Dialog） ─────────────────────────────
//
// 浮层（ModalBottomSheet / Dialog）跑在**属于自己的 Window** 里，而 Compose 的 backdrop 只能录 /
// 采同一个窗口的内容 —— 所以"弹层自己再糊一遍背景"在 Compose 层做不到。实测把页面的 backdrop
// 传进弹层，弹层里画出来只剩底色（页面内容进不来）；历史上因此退化成"录自己再糊自己"，
// 每个元素后面垫着一圈自己的残影。
//
// 所以浮层的背板走**位图快照**：[ModalBackdropSnapshotHost] 在浮层打开期间用 PixelCopy 把
// Activity 窗口降采样抓成位图，浮层玻璃（[rememberModalSheetBackdrop]）把位图画进自己的坐标系，
// 再交给 kyant 做 blur / 饱和度 / 折射。位图不受跨窗口限制，所以弹层里拿到的是**真的**背景，
// 而且是活的（快照持续刷新，播放页渐变也跟着动）。
//
// 坑（实测，写在这里免得再踩）：API 31+ 的 Window#setBackgroundBlurRadius()（"系统跨窗口模糊"）
// 在这台 MIUI 设备上会被静默忽略 —— 标志位和半径都写进窗口了、isCrossWindowBlurEnabled 也是
// true，但 SurfaceFlinger 侧 backgroundBlurRadius 始终是 0，画面上一点糊都没有。所以不能只靠它。

/** 一张覆盖整个窗口的降采样快照。 */
class WindowSnapshot(
    val image: ImageBitmap,
    /** 快照对应的窗口尺寸（px）：用来把降采样图放大回窗口坐标。 */
    val windowWidthPx: Int,
    val windowHeightPx: Int,
    /**
     * 被快照的那个窗口（主窗口）在**屏幕上**的原点。
     *
     * 快照的 (0,0) 是这个窗口自己的左上角，而 Dialog 这类浮层窗口
     * 往往是「满宽 + 内容高、垂直居中」——它的窗口坐标系和主窗口差着一个窗口原点。
     * 只有减掉这个原点，浮层里采样到的背景才能和浮层背后的真实内容对上。
     */
    val windowLeftOnScreenPx: Int = 0,
    val windowTopOnScreenPx: Int = 0
)

/** 跨窗口浮层的单次注册项（位置提供器 + 类型）。 */
internal class ModalPositionRegistration(
    val provider: () -> Float?,
    val isBottomSheet: Boolean
)

/** 跨窗口浮层的计数 + 背景快照 + 实时位置跟踪。 */
class ModalBackdropBlurState {
    internal var openCount by mutableIntStateOf(0)

    /** 主窗口内容的降采样快照；浮层打开期间由 [ModalBackdropSnapshotHost] 持续刷新。 */
    internal var snapshot by mutableStateOf<WindowSnapshot?>(null)

    private val registrations = mutableStateListOf<ModalPositionRegistration>()

    /** 记录最近一次活动的浮层是否是 BottomSheet，确保退出淡出时准确判断 */
    internal var lastWasBottomSheet by mutableStateOf(false)
        private set

    internal fun registerPositionProvider(provider: () -> Float?, isBottomSheet: Boolean) {
        registrations.add(ModalPositionRegistration(provider, isBottomSheet))
        lastWasBottomSheet = isBottomSheet
    }

    internal fun unregisterPositionProvider(provider: () -> Float?) {
        registrations.removeAll { it.provider === provider }
        registrations.lastOrNull()?.let {
            lastWasBottomSheet = it.isBottomSheet
        }
    }

    internal val activeRegistration: ModalPositionRegistration?
        get() = registrations.lastOrNull()

    val hasActiveRegistration: Boolean
        get() = registrations.isNotEmpty()

    /** 当前活动浮层顶部的实时 Y 坐标（像素），下拉 sheet 时随手势实时增大。 */
    val currentSheetTopPx: Float?
        get() = activeRegistration?.provider?.invoke()

    /** 当前活动浮层是否是 BottomSheet（为 false 时表示 Dialog 等居中弹层）。 */
    val isCurrentBottomSheet: Boolean
        get() = activeRegistration?.isBottomSheet == true

    /** 是否有浮层打开（驱动快照抓取与浮层外兜底模糊的淡入淡出）。 */
    val isOpen: Boolean get() = openCount > 0
}

val LocalModalBackdropBlur = staticCompositionLocalOf { ModalBackdropBlurState() }

/** 每个跨窗口浮层（BottomSheet / Dialog）调用一次，消失自动注销。 */
@Composable
fun RegisterModalBackdropBlur() {
    val state = LocalModalBackdropBlur.current
    DisposableEffect(state) {
        state.openCount++
        onDispose { state.openCount = (state.openCount - 1).coerceAtLeast(0) }
    }
}

/**
 * 玻璃弹层自绘的拖拽把手（与队列 / 播放器弹层同款外观）。
 *
 * ⚠️ 凡是"玻璃铺满整个 sheet"的弹层都必须同时做三件事：
 * 1. `dragHandle = null` —— 关掉 M3 默认把手；
 * 2. `contentWindowInsets = { WindowInsets(0) }` —— 清掉默认的内容 inset；
 * 3. 把本组件放进玻璃层内部的顶部。
 *
 * 否则默认把手与内容 inset 会占掉 sheet 顶部（以及底部系统栏）那两条，
 * 而我们的玻璃面板是从内容区开始画的 —— 那两条就变成透明的、直接透出后面的页面，
 * 整个弹层看上去比实际小一截（真机上模块设置 / 已隐藏托盘 / 评论就是这样）。
 */
@Composable
fun SheetDragHandle(modifier: Modifier = Modifier) {
    val handleColor = if (isLightThemeNow()) {
        Color.Black.copy(alpha = 0.3f)
    } else {
        Color.White.copy(alpha = 0.3f)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 20.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(handleColor)
        )
    }
}

/**
 * 浮层背景快照的抓取器，挂在**主窗口**里（和页面内容同一层，不能放进浮层自己的窗口）。
 *
 * [enabled] 为 true（有浮层打开）时用 PixelCopy 反复把 Activity 窗口抓成 1/4 降采样位图：
 * 1. 独立后台 HandlerThread：彻底从主线程 Looper 剥离 PixelCopy 回调，避免主线程微卡顿；
 * 2. 双缓冲架构（Double Buffering）：两个位图交替写入与渲染，彻底避免读写撕裂，循环内零对象分配与零 GC 停顿；
 * 3. 动态帧率控制（~40 FPS）：将原 100ms (10 FPS) 提升至 25ms 节奏并补偿执行耗时，背景模糊无比流畅；
 * 4. 浮层关掉立刻停手，平时零开销。
 */
@Composable
fun ModalBackdropSnapshotHost(enabled: Boolean) {
    val state = LocalModalBackdropBlur.current
    val context = LocalContext.current
    val view = LocalView.current
    val window = remember(context) { (context as? Activity)?.window }

    val copyThread = remember {
        HandlerThread("ModalPixelCopyThread", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    }
    val copyHandler = remember(copyThread) { Handler(copyThread.looper) }

    DisposableEffect(copyThread) {
        onDispose {
            copyThread.quitSafely()
        }
    }

    LaunchedEffect(enabled, window, view.width, view.height) {
        val target = if (enabled) window else null
        val activity = context as? Activity
        if (target == null || activity == null || activity.isFinishing || activity.isDestroyed || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            state.snapshot = null
            return@LaunchedEffect
        }
        val widthPx = view.width
        val heightPx = view.height
        if (widthPx <= 0 || heightPx <= 0) {
            state.snapshot = null
            return@LaunchedEffect
        }
        val scale = ModalBlurDefaults.snapshotDownScale
        val snapWidth = (widthPx / scale).coerceAtLeast(1)
        val snapHeight = (heightPx / scale).coerceAtLeast(1)

        val bitmapA = Bitmap.createBitmap(snapWidth, snapHeight, Bitmap.Config.ARGB_8888)
        val bitmapB = Bitmap.createBitmap(snapWidth, snapHeight, Bitmap.Config.ARGB_8888)
        // 主窗口在屏幕上的原点：Dialog 窗口通常不是全屏，浮层里要靠它把快照对齐回来
        val locationOnScreen = IntArray(2)
        view.getLocationOnScreen(locationOnScreen)
        val windowLeftOnScreen = locationOnScreen[0]
        val windowTopOnScreen = locationOnScreen[1]
        val snapshotA = WindowSnapshot(bitmapA.asImageBitmap(), widthPx, heightPx, windowLeftOnScreen, windowTopOnScreen)
        val snapshotB = WindowSnapshot(bitmapB.asImageBitmap(), widthPx, heightPx, windowLeftOnScreen, windowTopOnScreen)
        val snapshots = arrayOf(snapshotA, snapshotB)
        val bitmaps = arrayOf(bitmapA, bitmapB)
        var writeIndex = 0

        val targetIntervalMs = ModalBlurDefaults.snapshotIntervalMs

        try {
            while (isActive) {
                val startTime = SystemClock.uptimeMillis()
                val targetBitmap = bitmaps[writeIndex]
                val copied = suspendCancellableCoroutine { continuation ->
                    try {
                        PixelCopy.request(
                            target,
                            targetBitmap,
                            { result -> continuation.resume(result == PixelCopy.SUCCESS) },
                            copyHandler
                        )
                    } catch (_: Throwable) {
                        continuation.resume(false)
                    }
                }
                if (copied) {
                    state.snapshot = snapshots[writeIndex]
                    writeIndex = 1 - writeIndex
                }
                val elapsed = SystemClock.uptimeMillis() - startTime
                val remainingDelay = targetIntervalMs - elapsed
                if (remainingDelay > 0) {
                    delay(remainingDelay)
                } else {
                    yield()
                }
            }
        } finally {
            state.snapshot = null
        }
    }
}

/** 浮层玻璃的背板：位图快照 + 必须挂在同一元素上的定位 modifier。 */
class ModalSheetBackdrop internal constructor(
    val backdrop: Backdrop,
    val offsetModifier: Modifier
)

/**
 * 浮层玻璃专用的"真背景"背板（普通居中 Dialog / 无拖拽状态浮层使用）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberModalSheetBackdrop(): ModalSheetBackdrop = rememberModalSheetBackdropInternal(
    sheetState = null,
    sheetTopPx = null
)

/**
 * 浮层玻璃专用的"真背景"背板：把主窗口快照画进浮层自己的坐标系，再交给 kyant 模糊。
 *
 * @param sheetState 底部弹层（ModalBottomSheet）的状态对象。传入后将**严格实时跟随下拉/滑动拖拽手势**
 *   同步更新背景映射坐标与外圈模糊裁切线，彻底解决"预估写死位置、一拉下就暴露错位"的视觉缺陷。
 * @param sheetTopPx 自定义顶部 Y 坐标提供者（像素），优先级高于布局定位。
 *
 * 返回的 [ModalSheetBackdrop.offsetModifier] **必须挂到同一个玻璃元素上** —— 它负责在没有 sheetState
 * 时（如普通居中 Dialog）对齐元素位置。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberModalSheetBackdrop(
    sheetState: SheetState?,
    sheetTopPx: (() -> Float)? = null
): ModalSheetBackdrop = rememberModalSheetBackdropInternal(
    sheetState = sheetState,
    sheetTopPx = sheetTopPx
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberModalSheetBackdropInternal(
    sheetState: SheetState?,
    sheetTopPx: (() -> Float)?
): ModalSheetBackdrop {
    val state = LocalModalBackdropBlur.current
    /** 元素在**自己窗口**里的位置（BottomSheet 用：它的窗口就是全屏）。 */
    val elementOffset = remember { mutableStateOf(Offset.Zero) }
    /**
     * 元素在**屏幕上**的位置（Dialog 用）。
     *
     * Compose 的 Dialog 窗口通常是「满宽 + 内容高、垂直居中」，
     * 所以 `positionInWindow()` 拿到的是"在弹窗小窗口里"的坐标（往往接近 0），
     * 而快照是主窗口内容 —— 两者差着一个窗口原点，直接用就会整体错位。
     */
    val elementOffsetOnScreen = remember { mutableStateOf(Offset.Zero) }

    val isBottomSheet = sheetState != null
    val currentTopPxProvider: () -> Float? = remember(sheetState, sheetTopPx) {
        {
            val offsetFromState = try {
                sheetState?.requireOffset()?.takeIf { !it.isNaN() && !it.isInfinite() }
            } catch (_: Throwable) {
                null
            }
            offsetFromState
                ?: sheetTopPx?.invoke()
                // 给主窗口上的"外圈兜底模糊"用的浮层顶边：必须是**屏幕**坐标，
                // 否则居中 Dialog 会把自己的顶边报成接近 0，模糊分界线整条画错位置。
                ?: elementOffsetOnScreen.value.y.takeIf { it > 0f }
        }
    }

    DisposableEffect(state, currentTopPxProvider, isBottomSheet) {
        state.registerPositionProvider(currentTopPxProvider, isBottomSheet)
        onDispose {
            state.unregisterPositionProvider(currentTopPxProvider)
        }
    }

    val backdrop = remember(state, currentTopPxProvider) {
        object : Backdrop {
            override val isCoordinatesDependent: Boolean = false

            override fun DrawScope.drawBackdrop(
                density: Density,
                coordinates: LayoutCoordinates?,
                layerBlock: (GraphicsLayerScope.() -> Unit)?
            ) {
                val snapshot = state.snapshot ?: return
                // BottomSheet：窗口本身就是全屏，窗口坐标 == 屏幕坐标，沿用原来的算法。
                // Dialog：窗口不是全屏，必须换成「元素屏幕坐标 − 主窗口屏幕原点」，
                // 否则面板里采样到的背景会整体错开一个窗口原点（实测就是这条导致"背景错位"）。
                val offset = if (sheetState != null) {
                    Offset(
                        elementOffset.value.x,
                        currentTopPxProvider() ?: elementOffset.value.y
                    )
                } else {
                    Offset(
                        elementOffsetOnScreen.value.x - snapshot.windowLeftOnScreenPx,
                        elementOffsetOnScreen.value.y - snapshot.windowTopOnScreenPx
                    )
                }
                translate(-offset.x, -offset.y) {
                    drawImage(
                        image = snapshot.image,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(snapshot.image.width, snapshot.image.height),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(snapshot.windowWidthPx, snapshot.windowHeightPx),
                        filterQuality = FilterQuality.Low
                    )
                }
            }
        }
    }
    val offsetModifier = remember {
        Modifier.onGloballyPositioned {
            elementOffset.value = it.positionInWindow()
            elementOffsetOnScreen.value = it.positionOnScreen()
        }
    }
    return remember(backdrop, offsetModifier) { ModalSheetBackdrop(backdrop, offsetModifier) }
}

/**
 * 侧边栏抽屉专用的真背景背板：
 * 绝不再使用 [onGloballyPositioned] 这种在手势拖拽过程中滞后 1 帧的布局坐标系，
 * 而是直接由 [drawerState.requireOffset] 驱动水平对齐，
 * 彻底消除手势拖拽与弹簧回弹过程中的背景模糊抖动（Jitter）与撕裂！
 */
class DrawerBackdrop internal constructor(
    val baseBackdrop: LayerBackdrop,
    private val offsetProvider: () -> Float
) : Backdrop {
    override val isCoordinatesDependent: Boolean = false

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?
    ) {
        val currentX = offsetProvider()
        translate(-currentX, 0f) {
            drawLayer(baseBackdrop.graphicsLayer)
        }
    }
}

/**
 * 为侧边栏创建无抖动的动态水平对齐背板。
 */
@Composable
fun rememberDrawerBackdrop(
    baseBackdrop: Backdrop,
    drawerState: DrawerState?
): Backdrop {
    if (baseBackdrop !is LayerBackdrop || drawerState == null) {
        return baseBackdrop
    }
    val offsetProvider: () -> Float = remember(drawerState) {
        {
            try {
                drawerState.currentOffset.takeIf { !it.isNaN() && !it.isInfinite() } ?: 0f
            } catch (_: Throwable) {
                0f
            }
        }
    }
    return remember(baseBackdrop, offsetProvider) {
        DrawerBackdrop(baseBackdrop, offsetProvider)
    }
}

/**
 * 无回弹抽屉的背板：偏移直接读 [IanDrawerState] 的锚定位移，
 * 拖拽与松手后的 tween 全程同源，不会出现"背景慢一帧"的抖动。
 */
@Composable
fun rememberIanDrawerBackdrop(
    baseBackdrop: Backdrop,
    offsetProvider: () -> Float
): Backdrop {
    if (baseBackdrop !is LayerBackdrop) return baseBackdrop
    return remember(baseBackdrop, offsetProvider) {
        DrawerBackdrop(baseBackdrop, offsetProvider)
    }
}

/** 弹层背景模糊的统一参数（要调只改这里）。 */
object ModalBlurDefaults {
    /** 浮层外兜底模糊的强度。 */
    val blurRadius = 8.dp

    /** 背景快照的降采样倍数（越小越清晰、拷贝越贵）。 */
    const val snapshotDownScale = 4

    /** 背景快照的刷新间隔（ms）；从 100ms (10 FPS) 提升至 25ms (~40 FPS)，彻底解决模糊背景掉帧感。 */
    const val snapshotIntervalMs = 25L

    /** 底部压暗强度。 */
    const val dimAlpha = 0.15f

    /** 从屏幕高度的多少比例处开始渐入模糊（上方保持清晰）。 */
    const val fadeStartFraction = 0.35f

    /** 模糊随弹层出现/退出的淡入淡出时长（与弹层动画节奏对齐）。 */
    const val fadeDurationMs = 260
}

/**
 * 弹层背景模糊的开关值（0→1 渐入、1→0 渐出），与弹层动画同步。
 * 录制快照的条件也要用它（>0 时继续录），否则淡出期间快照会变成空白。
 */
@Composable
fun rememberModalBackdropBlurAlpha(open: Boolean): Float {
    val alpha by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(ModalBlurDefaults.fadeDurationMs),
        label = "modalBackdropBlurAlpha"
    )
    return alpha
}

/**
 * 弹层背后的背景模糊遮罩（仅针对常规居中 Dialog 弹层提供全屏毛玻璃与暗化）。
 *
 * 核心优化（彻底根治"退出 sheet 瞬间闪现模糊"与"手势掉帧"）：
 * 1. BottomSheet 浮层由其自身窗口内部的 [rememberModalSheetBackdrop] 负责真实的动态对齐背景玻璃；
 *    主窗口（MainScreen）绝对不在底部重叠绘制遮罩，彻底杜绝退出瞬间残留闪现与拖拽阶段的冗余离屏渲染；
 * 2. 对话框（Dialog）场景下，提供全屏均匀毛玻璃模糊与平滑淡出，不出现任何突兀跳动或残影。
 */
@Composable
fun ModalBackdropBlurOverlay(
    visible: Boolean,
    backdrop: Backdrop,
    alpha: Float = 1f,
    modifier: Modifier = Modifier,
    blurRadius: Dp = ModalBlurDefaults.blurRadius,
    dimAlpha: Float = ModalBlurDefaults.dimAlpha,
    fadeStartFraction: Float = ModalBlurDefaults.fadeStartFraction
) {
    if (!visible || alpha <= 0.001f) return
    val blurState = LocalModalBackdropBlur.current

    // BottomSheet 浮层完全由自身内部的 sheetGlass 负责渲染玻璃；
    // 主窗口坚决不画底部遮罩，彻底根除退出瞬间闪现模糊的问题
    val isOrWasBottomSheet = blurState.isCurrentBottomSheet ||
        (blurState.openCount == 0 && blurState.lastWasBottomSheet)
    if (isOrWasBottomSheet) return

    Box(
        modifier
            .fillMaxSize()
            // Offscreen：alpha 与弹层动画同步淡入淡出
            .graphicsLayer {
                this.alpha = alpha
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                // 对话框（Dialog）：全屏均匀模糊压暗背景
                drawContent()
                drawRect(Color.Black.copy(alpha = dimAlpha))
            }
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = {
                    blur(blurRadius.toPx())
                },
                highlight = null,
                shadow = null
            )
    )
}
