package com.ianmusica.android.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.ui.components.TabletPlayerCommentsPanel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.ianmusica.android.R
import com.ianmusica.android.domain.FloatingLyricsSettings
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.PlayerBackgroundStyle
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.network.DynamicCoverAspect
import com.ianmusica.android.network.QqCoverUrlUtils
import com.ianmusica.android.network.ResolvedDynamicCover
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.playback.floating.FloatingLyricsPermission
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.DragReorderHandle
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.blockParentScrollWhileDragging
import com.ianmusica.android.ui.components.buildStableReorderKeys
import com.ianmusica.android.ui.components.dragReorderItem
import com.ianmusica.android.ui.components.rememberLazyColumnDragReorderState
import com.ianmusica.android.ui.components.FullscreenMediaViewerDialog
import com.ianmusica.android.ui.components.GlasmioGlassBackdropHost
import com.ianmusica.android.ui.components.MeshGradientBackground
import com.ianmusica.android.ui.components.PlayerControls
import com.ianmusica.android.ui.components.ProgressSection
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.PlayerVolumeRow
import com.ianmusica.android.ui.components.rememberIsCompactLandscape
import com.ianmusica.android.ui.components.rememberPlayerDragGestures
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.shouldUseTabletLayout
import com.ianmusica.android.ui.lyrics.FullscreenLayoutMode
import com.ianmusica.android.ui.lyrics.FullscreenLyricsStage
import com.ianmusica.android.ui.lyrics.FullscreenShaderStyle
import com.ianmusica.android.ui.lyrics.FullscreenSideDrawer
import com.ianmusica.android.ui.lyrics.LyricPosterLine
import com.ianmusica.android.ui.lyrics.LyricsSurface
import com.ianmusica.android.ui.lyrics.PaperAmllShaderBackground
import com.ianmusica.android.ui.lyrics.detectTwoFingerPinchStageGesture
import com.ianmusica.android.ui.lyrics.toFullscreenShaderStyleOrNull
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
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CONTROLS_AUTO_HIDE_DELAY_MS = 3000L

/** 平板播放页左右两侧共用的边距：右上角翻译按钮与右下角动作行靠它对齐到同一条 x 轴。 */
private val TabletPlayerEdgeInset = 40.dp

@Composable
private fun rememberPlayerGlassBackdrop(playerBgBackdrop: Backdrop?): Backdrop {
    val fallback = rememberCanvasBackdrop { drawRect(Color(0xFF1A1826)) }
    return playerBgBackdrop ?: fallback
}

@Composable
private fun ProvidePlayerDarkGlassTheme(
    accentColor: Color?,
    content: @Composable () -> Unit,
) {
    val baseColors = LocalGlassColors.current
    val effectiveAccent = accentColor ?: baseColors.accent
    val darkPlayerColors = remember(effectiveAccent) {
        defaultGlassColors(isDark = true, accent = effectiveAccent)
    }
    CompositionLocalProvider(
        LocalGlassColors provides darkPlayerColors,
        LocalIosToolbarActionGroup provides null,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
        content = content,
    )
}

@Composable
fun PlayerTitleRow(
    currentTitle: String,
    currentArtist: String,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOptionsClick: () -> Unit,
    onArtistClick: () -> Unit = {},
    backdrop: Backdrop? = null,
    accentColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = currentTitle to currentArtist,
            transitionSpec = {
                fadeIn(tween(220)).togetherWith(fadeOut(tween(140)))
            },
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            label = "PlayerTitleTrackCrossfade",
        ) { (title, artist) ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    fontSize = 20.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
                Spacer(Modifier.height(2.dp))
                val artistInteraction = remember { MutableInteractionSource() }
                val artistPressed by artistInteraction.collectIsPressedAsState()
                val artistAlpha = animateFloatAsState(
                    targetValue = if (artistPressed) 0.45f else 0.72f,
                    animationSpec = SpringPresets.liquidPress(),
                    label = "PlayerArtistPressAlpha",
                )
                Text(
                    text = artist,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .graphicsLayer { alpha = artistAlpha.value }
                        .clickable(
                            interactionSource = artistInteraction,
                            indication = null,
                            enabled = artist.isNotBlank(),
                            role = Role.Button,
                            onClick = onArtistClick,
                        )
                        .basicMarquee(iterations = Int.MAX_VALUE),
                )
            }
        }

        val haptics = LocalHapticFeedback.current
        val favScope = rememberCoroutineScope()
        val favScale = remember { Animatable(1f) }
        val favJob = remember(currentTitle, currentArtist) { arrayOfNulls<Job>(1) }
        LaunchedEffect(isFavorite) {
            if (!isFavorite) {
                favJob[0]?.cancel()
                favScale.snapTo(1f)
            }
        }
        val resolvedBackdrop = rememberPlayerGlassBackdrop(backdrop)

        ProvidePlayerDarkGlassTheme(accentColor = accentColor) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlasmioIconButton(
                    onClick = {
                        haptics.performHapticFeedback(
                            if (isFavorite) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                        )
                        favJob[0]?.cancel()
                        favJob[0] = favScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            if (isFavorite) {
                                favScale.snapTo(1f)
                            } else {
                                favScale.animateTo(1.30f, tween(140, easing = FastOutSlowInEasing))
                                favScale.animateTo(1f, SpringPresets.bouncy())
                            }
                        }
                        onToggleFavorite()
                    },
                    backdrop = resolvedBackdrop,
                    style = GlassSurfaceStyle.Navigation,
                    size = 34.dp,
                    nativeNavigationFlex = true,
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            scaleX = favScale.value
                            scaleY = favScale.value
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = isFavorite,
                            contentAlignment = Alignment.Center,
                            transitionSpec = {
                                ((scaleIn(SpringPresets.liquidPress(), initialScale = 0.72f) + fadeIn(tween(120)))
                                    .togetherWith(scaleOut(tween(90), targetScale = 0.72f) + fadeOut(tween(90))))
                                    .using(SizeTransform(clip = false))
                            },
                            label = "FavIconTransition",
                        ) { fav ->
                            SfIcon(
                                systemName = if (fav) "heart.fill" else "heart",
                                contentDescription = null,
                                tint = if (fav) MelodixColors.Favorite else Color.White,
                                size = 16.dp,
                                weight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                GlasmioIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOptionsClick()
                    },
                    backdrop = resolvedBackdrop,
                    style = GlassSurfaceStyle.Navigation,
                    size = 34.dp,
                    nativeNavigationFlex = true,
                ) {
                    SfIcon(
                        systemName = "ellipsis",
                        contentDescription = stringResource(R.string.player_options),
                        tint = Color.White,
                        size = 16.dp,
                        weight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerBottomToolbar(
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    onShowQueue: () -> Unit,
    onCommentsClick: () -> Unit = {},
    onSleepTimerClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerFooterAction(
            systemName = if (showLyrics) "quote.bubble.fill" else "quote.bubble",
            contentDescription = stringResource(R.string.player_lyrics),
            active = showLyrics,
            onClick = onToggleLyrics,
        )
        PlayerFooterAction(
            systemName = "bubble.left",
            contentDescription = stringResource(R.string.comments_title),
            active = false,
            onClick = onCommentsClick,
        )
        PlayerFooterAction(
            systemName = "moon.zzz",
            contentDescription = stringResource(R.string.player_sleep_timer),
            active = false,
            onClick = onSleepTimerClick,
        )
        PlayerFooterAction(
            systemName = "list.bullet",
            contentDescription = stringResource(R.string.player_queue_title),
            active = false,
            onClick = onShowQueue,
        )
    }
}

@Composable
private fun PlayerFooterAction(
    systemName: String,
    contentDescription: String,
    active: Boolean,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = com.ianmusica.android.ui.components.SpringPresets.liquidPress(),
        label = "FooterActionScale",
    )
    val bgColorState = animateColorAsState(
        targetValue = when {
            active -> Color.White.copy(alpha = 0.86f)
            pressed -> Color.White.copy(alpha = 0.16f)
            else -> Color.Transparent
        },
        animationSpec = tween(180),
        label = "FooterActionBg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) Color(0xFF1C1C1E) else Color.White.copy(alpha = 0.65f),
        animationSpec = tween(180),
        label = "FooterActionTint",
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
            tint = iconTint,
            size = iconSize,
            weight = FontWeight.Medium,
        )
    }
}

