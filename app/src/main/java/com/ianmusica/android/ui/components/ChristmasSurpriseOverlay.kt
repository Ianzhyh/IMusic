package com.ianmusica.android.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.ianmusica.android.utils.ChristmasEasterEgg
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * 圣诞限定特效的时间闸门（不落盘、不弹窗、不打断操作）：
 * 每年设备本地时间 12/24 00:00:00（含）至 12/26 00:00:00（不含）生效；
 * 到点自动开启、到期自动消失；每 ≤60 秒校时一次，手动改时间/时区也会在 1 分钟内重新判断。
 */
@Composable
internal fun rememberChristmasEasterEggActive(): State<Boolean> {
    val active = remember { mutableStateOf(ChristmasEasterEgg.isActive(ZonedDateTime.now())) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = ZonedDateTime.now()
            val next = ChristmasEasterEgg.isActive(now)
            if (active.value != next) active.value = next
            delay(
                ChristmasEasterEgg.millisUntilBoundary(now).coerceAtMost(60_000L).coerceAtLeast(500L),
            )
        }
    }
    return active
}

/**
 * 全屏圣诞氛围特效层：只负责绘制，不申请触摸/焦点，不参与布局测量，完全透传点击滑动。
 * - 每次打开应用只飘一轮“开场雪”（约 45 秒含淡入/淡出），时间到自动淡出并彻底停止帧循环，绝不整日下雪；
 * - 飘雪：近/中/远三层景深，含六角结晶雪花与柔光雪粒；
 * - 光斑：暖金/莓红/松绿/冰蓝四色虚化灯产生的柔和 bokeh（静态缓慢呼吸，无持续帧循环）；
 * - 星芒：散落微光；
 * - 开场雪结束后自动清空所有装饰，恢复纯黑/纯白页面；离开再进入才会重新下一轮开场雪。
 * 窗口外不组合、不启动帧循环，零常驻开销。
 */
@Composable
fun ChristmasSurpriseOverlay(modifier: Modifier = Modifier) {
    val active by rememberChristmasEasterEggActive()
    // 每个组合生命周期（每次启动/进入根界面）只播一轮；播放完后 finished 置 true，永久停画。
    var finished by remember { mutableStateOf(false) }
    if (!active || finished) return

    val isDark = LocalGlassColors.current.isDark
    val flakes = remember { buildSnowflakes() }
    val orbs = remember { buildBokehOrbs() }
    val sparkles = remember { buildSparkles() }
    var elapsedSeconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var startNanos = 0L
        while (true) {
            val keepGoing = withFrameNanos { frameNanos ->
                if (startNanos == 0L) startNanos = frameNanos
                val elapsed = ((frameNanos - startNanos) / 1_000_000_000.0).toFloat()
                elapsedSeconds = elapsed
                elapsed < ChristmasEasterEgg.SNOW_BURST_SECONDS
            }
            if (!keepGoing) break
        }
        // 到点自动退场：从组合树移除画布，帧循环和绘制负载归零。
        finished = true
    }

    val burstAlpha = ChristmasEasterEgg.snowBurstAlpha(elapsedSeconds)
    if (burstAlpha <= 0f) return

    Canvas(modifier = modifier.fillMaxSize().graphicsLayer { alpha = burstAlpha }) {
        // 只在绘制期读取时钟状态；逐帧只重绘，不触发重组、不阻塞主线程输入。
        drawChristmasMagic(
            t = elapsedSeconds,
            isDark = isDark,
            flakes = flakes,
            orbs = orbs,
            sparkles = sparkles,
        )
    }
}

private const val TAU = (PI * 2.0).toFloat()
private val WarmGold = Color(0xFFFFC861)
private val BerryRed = Color(0xFFE8575F)
private val PineGreen = Color(0xFF49C692)
private val IceBlue = Color(0xFF8DCBFF)

