package com.ianmusica.android.playback.floating

import android.content.Context
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.ianmusica.android.R
import com.ianmusica.android.domain.FloatingLyricsSettings
import com.ianmusica.android.domain.FloatingLyricsStyle
import com.ianmusica.android.domain.LyricFontPreset
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.playback.vendor.LyricCursor
import com.ianmusica.android.ui.lyrics.LyricTypography
import com.ianmusica.android.ui.lyrics.rememberResolvedLyricFontFamily
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 悬浮窗渲染锚点快照（仅事件驱动与 500ms 轻校准刷新，绝不每帧推送引起重组）。
 */
@Immutable
data class FloatingLyricsUiState(
    val settings: FloatingLyricsSettings = FloatingLyricsSettings(),
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val anchorPositionMs: Long = 0L,
    val anchorElapsedRealtimeMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val themeColor: Color = Color(0xFFFA2D48),
    val lyrics: List<LyricLine> = emptyList(),
    val lyricFontPreset: LyricFontPreset = LyricFontPreset.APPLE,
    val customFontPath: String = "",
) {
    /** 基于系统单调时钟外推当前毫秒位置（供 120fps `withFrameMillis` 顺滑驱动）。 */
    fun interpolatedPositionMs(nowElapsedRealtimeMs: Long = SystemClock.elapsedRealtime()): Long {
        if (!isPlaying || anchorElapsedRealtimeMs <= 0L) return anchorPositionMs.coerceAtLeast(0L)
        val delta = (nowElapsedRealtimeMs - anchorElapsedRealtimeMs).coerceAtLeast(0L)
        return (anchorPositionMs + (delta * playbackSpeed).toLong()).coerceAtLeast(0L)
    }
}

/** 悬浮窗极简播控与外观交互回调。 */
interface FloatingLyricsCallbacks {
    fun onPrevious()
    fun onTogglePlayPause()
    fun onNext()
    fun onToggleStyle()
    fun onSelectColor(followTheme: Boolean, customColorArgb: Long)
    fun onCycleFontSize()
    fun onLock()
    fun onClose()
    fun onPositionChanged(yFraction: Float)
}

/**
 * 将专辑主色调提亮并校正为高可读、具光感层次的桌面歌词专属主题色（仅限桌面歌词使用）：
 * - 保留专辑主色色相，把过暗的深蓝/酒红/墨绿提亮至通透粉彩（L ∈ 0.68..0.80, S ∈ 0.60..0.90）；
 * - 极低饱和黑白封面自动赋予温润月光淡蓝，确保任何浅/深壁纸下扫光层次都高级清晰。
 */