/** 平板/横屏全屏播放页右侧分栏内容状态（仿 MeiloX `AppleMusicTabletLayout`）。 */
enum class PlayerTabletRightPanel {
    LYRICS,
    COMMENTS,
    QUEUE,
    NONE,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullScreenPlayer(
    viewModel: MusicPlayerViewModel,
    onCollapse: () -> Unit,
    isOpen: Boolean,
    onShowQueue: () -> Unit,
    onOptionsClick: () -> Unit,
    onCommentsClick: () -> Unit = {},
    onSleepTimerClick: () -> Unit = {},
    onOpenLyricPoster: (List<LyricPosterLine>) -> Unit = {},
    onArtistClick: () -> Unit = {},
    onVerticalDragProgress: ((Float) -> Unit)? = null,
    onVerticalDragEnd: ((Float, Float) -> Unit)? = null,
    onArtworkBoundsChanged: ((Rect) -> Unit)? = null,
    onImmersiveCoverModeChanged: ((Boolean) -> Unit)? = null,
    artworkHiddenProvider: () -> Boolean = { false },
    backgroundAlphaProvider: () -> Float = { 1f },
    foregroundAlphaProvider: () -> Float = { 1f },
    initialTabletPanel: PlayerTabletRightPanel = PlayerTabletRightPanel.LYRICS,
    tabletPanelRequestKey: Int = 0,
    currentUserNickname: String = "",
    currentUserAvatarUrl: String = "",
    onLoginClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coverHaptics = LocalHapticFeedback.current
    var showLyrics by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var viewerCoverUrl by remember { mutableStateOf<String?>(null) }

    val widthSizeClass = rememberWindowWidthSizeClass()
    val useCompactLandscape = rememberIsCompactLandscape()
    val isTabletLargeLayout = shouldUseTabletLayout(widthSizeClass) && !useCompactLandscape
    val useSplitTabletLayout = isTabletLargeLayout || useCompactLandscape
    var rightPanel by rememberSaveable { mutableStateOf(initialTabletPanel) }
    var isFullscreenLyricsOpen by rememberSaveable { mutableStateOf(false) }
    val savedFullscreenLayoutKey by viewModel.appPreferences.fullscreenLayoutModeFlow
        .collectAsStateWithLifecycle(initialValue = FullscreenLayoutMode.DISC_DEPTH_SPLIT.key)
    val savedFullscreenShaderKey by viewModel.appPreferences.fullscreenShaderStyleFlow
        .collectAsStateWithLifecycle(initialValue = FullscreenShaderStyle.AMLL_ISOLATION.key)
    val fullscreenFontScale by viewModel.appPreferences.fullscreenFontScaleFlow
        .collectAsStateWithLifecycle(initialValue = 1f)
    val fullscreenDiscCover by viewModel.appPreferences.fullscreenDiscCoverFlow
        .collectAsStateWithLifecycle(initialValue = true)
    val opticalUseSerif by viewModel.appPreferences.opticalLyricsSerifFlow
        .collectAsStateWithLifecycle(initialValue = true)
    val opticalShowCompanionCover by viewModel.appPreferences.opticalLyricsCompanionCoverFlow
        .collectAsStateWithLifecycle(initialValue = false)
    val fullscreenLayoutMode = remember(savedFullscreenLayoutKey) {
        FullscreenLayoutMode.fromKey(savedFullscreenLayoutKey)
    }
    val savedFullscreenShader = remember(savedFullscreenShaderKey) {
        FullscreenShaderStyle.fromKey(savedFullscreenShaderKey)
    }
    LaunchedEffect(tabletPanelRequestKey) {
        if (tabletPanelRequestKey > 0) {
            rightPanel = initialTabletPanel
        }
    }
    LaunchedEffect(isOpen, isTabletLargeLayout) {
        if (!isOpen || !isTabletLargeLayout) {
            isFullscreenLyricsOpen = false
        }
    }

    // LIFO 优先级：FullScreenPlayer 在主内容页之后挂载，播放页打开时系统返回永远优先由播放页处理
    // （先退歌词，再收起播放页），绝不穿透到底层的设置页/资料库/歌单页。
    BackHandler(enabled = isOpen) {
        onCollapse()
    }
    BackHandler(enabled = isOpen && !useSplitTabletLayout && showLyrics) {
        showLyrics = false
        controlsVisible = true
    }

    val dragOffsetX = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }
    val pageOffsetY = remember { Animatable(0f) }

    val albumPalette by viewModel.albumPaletteFlow.collectAsStateWithLifecycle()
    val bgDriftSpeed by viewModel.bgDriftSpeedFlow.collectAsStateWithLifecycle(initialValue = 1f)
    val bgColorIntensity by viewModel.bgColorIntensityFlow.collectAsStateWithLifecycle(initialValue = 1f)
    val backgroundStyle by viewModel.playerBackgroundStyleFlow.collectAsStateWithLifecycle(
        initialValue = PlayerBackgroundStyle.MESH,
    )
    val dynamicCoverEnabled by viewModel.dynamicCoverEnabledFlow.collectAsStateWithLifecycle(
        initialValue = true,
    )
    val fullBleedStaticCover by viewModel.fullBleedStaticCoverFlow.collectAsStateWithLifecycle(
        initialValue = false,
    )
    var activeDynamicCover by remember { mutableStateOf<ResolvedDynamicCover?>(null) }
    var activeDynamicCoverSongKey by remember { mutableStateOf("") }
    var activeDynamicCoverSquare by remember { mutableStateOf(useSplitTabletLayout) }
    var dynamicCoverFirstFrame by remember { mutableStateOf(false) }