private data class SnowflakeSeed(
    val x: Float,
    val y: Float,
    val depth: Float,
    val radiusDp: Float,
    val fallSpeed: Float,
    val wind: Float,
    val swayDp: Float,
    val swayRate: Float,
    val phase: Float,
    val twinkleRate: Float,
    val crystal: Boolean,
)

private data class BokehOrbSeed(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val color: Color,
    val phase: Float,
    val drift: Float,
    val driftRate: Float,
    val twinkleRate: Float,
)

private data class SparkleSeed(
    val x: Float,
    val y: Float,
    val sizeDp: Float,
    val phase: Float,
    val rate: Float,
    val warm: Boolean,
)

private fun buildSnowflakes(): List<SnowflakeSeed> {
    val random = Random(20261224)
    return List(46) { index ->
        val depth = 0.22f + random.nextFloat() * 0.78f
        val crystal = depth > 0.56f && index % 4 == 0
        SnowflakeSeed(
            x = random.nextFloat(),
            y = random.nextFloat(),
            depth = depth,
            radiusDp = if (crystal) 4.1f + random.nextFloat() * 2.2f else 1.0f + depth * 2.1f + random.nextFloat() * 0.6f,
            fallSpeed = 0.032f + depth * 0.08f + random.nextFloat() * 0.018f,
            wind = (random.nextFloat() - 0.5f) * 0.03f - 0.004f,
            swayDp = 6f + depth * 22f + random.nextFloat() * 6f,
            swayRate = 0.35f + random.nextFloat() * 0.75f,
            phase = random.nextFloat() * TAU,
            twinkleRate = 0.6f + random.nextFloat() * 1.6f,
            crystal = crystal,
        )
    }
}

private fun buildBokehOrbs(): List<BokehOrbSeed> = listOf(
    BokehOrbSeed(0.07f, 0.14f, 76f, WarmGold, 0.3f, 0.022f, 0.21f, 0.55f),
    BokehOrbSeed(0.93f, 0.10f, 64f, BerryRed, 1.9f, 0.020f, 0.19f, 0.62f),
    BokehOrbSeed(0.045f, 0.43f, 25f, PineGreen, 3.4f, 0.028f, 0.30f, 0.78f),
    BokehOrbSeed(0.955f, 0.39f, 24f, WarmGold, 4.3f, 0.030f, 0.27f, 0.74f),
    BokehOrbSeed(0.10f, 0.79f, 51f, PineGreen, 2.4f, 0.024f, 0.22f, 0.58f),
    BokehOrbSeed(0.91f, 0.82f, 72f, WarmGold, 5.1f, 0.022f, 0.20f, 0.50f),
    BokehOrbSeed(0.57f, 0.91f, 19f, IceBlue, 0.9f, 0.030f, 0.33f, 0.85f),
    BokehOrbSeed(0.41f, 0.065f, 16f, BerryRed, 4.8f, 0.032f, 0.36f, 0.90f),
    BokehOrbSeed(0.74f, 0.66f, 15f, BerryRed, 2.9f, 0.028f, 0.31f, 0.82f),
    BokehOrbSeed(0.24f, 0.30f, 13f, IceBlue, 1.4f, 0.031f, 0.34f, 0.88f),
)

private fun buildSparkles(): List<SparkleSeed> {
    val random = Random(122625)
    return List(14) { index ->
        SparkleSeed(
            x = 0.06f + random.nextFloat() * 0.88f,
            y = 0.06f + random.nextFloat() * 0.88f,
            sizeDp = 2.2f + random.nextFloat() * 3.3f,
            phase = random.nextFloat() * TAU,
            rate = 0.8f + random.nextFloat() * 1.9f,
            warm = index % 3 != 1,
        )
    }
}

private fun wrap01(value: Float): Float {
    val wrapped = value % 1f
    return if (wrapped < 0f) wrapped + 1f else wrapped
}

private fun Color.fade(alpha: Float): Color = copy(alpha = this.alpha * alpha)

