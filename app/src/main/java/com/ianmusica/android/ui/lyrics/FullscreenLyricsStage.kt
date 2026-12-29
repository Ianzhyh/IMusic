package com.ianmusica.android.ui.lyrics

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.ImageRequest
import coil.size.Precision
import com.ianmusica.android.LocalImmersiveSystemBarsSetter
import com.ianmusica.android.R
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.playback.AlbumPalette
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.SpringPresets
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val FULLSCREEN_HUD_AUTO_HIDE_MS = 3800L
internal const val PINCH_EXPAND_THRESHOLD = 1.18f
internal const val PINCH_COLLAPSE_THRESHOLD = 0.84f

private val DRAWER_SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
private val DrawerTightPlatformTextStyle = PlatformTextStyle(includeFontPadding = false)

/**
 * 统一全屏/横屏舞台右侧深色半透明液态玻璃抽屉标签页：
 * - [MORE]：更多常用播控（应用内音量、倍速、睡眠定时、A-B 复读、桌面歌词、完整菜单、收起/退出）
 * - [STYLE]：流光着色器（7 套 AGSL）、四合一排版、独立字号滑块、圆盘/方封面、字体与译文/注音开关
 * - [COMMENTS]：歌曲评论面板
 * - [QUEUE]：待播清单面板
 */
enum class FullscreenSideDrawer {
    NONE,
    MORE,
    STYLE,
    COMMENTS,
    QUEUE,
}

/**
 * 外层舞台容器分组：`DISC_DEPTH_SPLIT` 与 `MINIMAL_CONSOLE` 共享同一个 [SharedDiscSplitStage] 节点，
 * 切换时左侧旋转大唱片 100% 锁定坐标、直径与连续旋转角度，零重置、零缩水。
 */
private enum class FullscreenStageGroup {
    DISC_SPLIT,
    KINETIC_ECHO,
    PURE_LYRICS,
}

/**
 * 纯函数安全约束自定义滑块拇指 X 坐标，彻底杜绝横竖屏瞬态 `trackWidth == 0` 触发
 * `IllegalArgumentException: Cannot coerce value to an empty range` 闪退。
 */
internal fun clampSliderThumbX(
    fillWidth: Float,
    thumbRadius: Float,
    trackWidth: Float,
): Float {
    if (!trackWidth.isFinite() || trackWidth <= 0f) return 0f
    val r = thumbRadius.coerceAtLeast(0f)
    val safeMin = r.coerceAtMost(trackWidth * 0.5f)
    val safeMax = (trackWidth - r).coerceAtLeast(safeMin)
    val safeFill = if (fillWidth.isFinite()) fillWidth else 0f
    return safeFill.coerceIn(safeMin, safeMax)
}

/**
 * 纯函数评估平板双指张开/捏合手势是否触发全屏舞台切换：
 * - 非全屏双栏态：张开倍率 `>= 1.18f` 返回 `true`（丝滑展开全屏舞台）；
 * - 全屏舞台态：捏合倍率 `<= 0.84f` 返回 `false`（丝滑收起回双栏控台）；
 * - 其余返回 `null`（忽略微幅误触）。
 */
internal fun evaluatePinchStageAction(
    cumulativeZoom: Float,
    isCurrentlyFullscreen: Boolean,
): Boolean? = when {
    !isCurrentlyFullscreen && cumulativeZoom >= PINCH_EXPAND_THRESHOLD -> true
    isCurrentlyFullscreen && cumulativeZoom <= PINCH_COLLAPSE_THRESHOLD -> false
    else -> null
}

/**
 * 仅在双指及以上按下时响应张开/捏合手势（绝不抢占单指滚动歌词、点击跳句、长按海报或左右滑切歌）。
 */