    // 切歌瞬间立即清空旧歌动态封面，杜绝上一首动态封面残留到新歌；
    // 同一首歌元数据补齐时不闪退已就绪的视频；折叠收起首帧不清空以保证沉浸缩回形变连贯。
    val currentDynamicSongKey = uiState.currentSongmid.ifBlank {
        "${uiState.currentTitle}|${uiState.currentArtist}|${uiState.currentAlbumUrl}"
    }
    LaunchedEffect(
        currentDynamicSongKey,
        uiState.currentAlbumId,
        uiState.currentAlbumUrl,
        uiState.currentTitle,
        uiState.currentAlbumName,
        uiState.currentArtist,
        dynamicCoverEnabled,
        useSplitTabletLayout,
    ) {
        if (!dynamicCoverEnabled) {
            activeDynamicCover = null
            activeDynamicCoverSongKey = ""
            dynamicCoverFirstFrame = false
            return@LaunchedEffect
        }
        val songChanged = currentDynamicSongKey != activeDynamicCoverSongKey
        val layoutChanged = useSplitTabletLayout != activeDynamicCoverSquare
        if (songChanged || layoutChanged) {
            activeDynamicCover = null
            dynamicCoverFirstFrame = false
            activeDynamicCoverSongKey = currentDynamicSongKey
            activeDynamicCoverSquare = useSplitTabletLayout
        } else if (activeDynamicCover != null) {
            return@LaunchedEffect
        }
        val resolved = runCatching {
            viewModel.resolveDynamicCover(
                songMid = uiState.currentSongmid,
                albumMid = uiState.currentAlbumId,
                coverUrl = uiState.currentAlbumUrl,
                title = uiState.currentTitle,
                albumName = uiState.currentAlbumName,
                artist = uiState.currentArtist,
                preferSquare = useSplitTabletLayout,
            )
        }.getOrNull()
        if (activeDynamicCoverSongKey == currentDynamicSongKey) {
            activeDynamicCover = resolved
            if (resolved == null) dynamicCoverFirstFrame = false
        }
    }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            pageOffsetY.snapTo(0f)
        }
    }

    LaunchedEffect(controlsVisible, showLyrics, uiState.isPlaying, useSplitTabletLayout) {
        if (!useSplitTabletLayout && controlsVisible && showLyrics && uiState.isPlaying) {
            delay(CONTROLS_AUTO_HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    // 手机横屏直接合一为统一沉浸舞台（彻底消除冗余「普通横屏」中间层）；
    // 平板保留宽屏双栏控台，支持点击扩展钮或双指张开/捏合丝滑进出全屏沉浸舞台。
    val fullscreenLyricsActive = useCompactLandscape || (isFullscreenLyricsOpen && isTabletLargeLayout)
    val effectiveBehindLyrics = if (isTabletLargeLayout) {
        !isFullscreenLyricsOpen && rightPanel == PlayerTabletRightPanel.LYRICS
    } else {
        showLyrics
    }
    val normalPlayerAlphaState = animateFloatAsState(
        targetValue = if (fullscreenLyricsActive) 0f else 1f,
        animationSpec = tween(durationMillis = if (fullscreenLyricsActive) 200 else 260),
        label = "PlayerNormalContentAlpha",
    )
    val normalPlayerScaleState = animateFloatAsState(
        targetValue = if (isTabletLargeLayout && isFullscreenLyricsOpen) 1.04f else 1f,
        animationSpec = SpringPresets.liquidSheet(),
        label = "PlayerNormalContentScale",
    )
    val shouldMountNormalPlayer by remember(useCompactLandscape) {
        derivedStateOf { !useCompactLandscape && (!fullscreenLyricsActive || normalPlayerAlphaState.value > 0.01f) }
    }
    // 全屏歌词舞台自带独立不透明 Paper/AMLL AGSL 着色器与 stageBgBackdrop，
    // 舞台完全覆盖屏幕后自动暂停底层背景着色器与背板录制，避免双 GPU 着色器并跑，退出瞬间第 0 帧唤醒零闪烁。
    val underlyingBgVisible = isOpen && shouldMountNormalPlayer
    val playerRootCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // 独立录制全屏播放器底层流光背景（位于歌词/前景之前，绝不自采样），供歌词多选液态玻璃浮条实时折射
    val playerBgBackdrop = rememberLayerBackdrop()
    val unifiedGestures = rememberPlayerDragGestures(
        dragOffsetX = dragOffsetX,
        dragOffsetY = dragOffsetY,
        pageOffsetY = pageOffsetY,
        onCollapse = onCollapse,
        onSkipNext = viewModel::skipToNext,
        onSkipPrevious = viewModel::skipToPrevious,
        onVerticalDragProgress = onVerticalDragProgress,
        onVerticalDragEnd = onVerticalDragEnd,
    )

    if (useCompactLandscape) {
        SideEffect { onImmersiveCoverModeChanged?.invoke(false) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { playerRootCoordsRef[0] = it }
            .offset { IntOffset(0, pageOffsetY.value.toInt()) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (!useSplitTabletLayout && showLyrics && !controlsVisible) {
                    controlsVisible = true
                }
            },
    ) {
        if (shouldMountNormalPlayer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = backgroundAlphaProvider().coerceIn(0f, 1f)
                    }
                    .then(
                        if (underlyingBgVisible) {
                            Modifier
                                .layerBackdrop(playerBgBackdrop, reuseContent = true)
                                .trackBackdropPosition(playerBgBackdrop)
                        } else {
                            Modifier
                        },
                    )
                    .background(albumPalette?.base ?: Color(0xFF1A1826)),
            ) {
            when (backgroundStyle) {
                PlayerBackgroundStyle.MESH -> MeshGradientBackground(
                    coverUrl = uiState.currentAlbumUrl,
                    palette = albumPalette,
                    flowSpeed = bgDriftSpeed,
                    colorIntensity = bgColorIntensity,
                    backdrop = null,
                    isPlaying = uiState.isPlaying,
                    behindLyrics = effectiveBehindLyrics,
                    songKey = uiState.currentSongmid.ifBlank { uiState.currentAlbumUrl },
                    isVisible = underlyingBgVisible,
                )

                PlayerBackgroundStyle.PAPER_MESH,
                PlayerBackgroundStyle.AMLL_ISOLATION,
                PlayerBackgroundStyle.PAPER_ECHO_RINGS,
                PlayerBackgroundStyle.PAPER_SOFT_PASTEL,
                PlayerBackgroundStyle.PAPER_GOD_RAYS,
                PlayerBackgroundStyle.PAPER_GRAIN,
                PlayerBackgroundStyle.PAPER_SMOKE_RING -> PaperAmllShaderBackground(
                    style = backgroundStyle.toFullscreenShaderStyleOrNull() ?: FullscreenShaderStyle.AMLL_ISOLATION,
                    coverUrl = uiState.currentAlbumUrl,
                    albumPalette = albumPalette,
                    songKey = uiState.currentSongmid.ifBlank { uiState.currentAlbumUrl },
                    flowSpeed = bgDriftSpeed,
                    colorIntensity = bgColorIntensity,
                    isPlaying = uiState.isPlaying,
                    isVisible = underlyingBgVisible,
                    behindLyrics = effectiveBehindLyrics,
                )

                PlayerBackgroundStyle.AMBIENT -> PlayerBackgroundLayer(
                    backdrop = null,
                    palette = albumPalette,
                    driftSpeed = bgDriftSpeed,
                    colorIntensity = bgColorIntensity,
                    isPlaying = uiState.isPlaying,
                    isVisible = underlyingBgVisible,
                    behindLyrics = effectiveBehindLyrics,
                )

                PlayerBackgroundStyle.COVER_BLUR -> CoverBlurBackground(
                    coverUrl = uiState.currentAlbumUrl,
                    palette = albumPalette,
                    driftSpeed = bgDriftSpeed,
                    colorIntensity = bgColorIntensity,
                    backdrop = null,
                    isPlaying = uiState.isPlaying,
                    isVisible = underlyingBgVisible,
                    behindLyrics = effectiveBehindLyrics,
                )

                PlayerBackgroundStyle.AURORA -> AuroraRibbonBackground(
                    palette = albumPalette,
                    driftSpeed = bgDriftSpeed,
                    colorIntensity = bgColorIntensity,
                    backdrop = null,
                    isPlaying = uiState.isPlaying,
                    isVisible = underlyingBgVisible,
                    behindLyrics = effectiveBehindLyrics,
                )

                PlayerBackgroundStyle.CLASSIC -> StaticDeepBackground(
                    palette = albumPalette,
                    colorIntensity = bgColorIntensity,
                    backdrop = null,
                    behindLyrics = effectiveBehindLyrics,
                )

                // 动态封面已解耦为独立封面层，旧版选择 DYNAMIC_COVER 的配置自动回退流光网格底衬
                PlayerBackgroundStyle.DYNAMIC_COVER -> MeshGradientBackground(
                    coverUrl = uiState.currentAlbumUrl,
                    palette = albumPalette,
                    flowSpeed = bgDriftSpeed,
                    colorIntensity = bgColorIntensity,
                    backdrop = null,
                    isPlaying = uiState.isPlaying,
                    behindLyrics = effectiveBehindLyrics,
                    songKey = uiState.currentSongmid.ifBlank { uiState.currentAlbumUrl },
                    isVisible = underlyingBgVisible,
                )
            }
        }
        }

        if (shouldMountNormalPlayer) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = foregroundAlphaProvider().coerceIn(0f, 1f)
                },
        ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = normalPlayerAlphaState.value.coerceIn(0f, 1f)
                            val s = normalPlayerScaleState.value
                            scaleX = s
                            scaleY = s
                        },
                ) {
            if (isTabletLargeLayout) {
                SideEffect { onImmersiveCoverModeChanged?.invoke(false) }
                TabletFullScreenPlayerContent(
                    viewModel = viewModel,
                    uiState = uiState,
                    isOpen = isOpen,
                    useCompactLandscape = false,
                    rightPanel = rightPanel,
                    onRightPanelChange = { rightPanel = it },
                    onEnterFullscreenLyrics = { isFullscreenLyricsOpen = true },
                    onOptionsClick = onOptionsClick,
                    onCommentsClick = onCommentsClick,
                    onSleepTimerClick = onSleepTimerClick,
                    onOpenLyricPoster = onOpenLyricPoster,
                    playerBgBackdrop = playerBgBackdrop,
                    accentColor = albumPalette?.themeColor,
                    onArtistClick = onArtistClick,
                    unifiedGestures = unifiedGestures,
                    dragOffsetXProvider = { dragOffsetX.value },
                    playerRootCoordsProvider = { playerRootCoordsRef[0] },
                    onArtworkBoundsChanged = onArtworkBoundsChanged,
                    artworkHiddenProvider = artworkHiddenProvider,
                    dynamicCover = if (isOpen && dynamicCoverEnabled) activeDynamicCover else null,
                    onDynamicCoverFailed = { activeDynamicCover = null },
                    onDynamicCoverFailedWithReason = { reason ->
                        val failedProvider = activeDynamicCover?.provider.orEmpty()
                        viewModel.reportDynamicCoverPlaybackError(failedProvider, reason)
                    },
                    onLongPressCover = { url -> viewerCoverUrl = url },
                    currentUserNickname = currentUserNickname,
                    currentUserAvatarUrl = currentUserAvatarUrl,
                    onLoginClick = onLoginClick,
                )
            } else {
            val hdCoverUrl = remember(uiState.currentAlbumUrl) {
                if (uiState.currentAlbumUrl.isNotBlank()) {
                    QqCoverUrlUtils.upgradeCoverUrl(uiState.currentAlbumUrl, 800)
                } else ""
            }
            // 对齐真 Apple Music 构图：仅 3:4 竖版走贴顶全宽沉浸；只有 1:1 方形动图时留在标准圆角大封面框内循环，
            // 绝不强行裁切人物，也彻底杜绝自带上下垫边视频露硬截断线。
            val hasFullBleedDynamicCover = dynamicCoverEnabled && !showLyrics &&
                activeDynamicCover?.aspect == DynamicCoverAspect.PORTRAIT_3_4
            val hasSquareDynamicCover = dynamicCoverEnabled && !showLyrics &&
                activeDynamicCover?.aspect == DynamicCoverAspect.SQUARE_1_1
            val fullBleedDynamicAlphaState = animateFloatAsState(
                targetValue = if (hasFullBleedDynamicCover && dynamicCoverFirstFrame) 1f else 0f,
                animationSpec = tween(420),
                label = "PhoneFullBleedDynamicCoverAlpha",
            )
            val showFullBleedStaticCover = fullBleedStaticCover && !showLyrics &&
                hdCoverUrl.isNotBlank() && !hasSquareDynamicCover
            val fullBleedStaticAlphaState = animateFloatAsState(
                targetValue = if (showFullBleedStaticCover && !(hasFullBleedDynamicCover && dynamicCoverFirstFrame)) 1f else 0f,
                animationSpec = tween(320),
                label = "PhoneFullBleedStaticCoverAlpha",
            )
            val isImmersiveCoverActive = !showLyrics &&
                ((hasFullBleedDynamicCover && dynamicCoverFirstFrame) || showFullBleedStaticCover)
            SideEffect {
                onImmersiveCoverModeChanged?.invoke(isImmersiveCoverActive)
            }
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (showFullBleedStaticCover) {
                    AppleMusicFullBleedStaticCover(
                        hdCoverUrl = hdCoverUrl,
                        alphaProvider = {
                            if (artworkHiddenProvider()) 0f else fullBleedStaticAlphaState.value
                        },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(0.66f),
                    )
                }
                if (hasFullBleedDynamicCover) {
                    AppleMusicFullBleedDynamicCover(
                        cover = activeDynamicCover,
                        isPlaying = uiState.isPlaying,
                        isVisible = hasFullBleedDynamicCover && isOpen,
                        bridgeColor = albumPalette?.base ?: Color(0xFF1A1826),
                        hideForMorphProvider = artworkHiddenProvider,
                        alphaProvider = { fullBleedDynamicAlphaState.value },
                        onFirstFrameChange = { dynamicCoverFirstFrame = it },
                        onPlaybackFailedWithReason = { reason ->
                            val failedProvider = activeDynamicCover?.provider.orEmpty()
                            viewModel.reportDynamicCoverPlaybackError(failedProvider, reason)
                        },
                        onPlaybackFailed = {
                            dynamicCoverFirstFrame = false
                            activeDynamicCover = null
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 24.dp),
                ) {
                    // 顶部下拉关闭抓柄
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 12.dp)
                            .then(unifiedGestures),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(5.dp)
                                .dropShadow(
                                    shape = Capsule(),
                                    shadow = Shadow(
                                        radius = 6.dp,
                                        color = Color.Black.copy(alpha = if (isImmersiveCoverActive) 0.28f else 0f),
                                        offset = DpOffset(0.dp, 1.dp),
                                    ),
                                )
                                .clip(Capsule())
                                .background(Color.White.copy(alpha = if (isImmersiveCoverActive) 0.56f else 0.42f)),
                        )
                    }

                    // 封面 + 标题 / 歌词区
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        run {
                            val titleBlockReservedHeight = 88.dp
                            val maxAlbumSize = maxHeight - titleBlockReservedHeight
                            val albumModeSize = minOf(maxWidth, maxAlbumSize).coerceAtLeast(100.dp)
                            val lyricsModeSize = 60.dp

                            val albumModeY = ((maxHeight - (albumModeSize + titleBlockReservedHeight)) / 2f)
                                .coerceAtLeast(0.dp)
                            val albumModeX = ((maxWidth - albumModeSize) / 2f).coerceAtLeast(0.dp)

                            val albumSizeState = animateDpAsState(
                                targetValue = if (showLyrics) lyricsModeSize else albumModeSize,
                                animationSpec = SpringPresets.liquidSheet(),
                                label = "albumSize",
                            )
                            val albumXState = animateDpAsState(
                                targetValue = if (showLyrics) 0.dp else albumModeX,
                                animationSpec = SpringPresets.liquidSheet(),
                                label = "albumX",
                            )
                            val albumYState = animateDpAsState(
                                targetValue = if (showLyrics) 0.dp else albumModeY,
                                animationSpec = SpringPresets.liquidSheet(),
                                label = "albumY",
                            )

                            val titleAlbumY = albumModeY + albumModeSize + 28.dp
                            val titleLyricsX = lyricsModeSize + 14.dp
                            val titleLyricsY = 8.dp

                            val titleXState = animateDpAsState(
                                targetValue = if (showLyrics) titleLyricsX else 0.dp,
                                animationSpec = SpringPresets.liquidSheet(),
                                label = "titleX",
                            )
                            val titleYState = animateDpAsState(
                                targetValue = if (showLyrics) titleLyricsY else titleAlbumY,
                                animationSpec = SpringPresets.liquidSheet(),
                                label = "titleY",
                            )

                            val playPauseScaleState = animateFloatAsState(
                                targetValue = if (!showLyrics && !uiState.isPlaying) 0.84f else 1f,
                                animationSpec = spring(dampingRatio = 0.65f, stiffness = 360f),
                                label = "playPauseScale",
                            )
                            val lyricsAlphaState = animateFloatAsState(
                                targetValue = if (showLyrics) 1f else 0f,
                                animationSpec = tween(
                                    durationMillis = if (showLyrics) 300 else 160,
                                    delayMillis = if (showLyrics) 60 else 0,
                                ),
                                label = "lyricsAlpha",
                            )
                            val lyricsOffsetState = animateDpAsState(
                                targetValue = if (showLyrics) 0.dp else 32.dp,
                                animationSpec = SpringPresets.liquidSheet(),
                                label = "lyricsOffset",
                            )

                            // 歌词面板：关闭且退场动画完成后彻底卸载，消除未看歌词时的 60Hz 订阅与排版开销；
                            // 展开期间淡入直接并入 BlendMode.Plus 单一离屏层，无深色闪帧。
                            val shouldMountLyrics by remember {
                                androidx.compose.runtime.derivedStateOf { showLyrics || lyricsAlphaState.value > 0.001f }
                            }
                            if (shouldMountLyrics) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height((maxHeight - lyricsModeSize - 4.dp).coerceAtLeast(0.dp))
                                        .graphicsLayer {
                                            translationY = if (lyricsAlphaState.value <= 0.001f) 10000f else lyricsOffsetState.value.toPx()
                                        },
                                ) {
                                    val positionState = viewModel.currentPositionMs.collectAsStateWithLifecycle()
                                    val lyricSettings by viewModel.lyricSettingsFlow.collectAsStateWithLifecycle(
                                        initialValue = LyricSettings(),
                                    )
                                    LyricsSurface(
                                        lyrics = uiState.lyrics,
                                        isLoading = uiState.lyricsLoading,
                                        positionState = positionState,
                                        settings = lyricSettings,
                                        onSeekTo = { viewModel.seekTo(it) },
                                        isPlaying = uiState.isPlaying,
                                        isVisible = isOpen && showLyrics,
                                        bottomPadding = 40.dp,
                                        entryAlphaProvider = { lyricsAlphaState.value },
                                        onControlsVisibilityChange = { visible ->
                                            if (showLyrics) controlsVisible = visible
                                        },
                                        songTitle = uiState.currentTitle,
                                        songArtist = uiState.currentArtist,
                                        coverUrl = uiState.currentAlbumUrl,
                                        albumPalette = albumPalette,
                                        barBackdrop = playerBgBackdrop,
                                        onOpenLyricPoster = onOpenLyricPoster,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }

                            val coverShape = remember(showLyrics) {
                                ContinuousRoundedRectangle(if (showLyrics) 9.dp else 14.dp)
                            }
                            val targetShadowAlpha = if (!showLyrics && uiState.isPlaying) 0.42f else 0.14f
                            val targetVisualScale = if (!showLyrics && !uiState.isPlaying) 0.84f else 1f
                            val portraitArtworkCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
                            fun publishPortraitArtworkBounds(coords: LayoutCoordinates?) {
                                val root = playerRootCoordsRef[0] ?: return
                                if (!root.isAttached) return
                                // 沉浸封面态直接上报顶屏全宽目标区域，让缩回/展开小播放器直飞与全宽封面无缝衔接
                                if (isImmersiveCoverActive) {
                                    val rw = root.size.width.toFloat()
                                    val rh = root.size.height.toFloat()
                                    if (rw > 0.5f && rh > 0.5f) {
                                        onArtworkBoundsChanged?.invoke(
                                            Rect(left = 0f, top = 0f, right = rw, bottom = rh * 0.66f),
                                        )
                                    }
                                    return
                                }
                                if (coords == null || !coords.isAttached) return
                                val topLeft = root.localPositionOf(coords, Offset.Zero)
                                val rawW = coords.size.width.toFloat()
                                val rawH = coords.size.height.toFloat()
                                if (rawW <= 0.5f || rawH <= 0.5f) return
                                val scaledW = rawW * targetVisualScale
                                val scaledH = rawH * targetVisualScale
                                val insetX = (rawW - scaledW) / 2f
                                val insetY = (rawH - scaledH) / 2f
                                onArtworkBoundsChanged?.invoke(
                                    Rect(
                                        left = topLeft.x + insetX,
                                        top = topLeft.y + insetY,
                                        right = topLeft.x + insetX + scaledW,
                                        bottom = topLeft.y + insetY + scaledH,
                                    ),
                                )
                            }
                            SideEffect { publishPortraitArtworkBounds(portraitArtworkCoordsRef[0]) }
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(dragOffsetX.value.toInt(), 0) }
                                    .offset { IntOffset(albumXState.value.roundToPx(), albumYState.value.roundToPx()) }
                                    .layout { measurable, _ ->
                                        val sizePx = albumSizeState.value.roundToPx().coerceAtLeast(1)
                                        val placeable = measurable.measure(Constraints.fixed(sizePx, sizePx))
                                        layout(sizePx, sizePx) { placeable.placeRelative(0, 0) }
                                    }
                                    .onGloballyPositioned { coords ->
                                        portraitArtworkCoordsRef[0] = coords
                                        publishPortraitArtworkBounds(coords)
                                    }
                                    .graphicsLayer {
                                        val s = playPauseScaleState.value
                                        scaleX = s
                                        scaleY = s
                                        val fullBleedCoverage = maxOf(
                                            fullBleedDynamicAlphaState.value,
                                            fullBleedStaticAlphaState.value,
                                        )
                                        val hideForFullBleed = if (showLyrics) 1f else (1f - fullBleedCoverage).coerceIn(0f, 1f)
                                        alpha = if (artworkHiddenProvider()) 0f else hideForFullBleed
                                    }
                                    .dropShadow(
                                        shape = coverShape,
                                        shadow = Shadow(
                                            radius = if (showLyrics) 8.dp else 28.dp,
                                            color = Color.Black.copy(alpha = targetShadowAlpha),
                                            offset = DpOffset(0.dp, if (showLyrics) 2.dp else 12.dp),
                                        ),
                                    )
                                    .clip(coverShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(0.5.dp, Color.White.copy(alpha = 0.16f), coverShape)
                                    .then(
                                        if (!showLyrics) {
                                            Modifier
                                                .pointerInput(hdCoverUrl) {
                                                    detectTapGestures(
                                                        onLongPress = {
                                                            if (hdCoverUrl.isNotBlank()) {
                                                                coverHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                viewerCoverUrl = hdCoverUrl
                                                            }
                                                        },
                                                    )
                                                }
                                                .then(unifiedGestures)
                                        } else {
                                            Modifier.combinedClickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = {
                                                    showLyrics = false
                                                    controlsVisible = true
                                                },
                                                onLongClick = {
                                                    if (hdCoverUrl.isNotBlank()) {
                                                        coverHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        viewerCoverUrl = hdCoverUrl
                                                    }
                                                },
                                            )
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                AnimatedContent(
                                    targetState = hdCoverUrl,
                                    contentAlignment = Alignment.Center,
                                    transitionSpec = {
                                        ((fadeIn(tween(200)) + scaleIn(SpringPresets.liquidSheet(), initialScale = 0.94f))
                                            .togetherWith(fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 1.03f)))
                                            .using(SizeTransform(clip = false))
                                    },
                                    label = "PlayerArtworkTrackCrossfade",
                                ) { coverUrl ->
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        SfIcon(
                                            symbol = SfSymbol.MusicNote,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.35f),
                                            size = if (showLyrics) 22.dp else 48.dp,
                                        )
                                        if (coverUrl.isNotBlank()) {
                                            // 强制锁死 800×800 缓存键：绝不因歌词模式小窗（60dp）下采样缓存后切回专辑页变糊
                                            val hdRequest = remember(coverUrl, context) {
                                                ImageRequest.Builder(context)
                                                    .data(coverUrl)
                                                    .size(800, 800)
                                                    .precision(Precision.INEXACT)
                                                    .memoryCacheKey("${coverUrl}_800")
                                                    .crossfade(false)
                                                    .build()
                                            }
                                            IanAsyncImage(
                                                model = hdRequest,
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop,
                                            )
                                        }
                                    }
                                }
                                // 仅 1:1 动态封面留在标准圆角大封面框内无缝循环，自动继承圆角裁切、缩放与 Shared Hero 边界
                                if (hasSquareDynamicCover && activeDynamicCover != null) {
                                    DynamicCoverVideoLayer(
                                        cover = activeDynamicCover,
                                        isPlaying = uiState.isPlaying,
                                        isVisible = hasSquareDynamicCover && isOpen,
                                        onPlaybackFailedWithReason = { reason ->
                                            val failedProvider = activeDynamicCover?.provider.orEmpty()
                                            viewModel.reportDynamicCoverPlaybackError(failedProvider, reason)
                                        },
                                        onPlaybackFailed = {
                                            dynamicCoverFirstFrame = false
                                            activeDynamicCover = null
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }

                            // 歌曲名 / 歌手名 / 喜欢 / 更多
                            PlayerTitleRow(
                                currentTitle = uiState.currentTitle,
                                currentArtist = uiState.currentArtist,
                                isFavorite = uiState.isFavorite,
                                onToggleFavorite = { viewModel.toggleFavorite() },
                                onOptionsClick = onOptionsClick,
                                onArtistClick = onArtistClick,
                                backdrop = playerBgBackdrop,
                                accentColor = albumPalette?.themeColor,
                                modifier = Modifier
                                    .offset { IntOffset(titleXState.value.roundToPx(), titleYState.value.roundToPx()) }
                                    .width(maxWidth - if (showLyrics) (lyricsModeSize + 14.dp) else 0.dp),
                            )
                        }
                    }

                    // 播放错误提示条（液态弹性进出）
                    val playbackError = uiState.playbackError
                    var lastPlaybackError by remember { mutableStateOf<String?>(null) }
                    if (playbackError != null) {
                        lastPlaybackError = playbackError
                    }
                    AnimatedVisibility(
                        visible = playbackError != null,
                        enter = expandVertically(SpringPresets.liquidDroplet(), expandFrom = Alignment.Top) +
                            fadeIn(tween(180)),
                        exit = shrinkVertically(SpringPresets.liquidDroplet(), shrinkTowards = Alignment.Top) +
                            fadeOut(tween(140)),
                    ) {
                        val activeError = playbackError ?: lastPlaybackError
                        if (activeError != null) {
                            CompactPlaybackErrorBanner(
                                errorMsg = activeError,
                                onDismiss = { viewModel.clearError() },
                                backdrop = playerBgBackdrop,
                                accentColor = albumPalette?.themeColor,
                            )
                        }
                    }

                    // 控制区（歌词模式下自动淡出，点击屏幕恢复）
                    AnimatedVisibility(
                        visible = controlsVisible,
                        enter = fadeIn(tween(340)) + expandVertically(tween(340), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(300)) + shrinkVertically(tween(300), shrinkTowards = Alignment.Top),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 18.dp),
                        ) {
                            Spacer(Modifier.height(10.dp))
                            val progressPositionState = viewModel.currentPositionMs.collectAsStateWithLifecycle()
                            ProgressSection(
                                uiState = uiState,
                                positionState = progressPositionState,
                                onSeek = { viewModel.seekTo(it) },
                            )

                            Spacer(Modifier.height(20.dp))

                            PlayerControls(
                                uiState = uiState,
                                onPlayPause = { viewModel.playOrPause() },
                                onSkipNext = { viewModel.skipToNext() },
                                onSkipPrevious = { viewModel.skipToPrevious() },
                                onToggleShuffle = { viewModel.toggleShuffleMode() },
                                onToggleRepeat = { viewModel.toggleRepeatMode() },
                            )

                            Spacer(Modifier.height(22.dp))

                            // 应用内独立音量轨（不修改系统媒体音量）
                            val appVolume by viewModel.appVolumeFlow.collectAsStateWithLifecycle()
                            PlayerVolumeRow(
                                volume = appVolume,
                                onVolumeChange = { viewModel.setAppVolume(it, persist = false) },
                                onVolumeChangeFinished = { viewModel.setAppVolume(it, persist = true) },
                            )

                            Spacer(Modifier.height(18.dp))

                            PlayerBottomToolbar(
                                showLyrics = showLyrics,
                                onToggleLyrics = { showLyrics = !showLyrics },
                                onShowQueue = onShowQueue,
                                onCommentsClick = onCommentsClick,
                                onSleepTimerClick = onSleepTimerClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            }
            }
        }
        }

        // ── 手机横屏统一沉浸舞台 / 平板全屏动效歌词舞台（彻底消除重复横屏层，平滑弹簧缩放进出）──
        AnimatedVisibility(
            visible = fullscreenLyricsActive,
            enter = fadeIn(tween(240)) + scaleIn(SpringPresets.liquidSheet(), initialScale = if (useCompactLandscape) 0.98f else 0.94f),
            exit = fadeOut(tween(180)) + scaleOut(SpringPresets.liquidSheet(), targetScale = if (useCompactLandscape) 0.98f else 0.95f),
            modifier = Modifier.fillMaxSize(),
        ) {
            val stagePositionState = viewModel.currentPositionMs.collectAsStateWithLifecycle()
            val stageLyricSettings by viewModel.lyricSettingsFlow.collectAsStateWithLifecycle(
                initialValue = LyricSettings(),
            )
            val stageShowTranslation by viewModel.showTranslationFlow.collectAsStateWithLifecycle(initialValue = true)
            val stageShowPhonetic by viewModel.showPhoneticFlow.collectAsStateWithLifecycle(initialValue = true)
            val stageAppVolume by viewModel.appVolumeFlow.collectAsStateWithLifecycle()
            val stageRadioMode by viewModel.radioModeFlow.collectAsStateWithLifecycle()
            val stageSleepTimerActive by viewModel.sleepTimerActiveFlow.collectAsStateWithLifecycle()
            val stageFloatingLyrics by viewModel.floatingLyricsSettingsFlow.collectAsStateWithLifecycle(
                initialValue = FloatingLyricsSettings(),
            )
            val stageOverlayToast = stringResource(R.string.floating_lyrics_permission_toast)
            val stageScope = rememberCoroutineScope()
            val requestedDrawer = remember(initialTabletPanel) {
                when (initialTabletPanel) {
                    PlayerTabletRightPanel.COMMENTS -> FullscreenSideDrawer.COMMENTS
                    PlayerTabletRightPanel.QUEUE -> FullscreenSideDrawer.QUEUE
                    else -> FullscreenSideDrawer.NONE
                }
            }
            // 全屏/横屏歌词舞台背景与常规播放页完全独立，互不覆盖
            FullscreenLyricsStage(
                uiState = uiState,
                positionState = stagePositionState,
                lyricSettings = stageLyricSettings,
                albumPalette = albumPalette,
                isCompactLandscape = useCompactLandscape,
                isVisible = isOpen && fullscreenLyricsActive,
                shaderStyle = savedFullscreenShader,
                onShaderStyleChange = { nextShader ->
                    stageScope.launch {
                        viewModel.appPreferences.saveFullscreenShaderStyle(nextShader.key)
                    }
                },
                layoutMode = fullscreenLayoutMode,
                onLayoutModeChange = { nextLayout ->
                    stageScope.launch {
                        viewModel.appPreferences.saveFullscreenLayoutMode(nextLayout.key)
                    }
                },
                fullscreenFontScale = fullscreenFontScale,
                onFullscreenFontScaleChange = { scale ->
                    stageScope.launch {
                        viewModel.appPreferences.saveFullscreenFontScale(scale)
                    }
                },
                useDiscCover = fullscreenDiscCover,
                onUseDiscCoverChange = { useDisc ->
                    stageScope.launch {
                        viewModel.appPreferences.saveFullscreenDiscCover(useDisc)
                    }
                },
                useSerifFont = opticalUseSerif,
                onUseSerifFontChange = { useSerif ->
                    stageScope.launch {
                        viewModel.appPreferences.saveOpticalLyricsSerif(useSerif)
                    }
                },
                showCompanionCover = opticalShowCompanionCover,
                onShowCompanionCoverChange = { showCover ->
                    stageScope.launch {
                        viewModel.appPreferences.saveOpticalLyricsCompanionCover(showCover)
                    }
                },
                flowSpeed = bgDriftSpeed,
                colorIntensity = bgColorIntensity,
                showTranslation = stageShowTranslation,
                onToggleTranslation = {
                    stageScope.launch { viewModel.appPreferences.saveShowTranslation(!stageShowTranslation) }
                },
                showPhonetic = stageShowPhonetic,
                onTogglePhonetic = {
                    stageScope.launch { viewModel.appPreferences.saveShowPhonetic(!stageShowPhonetic) }
                },
                onPlayPause = { viewModel.playOrPause() },
                onSkipPrevious = { viewModel.skipToPrevious() },
                onSkipNext = { viewModel.skipToNext() },
                onSeekTo = { viewModel.seekTo(it) },
                onToggleFavorite = { viewModel.toggleFavorite() },
                onToggleRepeat = { viewModel.toggleRepeatMode() },
                onToggleShuffle = { viewModel.toggleShuffleMode() },
                onOpenLyricPoster = onOpenLyricPoster,
                onExitFullscreen = { isFullscreenLyricsOpen = false },
                isUnifiedPhoneLandscape = useCompactLandscape,
                onCollapsePlayer = onCollapse,
                pullDownGestures = unifiedGestures,
                backgroundAlphaProvider = if (useCompactLandscape) backgroundAlphaProvider else ({ 1f }),
                foregroundAlphaProvider = if (useCompactLandscape) foregroundAlphaProvider else ({ 1f }),
                appVolume = stageAppVolume,
                onAppVolumeChange = { vol, persist -> viewModel.setAppVolume(vol, persist = persist) },
                onSetPlaybackSpeed = { speed -> viewModel.setPlaybackSpeed(speed) },
                onStepAbLoop = { viewModel.stepAbLoop() },
                sleepTimerActive = stageSleepTimerActive,
                onSleepTimerClick = onSleepTimerClick,
                floatingLyricsEnabled = stageFloatingLyrics.enabled,
                onToggleFloatingLyrics = { targetEnabled ->
                    if (targetEnabled && !FloatingLyricsPermission.hasOverlayPermission(context)) {
                        stageScope.launch {
                            viewModel.appPreferences.saveFloatingLyricsSettings(
                                stageFloatingLyrics.copy(enabled = true, locked = false),
                            )
                        }
                        AppToastManager.show(stageOverlayToast)
                        FloatingLyricsPermission.openOverlayPermissionSettings(context)
                    } else {
                        stageScope.launch {
                            viewModel.appPreferences.saveFloatingLyricsSettings(
                                stageFloatingLyrics.copy(
                                    enabled = targetEnabled,
                                    locked = if (!targetEnabled) false else stageFloatingLyrics.locked,
                                ),
                            )
                        }
                    }
                },
                onOpenOptions = onOptionsClick,
                initialSideDrawer = requestedDrawer,
                sideDrawerRequestKey = if (useCompactLandscape) tabletPanelRequestKey else 0,
                commentsDrawerContent = { drawerBackdrop, closeDrawer ->
                    val effectiveCommentMid = uiState.effectiveOnlineSongmid.ifBlank { uiState.currentSongmid }
                    if (effectiveCommentMid.isNotEmpty() && !effectiveCommentMid.startsWith("local_")) {
                        val commentViewModel: CommentViewModel = hiltViewModel()
                        TabletPlayerCommentsPanel(
                            songmid = effectiveCommentMid,
                            songTitle = uiState.currentTitle,
                            viewModel = commentViewModel,
                            onClosePanel = closeDrawer,
                            currentUserNickname = currentUserNickname,
                            currentUserAvatarUrl = currentUserAvatarUrl,
                            onLoginClick = onLoginClick,
                            onSeekToMoment = { posMs ->
                                viewModel.seekTo(posMs)
                                closeDrawer()
                            },
                            bottomPadding = 6.dp,
                            compactHeader = useCompactLandscape,
                            showCloseButton = false,
                            headerBackdrop = drawerBackdrop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SfIcon(
                                    systemName = "bubble.left.and.bubble.right",
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.45f),
                                    size = 34.dp,
                                )
                                Text(
                                    text = stringResource(R.string.comments_empty),
                                    style = IosTypography.subheadline,
                                    color = Color.White.copy(alpha = 0.68f),
                                )
                            }
                        }
                    }
                },
                queueDrawerContent = { drawerBackdrop, closeDrawer ->
                    TabletPlayerQueuePanel(
                        queue = uiState.playlist,
                        currentIndex = uiState.currentIndex,
                        radioMode = stageRadioMode,
                        isRadioLoading = uiState.isRadioPrefetching,
                        onToggleRadioMode = { viewModel.toggleRadioMode() },
                        onPlayIndex = { index -> viewModel.playFromPlaylist(index) },
                        onMoveIndex = { from, to -> viewModel.moveInPlaylist(from, to) },
                        onRemoveIndex = { index -> viewModel.removeFromPlaylist(index) },
                        onClosePanel = closeDrawer,
                        bottomPadding = 6.dp,
                        compactHeader = useCompactLandscape,
                        showCloseButton = false,
                        backdrop = drawerBackdrop,
                        accentColor = albumPalette?.themeColor,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                playerRootCoordsProvider = if (useCompactLandscape) ({ playerRootCoordsRef[0] }) else null,
                onArtworkBoundsChanged = if (useCompactLandscape) onArtworkBoundsChanged else null,
                artworkHiddenProvider = if (useCompactLandscape) artworkHiddenProvider else ({ false }),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    val activeViewerUrl = viewerCoverUrl
    if (!activeViewerUrl.isNullOrBlank()) {
        FullscreenMediaViewerDialog(
            imageUrl = activeViewerUrl,
            title = uiState.currentTitle,
            onDismiss = { viewerCoverUrl = null },
        )
    }
}

@Composable
private fun CompactPlaybackErrorBanner(
    errorMsg: String,
    onDismiss: () -> Unit,
    backdrop: Backdrop? = null,
    accentColor: Color? = null,
) {
    val resolvedBackdrop = rememberPlayerGlassBackdrop(backdrop)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(ContinuousRoundedRectangle(12.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = errorMsg,
            style = IosTypography.caption1,
            color = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(8.dp))
        ProvidePlayerDarkGlassTheme(accentColor = accentColor) {
            GlassSurface(
                backdrop = resolvedBackdrop,
                style = GlassSurfaceStyle.Navigation,
                emphasis = GlassEmphasis.Regular,
                shape = Capsule(),
                onClick = onDismiss,
                nativeNavigationFlex = true,
            ) {
                Text(
                    text = stringResource(R.string.player_close),
                    style = IosTypography.caption1,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/**
 * 平板 / 折叠屏 / 紧凑横屏全屏播放双栏布局（仿 MeiloX `AppleMusicTabletLayout`）：
 * - 左侧固定黄金比例播控面板（封面支持 Shared Hero 直飞 + 长按高清查看 + 播放状态呼吸微缩；横屏超矮高度自动隐去音量条）；
 * - 右侧支持「逐字歌词」与「待播清单」无缝切换；收起右侧面板时左栏借助 `offset` 动画平滑移至屏幕正中。
 */
@Composable
private fun TabletFullScreenPlayerContent(
    viewModel: MusicPlayerViewModel,
    uiState: PlaybackUiState,
    isOpen: Boolean,
    useCompactLandscape: Boolean,
    rightPanel: PlayerTabletRightPanel,
    onRightPanelChange: (PlayerTabletRightPanel) -> Unit,
    onEnterFullscreenLyrics: () -> Unit = {},
    onOptionsClick: () -> Unit,
    onCommentsClick: () -> Unit,
    // 平板底栏只留歌词/评论/队列（定时关闭在「更多」抽屉）；
    // 手机横屏底栏仍保留定时关闭，所以这里照常使用。
    onSleepTimerClick: () -> Unit,
    onOpenLyricPoster: (List<LyricPosterLine>) -> Unit = {},
    playerBgBackdrop: Backdrop? = null,
    accentColor: Color? = null,
    onArtistClick: () -> Unit,
    unifiedGestures: Modifier,
    dragOffsetXProvider: () -> Float,
    playerRootCoordsProvider: () -> LayoutCoordinates?,
    onArtworkBoundsChanged: ((Rect) -> Unit)?,
    artworkHiddenProvider: () -> Boolean,
    dynamicCover: ResolvedDynamicCover? = null,
    onDynamicCoverFailed: () -> Unit = {},
    onDynamicCoverFailedWithReason: (String) -> Unit = {},
    onLongPressCover: (String) -> Unit,
    currentUserNickname: String = "",
    currentUserAvatarUrl: String = "",
    onLoginClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val coverHaptics = LocalHapticFeedback.current
    val coverShape = remember { ContinuousRoundedRectangle(14.dp) }
    val expandedHdCoverUrl = remember(uiState.currentAlbumUrl) {
        if (uiState.currentAlbumUrl.isNotBlank()) {
            QqCoverUrlUtils.upgradeCoverUrl(uiState.currentAlbumUrl, 800)
        } else ""
    }
    // 平板：封面必须与下方标题/进度/播控/音量视觉同宽，暂停时不再做 0.9 呼吸缩放
    // （否则封面会明显比下方控件窄一圈）；手机横屏保留原有呼吸反馈。
    val playPauseScaleState = animateFloatAsState(
        targetValue = if (!uiState.isPlaying && useCompactLandscape) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 360f),
        label = "TabletPlayPauseScale",
    )
    // 右上角圆钮（参考图）：歌词翻译 + 评论 + 定时关闭。
    // 之前这三个散在左栏底栏（SpaceEvenly），现在底栏只留歌词/队列靠右，其余上移。
    val showTranslation by viewModel.showTranslationFlow.collectAsStateWithLifecycle(initialValue = true)
    val showPhonetic by viewModel.showPhoneticFlow.collectAsStateWithLifecycle(initialValue = true)
    val hasPhoneticLyrics = remember(uiState.lyrics) {
        uiState.lyrics.any { line ->
            !line.roma.isNullOrBlank() || line.chars.orEmpty().any { !it.phonetic.isNullOrBlank() }
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val appPreferences = viewModel.appPreferences
    // 旋转进入紧凑横屏（< 480dp 高）时，评论栏改走弹窗入口，自动回落到歌词面板防止无出口空面板
    LaunchedEffect(useCompactLandscape, rightPanel) {
        if (useCompactLandscape && rightPanel == PlayerTabletRightPanel.COMMENTS) {
            onRightPanelChange(PlayerTabletRightPanel.LYRICS)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .detectTwoFingerPinchStageGesture(
                enabled = isOpen && !useCompactLandscape,
                isCurrentlyFullscreen = false,
                onStageChange = { shouldBeFullscreen ->
                    if (shouldBeFullscreen) {
                        coverHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onEnterFullscreenLyrics()
                    }
                },
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        // 顶部下拉关闭抓柄（平板额外在右上角放歌词翻译圆钮；手机横屏保持原样）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp)
                .then(unifiedGestures),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(5.dp)
                    .clip(Capsule())
                    .background(Color.White.copy(alpha = 0.42f)),
            )

            // 平板右上角：歌词翻译与注音（有粤语/日韩音译时自动浮现）圆钮。
            if (!useCompactLandscape) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = TabletPlayerEdgeInset),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasPhoneticLyrics) {
                        PlayerFooterAction(
                            systemName = "character.phonetic",
                            contentDescription = stringResource(R.string.lyrics_show_phonetic),
                            active = showPhonetic,
                            onClick = {
                                coroutineScope.launch {
                                    appPreferences.saveShowPhonetic(!showPhonetic)
                                }
                            },
                        )
                    }
                    PlayerFooterAction(
                        systemName = "translate",
                        contentDescription = stringResource(R.string.player_enable_translation),
                        active = showTranslation,
                        onClick = {
                            coroutineScope.launch {
                                appPreferences.saveShowTranslation(!showTranslation)
                            }
                        },
                    )
                    PlayerFooterAction(
                        systemName = "arrow.up.left.and.arrow.down.right",
                        contentDescription = stringResource(R.string.player_fullscreen_lyrics),
                        active = false,
                        iconSize = 18.dp,
                        onClick = onEnterFullscreenLyrics,
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            // 平板按 MeiloX 实测屏宽比例（1280dp 宽：左栏左缘 10.5%、歌词区右缘留 9.3%、
            // 左栏与歌词区间距 8.75%），全部用**整屏宽**比例表达，任意分辨率 / 宽高比都成立；
            // 手机横屏保持 24dp 内边距不变。
            val outerWidth = maxWidth
            val startInset = if (useCompactLandscape) 20.dp else (outerWidth * 0.09f).coerceIn(28.dp, 150.dp)
            val endInset = if (useCompactLandscape) 20.dp else (outerWidth * 0.085f).coerceIn(28.dp, 150.dp)
            val contentWidth = (outerWidth - startInset - endInset).coerceAtLeast(320.dp)
            BoxWithConstraints(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = startInset)
                    .width(contentWidth)
                    .fillMaxHeight()
                    .padding(bottom = if (useCompactLandscape) 8.dp else 20.dp),
            ) {
            val availableWidth = maxWidth
            val availableHeight = maxHeight
            val paneGap = if (useCompactLandscape) 20.dp else (outerWidth * 0.075f).coerceIn(28.dp, 128.dp)
            val showVolumeSlider = availableHeight >= 450.dp
            val chromeEstimatedHeight = (
                when {
                    useCompactLandscape -> 206.dp
                    showVolumeSlider -> 292.dp
                    else -> 232.dp
                }
            ) + if (uiState.playbackError != null) 46.dp else 0.dp
            val leftPaneWidth = if (useCompactLandscape) {
                (availableWidth * 0.44f).coerceIn(220.dp, 360.dp)
            } else {
                // 平板：左栏宽度 = 封面边长，保证 600dp 竖屏平板与 1280dp 横屏平板都能完整展示 5 枚播控且右栏留足 220dp
                val maxByHeight = availableHeight - chromeEstimatedHeight
                val maxByWidth = availableWidth - paneGap - 220.dp
                minOf(maxByHeight, maxByWidth).coerceIn(220.dp, 440.dp)
            }
            val rightPaneWidth = (availableWidth - leftPaneWidth - paneGap).coerceAtLeast(220.dp)
            val useCompactControls = useCompactLandscape || leftPaneWidth < 268.dp
            val panelOpen = rightPanel != PlayerTabletRightPanel.NONE
            val splitStartOffset = ((availableWidth - leftPaneWidth - paneGap - rightPaneWidth) / 2f).coerceAtLeast(0.dp)
            val centerOffset = ((availableWidth - leftPaneWidth) / 2f).coerceAtLeast(0.dp)
            val leftOffsetXState = animateDpAsState(
                targetValue = if (panelOpen) splitStartOffset else centerOffset,
                animationSpec = SpringPresets.liquidSheet(),
                label = "TabletPlayerLeftCenterOffset",
            )

            // 紧凑横屏允许封面优雅缩至 80dp 避免垂直裁剪；平板封面边长 = 左栏宽度，与下方控件严格同宽。
            val maxAlbumSize = if (useCompactLandscape) {
                minOf(leftPaneWidth, availableHeight - chromeEstimatedHeight).coerceIn(80.dp, 390.dp)
            } else {
                leftPaneWidth
            }

            val targetTabletVisualScale = if (!uiState.isPlaying && useCompactLandscape) 0.90f else 1f
            val tabletArtworkCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
            fun publishTabletArtworkBounds(coords: LayoutCoordinates?) {
                val root = playerRootCoordsProvider() ?: return
                if (coords == null || !coords.isAttached || !root.isAttached) return
                val topLeft = root.localPositionOf(coords, Offset.Zero)
                val rawW = coords.size.width.toFloat()
                val rawH = coords.size.height.toFloat()
                if (rawW <= 0.5f || rawH <= 0.5f) return
                val scaledW = rawW * targetTabletVisualScale
                val scaledH = rawH * targetTabletVisualScale
                val insetX = (rawW - scaledW) / 2f
                val insetY = (rawH - scaledH) / 2f
                onArtworkBoundsChanged?.invoke(
                    Rect(
                        left = topLeft.x + insetX,
                        top = topLeft.y + insetY,
                        right = topLeft.x + insetX + scaledW,
                        bottom = topLeft.y + insetY + scaledH,
                    ),
                )
            }
            SideEffect { publishTabletArtworkBounds(tabletArtworkCoordsRef[0]) }

            // ── 左侧：唱片封面 + 播控 + 进度 + 音量（+ 手机横屏的底部操作栏）──
            Column(
                modifier = Modifier
                    .offset { IntOffset(leftOffsetXState.value.roundToPx(), 0) }
                    .width(leftPaneWidth)
                    .fillMaxHeight(),
                // 平板：封面与标题/进度/播控左对齐（且封面宽度 = 左栏宽度，天然同宽）；
                // 手机横屏：保持居中不变。
                horizontalAlignment = if (useCompactLandscape) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(dragOffsetXProvider().toInt(), 0) }
                        .size(maxAlbumSize)
                        .onGloballyPositioned { coords ->
                            tabletArtworkCoordsRef[0] = coords
                            publishTabletArtworkBounds(coords)
                        }
                        .graphicsLayer {
                            val s = playPauseScaleState.value
                            scaleX = s
                            scaleY = s
                            alpha = if (artworkHiddenProvider()) 0f else 1f
                        }
                        .dropShadow(
                            shape = coverShape,
                            shadow = Shadow(
                                radius = 28.dp,
                                color = Color.Black.copy(alpha = if (uiState.isPlaying) 0.40f else 0.16f),
                                offset = DpOffset(0.dp, 12.dp),
                            ),
                        )
                        .clip(coverShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.16f), coverShape)
                        .pointerInput(expandedHdCoverUrl) {
                            detectTapGestures(
                                onLongPress = {
                                    if (expandedHdCoverUrl.isNotBlank()) {
                                        coverHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onLongPressCover(expandedHdCoverUrl)
                                    }
                                },
                            )
                        }
                        .then(unifiedGestures),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = expandedHdCoverUrl,
                        contentAlignment = Alignment.Center,
                        transitionSpec = {
                            ((fadeIn(tween(200)) + scaleIn(SpringPresets.liquidSheet(), initialScale = 0.94f))
                                .togetherWith(fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 1.03f)))
                                .using(SizeTransform(clip = false))
                        },
                        label = "TabletArtworkTrackCrossfade",
                    ) { coverUrl ->
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            SfIcon(
                                symbol = SfSymbol.MusicNote,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.35f),
                                size = 44.dp,
                            )
                            if (coverUrl.isNotBlank()) {
                                val hdRequest = remember(coverUrl, context) {
                                    ImageRequest.Builder(context)
                                        .data(coverUrl)
                                        .size(800, 800)
                                        .precision(Precision.INEXACT)
                                        .memoryCacheKey("${coverUrl}_800")
                                        .crossfade(false)
                                        .build()
                                }
                                IanAsyncImage(
                                    model = hdRequest,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                    }
                    if (isOpen && dynamicCover != null) {
                        DynamicCoverVideoLayer(
                            cover = dynamicCover,
                            isPlaying = uiState.isPlaying,
                            isVisible = isOpen,
                            onPlaybackFailedWithReason = onDynamicCoverFailedWithReason,
                            onPlaybackFailed = onDynamicCoverFailed,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Spacer(Modifier.height(if (useCompactLandscape) 12.dp else 18.dp))

                PlayerTitleRow(
                    currentTitle = uiState.currentTitle,
                    currentArtist = uiState.currentArtist,
                    isFavorite = uiState.isFavorite,
                    onToggleFavorite = { viewModel.toggleFavorite() },
                    onOptionsClick = onOptionsClick,
                    onArtistClick = onArtistClick,
                    backdrop = playerBgBackdrop,
                    accentColor = accentColor,
                    modifier = Modifier.fillMaxWidth(),
                )

                uiState.playbackError?.let { errorMsg ->
                    CompactPlaybackErrorBanner(
                        errorMsg = errorMsg,
                        onDismiss = { viewModel.clearError() },
                        backdrop = playerBgBackdrop,
                        accentColor = accentColor,
                    )
                }

                Spacer(Modifier.height(if (useCompactLandscape) 10.dp else 14.dp))

                val progressPositionState = viewModel.currentPositionMs.collectAsStateWithLifecycle()
                ProgressSection(
                    uiState = uiState,
                    positionState = progressPositionState,
                    onSeek = { viewModel.seekTo(it) },
                )

                Spacer(Modifier.height(if (useCompactLandscape) 8.dp else 16.dp))

                PlayerControls(
                    uiState = uiState,
                    onPlayPause = { viewModel.playOrPause() },
                    onSkipNext = { viewModel.skipToNext() },
                    onSkipPrevious = { viewModel.skipToPrevious() },
                    onToggleShuffle = { viewModel.toggleShuffleMode() },
                    onToggleRepeat = { viewModel.toggleRepeatMode() },
                    compact = useCompactControls,
                )

                if (showVolumeSlider) {
                    Spacer(Modifier.height(16.dp))
                    val appVolume by viewModel.appVolumeFlow.collectAsStateWithLifecycle()
                    PlayerVolumeRow(
                        volume = appVolume,
                        onVolumeChange = { viewModel.setAppVolume(it, persist = false) },
                        onVolumeChangeFinished = { viewModel.setAppVolume(it, persist = true) },
                    )
                }

                Spacer(Modifier.height(if (useCompactLandscape) 8.dp else 14.dp))

                // 手机横屏：底部操作栏保持在左栏内（与改动前一致）。
                if (useCompactLandscape) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val lyricsActive = rightPanel == PlayerTabletRightPanel.LYRICS
                        val queueActive = rightPanel == PlayerTabletRightPanel.QUEUE
                        PlayerFooterAction(
                            systemName = if (lyricsActive) "quote.bubble.fill" else "quote.bubble",
                            contentDescription = stringResource(R.string.player_lyrics),
                            active = lyricsActive,
                            onClick = {
                                onRightPanelChange(
                                    if (lyricsActive) PlayerTabletRightPanel.NONE else PlayerTabletRightPanel.LYRICS,
                                )
                            },
                        )
                        PlayerFooterAction(
                            systemName = "bubble.left",
                            contentDescription = stringResource(R.string.comments_title),
                            active = false,
                            onClick = onCommentsClick,
                        )
                        PlayerFooterAction(
                            systemName = "moon.zzz",
                            contentDescription = stringResource(R.string.player_sleep_timer),
                            active = false,
                            onClick = onSleepTimerClick,
                        )
                        PlayerFooterAction(
                            systemName = "list.bullet",
                            contentDescription = stringResource(R.string.tablet_player_queue),
                            active = queueActive,
                            onClick = {
                                onRightPanelChange(
                                    if (queueActive) PlayerTabletRightPanel.NONE else PlayerTabletRightPanel.QUEUE,
                                )
                            },
                        )
                    }
                }
            }

            // ── 右侧：逐字歌词 / 实时待播清单 ──
            androidx.compose.animation.AnimatedVisibility(
                visible = panelOpen,
                enter = fadeIn(tween(240)) + slideInHorizontally(SpringPresets.liquidSheet()) { it / 6 },
                exit = fadeOut(tween(180)) + slideOutHorizontally(SpringPresets.liquidSheet()) { it / 6 },
                modifier = Modifier
                    .offset { IntOffset((splitStartOffset + leftPaneWidth + paneGap).roundToPx(), 0) }
                    .width(rightPaneWidth)
                    .fillMaxHeight(),
            ) {
                AnimatedContent(
                    targetState = rightPanel,
                    transitionSpec = {
                        fadeIn(tween(200)).togetherWith(fadeOut(tween(150)))
                    },
                    label = "TabletRightPanelSwitch",
                ) { panel ->
                    when (panel) {
                        PlayerTabletRightPanel.LYRICS -> {
                            val positionState = viewModel.currentPositionMs.collectAsStateWithLifecycle()
                            val albumPalette by viewModel.albumPaletteFlow.collectAsStateWithLifecycle()
                            val lyricSettings by viewModel.lyricSettingsFlow.collectAsStateWithLifecycle(
                                initialValue = LyricSettings(),
                            )
                            LyricsSurface(
                                lyrics = uiState.lyrics,
                                isLoading = uiState.lyricsLoading,
                                positionState = positionState,
                                settings = lyricSettings,
                                onSeekTo = { viewModel.seekTo(it) },
                                isPlaying = uiState.isPlaying,
                                isVisible = isOpen && rightPanel == PlayerTabletRightPanel.LYRICS,
                                bottomPadding = if (useCompactLandscape) 32.dp else 72.dp,
                                songTitle = uiState.currentTitle,
                                songArtist = uiState.currentArtist,
                                coverUrl = uiState.currentAlbumUrl,
                                albumPalette = albumPalette,
                                barBackdrop = playerBgBackdrop,
                                onOpenLyricPoster = onOpenLyricPoster,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        PlayerTabletRightPanel.COMMENTS -> {
                            val effectiveCommentMid = uiState.effectiveOnlineSongmid.ifBlank { uiState.currentSongmid }
                            val panelBottomClearance = if (useCompactLandscape) 8.dp else 68.dp
                            if (effectiveCommentMid.isNotEmpty() && !effectiveCommentMid.startsWith("local_")) {
                                val commentViewModel: CommentViewModel = hiltViewModel()
                                TabletPlayerCommentsPanel(
                                    songmid = effectiveCommentMid,
                                    songTitle = uiState.currentTitle,
                                    viewModel = commentViewModel,
                                    onClosePanel = { onRightPanelChange(PlayerTabletRightPanel.NONE) },
                                    currentUserNickname = currentUserNickname,
                                    currentUserAvatarUrl = currentUserAvatarUrl,
                                    onLoginClick = onLoginClick,
                                    onSeekToMoment = { posMs -> viewModel.seekTo(posMs) },
                                    bottomPadding = panelBottomClearance,
                                    headerBackdrop = playerBgBackdrop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(bottom = panelBottomClearance),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        SfIcon(
                                            systemName = "bubble.left.and.bubble.right",
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.45f),
                                            size = 38.dp,
                                        )
                                        Text(
                                            text = stringResource(R.string.comments_empty),
                                            style = IosTypography.subheadline,
                                            color = Color.White.copy(alpha = 0.68f),
                                        )
                                    }
                                }
                            }
                        }

                        PlayerTabletRightPanel.QUEUE -> {
                            val tabletRadioMode by viewModel.radioModeFlow.collectAsStateWithLifecycle()
                            TabletPlayerQueuePanel(
                                queue = uiState.playlist,
                                currentIndex = uiState.currentIndex,
                                radioMode = tabletRadioMode,
                                isRadioLoading = uiState.isRadioPrefetching,
                                onToggleRadioMode = { viewModel.toggleRadioMode() },
                                onPlayIndex = { index -> viewModel.playFromPlaylist(index) },
                                onMoveIndex = { from, to -> viewModel.moveInPlaylist(from, to) },
                                onRemoveIndex = { index -> viewModel.removeFromPlaylist(index) },
                                onClosePanel = { onRightPanelChange(PlayerTabletRightPanel.NONE) },
                                bottomPadding = if (useCompactLandscape) 8.dp else 68.dp,
                                backdrop = playerBgBackdrop,
                                accentColor = accentColor,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        PlayerTabletRightPanel.NONE -> Unit
                    }
                }
            }

            }

            // ── 平板屏幕右下角：歌词 / 评论 / 队列 ──
            // 挂在外层（整屏宽）BoxWithConstraints 而不是内容容器里，右缘 padding 与右上角
            // 翻译圆钮共用 [TabletPlayerEdgeInset]，两者因此落在同一条 x 轴上。
            if (!useCompactLandscape) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = TabletPlayerEdgeInset, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val lyricsActive = rightPanel == PlayerTabletRightPanel.LYRICS
                    val commentsActive = rightPanel == PlayerTabletRightPanel.COMMENTS
                    val queueActive = rightPanel == PlayerTabletRightPanel.QUEUE
                    PlayerFooterAction(
                        systemName = if (lyricsActive) "quote.bubble.fill" else "quote.bubble",
                        contentDescription = stringResource(R.string.player_lyrics),
                        active = lyricsActive,
                        onClick = {
                            onRightPanelChange(
                                if (lyricsActive) PlayerTabletRightPanel.NONE else PlayerTabletRightPanel.LYRICS,
                            )
                        },
                    )
                    PlayerFooterAction(
                        systemName = if (commentsActive) "bubble.left.fill" else "bubble.left",
                        contentDescription = stringResource(R.string.comments_title),
                        active = commentsActive,
                        onClick = {
                            onRightPanelChange(
                                if (commentsActive) PlayerTabletRightPanel.NONE else PlayerTabletRightPanel.COMMENTS,
                            )
                        },
                    )
                    PlayerFooterAction(
                        systemName = "list.bullet",
                        contentDescription = stringResource(R.string.tablet_player_queue),
                        active = queueActive,
                        onClick = {
                            onRightPanelChange(
                                if (queueActive) PlayerTabletRightPanel.NONE else PlayerTabletRightPanel.QUEUE,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TabletPlayerQueuePanel(
    queue: List<PlaylistItem>,
    currentIndex: Int,
    radioMode: Boolean,
    isRadioLoading: Boolean,
    onToggleRadioMode: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onMoveIndex: (Int, Int) -> Unit,
    onRemoveIndex: (Int) -> Unit,
    onClosePanel: () -> Unit,
    bottomPadding: Dp = 0.dp,
    compactHeader: Boolean = false,
    showCloseButton: Boolean = true,
    backdrop: Backdrop? = null,
    accentColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val itemShape = remember { ContinuousRoundedRectangle(12.dp) }
    val coverShape = remember { ContinuousRoundedRectangle(8.dp) }
    val colors = LocalGlassColors.current
    val resolvedBackdrop = rememberPlayerGlassBackdrop(backdrop)
    val effectiveAccent = accentColor ?: colors.accent
    val stableKeys = remember(queue) {
        buildStableReorderKeys(queue, prefix = "tq_") { item ->
            item.songmid.ifBlank { "${item.title}_${item.artist}" }
        }
    }
    val keyIndexMap = remember(stableKeys) {
        stableKeys.withIndex().associate { it.value to it.index }
    }
    val dragState = rememberLazyColumnDragReorderState(
        listState = listState,
        indexOfKey = { key -> keyIndexMap[key] },
        onMove = onMoveIndex,
    )

    LaunchedEffect(currentIndex, queue.size) {
        if (!dragState.isDragging && currentIndex in queue.indices) {
            runCatching { listState.animateScrollToItem(currentIndex) }
        }
    }

    Column(modifier = modifier.padding(vertical = if (compactHeader) 2.dp else 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = if (compactHeader) 4.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.tablet_player_queue),
                    style = if (compactHeader) IosTypography.title3 else IosTypography.title2,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                if (queue.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.lib_song_count, queue.size),
                        style = IosTypography.caption1,
                        color = Color.White.copy(alpha = 0.62f),
                    )
                }
            }
            ProvidePlayerDarkGlassTheme(accentColor = effectiveAccent) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassSurface(
                        backdrop = resolvedBackdrop,
                        style = GlassSurfaceStyle.Navigation,
                        emphasis = if (radioMode) GlassEmphasis.Prominent else GlassEmphasis.Regular,
                        navigationSurfaceColor = if (radioMode) effectiveAccent else null,
                        shape = Capsule(),
                        onClick = onToggleRadioMode,
                        nativeNavigationFlex = true,
                        modifier = Modifier.height(34.dp),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            SfIcon(
                                systemName = "infinity",
                                contentDescription = stringResource(R.string.player_radio_mode),
                                tint = Color.White.copy(alpha = if (radioMode) 1f else 0.85f),
                                size = 15.dp,
                                weight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (showCloseButton) {
                        GlasmioIconButton(
                            onClick = onClosePanel,
                            backdrop = resolvedBackdrop,
                            style = GlassSurfaceStyle.Navigation,
                            size = 34.dp,
                            nativeNavigationFlex = true,
                        ) {
                            SfIcon(
                                systemName = "xmark",
                                contentDescription = stringResource(R.string.tablet_player_close_panel),
                                tint = Color.White.copy(alpha = 0.92f),
                                size = 13.dp,
                            )
                        }
                    }
                }
            }
        }

        if (queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SfIcon(
                        symbol = SfSymbol.MusicNoteList,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.45f),
                        size = 38.dp,
                    )
                    Text(
                        text = stringResource(R.string.tablet_player_not_playing),
                        style = IosTypography.subheadline,
                        color = Color.White.copy(alpha = 0.64f),
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .blockParentScrollWhileDragging(dragState),
                contentPadding = PaddingValues(bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    items = queue,
                    key = { index, _ -> stableKeys[index] },
                    contentType = { _, _ -> "tablet_queue_item" },
                ) { index, item ->
                    val rowKey = stableKeys[index]
                    val isCurrent = index == currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                placementSpec = if (dragState.isItemActive(rowKey)) null else SpringPresets.liquidSheet(),
                            )
                            .dragReorderItem(
                                state = dragState,
                                key = rowKey,
                                liftShape = itemShape,
                                liftedContainerColor = Color.White.copy(alpha = 0.22f),
                            )
                            .clip(itemShape)
                            .background(if (isCurrent) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable(role = Role.Button, onClick = { onPlayIndex(index) })
                            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(coverShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.14f), coverShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            SfIcon(
                                symbol = SfSymbol.MusicNote,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.40f),
                                size = 18.dp,
                            )
                            if (item.albumUrl.isNotBlank()) {
                                AsyncImage(
                                    model = item.albumUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = IosTypography.body,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.artist,
                                style = IosTypography.caption1,
                                color = Color.White.copy(alpha = 0.66f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = { onRemoveIndex(index) }),
                            contentAlignment = Alignment.Center,
                        ) {
                            SfIcon(
                                systemName = "minus.circle",
                                contentDescription = stringResource(R.string.player_queue_remove),
                                tint = Color.White.copy(alpha = 0.56f),
                                size = 16.dp,
                            )
                        }
                        DragReorderHandle(
                            state = dragState,
                            itemKey = rowKey,
                            tint = Color.White.copy(alpha = 0.56f),
                            iconSize = 15.dp,
                            touchSize = 44.dp,
                        )
                    }
                }
                item(key = "TabletAutoRadioFooter") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 16.dp)
                            .clip(itemShape)
                            .background(Color.White.copy(alpha = if (radioMode) 0.12f else 0.06f))
                            .clickable(role = Role.Switch, onClick = onToggleRadioMode)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (isRadioLoading) {
                            IanProgressIndicator(color = Color.White.copy(alpha = 0.85f), size = 16.dp)
                        } else {
                            SfIcon(
                                systemName = "infinity",
                                contentDescription = null,
                                tint = if (radioMode) colors.accent else Color.White.copy(alpha = 0.56f),
                                size = 15.dp,
                                weight = FontWeight.SemiBold,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    when {
                                        isRadioLoading -> R.string.player_queue_radio_loading
                                        radioMode -> R.string.player_queue_radio_footer_on
                                        else -> R.string.player_queue_radio_footer_off
                                    },
                                ),
                                style = IosTypography.subheadline,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = if (radioMode) 0.94f else 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    if (radioMode) R.string.player_queue_radio_footer_desc_on
                                    else R.string.player_queue_radio_footer_desc_off,
                                ),
                                style = IosTypography.caption1,
                                color = Color.White.copy(alpha = 0.56f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