private fun DrawScope.drawChristmasMagic(
    t: Float,
    isDark: Boolean,
    flakes: List<SnowflakeSeed>,
    orbs: List<BokehOrbSeed>,
    sparkles: List<SparkleSeed>,
) {
    val width = size.width
    val height = size.height
    val densityValue = density

    // 1. 柔和节日光斑（只画在画面边缘与角落，低透明度，不遮内容）。
    val orbBaseAlpha = if (isDark) 0.135f else 0.085f
    orbs.forEach { orb ->
        val cx = (orb.x + sin(t * orb.driftRate + orb.phase) * orb.drift) * width
        val cy = (orb.y + cos(t * orb.driftRate * 0.83f + orb.phase) * orb.drift * 0.8f) * height
        val radius = orb.radiusDp.dp.toPx() * (1f + 0.07f * sin(t * 0.55f + orb.phase))
        val pulse = 0.62f + 0.38f * sin(t * orb.twinkleRate + orb.phase)
        val peak = (orbBaseAlpha * pulse).coerceIn(0f, 1f)
        val center = Offset(cx, cy)
        val brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to orb.color.copy(alpha = peak * 0.42f),
                0.55f to orb.color.copy(alpha = peak * 0.38f),
                0.82f to orb.color.copy(alpha = peak),
                1f to orb.color.copy(alpha = 0f),
            ),
            center = center,
            radius = radius,
        )
        drawCircle(brush = brush, radius = radius, center = center)
    }

    // 2. 闪烁星芒。
    val starAlphaScale = if (isDark) 0.86f else 0.62f
    sparkles.forEach { star ->
        val twinkle = (0.5f + 0.5f * sin(t * star.rate + star.phase)).coerceIn(0f, 1f).pow(2.4f)
        if (twinkle < 0.03f) return@forEach
        val center = Offset(
            (star.x + sin(t * 0.18f + star.phase) * 0.008f) * width,
            (star.y + cos(t * 0.15f + star.phase) * 0.008f) * height,
        )
        drawSparkle(
            center = center,
            radius = star.sizeDp.dp.toPx() * (0.72f + 0.28f * twinkle),
            color = if (star.warm) WarmGold else Color(0xFFFFF8E8),
            alpha = twinkle * starAlphaScale,
        )
    }

    // 3. 飘雪：远层更小更淡，近层带柔光或六角结晶。
    flakes.forEach { flake ->
        val depth = flake.depth
        val sway = sin(t * flake.swayRate + flake.phase) * flake.swayDp.dp.toPx()
        val cx = wrap01(flake.x + t * flake.wind) * (width + 24.dp.toPx()) - 12.dp.toPx() + sway
        val cy = wrap01(flake.y + t * flake.fallSpeed) * (height + 16.dp.toPx()) - 8.dp.toPx()
        val twinkle = 0.82f + 0.18f * sin(t * flake.twinkleRate + flake.phase)
        val baseAlpha = (0.28f + depth * 0.60f) * twinkle
        val snowAlpha = if (isDark) baseAlpha else baseAlpha * 0.78f
        val core = if (isDark) Color(0xFFFFFBF4) else Color(0xFF5BA6DD)
        val glow = if (isDark) Color(0xFFD7E9FF) else Color(0xFFC9E7FF)
        val center = Offset(cx, cy)
        val radius = flake.radiusDp.dp.toPx()

        if (flake.crystal) {
            drawSnowCrystal(
                center = center,
                radius = radius,
                rotationDeg = (flake.phase * 16f + t * 16f) % 360f,
                color = core,
                glow = glow,
                alpha = snowAlpha.coerceAtMost(0.92f),
                stroke = 1.05.dp.toPx() * (0.8f + depth * 0.45f),
            )
        } else {
            // 近景雪粒的柔光晕（远景仅实心点，降低填充率）。
            if (depth > 0.5f) {
                drawCircle(
                    color = glow.copy(alpha = snowAlpha * 0.16f),
                    radius = radius * 2.6f,
                    center = center,
                )
            }
            drawCircle(
                color = core.copy(alpha = snowAlpha),
                radius = radius,
                center = center,
            )
        }
    }

    // 4. 每 30 秒掠过一次的圣诞老人雪橇。
    val cycle = 30f
    val duration = 11f
    val local = (t + 7.5f) % cycle
    if (local < duration) {
        val progress = (local / duration).coerceIn(0f, 1f)
        val edge = minOf(progress / 0.12f, (1f - progress) / 0.16f).coerceIn(0f, 1f)
        val smoothEdge = edge * edge * (3f - 2f * edge)
        val x = width * (-0.22f + 1.44f * progress)
        val y = height * (0.185f + 0.028f * sin(progress * TAU + 0.7f)) + sin(t * 3.3f) * 3.5.dp.toPx()
        val widthDp = width / densityValue
        val unit = 1.dp.toPx() * (widthDp / 420f).coerceIn(0.78f, 1.35f)
        drawSantaSleighFlyby(
            origin = Offset(x, y),
            unit = unit,
            t = t,
            alpha = smoothEdge * (if (isDark) 0.96f else 0.88f),
        )
    }
}