internal fun Modifier.detectTwoFingerPinchStageGesture(
    enabled: Boolean,
    isCurrentlyFullscreen: Boolean,
    onStageChange: (Boolean) -> Unit,
): Modifier = if (!enabled) this else pointerInput(isCurrentlyFullscreen) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var cumulativeZoom = 1f
        var triggered = false
        while (true) {
            val event = awaitPointerEvent()
            val pressedCount = event.changes.count { it.pressed }
            if (pressedCount == 0) break
            if (pressedCount >= 2) {
                val zoomChange = event.calculateZoom()
                if (zoomChange.isFinite() && zoomChange > 0f) {
                    cumulativeZoom *= zoomChange
                    if (!triggered) {
                        val action = evaluatePinchStageAction(cumulativeZoom, isCurrentlyFullscreen)
                        if (action != null) {
                            triggered = true
                            event.changes.forEach { it.consume() }
                            onStageChange(action)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 全屏歌词播放四合一排版模式：
 * - [DISC_DEPTH_SPLIT]（默认）：景深唱片分栏（旋转圆盘/方封面 + 居中 5 行光学渐进虚化逐字歌词 + 真实音质/歌词标）
 * - [KINETIC_ECHO]：重影电影单句（1.72× 巨幅柔焦回声重影 + 三拍语义错峰涌入 + 迎面失焦退场）
 * - [PURE_LYRICS]：全景逐字（全幅宽屏 Apple Music 级逐字歌词）
 * - [MINIMAL_CONSOLE]：极简控台（共享等大旋转唱片 + 词曲署名 + 衬线曲目头 + 极细进度轨 + 大三键播控）
 */
enum class FullscreenLayoutMode(val key: String) {
    DISC_DEPTH_SPLIT("disc_depth_split"),
    KINETIC_ECHO("kinetic_echo"),
    PURE_LYRICS("pure_lyrics"),
    MINIMAL_CONSOLE("minimal_console");

    companion object {
        fun fromKey(key: String?): FullscreenLayoutMode = when (key) {
            "disc_depth_split", "gallery_split" -> DISC_DEPTH_SPLIT
            "kinetic_echo", "optical_focus" -> KINETIC_ECHO
            "pure_lyrics" -> PURE_LYRICS
            "minimal_console" -> MINIMAL_CONSOLE
            else -> DISC_DEPTH_SPLIT
        }
    }
}

/**
 * 手机横屏统一沉浸舞台 & 平板全屏沉浸播放舞台：
 * - 沉浸式隐藏顶部状态栏与底部小白条（边缘滑动随时临时呼出，退回竖屏/主界面自动恢复）；
 * - 顶部零杂乱悬浮按钮，仅在手机横屏保留极细自动淡隐下拉抓柄；
 * - [MINIMAL_CONSOLE] 与 [DISC_DEPTH_SPLIT] 共享同一原位超大旋转唱片，点击歌词/唱片丝滑原地变形；
 * - 所有更多/样式/评论/待播能力统一收敛至右侧深色半透明实时液态玻璃抽屉（4 标签页），左侧唱片与流光始终鲜活。
 */
@Composable
fun FullscreenLyricsStage(
    uiState: PlaybackUiState,
    positionState: State<Long>,
    lyricSettings: LyricSettings,
    albumPalette: AlbumPalette?,
    isCompactLandscape: Boolean,
    isVisible: Boolean,
    shaderStyle: FullscreenShaderStyle,
    onShaderStyleChange: (FullscreenShaderStyle) -> Unit,
    layoutMode: FullscreenLayoutMode,
    onLayoutModeChange: (FullscreenLayoutMode) -> Unit,
    fullscreenFontScale: Float = 1f,
    onFullscreenFontScaleChange: (Float) -> Unit = {},
    useDiscCover: Boolean = true,
    onUseDiscCoverChange: (Boolean) -> Unit = {},
    useSerifFont: Boolean = true,
    onUseSerifFontChange: (Boolean) -> Unit = {},
    showCompanionCover: Boolean = false,
    onShowCompanionCoverChange: (Boolean) -> Unit = {},
    flowSpeed: Float = 1f,
    colorIntensity: Float = 1f,
    showTranslation: Boolean,
    onToggleTranslation: () -> Unit,
    showPhonetic: Boolean,
    onTogglePhonetic: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleRepeat: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onOpenLyricPoster: (List<LyricPosterLine>) -> Unit,
    onExitFullscreen: () -> Unit,
    isUnifiedPhoneLandscape: Boolean = false,
    onCollapsePlayer: () -> Unit = onExitFullscreen,
    pullDownGestures: Modifier = Modifier,
    backgroundAlphaProvider: () -> Float = { 1f },
    foregroundAlphaProvider: () -> Float = { 1f },
    appVolume: Float = 1f,
    onAppVolumeChange: ((Float, Boolean) -> Unit)? = null,
    onSetPlaybackSpeed: ((Float) -> Unit)? = null,
    onStepAbLoop: (() -> Unit)? = null,
    sleepTimerActive: Boolean = false,
    onSleepTimerClick: (() -> Unit)? = null,
    floatingLyricsEnabled: Boolean = false,
    onToggleFloatingLyrics: ((Boolean) -> Unit)? = null,
    onOpenOptions: (() -> Unit)? = null,
    initialSideDrawer: FullscreenSideDrawer = FullscreenSideDrawer.NONE,
    sideDrawerRequestKey: Int = 0,
    commentsDrawerContent: (@Composable (Backdrop, () -> Unit) -> Unit)? = null,
    queueDrawerContent: (@Composable (Backdrop, () -> Unit) -> Unit)? = null,
    playerRootCoordsProvider: (() -> LayoutCoordinates?)? = null,
    onArtworkBoundsChanged: ((Rect) -> Unit)? = null,
    artworkHiddenProvider: () -> Boolean = { false },
    modifier: Modifier = Modifier,
) {
    var activeSideDrawer by remember { mutableStateOf(FullscreenSideDrawer.NONE) }

    // 沉浸式隐藏顶部状态栏与底部系统导航条；离开沉浸舞台自动恢复系统栏
    val setImmersiveSystemBars = LocalImmersiveSystemBarsSetter.current
    DisposableEffect(isVisible) {
        if (isVisible) {
            setImmersiveSystemBars(true)
        } else {
            setImmersiveSystemBars(false)
        }
        onDispose {
            setImmersiveSystemBars(false)
        }
    }

    LaunchedEffect(sideDrawerRequestKey) {
        if (sideDrawerRequestKey > 0 && initialSideDrawer != FullscreenSideDrawer.NONE) {
            activeSideDrawer = initialSideDrawer
        }
    }
    LaunchedEffect(isVisible) {
        if (!isVisible) {
            activeSideDrawer = FullscreenSideDrawer.NONE
        }
    }

    // LIFO 系统返回键：先关右侧抽屉，最后收起播放器（手机横屏）或退出全屏（平板）
    BackHandler(enabled = isVisible) {
        when {
            activeSideDrawer != FullscreenSideDrawer.NONE -> activeSideDrawer = FullscreenSideDrawer.NONE
            isUnifiedPhoneLandscape -> onCollapsePlayer()
            else -> onExitFullscreen()
        }
    }

    val haptics = LocalHapticFeedback.current
    val coverUrl = uiState.currentAlbumUrl
    val songSeedKey = remember(uiState.currentSongmid, uiState.currentTitle, coverUrl) {
        uiState.currentSongmid.ifBlank { "$coverUrl|${uiState.currentTitle}" }
    }

    // 1. 复用全端共享的 AMLL CIE LAB K-Means++ 取色与 32 首 LRU 缓存
    val amllPalette = rememberAmllCoverPalette(
        coverUrl = coverUrl,
        albumPalette = albumPalette,
        isVisible = isVisible,
        colorIntensity = colorIntensity,
    )

    val isLightStage = shaderStyle == FullscreenShaderStyle.SOFT_PASTEL &&
        amllPalette.isLightCover &&
        layoutMode != FullscreenLayoutMode.PURE_LYRICS
    val primaryInk = remember(isLightStage, shaderStyle, amllPalette.pastelDarkInk, amllPalette.bloomColor) {
        when {
            isLightStage -> amllPalette.pastelDarkInk
            shaderStyle == FullscreenShaderStyle.ECHO_RINGS -> lerp(Color.White, amllPalette.bloomColor, 0.26f)
            else -> Color.White.copy(alpha = 0.96f)
        }
    }
    val secondaryInk = remember(isLightStage, primaryInk, amllPalette.pastelDarkInk) {
        if (isLightStage) amllPalette.pastelDarkInk.copy(alpha = 0.62f)
        else primaryInk.copy(alpha = 0.68f)
    }
    val echoGhostColor = remember(isLightStage, amllPalette.pastelDarkInk, amllPalette.backdropDark) {
        if (isLightStage) amllPalette.pastelDarkInk else amllPalette.backdropDark
    }
    val stageGlassColors = remember(isLightStage, amllPalette.bloomColor) {
        defaultGlassColors(isDark = !isLightStage, accent = amllPalette.bloomColor)
    }
    val clampedFontScale = fullscreenFontScale.coerceIn(0.75f, 1.60f)

    // 2. 沉浸隐藏状态栏与小白条后的精简四边安全区（严格避让左右前置打孔摄像头）
    val layoutDirection = LocalLayoutDirection.current
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val startInset = maxOf(
        if (isCompactLandscape) 16.dp else 28.dp,
        cutoutPadding.calculateStartPadding(layoutDirection),
    )
    val endInset = maxOf(
        if (isCompactLandscape) 16.dp else 28.dp,
        cutoutPadding.calculateEndPadding(layoutDirection),
    )
    val topInset = maxOf(
        cutoutPadding.calculateTopPadding(),
        if (isCompactLandscape) 6.dp else 14.dp,
    )
    val bottomInset = maxOf(
        cutoutPadding.calculateBottomPadding(),
        if (isCompactLandscape) 6.dp else 14.dp,
    )

    // 3. 自动隐藏极简 HUD（播放中 3.8s 无操作柔和隐去，暂停或展开侧边抽屉时保持状态）
    var hudVisible by remember { mutableStateOf(true) }
    var hudNonce by remember { mutableLongStateOf(0L) }
    LaunchedEffect(hudVisible, hudNonce, uiState.isPlaying, isVisible, activeSideDrawer) {
        if (!isVisible) return@LaunchedEffect
        if (!uiState.isPlaying || activeSideDrawer != FullscreenSideDrawer.NONE) {
            hudVisible = true
            return@LaunchedEffect
        }
        if (hudVisible) {
            delay(FULLSCREEN_HUD_AUTO_HIDE_MS)
            hudVisible = false
        }
    }
    val hudAlphaState = animateFloatAsState(
        targetValue = if (hudVisible && activeSideDrawer == FullscreenSideDrawer.NONE) 1f else 0f,
        animationSpec = tween(durationMillis = if (hudVisible) 220 else 340),
        label = "FullscreenStageHudAlpha",
    )

    // 4. 120fps 纯绘制期着色器时钟
    val shaderClockSecState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isVisible, uiState.isPlaying, flowSpeed) {
        if (!isVisible || flowSpeed <= 0.001f) return@LaunchedEffect
        var prevNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (prevNanos != 0L) {
                    val dt = ((frameNanos - prevNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
                    val speedMul = (if (uiState.isPlaying) 1.0f else 0.12f) * flowSpeed.coerceIn(0f, 2f)
                    shaderClockSecState.floatValue += dt * speedMul
                }
                prevNanos = frameNanos
            }
        }
    }

    // 5. 空间陀螺仪微视差（仅舞台可见时激活）
    val gyroTiltState = rememberSpatialGyroTilt(enabled = isVisible)

    // 独立录制全屏着色器背景层，供全屏内所有液态玻璃浮岛与右侧抽屉真实折射（绝不自采样）
    val stageBgBackdrop = rememberLayerBackdrop()
    val paperShaderModifier = rememberPaperShaderBackdropModifier(
        style = shaderStyle,
        targetPalette = amllPalette,
        seedKey = songSeedKey,
        clockSecProvider = { shaderClockSecState.floatValue },
    )

    val hasPhoneticLyrics = remember(uiState.lyrics) {
        uiState.lyrics.any { l -> !l.roma.isNullOrBlank() || l.chars.orEmpty().any { !it.phonetic.isNullOrBlank() } }
    }
    val swipeDragX = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()

    val stageGroup = when (layoutMode) {
        FullscreenLayoutMode.DISC_DEPTH_SPLIT,
        FullscreenLayoutMode.MINIMAL_CONSOLE,
        -> FullscreenStageGroup.DISC_SPLIT
        FullscreenLayoutMode.KINETIC_ECHO -> FullscreenStageGroup.KINETIC_ECHO
        FullscreenLayoutMode.PURE_LYRICS -> FullscreenStageGroup.PURE_LYRICS
    }

    CompositionLocalProvider(
        LocalGlassColors provides stageGlassColors,
        LocalIosToolbarActionGroup provides null,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .detectTwoFingerPinchStageGesture(
                    enabled = isVisible && !isUnifiedPhoneLandscape && activeSideDrawer == FullscreenSideDrawer.NONE,
                    isCurrentlyFullscreen = true,
                    onStageChange = { shouldBeFullscreen ->
                        if (!shouldBeFullscreen) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onExitFullscreen()
                        }
                    },
                ),
        ) {
            // ── Layer 0: 全幅 GPU 着色器背景（7 套 AGSL 着色器）──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = backgroundAlphaProvider().coerceIn(0f, 1f)
                    }
                    .then(
                        if (isVisible) {
                            Modifier
                                .layerBackdrop(stageBgBackdrop, reuseContent = true)
                                .trackBackdropPosition(stageBgBackdrop)
                        } else {
                            Modifier
                        },
                    )
                    .then(paperShaderModifier)
                    .drawBehind {
                        if (isLightStage) {
                            val vr = size.maxDimension * 0.85f
                            drawRect(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0f to Color.Transparent,
                                        0.68f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.08f),
                                    ),
                                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                                    radius = vr,
                                ),
                            )
                        } else {
                            val veil = when {
                                shaderStyle == FullscreenShaderStyle.SOFT_PASTEL && amllPalette.isLightCover -> 0.42f
                                shaderStyle == FullscreenShaderStyle.ECHO_RINGS -> 0.08f
                                amllPalette.isLightCover -> 0.24f
                                else -> 0.12f
                            }
                            drawRect(Color.Black.copy(alpha = veil))
                            val vr = size.maxDimension * 0.78f
                            drawRect(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0f to Color.Transparent,
                                        0.58f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = if (shaderStyle == FullscreenShaderStyle.ECHO_RINGS) 0.28f else 0.34f),
                                    ),
                                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                                    radius = vr,
                                ),
                            )
                        }
                    },
            )

            // ── Layer 1..3: 前景内容、悬浮播控与右侧液态玻璃抽屉 ──
            val isSideDrawerOpen = activeSideDrawer != FullscreenSideDrawer.NONE
            val stageShiftForDrawerState = animateFloatAsState(
                targetValue = if (isSideDrawerOpen && stageGroup != FullscreenStageGroup.DISC_SPLIT) 1f else 0f,
                animationSpec = SpringPresets.liquidSheet(),
                label = "FullscreenDrawerStageShift",
            )
            val symmetricHorizontalInset = maxOf(startInset, endInset)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = foregroundAlphaProvider().coerceIn(0f, 1f)
                    },
            ) {
                val drawerW = (maxWidth * if (isCompactLandscape) 0.53f else 0.44f)
                    .coerceIn(308.dp, if (isCompactLandscape) 444.dp else 480.dp)

                // ── Layer 1: 四合一高颜值全屏歌词舞台（唱片分栏与极简控台共享原位大唱片）──
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            var accumX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { accumX = 0f },
                                onHorizontalDrag = { change, dragAmount ->
                                    if (abs(dragAmount) > 3f) {
                                        change.consume()
                                        accumX += dragAmount
                                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            swipeDragX.snapTo((accumX * 0.30f).coerceIn(-100f, 100f))
                                        }
                                    }
                                },
                                onDragEnd = {
                                    val total = accumX
                                    accumX = 0f
                                    coroutineScope.launch {
                                        when {
                                            total < -110f -> {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSkipNext()
                                            }
                                            total > 110f -> {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSkipPrevious()
                                            }
                                        }
                                        swipeDragX.animateTo(0f, SpringPresets.liquidDroplet())
                                    }
                                },
                                onDragCancel = {
                                    accumX = 0f
                                    coroutineScope.launch { swipeDragX.animateTo(0f, SpringPresets.liquidDroplet()) }
                                },
                            )
                        }
                        .graphicsLayer {
                            val drawerShift = stageShiftForDrawerState.value
                            val reservedRightPx = (drawerW + endInset).toPx()
                            translationX = swipeDragX.value - reservedRightPx * 0.5f * drawerShift
                            val s = 1f - 0.16f * drawerShift
                            scaleX = s
                            scaleY = s
                        },
                ) {
                    val effectivePureLyricSettings = remember(
                        lyricSettings,
                        isCompactLandscape,
                        clampedFontScale,
                        showTranslation,
                        showPhonetic,
                    ) {
                        val baseMul = if (isCompactLandscape) 1.10f else 1.32f
                        lyricSettings.copy(
                            fontScale = (baseMul * clampedFontScale).coerceIn(0.75f, 1.90f),
                            showTranslation = showTranslation,
                            showPhonetic = showPhonetic,
                            offsetDp = if (isCompactLandscape) 16f else 44f,
                            readingPosition = if (isCompactLandscape) 0.16f else 0.24f,
                        )
                    }

                    AnimatedContent(
                        targetState = stageGroup,
                        transitionSpec = {
                            (fadeIn(tween(240)) + scaleIn(SpringPresets.liquidSheet(), initialScale = 0.97f))
                                .togetherWith(fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 1.02f))
                        },
                        label = "FullscreenStageGroupSwitch",
                        modifier = Modifier.fillMaxSize(),
                    ) { group ->
                        when (group) {
                            FullscreenStageGroup.DISC_SPLIT -> {
                                // ── 原位共享旋转大唱片分栏（零顶部杂乱按钮、零底部死区、两态唱片尺寸与旋转角 100% 锁定）──
                                SharedDiscSplitStage(
                                    showLyricsPane = layoutMode == FullscreenLayoutMode.DISC_DEPTH_SPLIT,
                                    uiState = uiState,
                                    positionState = positionState,
                                    fontScale = clampedFontScale,
                                    useDiscCover = useDiscCover,
                                    useSerifFont = useSerifFont,
                                    lyricFontPreset = lyricSettings.fontPreset,
                                    customFontPath = lyricSettings.customFontPath,
                                    showTranslation = showTranslation,
                                    showPhonetic = showPhonetic,
                                    primaryInk = primaryInk,
                                    secondaryInk = secondaryInk,
                                    accentColor = amllPalette.bloomColor,
                                    isLightStage = isLightStage,
                                    gyroTiltState = gyroTiltState,
                                    isCompactLandscape = isCompactLandscape,
                                    isVisible = isVisible,
                                    onPlayPause = onPlayPause,
                                    onSkipPrevious = onSkipPrevious,
                                    onSkipNext = onSkipNext,
                                    onSeekTo = { targetMs ->
                                        onSeekTo(targetMs)
                                        hudNonce++
                                    },
                                    onToggleFavorite = onToggleFavorite,
                                    onToggleRepeat = onToggleRepeat,
                                    onToggleShuffle = onToggleShuffle,
                                    onToggleLyricsPane = { showLyrics ->
                                        onLayoutModeChange(
                                            if (showLyrics) FullscreenLayoutMode.DISC_DEPTH_SPLIT
                                            else FullscreenLayoutMode.MINIMAL_CONSOLE,
                                        )
                                        hudNonce++
                                    },
                                    onOpenDrawer = {
                                        activeSideDrawer = FullscreenSideDrawer.MORE
                                        hudVisible = true
                                        hudNonce++
                                    },
                                    onToggleHud = {
                                        if (activeSideDrawer != FullscreenSideDrawer.NONE) {
                                            activeSideDrawer = FullscreenSideDrawer.NONE
                                        } else {
                                            hudVisible = !hudVisible
                                        }
                                        hudNonce++
                                    },
                                    playerRootCoordsProvider = playerRootCoordsProvider,
                                    onArtworkBoundsChanged = onArtworkBoundsChanged,
                                    artworkHiddenProvider = artworkHiddenProvider,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(
                                            start = startInset + if (isCompactLandscape) 8.dp else 36.dp,
                                            end = endInset + if (isCompactLandscape) 10.dp else 44.dp,
                                            top = topInset + if (isCompactLandscape) 4.dp else 14.dp,
                                            bottom = bottomInset + if (isCompactLandscape) 6.dp else 18.dp,
                                        ),
                                )
                            }

                            FullscreenStageGroup.KINETIC_ECHO -> {
                                OpticalBlurLyricsStage(
                                    uiState = uiState,
                                    positionState = positionState,
                                    fontScale = clampedFontScale,
                                    showTranslation = showTranslation,
                                    showPhonetic = showPhonetic,
                                    useSerifFont = useSerifFont,
                                    lyricFontPreset = lyricSettings.fontPreset,
                                    customFontPath = lyricSettings.customFontPath,
                                    showCompanionCover = showCompanionCover,
                                    primaryInk = primaryInk,
                                    secondaryInk = secondaryInk,
                                    echoGhostColor = echoGhostColor,
                                    isLightStage = isLightStage,
                                    gyroTiltState = gyroTiltState,
                                    isCompactLandscape = isCompactLandscape,
                                    isVisible = isVisible,
                                    topInset = topInset,
                                    bottomInset = bottomInset,
                                    horizontalInset = symmetricHorizontalInset,
                                    onToggleHud = {
                                        if (activeSideDrawer != FullscreenSideDrawer.NONE) {
                                            activeSideDrawer = FullscreenSideDrawer.NONE
                                        } else {
                                            hudVisible = !hudVisible
                                        }
                                        hudNonce++
                                    },
                                    onSeekTo = { targetMs ->
                                        onSeekTo(targetMs)
                                        hudNonce++
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            FullscreenStageGroup.PURE_LYRICS -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(
                                            start = symmetricHorizontalInset + if (isCompactLandscape) 18.dp else 64.dp,
                                            end = symmetricHorizontalInset + if (isCompactLandscape) 18.dp else 64.dp,
                                            top = topInset + if (isCompactLandscape) 6.dp else 16.dp,
                                            bottom = bottomInset,
                                        )
                                        .graphicsLayer {
                                            val tilt = gyroTiltState.value
                                            translationX = tilt.x * 6.dp.toPx()
                                            translationY = tilt.y * 4.dp.toPx()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LyricsSurface(
                                        lyrics = uiState.lyrics,
                                        isLoading = uiState.lyricsLoading,
                                        positionState = positionState,
                                        settings = effectivePureLyricSettings,
                                        onSeekTo = onSeekTo,
                                        isPlaying = uiState.isPlaying,
                                        isVisible = isVisible,
                                        bottomPadding = if (isCompactLandscape) 56.dp else 84.dp,
                                        onControlsVisibilityChange = { visible ->
                                            if (activeSideDrawer != FullscreenSideDrawer.NONE) {
                                                activeSideDrawer = FullscreenSideDrawer.NONE
                                            } else {
                                                hudVisible = visible
                                            }
                                            hudNonce++
                                        },
                                        songTitle = uiState.currentTitle,
                                        songArtist = uiState.currentArtist,
                                        coverUrl = uiState.currentAlbumUrl,
                                        albumPalette = albumPalette,
                                        barBackdrop = stageBgBackdrop,
                                        onOpenLyricPoster = onOpenLyricPoster,
                                        modifier = Modifier
                                            .widthIn(max = 960.dp)
                                            .fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }

                // ── Layer 2: 手机统一横屏顶部无感下拉收起抓柄（全屏无任何顶部悬浮按钮，干净纯净）──
                if (isUnifiedPhoneLandscape) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(0.46f)
                            .padding(top = topInset + 2.dp, bottom = 8.dp)
                            .then(pullDownGestures),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(3.5.dp)
                                .graphicsLayer {
                                    alpha = (hudAlphaState.value * 0.44f).coerceIn(0f, 1f)
                                }
                                .clip(Capsule())
                                .background(if (isLightStage) primaryInk else Color.White),
                        )
                    }
                }

                // ── Layer 3: 底部居中极简悬浮玻璃播控胶囊（仅在非极简控台且未开抽屉时按需唤起，内置样式与更多入口）──
                if (layoutMode != FullscreenLayoutMode.MINIMAL_CONSOLE) {
                    FullscreenFloatingDock(
                        uiState = uiState,
                        positionState = positionState,
                        backdrop = stageBgBackdrop,
                        isLightStage = isLightStage,
                        primaryInk = primaryInk,
                        isCompactLandscape = isCompactLandscape,
                        hudVisible = hudVisible && activeSideDrawer == FullscreenSideDrawer.NONE,
                        hudAlphaState = hudAlphaState,
                        onPlayPause = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPlayPause()
                            hudNonce++
                        },
                        onSkipNext = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipNext()
                            hudNonce++
                        },
                        onSeekTo = {
                            onSeekTo(it)
                            hudNonce++
                        },
                        onToggleFavorite = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFavorite()
                            hudNonce++
                        },
                        onOpenStyle = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeSideDrawer = FullscreenSideDrawer.STYLE
                            hudVisible = true
                            hudNonce++
                        },
                        onOpenMore = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeSideDrawer = FullscreenSideDrawer.MORE
                            hudVisible = true
                            hudNonce++
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(
                                start = startInset + 24.dp,
                                end = endInset + 24.dp,
                                bottom = bottomInset + if (isCompactLandscape) 4.dp else 12.dp,
                            ),
                    )
                }

                // ── Layer 4: 统一右侧深色半透明实时液态玻璃抽屉（更多 | 样式 | 评论 | 待播，绝不遮断左侧旋转大唱片）──
                AnimatedVisibility(
                    visible = isSideDrawerOpen,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = if (isLightStage) 0.14f else 0.26f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                activeSideDrawer = FullscreenSideDrawer.NONE
                                hudNonce++
                            },
                    )
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = isSideDrawerOpen,
                        enter = slideInHorizontally(SpringPresets.liquidSheet()) { it } + fadeIn(tween(180)),
                        exit = slideOutHorizontally(SpringPresets.liquidSheet()) { it } + fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(
                                top = topInset + 4.dp,
                                bottom = bottomInset + 4.dp,
                                end = endInset,
                            )
                            .width(drawerW)
                            .fillMaxHeight(),
                    ) {
                        val drawerDarkGlass = remember(amllPalette.bloomColor) {
                            defaultGlassColors(isDark = true, accent = amllPalette.bloomColor)
                        }
                        val closeDrawer: () -> Unit = {
                            activeSideDrawer = FullscreenSideDrawer.NONE
                            hudNonce++
                        }
                        val drawerTabs = remember(commentsDrawerContent != null, queueDrawerContent != null) {
                            buildList {
                                add(FullscreenSideDrawer.MORE)
                                add(FullscreenSideDrawer.STYLE)
                                if (commentsDrawerContent != null) add(FullscreenSideDrawer.COMMENTS)
                                if (queueDrawerContent != null) add(FullscreenSideDrawer.QUEUE)
                            }
                        }
                        CompositionLocalProvider(LocalGlassColors provides drawerDarkGlass) {
                            GlassSurface(
                                backdrop = stageBgBackdrop,
                                style = GlassSurfaceStyle.Navigation,
                                emphasis = GlassEmphasis.Regular,
                                shape = ContinuousRoundedRectangle(24.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0xFF10131C).copy(alpha = 0.58f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    // 统一抽屉顶栏：四段式胶囊导航（更多 | 样式 | 评论 | 待播）+ 单个精简关闭按钮
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(32.dp)
                                                .clip(Capsule())
                                                .background(Color.White.copy(alpha = 0.09f))
                                                .padding(3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            drawerTabs.forEach { tab ->
                                                val selected = activeSideDrawer == tab
                                                val tabLabel = stringResource(
                                                    when (tab) {
                                                        FullscreenSideDrawer.MORE -> R.string.fullscreen_drawer_tab_more
                                                        FullscreenSideDrawer.STYLE -> R.string.fullscreen_drawer_tab_style
                                                        FullscreenSideDrawer.COMMENTS -> R.string.fullscreen_drawer_tab_comments
                                                        FullscreenSideDrawer.QUEUE -> R.string.fullscreen_drawer_tab_queue
                                                        FullscreenSideDrawer.NONE -> R.string.fullscreen_drawer_tab_more
                                                    },
                                                )
                                                val tabBgState = animateColorAsState(
                                                    targetValue = if (selected) Color.White.copy(alpha = 0.92f) else Color.Transparent,
                                                    animationSpec = tween(180),
                                                    label = "DrawerTabBg",
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight()
                                                        .clip(Capsule())
                                                        .drawBehind { drawRect(tabBgState.value) }
                                                        .clickable(
                                                            interactionSource = remember { MutableInteractionSource() },
                                                            indication = null,
                                                            role = Role.Tab,
                                                            onClick = {
                                                                if (!selected) {
                                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    activeSideDrawer = tab
                                                                    hudNonce++
                                                                }
                                                            },
                                                        ),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = tabLabel,
                                                        style = TextStyle(
                                                            fontSize = 11.5.sp,
                                                            lineHeight = 14.sp,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                            color = if (selected) Color(0xFF141720) else Color.White.copy(alpha = 0.78f),
                                                            platformStyle = DrawerTightPlatformTextStyle,
                                                        ),
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }

                                        GlasmioIconButton(
                                            onClick = closeDrawer,
                                            backdrop = stageBgBackdrop,
                                            style = GlassSurfaceStyle.Navigation,
                                            size = 30.dp,
                                            nativeNavigationFlex = true,
                                        ) {
                                            SfIcon(
                                                systemName = "xmark",
                                                contentDescription = stringResource(R.string.tablet_player_close_panel),
                                                tint = Color.White.copy(alpha = 0.92f),
                                                size = 12.dp,
                                                weight = FontWeight.SemiBold,
                                            )
                                        }
                                    }

                                    // 抽屉内容区
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                    ) {
                                        AnimatedContent(
                                            targetState = activeSideDrawer,
                                            transitionSpec = {
                                                fadeIn(tween(170)) togetherWith fadeOut(tween(110))
                                            },
                                            label = "FullscreenDrawerContent",
                                            modifier = Modifier.fillMaxSize(),
                                        ) { tab ->
                                            when (tab) {
                                                FullscreenSideDrawer.MORE -> {
                                                    FullscreenMoreDrawerTab(
                                                        uiState = uiState,
                                                        accentColor = amllPalette.bloomColor,
                                                        appVolume = appVolume,
                                                        onAppVolumeChange = onAppVolumeChange,
                                                        onSetPlaybackSpeed = onSetPlaybackSpeed,
                                                        onStepAbLoop = onStepAbLoop,
                                                        sleepTimerActive = sleepTimerActive,
                                                        onSleepTimerClick = onSleepTimerClick?.let { action ->
                                                            {
                                                                closeDrawer()
                                                                action()
                                                            }
                                                        },
                                                        floatingLyricsEnabled = floatingLyricsEnabled,
                                                        onToggleFloatingLyrics = onToggleFloatingLyrics,
                                                        onOpenFullOptions = onOpenOptions?.let { action ->
                                                            {
                                                                closeDrawer()
                                                                action()
                                                            }
                                                        },
                                                        isUnifiedPhoneLandscape = isUnifiedPhoneLandscape,
                                                        onCollapseOrExit = {
                                                            closeDrawer()
                                                            if (isUnifiedPhoneLandscape) onCollapsePlayer() else onExitFullscreen()
                                                        },
                                                    )
                                                }

                                                FullscreenSideDrawer.STYLE -> {
                                                    FullscreenStyleDrawerTab(
                                                        shaderStyle = shaderStyle,
                                                        onShaderStyleChange = {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onShaderStyleChange(it)
                                                            hudNonce++
                                                        },
                                                        layoutMode = layoutMode,
                                                        onLayoutModeChange = {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onLayoutModeChange(it)
                                                            hudNonce++
                                                        },
                                                        fullscreenFontScale = clampedFontScale,
                                                        onFullscreenFontScaleChange = { scale ->
                                                            onFullscreenFontScaleChange(scale)
                                                            hudNonce++
                                                        },
                                                        useDiscCover = useDiscCover,
                                                        onUseDiscCoverChange = { disc ->
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onUseDiscCoverChange(disc)
                                                            hudNonce++
                                                        },
                                                        useSerifFont = useSerifFont,
                                                        onUseSerifFontChange = { serif ->
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onUseSerifFontChange(serif)
                                                            hudNonce++
                                                        },
                                                        showCompanionCover = showCompanionCover,
                                                        onShowCompanionCoverChange = { companion ->
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onShowCompanionCoverChange(companion)
                                                            hudNonce++
                                                        },
                                                        showTranslation = showTranslation,
                                                        onToggleTranslation = {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onToggleTranslation()
                                                            hudNonce++
                                                        },
                                                        showPhonetic = showPhonetic,
                                                        hasPhoneticLyrics = hasPhoneticLyrics,
                                                        onTogglePhonetic = {
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onTogglePhonetic()
                                                            hudNonce++
                                                        },
                                                        accentColor = amllPalette.bloomColor,
                                                    )
                                                }

                                                FullscreenSideDrawer.COMMENTS -> {
                                                    commentsDrawerContent?.invoke(stageBgBackdrop, closeDrawer)
                                                }

                                                FullscreenSideDrawer.QUEUE -> {
                                                    queueDrawerContent?.invoke(stageBgBackdrop, closeDrawer)
                                                }

                                                FullscreenSideDrawer.NONE -> Unit
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullscreenFloatingDock(
    uiState: PlaybackUiState,
    positionState: State<Long>,
    backdrop: Backdrop,
    isLightStage: Boolean,
    primaryInk: Color,
    isCompactLandscape: Boolean,
    hudVisible: Boolean,
    hudAlphaState: State<Float>,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenStyle: () -> Unit,
    onOpenMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockHeight = if (isCompactLandscape) 48.dp else 54.dp
    val playBtnSize = if (isCompactLandscape) 34.dp else 38.dp
    val durationMs = uiState.durationMs.coerceAtLeast(1L)
    val dockTextInk = if (isLightStage) primaryInk else Color.White
    val playBg = if (isLightStage) primaryInk else Color.White
    val playIconTint = if (isLightStage) Color.White else Color(0xFF141720)

    val playInteraction = remember { MutableInteractionSource() }
    val playPressed by playInteraction.collectIsPressedAsState()
    val playScaleState = animateFloatAsState(
        targetValue = if (playPressed) 0.86f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "FullscreenDockPlayScale",
    )

    GlassSurface(
        backdrop = backdrop,
        style = GlassSurfaceStyle.Navigation,
        emphasis = GlassEmphasis.Regular,
        shape = Capsule(),
        modifier = modifier
            .widthIn(min = if (isCompactLandscape) 300.dp else 380.dp, max = if (isCompactLandscape) 456.dp else 520.dp)
            .height(dockHeight)
            .graphicsLayer {
                val a = hudAlphaState.value.coerceIn(0f, 1f)
                alpha = a
                translationY = (1f - a) * 20.dp.toPx()
                val s = 0.96f + 0.04f * a
                scaleX = s
                scaleY = s
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 7.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(playBtnSize)
                    .graphicsLayer {
                        val s = playScaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(playBg)
                    .clickable(
                        enabled = hudVisible,
                        interactionSource = playInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onPlayPause,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (uiState.isBuffering) {
                    IanProgressIndicator(color = playIconTint, size = 16.dp)
                } else {
                    SfIcon(
                        systemName = if (uiState.isPlaying) "pause.fill" else "play.fill",
                        contentDescription = stringResource(if (uiState.isPlaying) R.string.player_pause else R.string.player_play),
                        tint = playIconTint,
                        size = if (isCompactLandscape) 14.dp else 16.dp,
                        modifier = Modifier.offset(x = if (uiState.isPlaying) 0.dp else 1.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = uiState.currentTitle,
                    fontSize = if (isCompactLandscape) 11.5.sp else 13.sp,
                    lineHeight = if (isCompactLandscape) 14.sp else 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = dockTextInk.copy(alpha = 0.94f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                DockSlimSeekBar(
                    positionState = positionState,
                    durationMs = durationMs,
                    ink = dockTextInk,
                    enabled = hudVisible && uiState.durationMs > 0L,
                    onSeekTo = onSeekTo,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                DockMiniIcon(
                    systemName = if (uiState.isFavorite) "heart.fill" else "heart",
                    contentDescription = null,
                    tint = if (uiState.isFavorite) MelodixColors.Favorite else dockTextInk.copy(alpha = 0.82f),
                    enabled = hudVisible,
                    onClick = onToggleFavorite,
                )
                DockMiniIcon(
                    systemName = "forward.fill",
                    contentDescription = stringResource(R.string.player_next),
                    tint = dockTextInk.copy(alpha = 0.86f),
                    enabled = hudVisible,
                    onClick = onSkipNext,
                )
                DockMiniIcon(
                    systemName = "slider.horizontal.3",
                    contentDescription = stringResource(R.string.fullscreen_drawer_tab_style),
                    tint = dockTextInk.copy(alpha = 0.82f),
                    enabled = hudVisible,
                    onClick = onOpenStyle,
                )
                DockMiniIcon(
                    systemName = "ellipsis",
                    contentDescription = stringResource(R.string.fullscreen_drawer_tab_more),
                    tint = dockTextInk.copy(alpha = 0.86f),
                    enabled = hudVisible,
                    onClick = onOpenMore,
                )
            }
        }
    }
}

@Composable
private fun DockSlimSeekBar(
    positionState: State<Long>,
    durationMs: Long,
    ink: Color,
    enabled: Boolean,
    onSeekTo: (Long) -> Unit,
) {
    val dragFractionState = remember { mutableStateOf<Float?>(null) }
    val durSec = (durationMs / 1000L).toInt()
    val shownSec by remember(durationMs, durSec) {
        derivedStateOf {
            dragFractionState.value?.let { (it * durSec).roundToInt() }
                ?: (positionState.value.coerceIn(0L, durationMs) / 1000L).toInt()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "%02d:%02d".format((shownSec / 60).coerceAtLeast(0), (shownSec % 60).coerceAtLeast(0)),
            fontSize = 9.5.sp,
            lineHeight = 11.sp,
            color = ink.copy(alpha = 0.68f),
            fontWeight = FontWeight.Medium,
            softWrap = false,
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .pointerInput(enabled, durationMs) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekTo((frac * durationMs).toLong())
                    }
                }
                .pointerInput(enabled, durationMs) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragFractionState.value = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFractionState.value = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            dragFractionState.value?.let { f -> onSeekTo((f * durationMs).toLong()) }
                            dragFractionState.value = null
                        },
                        onDragCancel = { dragFractionState.value = null },
                    )
                },
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val trackH = 3.2.dp.toPx().coerceAtMost(size.height)
            val cy = size.height * 0.5f
            val r = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            val frac = dragFractionState.value ?: (positionState.value.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            drawRoundRect(
                color = ink.copy(alpha = 0.24f),
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(size.width, trackH),
                cornerRadius = r,
            )
            drawRoundRect(
                color = ink.copy(alpha = 0.94f),
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size((size.width * frac).coerceIn(trackH.coerceAtMost(size.width), size.width), trackH),
                cornerRadius = r,
            )
        }
        Text(
            text = "%02d:%02d".format((durSec / 60).coerceAtLeast(0), (durSec % 60).coerceAtLeast(0)),
            fontSize = 9.5.sp,
            lineHeight = 11.sp,
            color = ink.copy(alpha = 0.68f),
            fontWeight = FontWeight.Medium,
            softWrap = false,
        )
    }
}

@Composable
private fun DockMiniIcon(
    systemName: String,
    contentDescription: String?,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "FullscreenDockMiniScale",
    )
    Box(
        modifier = Modifier
            .size(28.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(systemName = systemName, contentDescription = contentDescription, tint = tint, size = 13.5.dp, weight = FontWeight.SemiBold)
    }
}

/**
 * 抽屉「更多」标签页：深色半透明液态玻璃风，直接承接常用播控与进阶菜单，不再弹出刺眼全屏实心白墙。
 */
@Composable
private fun FullscreenMoreDrawerTab(
    uiState: PlaybackUiState,
    accentColor: Color,
    appVolume: Float,
    onAppVolumeChange: ((Float, Boolean) -> Unit)?,
    onSetPlaybackSpeed: ((Float) -> Unit)?,
    onStepAbLoop: (() -> Unit)?,
    sleepTimerActive: Boolean,
    onSleepTimerClick: (() -> Unit)?,
    floatingLyricsEnabled: Boolean,
    onToggleFloatingLyrics: ((Boolean) -> Unit)?,
    onOpenFullOptions: (() -> Unit)?,
    isUnifiedPhoneLandscape: Boolean,
    onCollapseOrExit: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val chromeInk = Color.White
    val thumbShape = remember { ContinuousRoundedRectangle(10.dp) }
    val thumbUrl = uiState.currentAlbumUrl
    val qualityLabel = uiState.audioQualityLabel.trim()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 曲目摘要卡（精致小封面 + 歌名/歌手 + 当前音质标）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ContinuousRoundedRectangle(14.dp))
                .background(chromeInk.copy(alpha = 0.07f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(thumbShape)
                    .background(chromeInk.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(SfSymbol.MusicNote, null, tint = chromeInk.copy(alpha = 0.45f), size = 18.dp)
                if (thumbUrl.isNotBlank()) {
                    val req = remember(thumbUrl, context) {
                        ImageRequest.Builder(context)
                            .data(thumbUrl)
                            .size(160, 160)
                            .precision(Precision.INEXACT)
                            .crossfade(false)
                            .build()
                    }
                    IanAsyncImage(
                        model = req,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = uiState.currentTitle,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = chromeInk.copy(alpha = 0.96f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = uiState.currentArtist,
                    fontSize = 11.5.sp,
                    color = chromeInk.copy(alpha = 0.64f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (qualityLabel.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(Capsule())
                        .background(accentColor.copy(alpha = 0.22f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = qualityLabel,
                        style = TextStyle(
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = chromeInk.copy(alpha = 0.90f),
                            platformStyle = DrawerTightPlatformTextStyle,
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // 应用内独立音量滑块
        if (onAppVolumeChange != null) {
            FullscreenVolumeSliderRow(
                volume = appVolume,
                onVolumeChange = onAppVolumeChange,
                chromeInk = chromeInk,
                accentColor = accentColor,
            )
        }

        // 播放倍速行（0.75× .. 2.0× 一键直达）
        if (onSetPlaybackSpeed != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(Capsule())
                    .background(chromeInk.copy(alpha = 0.08f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.fullscreen_drawer_speed_label),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = chromeInk.copy(alpha = 0.72f),
                    softWrap = false,
                    modifier = Modifier.padding(start = 2.dp, end = 4.dp),
                )
                DRAWER_SPEED_OPTIONS.forEach { speed ->
                    val selected = abs(uiState.playbackSpeed - speed) < 0.04f
                    val bgState = animateColorAsState(
                        targetValue = if (selected) accentColor.copy(alpha = 0.88f) else Color.Transparent,
                        animationSpec = tween(160),
                        label = "DrawerSpeedBg",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(Capsule())
                            .drawBehind { drawRect(bgState.value) }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSetPlaybackSpeed(speed)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val label = if (speed == 1.0f) "1×" else if (speed == 2.0f) "2×" else "${speed}×"
                        Text(
                            text = label,
                            style = TextStyle(
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color(0xFF141720) else chromeInk.copy(alpha = 0.82f),
                                platformStyle = DrawerTightPlatformTextStyle,
                            ),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // 2×2 深色液态玻璃快捷功能格
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onSleepTimerClick != null) {
                    DrawerActionTile(
                        iconName = "moon.zzz",
                        label = stringResource(
                            if (sleepTimerActive) R.string.fullscreen_drawer_sleep_active
                            else R.string.player_sleep_timer,
                        ),
                        active = sleepTimerActive,
                        accentColor = accentColor,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSleepTimerClick()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onStepAbLoop != null) {
                    val abActive = uiState.abLoopStartMs != null
                    val abLabel = when {
                        uiState.abLoopStartMs == null -> stringResource(R.string.fullscreen_drawer_ab_short)
                        uiState.abLoopEndMs == null -> stringResource(R.string.fullscreen_drawer_ab_set_b)
                        else -> stringResource(R.string.fullscreen_drawer_ab_clear)
                    }
                    DrawerActionTile(
                        iconName = "repeat",
                        label = abLabel,
                        active = abActive,
                        accentColor = accentColor,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStepAbLoop()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onToggleFloatingLyrics != null) {
                    DrawerActionTile(
                        iconName = "quote.bubble",
                        label = stringResource(R.string.floating_lyrics_title),
                        active = floatingLyricsEnabled,
                        accentColor = accentColor,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFloatingLyrics(!floatingLyricsEnabled)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onOpenFullOptions != null) {
                    DrawerActionTile(
                        iconName = "ellipsis.circle",
                        label = stringResource(R.string.fullscreen_drawer_more_full_menu),
                        active = false,
                        accentColor = accentColor,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenFullOptions()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 底部清晰收起/退出入口（替代旧版左上角遮挡大唱片的返回圆球）
        DrawerActionTile(
            iconName = if (isUnifiedPhoneLandscape) "chevron.down" else "arrow.down.right.and.arrow.up.left",
            label = stringResource(
                if (isUnifiedPhoneLandscape) R.string.player_collapse_stage
                else R.string.player_exit_fullscreen_lyrics,
            ),
            active = false,
            accentColor = accentColor,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCollapseOrExit()
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DrawerActionTile(
    iconName: String,
    label: String,
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "DrawerTileScale",
    )
    val bgState = animateColorAsState(
        targetValue = if (active) accentColor.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(180),
        label = "DrawerTileBg",
    )
    Row(
        modifier = modifier
            .height(38.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(ContinuousRoundedRectangle(12.dp))
            .drawBehind { drawRect(bgState.value) }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        SfIcon(
            systemName = iconName,
            contentDescription = null,
            tint = if (active) accentColor else Color.White.copy(alpha = 0.86f),
            size = 14.dp,
            weight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            style = TextStyle(
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = Color.White.copy(alpha = if (active) 0.96f else 0.86f),
                platformStyle = DrawerTightPlatformTextStyle,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 抽屉「样式」标签页：7 套 AGSL 流光着色器、四合一舞台布局、独立字号滑块与精调开关，
 * 彻底替代原本突然蹦出的右下角粉色滑块球。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullscreenStyleDrawerTab(
    shaderStyle: FullscreenShaderStyle,
    onShaderStyleChange: (FullscreenShaderStyle) -> Unit,
    layoutMode: FullscreenLayoutMode,
    onLayoutModeChange: (FullscreenLayoutMode) -> Unit,
    fullscreenFontScale: Float,
    onFullscreenFontScaleChange: (Float) -> Unit,
    useDiscCover: Boolean,
    onUseDiscCoverChange: (Boolean) -> Unit,
    useSerifFont: Boolean,
    onUseSerifFontChange: (Boolean) -> Unit,
    showCompanionCover: Boolean,
    onShowCompanionCoverChange: (Boolean) -> Unit,
    showTranslation: Boolean,
    onToggleTranslation: () -> Unit,
    showPhonetic: Boolean,
    hasPhoneticLyrics: Boolean,
    onTogglePhonetic: () -> Unit,
    accentColor: Color,
) {
    val shaderEntries = remember {
        listOf(
            Triple(FullscreenShaderStyle.AMLL_ISOLATION, R.string.fullscreen_shader_isolation, "wand.and.stars"),
            Triple(FullscreenShaderStyle.ECHO_RINGS, R.string.fullscreen_shader_echo_rings, "waveform.circle"),
            Triple(FullscreenShaderStyle.SOFT_PASTEL, R.string.fullscreen_shader_soft_pastel, "sun.haze"),
            Triple(FullscreenShaderStyle.MESH_GRADIENT, R.string.fullscreen_shader_mesh, "sparkles"),
            Triple(FullscreenShaderStyle.GOD_RAYS, R.string.fullscreen_shader_god_rays, "sun.max"),
            Triple(FullscreenShaderStyle.GRAIN_GRADIENT, R.string.fullscreen_shader_grain, "circle.fill"),
            Triple(FullscreenShaderStyle.SMOKE_RING, R.string.fullscreen_shader_smoke_ring, "circle"),
        )
    }
    val chromeInk = Color.White
    val selectedFill = Color.White.copy(alpha = 0.94f)
    val selectedContent = Color(0xFF141720)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(
            text = stringResource(R.string.fullscreen_shader_section),
            style = IosTypography.caption1,
            fontWeight = FontWeight.SemiBold,
            color = chromeInk.copy(alpha = 0.62f),
            modifier = Modifier.padding(start = 4.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            shaderEntries.forEach { (itemStyle, labelRes, iconName) ->
                val selected = itemStyle == shaderStyle
                val bgState = animateColorAsState(
                    targetValue = if (selected) selectedFill else chromeInk.copy(alpha = 0.10f),
                    animationSpec = tween(180),
                    label = "ShaderChipBg",
                )
                Row(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(Capsule())
                        .drawBehind { drawRect(bgState.value) }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                            onClick = { onShaderStyleChange(itemStyle) },
                        )
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SfIcon(
                        systemName = iconName,
                        contentDescription = null,
                        tint = if (selected) selectedContent else chromeInk.copy(alpha = 0.86f),
                        size = 12.5.dp,
                        weight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(labelRes),
                        style = TextStyle(
                            fontSize = 12.sp,
                            lineHeight = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) selectedContent else chromeInk.copy(alpha = 0.90f),
                            platformStyle = DrawerTightPlatformTextStyle,
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // 四合一舞台布局（2×2 均衡矩阵）
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LayoutSegmentChip(
                    iconName = "opticaldisc",
                    label = stringResource(R.string.fullscreen_layout_disc_depth),
                    selected = layoutMode == FullscreenLayoutMode.DISC_DEPTH_SPLIT,
                    chromeInk = chromeInk,
                    onClick = { onLayoutModeChange(FullscreenLayoutMode.DISC_DEPTH_SPLIT) },
                    modifier = Modifier.weight(1f),
                )
                LayoutSegmentChip(
                    iconName = "sparkles",
                    label = stringResource(R.string.fullscreen_layout_kinetic_echo),
                    selected = layoutMode == FullscreenLayoutMode.KINETIC_ECHO,
                    chromeInk = chromeInk,
                    onClick = { onLayoutModeChange(FullscreenLayoutMode.KINETIC_ECHO) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LayoutSegmentChip(
                    iconName = "quote.bubble",
                    label = stringResource(R.string.fullscreen_layout_pure_lyrics),
                    selected = layoutMode == FullscreenLayoutMode.PURE_LYRICS,
                    chromeInk = chromeInk,
                    onClick = { onLayoutModeChange(FullscreenLayoutMode.PURE_LYRICS) },
                    modifier = Modifier.weight(1f),
                )
                LayoutSegmentChip(
                    iconName = "music.note",
                    label = stringResource(R.string.fullscreen_layout_minimal_console),
                    selected = layoutMode == FullscreenLayoutMode.MINIMAL_CONSOLE,
                    chromeInk = chromeInk,
                    onClick = { onLayoutModeChange(FullscreenLayoutMode.MINIMAL_CONSOLE) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 全屏歌词独立字号滑块（0.75×..1.60×）
        FullscreenFontScaleSliderRow(
            fontScale = fullscreenFontScale,
            onFontScaleChange = onFullscreenFontScaleChange,
            chromeInk = chromeInk,
            accentColor = accentColor,
        )

        // 按当前舞台形态按需展开专属精调
        AnimatedVisibility(
            visible = layoutMode != FullscreenLayoutMode.PURE_LYRICS,
            enter = expandVertically(SpringPresets.liquidDroplet(), expandFrom = Alignment.Top) + fadeIn(tween(180)),
            exit = shrinkVertically(SpringPresets.liquidDroplet(), shrinkTowards = Alignment.Top) + fadeOut(tween(120)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (layoutMode == FullscreenLayoutMode.DISC_DEPTH_SPLIT || layoutMode == FullscreenLayoutMode.MINIMAL_CONSOLE) {
                    PickerQuickToggle(
                        iconName = if (useDiscCover) "opticaldisc" else "square.fill",
                        label = stringResource(
                            if (useDiscCover) R.string.fullscreen_cover_disc
                            else R.string.fullscreen_cover_square,
                        ),
                        active = useDiscCover,
                        chromeInk = chromeInk,
                        activeColor = accentColor,
                        onClick = { onUseDiscCoverChange(!useDiscCover) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (layoutMode == FullscreenLayoutMode.DISC_DEPTH_SPLIT || layoutMode == FullscreenLayoutMode.KINETIC_ECHO) {
                    PickerQuickToggle(
                        iconName = "textformat",
                        label = stringResource(
                            if (useSerifFont) R.string.fullscreen_optical_font_serif
                            else R.string.fullscreen_optical_font_sans,
                        ),
                        active = useSerifFont,
                        chromeInk = chromeInk,
                        activeColor = accentColor,
                        onClick = { onUseSerifFontChange(!useSerifFont) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (layoutMode == FullscreenLayoutMode.KINETIC_ECHO) {
                    PickerQuickToggle(
                        iconName = "photo",
                        label = stringResource(
                            if (showCompanionCover) R.string.fullscreen_optical_companion_cover
                            else R.string.fullscreen_optical_minimal,
                        ),
                        active = showCompanionCover,
                        chromeInk = chromeInk,
                        activeColor = accentColor,
                        onClick = { onShowCompanionCoverChange(!showCompanionCover) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 译文 / 注音
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PickerQuickToggle(
                iconName = "translate",
                label = stringResource(R.string.player_enable_translation),
                active = showTranslation,
                chromeInk = chromeInk,
                activeColor = accentColor,
                onClick = onToggleTranslation,
                modifier = Modifier.weight(1f),
            )
            if (hasPhoneticLyrics) {
                PickerQuickToggle(
                    iconName = "character.phonetic",
                    label = stringResource(R.string.lyrics_show_phonetic),
                    active = showPhonetic,
                    chromeInk = chromeInk,
                    activeColor = accentColor,
                    onClick = onTogglePhonetic,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FullscreenFontScaleSliderRow(
    fontScale: Float,
    onFontScaleChange: (Float) -> Unit,
    chromeInk: Color,
    accentColor: Color,
) {
    val minScale = 0.75f
    val maxScale = 1.60f
    val range = maxScale - minScale
    val haptics = LocalHapticFeedback.current
    val dragScaleState = remember { mutableStateOf<Float?>(null) }
    val activeScale = (dragScaleState.value ?: fontScale).coerceIn(minScale, maxScale)
    val percent = (activeScale * 100f).roundToInt()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(Capsule())
            .background(chromeInk.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SfIcon(
            systemName = "textformat.size",
            contentDescription = stringResource(R.string.fullscreen_font_size_label),
            tint = chromeInk.copy(alpha = 0.78f),
            size = 13.dp,
            weight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.fullscreen_font_size_label),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = chromeInk.copy(alpha = 0.84f),
            softWrap = false,
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val snapped = ((minScale + frac * range) * 20f).roundToInt() / 20f
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFontScaleChange(snapped.coerceIn(minScale, maxScale))
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val next = (minScale + frac * range).coerceIn(minScale, maxScale)
                            dragScaleState.value = next
                            onFontScaleChange(next)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val next = (minScale + frac * range).coerceIn(minScale, maxScale)
                            dragScaleState.value = next
                            onFontScaleChange(next)
                        },
                        onDragEnd = {
                            dragScaleState.value?.let { raw ->
                                val snapped = (raw * 20f).roundToInt() / 20f
                                onFontScaleChange(snapped.coerceIn(minScale, maxScale))
                            }
                            dragScaleState.value = null
                        },
                        onDragCancel = { dragScaleState.value = null },
                    )
                },
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val trackH = 4.dp.toPx().coerceAtMost(size.height)
            val cy = size.height * 0.5f
            val r = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            val live = (dragScaleState.value ?: fontScale).coerceIn(minScale, maxScale)
            val frac = ((live - minScale) / range).coerceIn(0f, 1f)
            val defaultTickX = ((1f - minScale) / range) * size.width
            drawRoundRect(
                color = chromeInk.copy(alpha = 0.22f),
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(size.width, trackH),
                cornerRadius = r,
            )
            drawCircle(
                color = chromeInk.copy(alpha = 0.45f),
                radius = 1.6.dp.toPx(),
                center = Offset(defaultTickX, cy),
            )
            val fillW = (size.width * frac).coerceIn(trackH.coerceAtMost(size.width), size.width)
            drawRoundRect(
                color = accentColor.copy(alpha = 0.92f),
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(fillW, trackH),
                cornerRadius = r,
            )
            val thumbR = 6.dp.toPx()
            drawCircle(
                color = chromeInk,
                radius = thumbR,
                center = Offset(clampSliderThumbX(fillW, thumbR, size.width), cy),
            )
        }
        Text(
            text = "$percent%",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = chromeInk.copy(alpha = 0.86f),
            softWrap = false,
            modifier = Modifier
                .clip(Capsule())
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFontScaleChange(1.0f)
                    },
                )
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun FullscreenVolumeSliderRow(
    volume: Float,
    onVolumeChange: (Float, Boolean) -> Unit,
    chromeInk: Color,
    accentColor: Color,
) {
    val dragVolState = remember { mutableStateOf<Float?>(null) }
    val activeVol = (dragVolState.value ?: volume).coerceIn(0f, 1f)
    val percent = (activeVol * 100f).roundToInt()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(Capsule())
            .background(chromeInk.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SfIcon(
            systemName = "speaker.wave.2",
            contentDescription = stringResource(R.string.fullscreen_volume_label),
            tint = chromeInk.copy(alpha = 0.78f),
            size = 13.dp,
            weight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.fullscreen_volume_label),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = chromeInk.copy(alpha = 0.84f),
            softWrap = false,
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val v = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onVolumeChange(v, true)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val v = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            dragVolState.value = v
                            onVolumeChange(v, false)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val v = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            dragVolState.value = v
                            onVolumeChange(v, false)
                        },
                        onDragEnd = {
                            dragVolState.value?.let { v -> onVolumeChange(v, true) }
                            dragVolState.value = null
                        },
                        onDragCancel = { dragVolState.value = null },
                    )
                },
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val trackH = 4.dp.toPx().coerceAtMost(size.height)
            val cy = size.height * 0.5f
            val r = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            val live = (dragVolState.value ?: volume).coerceIn(0f, 1f)
            drawRoundRect(
                color = chromeInk.copy(alpha = 0.22f),
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(size.width, trackH),
                cornerRadius = r,
            )
            val fillW = (size.width * live).coerceIn(trackH.coerceAtMost(size.width), size.width)
            drawRoundRect(
                color = accentColor.copy(alpha = 0.92f),
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(fillW, trackH),
                cornerRadius = r,
            )
            val thumbR = 5.5.dp.toPx()
            drawCircle(
                color = chromeInk,
                radius = thumbR,
                center = Offset(clampSliderThumbX(fillW, thumbR, size.width), cy),
            )
        }
        Text(
            text = "$percent%",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = chromeInk.copy(alpha = 0.86f),
            softWrap = false,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun LayoutSegmentChip(
    iconName: String,
    label: String,
    selected: Boolean,
    chromeInk: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgState = animateColorAsState(
        targetValue = if (selected) chromeInk.copy(alpha = 0.22f) else chromeInk.copy(alpha = 0.08f),
        animationSpec = tween(180),
        label = "LayoutSegmentBg",
    )
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(Capsule())
            .drawBehind { drawRect(bgState.value) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    ) {
        SfIcon(iconName, null, tint = if (selected) chromeInk else chromeInk.copy(alpha = 0.68f), size = 12.5.dp, weight = FontWeight.SemiBold)
        Text(
            text = label,
            style = TextStyle(
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) chromeInk else chromeInk.copy(alpha = 0.72f),
                platformStyle = DrawerTightPlatformTextStyle,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PickerQuickToggle(
    iconName: String,
    label: String,
    active: Boolean,
    chromeInk: Color,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgState = animateColorAsState(
        targetValue = if (active) activeColor.copy(alpha = 0.26f) else chromeInk.copy(alpha = 0.08f),
        animationSpec = tween(180),
        label = "PickerToggleBg",
    )
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(Capsule())
            .drawBehind { drawRect(bgState.value) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    ) {
        SfIcon(iconName, null, tint = if (active) activeColor else chromeInk.copy(alpha = 0.72f), size = 12.5.dp, weight = FontWeight.SemiBold)
        Text(
            text = label,
            style = TextStyle(
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (active) chromeInk else chromeInk.copy(alpha = 0.72f),
                platformStyle = DrawerTightPlatformTextStyle,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