internal fun adaptThemeColorForFloatingLyric(source: Color): Color {
    val r = source.red.coerceIn(0f, 1f)
    val g = source.green.coerceIn(0f, 1f)
    val b = source.blue.coerceIn(0f, 1f)
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    val l = (maxC + minC) / 2f
    val s = if (delta < 1e-4f) 0f else delta / (1f - abs(2f * l - 1f))
    val h = when {
        delta < 1e-4f -> 210f
        maxC == r -> 60f * (((g - b) / delta) % 6f)
        maxC == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }

    val targetHue = if (s < 0.14f) 212f else h
    val targetSat = if (s < 0.14f) 0.56f else s.coerceIn(0.60f, 0.90f)
    val targetLight = if (s < 0.14f) 0.78f else l.coerceIn(0.68f, 0.80f)
    return hslToColor(targetHue, targetSat, targetLight)
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

/**
 * 计算单行歌词在 `positionMs` 时刻对应的连续浮点字符进度 `0f .. displayText.length`：
 * - 有 QRC 逐字时间戳时沿每个音节线性推进，间歇停顿稳态保持不回跳；
 * - 无逐字时间戳（纯 LRC）时按本句持续时长丝滑匀速扫过。
 */
internal fun computeLineCharProgress(
    line: LyricLine?,
    displayText: String,
    nextLineStartMs: Long,
    positionMs: Long,
): Float {
    val totalLen = displayText.length
    if (totalLen == 0) return 0f
    if (line == null) return totalLen.toFloat()

    val chars = line.chars
    if (!chars.isNullOrEmpty()) {
        var offset = 0
        for (syllable in chars) {
            val segLen = syllable.text.length
            if (segLen <= 0) continue
            val start = syllable.startMs
            val dur = syllable.durationMs.coerceAtLeast(1L)
            val end = start + dur
            if (positionMs < start) {
                return offset.toFloat().coerceIn(0f, totalLen.toFloat())
            }
            if (positionMs < end) {
                val frac = ((positionMs - start).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                return (offset + segLen * frac).coerceIn(0f, totalLen.toFloat())
            }
            offset = (offset + segLen).coerceAtMost(totalLen)
        }
        return totalLen.toFloat()
    }

    val startMs = line.timeMs
    val endMs = when {
        line.endTimeMs > startMs -> line.endTimeMs
        nextLineStartMs > startMs -> nextLineStartMs
        else -> startMs + 3_600L
    }
    val span = (endMs - startMs).coerceAtLeast(300L)
    val frac = ((positionMs - startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    return totalLen * frac
}

/**
 * 独立悬浮窗桌面歌词视图控制器（原生 `WindowManager` + Compose `ComposeView`）：
 * - 完整托管 [LifecycleOwner] / [SavedStateRegistryOwner] / [ViewModelStoreOwner]，撤窗零泄漏；
 * - 硬件像素 `rawY` 拦截纵向拖拽（超 `touchSlop` 才接管）并反馈轻盈悬浮抬升态，零回环抖动与误触；
 * - 锁定态动态切换 `FLAG_NOT_TOUCHABLE` 实现 100% 点击穿透。
 */
internal class FloatingLyricsOverlay(
    private val context: Context,
    private val stateFlow: StateFlow<FloatingLyricsUiState>,
    private val callbacks: FloatingLyricsCallbacks,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val draggingFlow = MutableStateFlow(false)
    private var hostView: DragOverlayFrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var lastLocked: Boolean = false

    val isAttached: Boolean get() = hostView != null

    fun show(initialSettings: FloatingLyricsSettings) {
        if (isAttached) {
            updateWindowFlags(initialSettings)
            return
        }
        val themedContext = ContextThemeWrapper(context, R.style.Theme_IanMusic)
        val owner = OverlayLifecycleOwner().apply { onCreate() }
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val horizontalMarginPx = (32f * density).roundToInt()
        val maxWidthPx = (408f * density).roundToInt()
        val windowWidthPx = (metrics.widthPixels - horizontalMarginPx).coerceIn(
            (240f * density).roundToInt(),
            maxWidthPx,
        )
        val initialY = computeWindowY(initialSettings.yFraction, metrics.heightPixels, density)

        val params = WindowManager.LayoutParams(
            windowWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            buildFlags(initialSettings.locked),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = initialY
        }

        val container = DragOverlayFrameLayout(
            context = themedContext,
            isLockedProvider = { stateFlow.value.settings.locked },
            onDragActiveChange = { active -> draggingFlow.value = active },
            onDragDeltaY = { startY, rawDeltaY ->
                val p = layoutParams ?: return@DragOverlayFrameLayout
                val screenH = context.resources.displayMetrics.heightPixels
                val minY = (24f * density).roundToInt()
                val maxY = (screenH - 96f * density).roundToInt().coerceAtLeast(minY + 1)
                p.y = (startY + rawDeltaY.roundToInt()).coerceIn(minY, maxY)
                runCatching { windowManager.updateViewLayout(hostView, p) }
            },
            onDragFinished = { finalY ->
                val screenH = context.resources.displayMetrics.heightPixels.coerceAtLeast(1)
                val fraction = (finalY.toFloat() / screenH.toFloat()).coerceIn(
                    FloatingLyricsSettings.MIN_Y_FRACTION,
                    FloatingLyricsSettings.MAX_Y_FRACTION,
                )
                callbacks.onPositionChanged(fraction)
            },
            currentWindowYProvider = { layoutParams?.y ?: initialY },
        ).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
        }

        val composeView = ComposeView(themedContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val state by stateFlow.collectAsState()
                val isDragging by draggingFlow.collectAsState()
                FloatingLyricsOverlayCard(
                    state = state,
                    isDragging = isDragging,
                    callbacks = callbacks,
                )
            }
        }
        container.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        runCatching {
            windowManager.addView(container, params)
            owner.onResume()
            hostView = container
            layoutParams = params
            lifecycleOwner = owner
            lastLocked = initialSettings.locked
        }.onFailure {
            owner.onDestroy()
        }
    }

    fun updateWindowFlags(settings: FloatingLyricsSettings) {
        val view = hostView ?: return
        val params = layoutParams ?: return
        if (lastLocked == settings.locked) return
        lastLocked = settings.locked
        params.flags = buildFlags(settings.locked)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    fun dismiss() {
        val view = hostView ?: return
        hostView = null
        layoutParams = null
        draggingFlow.value = false
        runCatching { windowManager.removeViewImmediate(view) }
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
    }

    private fun buildFlags(locked: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (locked) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun computeWindowY(yFraction: Float, screenHeightPx: Int, density: Float): Int {
        val minY = (28f * density).roundToInt()
        val maxY = (screenHeightPx - 108f * density).roundToInt().coerceAtLeast(minY + 1)
        return (screenHeightPx * yFraction).roundToInt().coerceIn(minY, maxY)
    }

    private class DragOverlayFrameLayout(
        context: Context,
        private val isLockedProvider: () -> Boolean,
        private val onDragActiveChange: (Boolean) -> Unit,
        private val currentWindowYProvider: () -> Int,
        private val onDragDeltaY: (startWindowY: Int, rawDeltaY: Float) -> Unit,
        private val onDragFinished: (finalWindowY: Int) -> Unit,
    ) : FrameLayout(context) {
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var downRawY = 0f
        private var startWindowY = 0
        private var dragging = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (isLockedProvider()) return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawY = ev.rawY
                    startWindowY = currentWindowYProvider()
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && abs(ev.rawY - downRawY) > touchSlop) {
                        dragging = true
                        onDragActiveChange(true)
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        dragging = false
                        onDragActiveChange(false)
                    }
                }
            }
            return dragging
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (isLockedProvider()) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        onDragDeltaY(startWindowY, event.rawY - downRawY)
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        dragging = false
                        onDragActiveChange(false)
                        onDragFinished(currentWindowYProvider())
                        return true
                    }
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private class OverlayLifecycleOwner :
        LifecycleOwner,
        ViewModelStoreOwner,
        SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        override val viewModelStore: ViewModelStore = ViewModelStore()

        override val lifecycle: Lifecycle get() = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

        fun onCreate() {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        fun onResume() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun onDestroy() {
            runCatching {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
            viewModelStore.clear()
        }
    }
}

@Composable
private fun FloatingLyricsOverlayCard(
    state: FloatingLyricsUiState,
    isDragging: Boolean,
    callbacks: FloatingLyricsCallbacks,
) {
    val settings = state.settings
    var controlsExpanded by remember { mutableStateOf(false) }
    var colorPaletteExpanded by remember { mutableStateOf(false) }
    var pillMounted by remember { mutableStateOf(false) }
    var lastInteractionAt by remember { mutableLongStateOf(0L) }
    val pillAnim = remember { Animatable(0f) }

    // 独立液态药丸干脆显隐：仅做一次窗口尺寸变化，展开 120ms / 收起 90ms 纯 GPU 淡入轻弹，绝不逐帧拉扯窗口高度
    LaunchedEffect(controlsExpanded, settings.locked) {
        if (controlsExpanded && !settings.locked) {
            pillMounted = true
            pillAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
            )
        } else {
            colorPaletteExpanded = false
            if (pillMounted) {
                pillAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                )
                pillMounted = false
            }
        }
    }

    // 锁定态立刻收起控制药丸
    LaunchedEffect(settings.locked) {
        if (settings.locked) controlsExpanded = false
    }

    // 控制药丸 4.5 秒无操作自动收起
    LaunchedEffect(controlsExpanded, lastInteractionAt) {
        if (controlsExpanded) {
            delay(4_500L)
            controlsExpanded = false
        }
    }

    // 原生 VSync 帧级进度状态：仅在 Canvas 绘制期与行切换 derivedStateOf 读取，零重组 120fps 丝滑扫光
    val livePositionMs = remember { mutableLongStateOf(state.interpolatedPositionMs()) }
    LaunchedEffect(
        state.isPlaying,
        state.anchorPositionMs,
        state.anchorElapsedRealtimeMs,
        state.playbackSpeed,
    ) {
        livePositionMs.longValue = state.interpolatedPositionMs()
        if (state.isPlaying) {
            while (true) {
                withFrameMillis {
                    livePositionMs.longValue = state.interpolatedPositionMs()
                }
            }
        }
    }

    // 仅在切换歌词行时重组，唱歌过程中零重组
    val activeIndex by remember(state.lyrics) {
        derivedStateOf { LyricCursor.currentIndex(state.lyrics, livePositionMs.longValue) }
    }
    val currentLine = state.lyrics.getOrNull(activeIndex)
    val nextIndex = remember(state.lyrics, activeIndex) {
        LyricCursor.nextIndex(state.lyrics, activeIndex)
    }
    val nextLine = state.lyrics.getOrNull(nextIndex)
    val nextLineStartMs = nextLine?.timeMs ?: 0L

    // 桌面歌词高亮色：开启「跟随歌曲主题色」时随专辑主色提亮过渡；关闭时固定使用用户自定义颜色（不随切歌变化）
    val targetLyricAccent = remember(state.themeColor, settings.followThemeColor, settings.customColorArgb) {
        if (settings.followThemeColor) {
            adaptThemeColorForFloatingLyric(state.themeColor)
        } else {
            Color(FloatingLyricsSettings.sanitizeOpaqueArgb(settings.customColorArgb))
        }
    }
    val animatedLyricAccent by animateColorAsState(
        targetValue = targetLyricAccent,
        animationSpec = tween(durationMillis = if (settings.followThemeColor) 650 else 220),
        label = "FloatingLyricThemeAccent",
    )
    // 自定义高亮色接近纯白时，适度拉低未唱字透明度，确保逐字扫光进度对比依然清晰利落
    val isHighLumaCustom = !settings.followThemeColor &&
        (targetLyricAccent.red * 0.299f + targetLyricAccent.green * 0.587f + targetLyricAccent.blue * 0.114f) > 0.88f &&
        (max(targetLyricAccent.red, max(targetLyricAccent.green, targetLyricAccent.blue)) -
            min(targetLyricAccent.red, min(targetLyricAccent.green, targetLyricAccent.blue))) < 0.15f

    // 歌词本体始终呈现真实的「磨砂胶囊」或「透明无框」态，点击工具栏背景开关立即可见实时变化
    val isFrosted = settings.style == FloatingLyricsStyle.FROSTED_CAPSULE
    val bgAlphaState = animateFloatAsState(
        targetValue = if (isFrosted) settings.backgroundAlpha else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "FloatingCapsuleBgAlpha",
    )
    val borderAlphaState = animateFloatAsState(
        targetValue = if (isFrosted) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "FloatingCapsuleBorderAlpha",
    )
    // 拖拽抬升微物理（拿起桌面组件般的轻盈悬浮感，严格在 graphicsLayer 读取）
    val dragLiftScaleState = animateFloatAsState(
        targetValue = if (isDragging) 1.025f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "FloatingDragLiftScale",
    )
    // 暂停时轻柔微降主行亮度，一眼感知播放/暂停状态
    val playingBreathAlphaState = animateFloatAsState(
        targetValue = if (state.isPlaying || currentLine == null) 1f else 0.80f,
        animationSpec = tween(durationMillis = 260),
        label = "FloatingPlayingBreath",
    )

    val capsuleShape = remember { ContinuousRoundedRectangle(22.dp) }
    val pillShape = remember { Capsule() }
    val secondaryShadow = remember(isFrosted) {
        if (isFrosted) {
            Shadow(color = Color.Black.copy(alpha = 0.24f), offset = Offset(0f, 1f), blurRadius = 3f)
        } else {
            Shadow(color = Color.Black.copy(alpha = 0.70f), offset = Offset(0f, 1.5f), blurRadius = 6f)
        }
    }

    val fallbackIdleText = stringResource(R.string.floating_lyrics_idle_placeholder)
    val primaryDisplayText = when {
        currentLine != null -> currentLine.text
        state.title.isNotBlank() -> buildString {
            append(state.title)
            if (state.artist.isNotBlank()) {
                append(" · ")
                append(state.artist)
            }
        }
        else -> fallbackIdleText
    }
    val secondaryDisplayText = when {
        !settings.showTranslation -> null
        currentLine != null && !currentLine.trans.isNullOrBlank() -> currentLine.trans
        currentLine != null && !currentLine.roma.isNullOrBlank() -> currentLine.roma
        currentLine != null && nextLine != null && nextLine.text.isNotBlank() -> nextLine.text
        else -> null
    }
    val isTranslationSecondary = currentLine != null &&
        (!currentLine.trans.isNullOrBlank() || !currentLine.roma.isNullOrBlank())

    fun touchInteraction() {
        lastInteractionAt = System.currentTimeMillis()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ── 1. 歌词本体卡片：固定水平边距，点击弹出工具栏时文字位置纹丝不动 ──
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val s = dragLiftScaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clip(capsuleShape)
                .drawBehind {
                    val bgA = bgAlphaState.value
                    if (bgA > 0.005f) {
                        drawRect(Color(0xFF121319).copy(alpha = bgA))
                        drawRect(
                            Brush.verticalGradient(
                                0f to animatedLyricAccent.copy(alpha = 0.10f * bgA),
                                0.65f to Color.Transparent,
                            ),
                        )
                    }
                }
                .drawWithContent {
                    drawContent()
                    val borderA = borderAlphaState.value
                    if (borderA > 0.01f) {
                        val outline = capsuleShape.createOutline(size, layoutDirection, this)
                        drawOutline(
                            outline = outline,
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.24f * borderA),
                                0.48f to Color.White.copy(alpha = 0.05f * borderA),
                                1f to Color.White.copy(alpha = 0.12f * borderA),
                            ),
                            style = Stroke(width = 0.7.dp.toPx()),
                        )
                    }
                }
                .clickable(
                    enabled = !settings.locked,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    controlsExpanded = !controlsExpanded
                    touchInteraction()
                }
                // 固定水平 18dp / 纵向 10dp 留白，无论切换磨砂/透明无框还是显隐工具栏，歌词纹丝不动零跳位
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = playingBreathAlphaState.value },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedContent(
                    targetState = currentLine to primaryDisplayText,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 5 })
                            .togetherWith(fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 5 })
                            .using(SizeTransform(clip = false))
                    },
                    label = "FloatingPrimaryLyric",
                ) { (renderedLine, text) ->
                    FloatingKaraokeSweepText(
                        line = renderedLine,
                        displayText = text,
                        nextLineStartMs = nextLineStartMs,
                        positionProvider = { livePositionMs.longValue },
                        sungColor = animatedLyricAccent,
                        unsungColor = Color.White.copy(
                            alpha = when {
                                isHighLumaCustom -> if (isFrosted) 0.40f else 0.52f
                                isFrosted -> 0.50f
                                else -> 0.74f
                            },
                        ),
                        fontSizeSp = settings.fontSizeSp,
                        lyricFontPreset = state.lyricFontPreset,
                        customFontPath = state.customFontPath,
                        isFrosted = isFrosted,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (!secondaryDisplayText.isNullOrBlank()) {
                    val subFontFamily = rememberResolvedLyricFontFamily(
                        preset = state.lyricFontPreset,
                        customFontPath = state.customFontPath,
                        isDisplay = false,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = secondaryDisplayText,
                        style = TextStyle(
                            fontFamily = subFontFamily,
                            fontSize = (settings.fontSizeSp * 0.65f).coerceIn(11.5f, 15f).sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 1.24.em,
                            letterSpacing = LyricTypography.secondaryLetterSpacing(state.lyricFontPreset),
                            fontFeatureSettings = LyricTypography.fontFeatureSettings(state.lyricFontPreset),
                            shadow = secondaryShadow,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both,
                            ),
                        ),
                        color = Color.White.copy(alpha = if (isTranslationSecondary) 0.70f else 0.44f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // ── 2. 独立轻盈 iOS 26 液态药丸工具栏（位于歌词正下方 8dp，120ms 干脆浮现，零窗口抖动）──
        if (pillMounted) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .height(44.dp)
                    .graphicsLayer {
                        val p = pillAnim.value.coerceIn(0f, 1f)
                        alpha = p
                        val s = lerp(0.94f, 1f, p)
                        scaleX = s
                        scaleY = s
                        translationY = lerp(-4.dp.toPx(), 0f, p)
                    }
                    .clip(pillShape)
                    .background(Color(0xFF15161E).copy(alpha = 0.88f))
                    .drawWithContent {
                        drawContent()
                        val outline = pillShape.createOutline(size, layoutDirection, this)
                        drawOutline(
                            outline = outline,
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.26f),
                                0.5f to Color.White.copy(alpha = 0.06f),
                                1f to Color.White.copy(alpha = 0.14f),
                            ),
                            style = Stroke(width = 0.7.dp.toPx()),
                        )
                    }
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FloatingMinimalIconButton(
                    systemName = "backward.fill",
                    contentDescription = stringResource(R.string.player_previous),
                    onClick = {
                        touchInteraction()
                        callbacks.onPrevious()
                    },
                )
                // 中心主播放/暂停（带主题色轻盈玻璃圆底 + 按压微缩回弹）
                FloatingPlayPauseOrb(
                    isPlaying = state.isPlaying,
                    accentColor = animatedLyricAccent,
                    onClick = {
                        touchInteraction()
                        callbacks.onTogglePlayPause()
                    },
                )
                FloatingMinimalIconButton(
                    systemName = "forward.fill",
                    contentDescription = stringResource(R.string.player_next),
                    onClick = {
                        touchInteraction()
                        callbacks.onNext()
                    },
                )
                // 播控与外观功能之间的细微竖隔线
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .width(0.8.dp)
                        .height(16.dp)
                        .background(Color.White.copy(alpha = 0.15f)),
                )
                // 透明无框 ↔ 磨砂胶囊背景即时切换（开启磨砂底时以主题色轻盈点亮，一眼辨识）
                FloatingMinimalIconButton(
                    systemName = "drop.halffull",
                    contentDescription = stringResource(R.string.floating_lyrics_toggle_style),
                    tint = if (isFrosted) animatedLyricAccent else Color.White.copy(alpha = 0.72f),
                    activeHighlight = if (isFrosted) animatedLyricAccent.copy(alpha = 0.16f) else Color.Transparent,
                    onClick = {
                        touchInteraction()
                        callbacks.onToggleStyle()
                    },
                )
                // 歌词颜色快速切换球（虹彩环=跟随主题色，纯色球=固定自定义颜色；点击就地展开色板）
                FloatingColorOrbButton(
                    followThemeColor = settings.followThemeColor,
                    activeColor = animatedLyricAccent,
                    expanded = colorPaletteExpanded,
                    contentDescription = stringResource(R.string.floating_lyrics_color_picker_title),
                    onClick = {
                        touchInteraction()
                        colorPaletteExpanded = !colorPaletteExpanded
                    },
                )
                FloatingMinimalIconButton(
                    systemName = "textformat.size",
                    contentDescription = stringResource(R.string.floating_lyrics_cycle_font_size),
                    onClick = {
                        touchInteraction()
                        callbacks.onCycleFontSize()
                    },
                )
                FloatingMinimalIconButton(
                    systemName = "lock.fill",
                    contentDescription = stringResource(R.string.floating_lyrics_lock),
                    onClick = {
                        controlsExpanded = false
                        callbacks.onLock()
                    },
                )
                FloatingMinimalIconButton(
                    systemName = "xmark",
                    contentDescription = stringResource(R.string.action_close),
                    tint = Color.White.copy(alpha = 0.64f),
                    onClick = {
                        controlsExpanded = false
                        callbacks.onClose()
                    },
                )
            }

            // 就地色板胶囊（跟随歌曲主题色 + 8 枚苹果级高可读自定义预设色）
            if (colorPaletteExpanded) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .height(38.dp)
                        .graphicsLayer {
                            val p = pillAnim.value.coerceIn(0f, 1f)
                            alpha = p
                        }
                        .clip(pillShape)
                        .background(Color(0xFF15161E).copy(alpha = 0.90f))
                        .drawWithContent {
                            drawContent()
                            val outline = pillShape.createOutline(size, layoutDirection, this)
                            drawOutline(
                                outline = outline,
                                brush = Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = 0.24f),
                                    0.5f to Color.White.copy(alpha = 0.06f),
                                    1f to Color.White.copy(alpha = 0.14f),
                                ),
                                style = Stroke(width = 0.7.dp.toPx()),
                            )
                        }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 跟随歌曲主题色（虹彩渐变球）
                    FloatingThemeAutoSwatch(
                        selected = settings.followThemeColor,
                        contentDescription = stringResource(R.string.floating_lyrics_follow_theme_color),
                        onClick = {
                            touchInteraction()
                            callbacks.onSelectColor(
                                followTheme = true,
                                customColorArgb = settings.customColorArgb,
                            )
                        },
                    )
                    // 8 枚固定自定义颜色预设
                    FloatingLyricsSettings.COLOR_PRESETS.forEach { presetArgb ->
                        val selected = !settings.followThemeColor &&
                            FloatingLyricsSettings.sanitizeOpaqueArgb(settings.customColorArgb) == presetArgb
                        FloatingPresetColorSwatch(
                            color = Color(presetArgb),
                            selected = selected,
                            onClick = {
                                touchInteraction()
                                callbacks.onSelectColor(
                                    followTheme = false,
                                    customColorArgb = presetArgb,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 120fps 零重组逐像素主题色卡拉 OK 扫光渲染器：
 * - 文本布局仅在歌词内容、字号或容器宽变化时测量一次；
 * - 播放进度 `positionProvider()` 严格延迟到 `Canvas` 绘制期读取，
 *   通过 `TextLayoutResult.getBoundingBox` 精准定位当前字形像素 `sweepX`，
 *   以柔和 14dp 羽化渐变遮罩将已唱部分实时染成主题色，支持自动折行（最多 2 行）。
 */
@Composable
private fun FloatingKaraokeSweepText(
    line: LyricLine?,
    displayText: String,
    nextLineStartMs: Long,
    positionProvider: () -> Long,
    sungColor: Color,
    unsungColor: Color,
    fontSizeSp: Float,
    lyricFontPreset: LyricFontPreset,
    customFontPath: String,
    isFrosted: Boolean,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val layerPaint = remember { Paint() }
    val displayFontFamily = rememberResolvedLyricFontFamily(
        preset = lyricFontPreset,
        customFontPath = customFontPath,
        isDisplay = true,
    )
    val fontFeatures = LyricTypography.fontFeatureSettings(lyricFontPreset)

    val baseShadow = remember(isFrosted) {
        if (isFrosted) {
            Shadow(color = Color.Black.copy(alpha = 0.26f), offset = Offset(0f, 1.2f), blurRadius = 4f)
        } else {
            Shadow(color = Color.Black.copy(alpha = 0.74f), offset = Offset(0f, 1.8f), blurRadius = 7f)
        }
    }
    val sungShadow = remember(isFrosted, sungColor) {
        if (isFrosted) {
            Shadow(color = sungColor.copy(alpha = 0.24f), offset = Offset.Zero, blurRadius = 8f)
        } else {
            Shadow(color = Color.Black.copy(alpha = 0.76f), offset = Offset(0f, 1.8f), blurRadius = 7f)
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
        val baseStyle = remember(fontSizeSp, unsungColor, baseShadow, displayFontFamily, lyricFontPreset, fontFeatures) {
            TextStyle(
                fontFamily = displayFontFamily,
                color = unsungColor,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 1.28.em,
                letterSpacing = LyricTypography.mainLetterSpacing(lyricFontPreset),
                fontFeatureSettings = fontFeatures,
                textAlign = TextAlign.Center,
                shadow = baseShadow,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            )
        }
        val sungStyle = remember(fontSizeSp, sungColor, sungShadow) {
            baseStyle.copy(color = sungColor, shadow = sungShadow)
        }

        val unsungLayout = remember(displayText, baseStyle, maxWidthPx) {
            textMeasurer.measure(
                text = displayText,
                style = baseStyle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(minWidth = maxWidthPx, maxWidth = maxWidthPx),
            )
        }
        val sungLayout = remember(displayText, sungStyle, maxWidthPx) {
            textMeasurer.measure(
                text = displayText,
                style = sungStyle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(minWidth = maxWidthPx, maxWidth = maxWidthPx),
            )
        }

        val heightDp = with(density) { unsungLayout.size.height.toDp().coerceAtLeast(22.dp) }
        val featherPx = with(density) { 14.dp.toPx() }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp),
        ) {
            val posMs = positionProvider()
            drawText(unsungLayout)

            if (displayText.isEmpty()) return@Canvas
            val charProgress = computeLineCharProgress(
                line = line,
                displayText = displayText,
                nextLineStartMs = nextLineStartMs,
                positionMs = posMs,
            )
            if (charProgress <= 0.001f) return@Canvas

            val totalLen = displayText.length
            if (charProgress >= totalLen - 0.001f) {
                drawText(sungLayout)
                return@Canvas
            }

            val intIdx = floor(charProgress).toInt().coerceIn(0, totalLen - 1)
            val subFrac = (charProgress - intIdx).coerceIn(0f, 1f)
            val activeVisualLine = unsungLayout.getLineForOffset(intIdx)
            val charBox = unsungLayout.getBoundingBox(intIdx)
            val sweepX = (charBox.left + (charBox.right - charBox.left) * subFrac)
                .coerceIn(0f, size.width)

            for (lineIdx in 0 until activeVisualLine) {
                val top = (unsungLayout.getLineTop(lineIdx) - 4f).coerceAtLeast(0f)
                val bottom = (unsungLayout.getLineBottom(lineIdx) + 4f).coerceAtMost(size.height)
                clipRect(left = 0f, top = top, right = size.width, bottom = bottom) {
                    drawText(sungLayout)
                }
            }

            val bandTop = (unsungLayout.getLineTop(activeVisualLine) - 4f).coerceAtLeast(0f)
            val bandBottom = (unsungLayout.getLineBottom(activeVisualLine) + 4f).coerceAtMost(size.height)
            val bandRect = Rect(0f, bandTop, size.width, bandBottom)
            val widthSafe = size.width.coerceAtLeast(1f)
            val fadeStart = ((sweepX - featherPx) / widthSafe).coerceIn(0f, 1f)
            val fadeEnd = ((sweepX + featherPx * 0.35f) / widthSafe).coerceIn(fadeStart + 0.001f, 1f)

            drawIntoCanvas { canvas ->
                canvas.saveLayer(bandRect, layerPaint)
                clipRect(left = 0f, top = bandTop, right = size.width, bottom = bandBottom) {
                    drawText(sungLayout)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black,
                            fadeStart to Color.Black,
                            fadeEnd to Color.Transparent,
                            1f to Color.Transparent,
                            startX = 0f,
                            endX = widthSafe,
                        ),
                        topLeft = Offset(0f, bandTop),
                        size = androidx.compose.ui.geometry.Size(size.width, (bandBottom - bandTop).coerceAtLeast(1f)),
                        blendMode = BlendMode.DstIn,
                    )
                }
                canvas.restore()
            }
        }
    }
}

@Composable
private fun FloatingPlayPauseOrb(
    isPlaying: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "FloatingPlayPressScale",
    )
    Box(
        modifier = Modifier
            .size(32.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(accentColor.copy(alpha = 0.24f))
            .border(0.65.dp, accentColor.copy(alpha = 0.50f), CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = if (isPlaying) "pause.fill" else "play.fill",
            contentDescription = stringResource(
                if (isPlaying) R.string.player_pause else R.string.player_play,
            ),
            tint = Color.White,
            size = 13.5.dp,
            weight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun FloatingMinimalIconButton(
    systemName: String,
    contentDescription: String,
    tint: Color = Color.White.copy(alpha = 0.88f),
    activeHighlight: Color = Color.Transparent,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "FloatingBtnPressScale",
    )
    Box(
        modifier = Modifier
            .size(32.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(activeHighlight)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = contentDescription,
            tint = tint,
            size = 14.5.dp,
            weight = FontWeight.Medium,
        )
    }
}

private val FLOATING_IRIDESCENT_COLORS = listOf(
    Color(0xFFFF5E7E),
    Color(0xFFFFB84D),
    Color(0xFF5EEAD4),
    Color(0xFF7CC4FF),
    Color(0xFFC084FC),
    Color(0xFFFF5E7E),
)

@Composable
private fun FloatingColorOrbButton(
    followThemeColor: Boolean,
    activeColor: Color,
    expanded: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "FloatingColorOrbPress",
    )
    val sweepBrush = remember { Brush.sweepGradient(FLOATING_IRIDESCENT_COLORS) }
    Box(
        modifier = Modifier
            .size(32.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(if (expanded) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (followThemeColor) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .border(2.dp, sweepBrush, CircleShape)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(activeColor),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(activeColor)
                    .border(1.2.dp, Color.White.copy(alpha = 0.78f), CircleShape),
            )
        }
    }
}

@Composable
private fun FloatingThemeAutoSwatch(
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val sweepBrush = remember { Brush.sweepGradient(FLOATING_IRIDESCENT_COLORS) }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.border(1.8.dp, Color.White, CircleShape)
                } else {
                    Modifier
                },
            )
            .padding(if (selected) 3.dp else 1.5.dp)
            .clip(CircleShape)
            .background(sweepBrush)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = "sparkles",
            contentDescription = contentDescription,
            tint = Color.White,
            size = 10.dp,
            weight = FontWeight.Bold,
        )
    }
}

@Composable
private fun FloatingPresetColorSwatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.border(1.8.dp, Color.White, CircleShape)
                } else {
                    Modifier.border(0.8.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                },
            )
            .padding(if (selected) 3.dp else 0.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    )
}