private fun DrawScope.drawSnowCrystal(
    center: Offset,
    radius: Float,
    rotationDeg: Float,
    color: Color,
    glow: Color,
    alpha: Float,
    stroke: Float,
) {
    drawCircle(color = glow.copy(alpha = alpha * 0.20f), radius = radius * 1.75f, center = center)
    val lineColor = color.copy(alpha = alpha)
    repeat(6) { arm ->
        val angleDeg = rotationDeg + arm * 60f
        val angle = angleDeg * PI / 180.0
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        drawLine(
            color = lineColor,
            start = center,
            end = Offset(center.x + dx * radius, center.y + dy * radius),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        val branchStart = Offset(center.x + dx * radius * 0.58f, center.y + dy * radius * 0.58f)
        for (sign in intArrayOf(-1, 1)) {
            val branchAngle = (angleDeg + sign * 44.0) * PI / 180.0
            val bx = cos(branchAngle).toFloat()
            val by = sin(branchAngle).toFloat()
            drawLine(
                color = lineColor.copy(alpha = alpha * 0.86f),
                start = branchStart,
                end = Offset(branchStart.x + bx * radius * 0.34f, branchStart.y + by * radius * 0.34f),
                strokeWidth = stroke * 0.78f,
                cap = StrokeCap.Round,
            )
        }
    }
    drawCircle(color = color.copy(alpha = alpha), radius = radius * 0.18f, center = center)
}

private fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color, alpha: Float) {
    if (alpha <= 0.02f) return
    // 柔光光环
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha * 0.34f), color.copy(alpha = 0f)),
            center = center,
            radius = radius * 2.6f,
        ),
        radius = radius * 2.6f,
        center = center,
    )
    val stroke = (radius * 0.36f).coerceAtLeast(0.8f)
    drawLine(color.copy(alpha = alpha), Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), stroke, StrokeCap.Round)
    drawLine(color.copy(alpha = alpha), Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), stroke, StrokeCap.Round)
    val diag = radius * 0.52f
    drawLine(
        color.copy(alpha = alpha * 0.55f),
        Offset(center.x - diag, center.y - diag),
        Offset(center.x + diag, center.y + diag),
        stroke * 0.62f,
        StrokeCap.Round,
    )
    drawLine(
        color.copy(alpha = alpha * 0.55f),
        Offset(center.x + diag, center.y - diag),
        Offset(center.x - diag, center.y + diag),
        stroke * 0.62f,
        StrokeCap.Round,
    )
    drawCircle(color = Color.White.copy(alpha = alpha), radius = radius * 0.26f, center = center)
}

/**
 * 圣诞老人 + 两只驯鹿 + 金色雪橇，侧视全矢量绘制。所有形状以 origin 为原点、unit 为 1 设计像素。
 */
private fun DrawScope.drawSantaSleighFlyby(origin: Offset, unit: Float, t: Float, alpha: Float) {
    if (alpha <= 0.01f) return
    val gold = Color(0xFFFFE7B0)
    val white = Color(0xFFFFFBF4)

    // 雪橇周围的暖金光晕
    val glowRadius = 104f * unit
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0f to WarmGold.copy(alpha = 0.22f * alpha),
                0.55f to WarmGold.copy(alpha = 0.09f * alpha),
                1f to WarmGold.copy(alpha = 0f),
            ),
            center = origin,
            radius = glowRadius,
        ),
        radius = glowRadius,
        center = origin,
    )

    // 雪橇尾巴洒下的星尘（向后扩散并闪烁）
    for (i in 0 until 10) {
        val back = (38f + i * 9.5f + sin(t * 1.6f + i * 1.3f) * 5f) * unit
        val spread = (sin(t * 2.1f + i * 1.7f) * (4f + i * 1.4f) + (i % 3 - 1) * 4f) * unit
        val pulse = (0.5f + 0.5f * sin(t * 5.2f + i * 1.9f)).pow(1.8f)
        val sparkleCenter = Offset(origin.x - back, origin.y + (8f + i * 0.6f) * unit + spread)
        drawSparkle(
            center = sparkleCenter,
            radius = (2.0f + (i % 3) * 1.0f) * unit * (0.7f + 0.4f * pulse),
            color = if (i % 2 == 0) gold else WarmGold,
            alpha = alpha * (0.30f + 0.55f * pulse) * (1f - i * 0.055f),
        )
    }

    withTransform({
        translate(left = origin.x, top = origin.y)
        rotate(degrees = -5f + sin(t * 2.1f) * 2.2f, pivot = Offset.Zero)
    }) {
        val runner = Path().apply {
            moveTo(-34f * unit, 0f)
            cubicTo(-39f * unit, 6f * unit, -35f * unit, 13f * unit, -27f * unit, 15f * unit)
            cubicTo(-12f * unit, 19f * unit, 9f * unit, 17f * unit, 16f * unit, 11f * unit)
            cubicTo(21f * unit, 7f * unit, 20f * unit, 1f * unit, 14f * unit, -2f * unit)
        }
        val deepGold = Color(0xFFDFA03E).fade(alpha)
        val saddleGold = Color(0xFFFFC55F).fade(alpha)
        val cream = Color(0xFFFFEDC6).fade(alpha)
        val red = Color(0xFFE74857).fade(alpha)
        val trim = Color(0xFFFFF7EC).fade(alpha)
        val skin = Color(0xFFFFD1AC).fade(alpha)
        val sackGreen = Color(0xFF2FB58A).fade(alpha)
        val sackLight = Color(0xFF75DEB4).fade(alpha * 0.65f)
        val deerColor = Color(0xFFE2A363).fade(alpha)
        val antler = Color(0xFFFFE8B8).fade(alpha)
        val rein = Color(0xFFFFE3A3).fade(alpha * 0.78f)

        // 缰绳（先画，让驯鹿与雪橇自然遮住连接处）
        drawLine(rein, Offset(10f * unit, -1f * unit), Offset(24f * unit, -5f * unit), 1.25f * unit, StrokeCap.Round)
        drawLine(rein, Offset(43f * unit, -7f * unit), Offset(55f * unit, -12f * unit), 1.25f * unit, StrokeCap.Round)

        // 驯鹿：领头的稍高，后面一只跟随，四腿交替奔跑
        drawReindeer(cx = 65f, cy = -10f, unit = unit, scale = 0.9f, color = deerColor, antlerColor = antler, runPhase = t * 9f + 1.4f)
        drawReindeer(cx = 35f, cy = -4f, unit = unit, scale = 1f, color = deerColor, antlerColor = antler, runPhase = t * 9f)

        // 雪橇连接支架与滑轨
        drawLine(deepGold, Offset(-18f * unit, 7f * unit), Offset(-15f * unit, 17f * unit), 2.2f * unit, StrokeCap.Round)
        drawLine(deepGold, Offset(3f * unit, 7f * unit), Offset(2f * unit, 16f * unit), 2.2f * unit, StrokeCap.Round)
        drawPath(runner, color = deepGold, style = Stroke(width = 2.8f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // 雪橇座椅靠背（卷曲金边）
        val seatBack = Path().apply {
            moveTo(-28f * unit, 3f * unit)
            cubicTo(-27f * unit, -5f * unit, -28f * unit, -11f * unit, -36f * unit, -15f * unit)
        }
        drawPath(seatBack, color = saddleGold, style = Stroke(width = 4.2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // 礼物袋（松绿色 + 金色束口 + 高光）
        drawCircle(color = sackGreen, radius = 8.6f * unit, center = Offset(-21f * unit, -8f * unit))
        drawCircle(color = sackLight, radius = 3.4f * unit, center = Offset(-24f * unit, -11.5f * unit))
        drawLine(
            color = cream,
            start = Offset(-27.5f * unit, -15.5f * unit),
            end = Offset(-15.5f * unit, -15.5f * unit),
            strokeWidth = 2.0f * unit,
            cap = StrokeCap.Round,
        )
        drawCircle(color = saddleGold, radius = 2.1f * unit, center = Offset(-26.2f * unit, -16.6f * unit))
        drawCircle(color = saddleGold, radius = 2.1f * unit, center = Offset(-16.8f * unit, -16.6f * unit))

        // 雪橇金色座舱
        val pan = Path().apply {
            moveTo(-28f * unit, -3f * unit)
            cubicTo(-21f * unit, 3f * unit, -4f * unit, 6f * unit, 11f * unit, 4f * unit)
            cubicTo(15f * unit, 3f * unit, 17f * unit, 1f * unit, 19f * unit, -2f * unit)
            cubicTo(15f * unit, 8f * unit, 4f * unit, 12f * unit, -13f * unit, 12f * unit)
            cubicTo(-21f * unit, 12f * unit, -27f * unit, 9f * unit, -28f * unit, -3f * unit)
            close()
        }
        drawPath(pan, color = saddleGold)
        val panRim = Path().apply {
            moveTo(-24.5f * unit, -0.6f * unit)
            cubicTo(-17f * unit, 3.4f * unit, -2f * unit, 5.2f * unit, 12f * unit, 2.6f * unit)
        }
        drawPath(panRim, color = cream.fade(0.72f), style = Stroke(width = 1.35f * unit, cap = StrokeCap.Round))

        // 圣诞老人：红外套 + 白胡子 + 歪向一侧的绒球帽
        drawOval(color = red, topLeft = Offset(-13f * unit, -6f * unit), size = Size(15f * unit, 14f * unit))
        // 伸出的手臂与绒边袖口
        drawLine(red, Offset(-2f * unit, 0f * unit), Offset(6f * unit, 0.5f * unit), 3.2f * unit, StrokeCap.Round)
        drawLine(trim, Offset(5.1f * unit, 0.3f * unit), Offset(7.5f * unit, 0.6f * unit), 3.1f * unit, StrokeCap.Round)
        drawCircle(color = skin, radius = 4.4f * unit, center = Offset(-5f * unit, -11f * unit))
        // 胡子
        drawOval(color = trim, topLeft = Offset(-9f * unit, -10.5f * unit), size = Size(8.7f * unit, 6.2f * unit))
        // 帽子红身
        val hat = Path().apply {
            moveTo(-10.8f * unit, -13.6f * unit)
            cubicTo(-10f * unit, -19f * unit, -7.2f * unit, -22.8f * unit, -0.8f * unit, -22.2f * unit)
            cubicTo(2f * unit, -22f * unit, 3f * unit, -21f * unit, 4.3f * unit, -19.8f * unit)
            cubicTo(0.5f * unit, -18.2f * unit, -0.8f * unit, -16.5f * unit, -0.6f * unit, -14.6f * unit)
            close()
        }
        drawPath(hat, color = red)
        // 白色毛绒帽檐
        drawLine(trim, Offset(-11.8f * unit, -14.2f * unit), Offset(-0.2f * unit, -14.7f * unit), 3.2f * unit, StrokeCap.Round)
        // 帽尖绒球
        drawCircle(color = trim, radius = 2.15f * unit, center = Offset(4.3f * unit, -19.7f * unit))
        // 红色小鼻尖
        drawCircle(color = Color(0xFFFF9E9E).fade(alpha), radius = 0.85f * unit, center = Offset(-1.9f * unit, -10.7f * unit))

        // 座舱前缘再次轻描高光，压住人物下缘
        drawLine(cream.fade(0.55f), Offset(11f * unit, 4.2f * unit), Offset(17f * unit, 0.8f * unit), 1.2f * unit, StrokeCap.Round)
    }
}

private fun DrawScope.drawReindeer(
    cx: Float,
    cy: Float,
    unit: Float,
    scale: Float,
    color: Color,
    antlerColor: Color,
    runPhase: Float,
) {
    fun px(x: Float): Float = (cx + x * scale) * unit
    fun py(y: Float): Float = (cy + y * scale) * unit
    fun p(x: Float, y: Float): Offset = Offset(px(x), py(y))
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, col: Color = color) {
        drawLine(col, p(x1, y1), p(x2, y2), width * scale * unit, StrokeCap.Round)
    }

    val stride = sin(runPhase) * 2.4f
    val lift = cos(runPhase) * 0.9f
    // 尾巴
    line(-10f, -2.2f, -15f, -3.8f + lift * 0.4f, 2.2f)
    // 后腿（两条交替前后摆）
    line(-6f, 1f, -12.5f + stride, 8.2f, 2.7f)
    line(-3f, 2f, -7f - stride, 10f - lift * 0.3f, 2.7f)
    // 身体
    drawOval(color = color, topLeft = p(-11f, -5.6f), size = Size(22f * scale * unit, 10.5f * scale * unit))
    // 前腿
    line(3.5f, 2f, 6.5f + stride, 9.6f, 2.7f)
    line(6.5f, 1.5f, 12.5f - stride, 8.8f - lift * 0.3f, 2.7f)
    // 脖子与头
    line(6.5f, -2f, 11f, -9f, 5.2f)
    drawOval(color = color, topLeft = p(9f, -15f), size = Size(10f * scale * unit, 6.8f * scale * unit))
    // 耳朵
    line(10.6f, -13.2f, 8.6f, -17.4f, 1.8f)
    // 鹿角（暖金色小枝）
    line(12f, -14.5f, 13f, -21.5f, 1.5f, antlerColor)
    line(13f, -18.5f, 17.2f, -20.8f, 1.45f, antlerColor)
    line(13f, -19.4f, 9.6f, -21.6f, 1.45f, antlerColor)
    line(14.4f, -16.4f, 17.4f, -16.6f, 1.3f, antlerColor)
    // 项圈（金色小带）
    line(8.6f, -6.5f, 12.4f, -7.6f, 1.7f, Color(0xFFFFE3A0).copy(alpha = color.alpha * 0.9f))
}

/** 帽檐中心锚点的画布内归一化坐标（由界面按图标中心对齐）。 */
internal const val SantaHatAnchorX = 0.5f
internal const val SantaHatAnchorY = 0.78f

/**
 * 圣诞帽（纯矢量，不依赖位图）。固定水平竖直，不做反方向歪斜：
 * - 红色帽身以中线为轴，帽尖自然向右侧轻垂，避免整顶帽子“倒扣”；
 * - 宽暖白绒帽檐水平坐在应用图标顶部，绒球正落在帽尖；
 * - 帽檐锚点固定在 (SantaHatAnchorX, SantaHatAnchorY)，界面只需把锚点对准图标中心即可。
 */
@Composable
internal fun ChristmasSantaHat(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        fun px(x: Float): Float = w * x
        fun py(y: Float): Float = h * y

        // 帽檐下的柔和贴合阴影（贴着图标上缘，不歪到一侧）
        drawOval(
            color = Color(0x29000000),
            topLeft = Offset(px(0.185f), py(0.745f)),
            size = Size(px(0.63f), py(0.12f)),
        )

        // 红色帽身：底部与帽檐等宽、居中对称，顶部自然收拢并向右轻弯。
        val cap = Path().apply {
            moveTo(px(0.185f), py(0.76f))
            cubicTo(px(0.20f), py(0.56f), px(0.26f), py(0.32f), px(0.43f), py(0.20f))
            cubicTo(px(0.53f), py(0.13f), px(0.67f), py(0.115f), px(0.79f), py(0.22f))
            cubicTo(px(0.74f), py(0.31f), px(0.715f), py(0.41f), px(0.72f), py(0.515f))
            cubicTo(px(0.725f), py(0.60f), px(0.755f), py(0.68f), px(0.815f), py(0.76f))
            close()
        }
        drawPath(
            path = cap,
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to Color(0xFFF55A66),
                    0.34f to Color(0xFFE23A4C),
                    0.68f to Color(0xFFC9253B),
                    1f to Color(0xFFA8172F),
                ),
                startX = px(0.18f),
                endX = px(0.82f),
            ),
        )

        // 右侧顺着帽锥走向的深红折痕（增加丝绒体积感，不改变轮廓）
        val fold = Path().apply {
            moveTo(px(0.63f), py(0.30f))
            cubicTo(px(0.66f), py(0.45f), px(0.69f), py(0.61f), px(0.755f), py(0.76f))
            lineTo(px(0.64f), py(0.76f))
            cubicTo(px(0.60f), py(0.62f), px(0.585f), py(0.46f), px(0.62f), py(0.335f))
            close()
        }
        drawPath(fold, color = Color(0x22000000))

        // 帽身左侧的柔和高光条
        val shine = Path().apply {
            moveTo(px(0.265f), py(0.68f))
            cubicTo(px(0.29f), py(0.53f), px(0.35f), py(0.36f), px(0.51f), py(0.25f))
        }
        drawPath(
            path = shine,
            color = Color(0x5CFFFFFF),
            style = Stroke(width = px(0.045f), cap = StrokeCap.Round),
        )

        // 白色毛绒帽檐：水平胶囊，居中压在红色帽身底缘（先暗底、后亮面、最后高光）。
        val brimLeft = px(0.135f)
        val brimWidth = px(0.73f)
        drawRoundRect(
            color = Color(0xFFE1D0C1),
            topLeft = Offset(brimLeft, py(0.725f)),
            size = Size(brimWidth, py(0.185f)),
            cornerRadius = CornerRadius(minOf(brimWidth * 0.27f, py(0.0925f)), minOf(brimWidth * 0.27f, py(0.0925f))),
        )
        drawRoundRect(
            color = Color(0xFFFFF8F1),
            topLeft = Offset(brimLeft, py(0.69f)),
            size = Size(brimWidth, py(0.175f)),
            cornerRadius = CornerRadius(minOf(brimWidth * 0.27f, py(0.0875f)), minOf(brimWidth * 0.27f, py(0.0875f))),
        )
        drawRoundRect(
            color = Color(0x80FFFFFF),
            topLeft = Offset(px(0.225f), py(0.723f)),
            size = Size(px(0.55f), py(0.040f)),
            cornerRadius = CornerRadius(px(0.02f), px(0.02f)),
        )

        // 白色毛绒球：正好落在向右轻垂的帽尖，居中于红色帽尖末端。
        val pomX = px(0.79f)
        val pomY = py(0.205f)
        drawCircle(color = Color(0x29000000), radius = px(0.104f), center = Offset(pomX + px(0.005f), pomY + py(0.015f)))
        drawCircle(color = Color(0xFFE7D9CC), radius = px(0.103f), center = Offset(pomX, pomY))
        drawCircle(color = Color(0xFFFDF8F1), radius = px(0.094f), center = Offset(pomX - px(0.007f), pomY - py(0.007f)))
        drawCircle(color = Color(0xA6FFFFFF), radius = px(0.032f), center = Offset(pomX - px(0.026f), pomY - py(0.026f)))
    }
}
