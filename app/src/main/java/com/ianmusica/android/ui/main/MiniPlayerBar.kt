package com.ianmusica.android.ui.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.ui.components.IanBottomBarHorizontalPadding
import com.ianmusica.android.ui.components.IanMiniPlayerArtworkCornerRadius
import com.ianmusica.android.ui.components.IanMiniPlayerHeight
import com.ianmusica.android.ui.components.IanMiniPlayerInlineHeight
import com.ianmusica.android.ui.components.IanMiniPlayerInlineHorizontalPadding
import com.ianmusica.android.ui.components.IanMiniPlayerInlineVerticalTravel
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.MiniPlayerChromeHint
import com.ianmusica.android.ui.components.MiniPlayerChromeMotion
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationScrollHint
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class MiniPlayerPagerSyncAction {
    NONE,
    SNAP,
    ANIMATE,
}

/**
 * 决策迷你播放器 HorizontalPager 与播放索引的同步策略：
 * - 非法索引或空队列：无操作；
 * - 队列变更、跨多首跳切（|delta| > 1）或同页残留半页偏移（|offset| > 0.001f）：
 *   立即无动画对齐到精确整页（scrollToPage(target, 0f)），防止封面/歌名卡在胶囊中间；
 * - 相邻单首切歌（|delta| == 1）：平滑滚页。
 */
internal fun resolveMiniPlayerPagerSyncAction(
    targetIndex: Int,
    playlistSize: Int,
    currentPage: Int,
    settledPage: Int,
    currentPageOffsetFraction: Float,
    playlistChanged: Boolean,
): MiniPlayerPagerSyncAction {
    if (playlistSize <= 0 || targetIndex !in 0 until playlistSize) {
        return MiniPlayerPagerSyncAction.NONE
    }
    val hasResidualOffset = abs(currentPageOffsetFraction) > 0.001f
    if (playlistChanged) {
        return if (currentPage != targetIndex || settledPage != targetIndex || hasResidualOffset) {
            MiniPlayerPagerSyncAction.SNAP
        } else {
            MiniPlayerPagerSyncAction.NONE
        }
    }
    if (currentPage == targetIndex && settledPage == targetIndex) {
        return if (hasResidualOffset) MiniPlayerPagerSyncAction.SNAP else MiniPlayerPagerSyncAction.NONE
    }
    return if (abs(currentPage - targetIndex) > 1) {
        MiniPlayerPagerSyncAction.SNAP
    } else {
        MiniPlayerPagerSyncAction.ANIMATE
    }
}

/**
 * 统一同步迷你播放器 [HorizontalPager] 与播放队列索引，避免：
 * 1. 快速切歌或胶囊宽度形变中断 `animateScrollToPage` 后残留非零 `currentPageOffsetFraction`（封面停在中间）；
 * 2. 程序化切歌或队列替换与 `settledPage` 回调互相打架。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SyncMiniPlayerPager(
    pagerState: PagerState,
    currentIndex: Int,
    currentSongmid: String,
    playlistSize: Int,
    onUserSelectPage: (Int) -> Unit,
) {
    val latestCurrentIndex by rememberUpdatedState(currentIndex)
    val latestPlaylistSize by rememberUpdatedState(playlistSize)
    val latestOnUserSelectPage by rememberUpdatedState(onUserSelectPage)
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var lastPlaylistSize by remember { mutableIntStateOf(playlistSize) }
    var userDragged by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState) {
        var wasScrolling = false
        snapshotFlow { pagerState.isScrollInProgress }.collect { inProgress ->
            if (inProgress) {
                if (!isProgrammaticScroll) {
                    userDragged = true
                }
                wasScrolling = true
            } else if (wasScrolling) {
                wasScrolling = false
                if (userDragged) {
                    userDragged = false
                    val settled = pagerState.settledPage
                    val target = latestCurrentIndex
                    if (settled != target && settled in 0 until latestPlaylistSize) {
                        latestOnUserSelectPage(settled)
                    } else if (
                        abs(pagerState.currentPageOffsetFraction) > 0.001f &&
                        target in 0 until latestPlaylistSize
                    ) {
                        isProgrammaticScroll = true
                        try {
                            pagerState.scrollToPage(target, 0f)
                        } finally {
                            isProgrammaticScroll = false
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(currentIndex, currentSongmid, playlistSize) {
        val playlistChanged = lastPlaylistSize != playlistSize
        lastPlaylistSize = playlistSize
        val action = resolveMiniPlayerPagerSyncAction(
            targetIndex = currentIndex,
            playlistSize = playlistSize,
            currentPage = pagerState.currentPage,
            settledPage = pagerState.settledPage,
            currentPageOffsetFraction = pagerState.currentPageOffsetFraction,
            playlistChanged = playlistChanged,
        )
        if (action == MiniPlayerPagerSyncAction.NONE) return@LaunchedEffect
        isProgrammaticScroll = true
        userDragged = false
        try {
            when (action) {
                MiniPlayerPagerSyncAction.SNAP -> pagerState.scrollToPage(currentIndex, 0f)
                MiniPlayerPagerSyncAction.ANIMATE -> {
                    pagerState.animateScrollToPage(currentIndex)
                    if (abs(pagerState.currentPageOffsetFraction) > 0.001f ||
                        pagerState.currentPage != currentIndex
                    ) {
                        pagerState.scrollToPage(currentIndex, 0f)
                    }
                }
                MiniPlayerPagerSyncAction.NONE -> Unit
            }
        } finally {
            isProgrammaticScroll = false
        }
    }

    // 兜底归零守卫：滚动静止后若因中断/宽幅变化残留半页偏移，立即对齐整页
    LaunchedEffect(pagerState.isScrollInProgress, currentIndex, playlistSize) {
        if (!pagerState.isScrollInProgress && !userDragged && currentIndex in 0 until playlistSize) {
            if (pagerState.currentPage != currentIndex ||
                abs(pagerState.currentPageOffsetFraction) > 0.001f
            ) {
                isProgrammaticScroll = true
                try {
                    pagerState.scrollToPage(currentIndex, 0f)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }
}

private fun Modifier.compactMiniPlayerHorizontalPadding(
    compactProgress: State<Float>,
): Modifier = layout { measurable, constraints ->
    val progress = compactProgress.value
    val horizontalPadding = (IanBottomBarHorizontalPadding +
        (IanMiniPlayerInlineHorizontalPadding - IanBottomBarHorizontalPadding) * progress).roundToPx()
    val totalPadding = horizontalPadding * 2
    val childConstraints = constraints.copy(
        minWidth = (constraints.minWidth - totalPadding).coerceAtLeast(0),
        maxWidth = (constraints.maxWidth - totalPadding).coerceAtLeast(0),
    )
    val placeable = measurable.measure(childConstraints)
    val width = (placeable.width + totalPadding)
        .coerceIn(constraints.minWidth, constraints.maxWidth)
    val height = placeable.height.coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(width, height) {
        placeable.placeRelative(horizontalPadding, 0)
    }
}

private fun Modifier.compactMiniPlayerHeight(compactProgress: State<Float>): Modifier =
    layout { measurable, constraints ->
        val progress = compactProgress.value
        val height = constraints.constrainHeight(
            (IanMiniPlayerHeight + (IanMiniPlayerInlineHeight - IanMiniPlayerHeight) * progress).roundToPx(),
        )
        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(placeable.width, height) { placeable.placeRelative(0, 0) }
    }

private fun Modifier.compactNextButtonWidth(
    compactProgress: State<Float>,
): Modifier = layout { measurable, constraints ->
    val visibility = 1f - compactProgress.value.coerceIn(0f, 1f)
    val width = (38.dp.toPx() * visibility).roundToInt()
        .coerceIn(constraints.minWidth, constraints.maxWidth)
    val placeable = measurable.measure(
        constraints.copy(minWidth = width, maxWidth = width),
    )
    layout(width, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

private fun Modifier.miniPlayerChromeHint(hint: MiniPlayerChromeHint?): Modifier =
    if (hint == null) this else glasmioNavigationScrollHint(hint.progress) {
        TransformOrigin(
            0.5f,
            if (size.height > 0f) hint.pivotFromTop().toPx() / size.height else 0.5f,
        )
    }

/**
 * 迷你播放器 —— 完整对齐 MeiloX `MiniPlayer.kt` + Glasmio 原生 `GlassSurface(Navigation)`。
 *
 * - 展开态（导航栏上方）：44dp 液态玻璃胶囊，左右 20dp 边距，28dp 连续圆角封面 + 切歌滑动 + 播放/暂停 + 下一首；
 * - 紧凑态（滚入导航栏之间）：平滑收缩为左右 85dp 边距（距左右球各 14dp），下一首按钮顺滑折叠收起，绝不与两端的 Tab 球/搜索球重叠。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayerBar(
    viewModel: MusicPlayerViewModel,
    onExpand: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    chromeMotion: MiniPlayerChromeMotion? = null,
    chromeHint: MiniPlayerChromeHint? = null,
    contentLayer: GraphicsLayer? = null,
    isTransitioningProvider: () -> Boolean = { false },
    onCapsuleBoundsChanged: ((Rect) -> Unit)? = null,
    onContentBoundsChanged: ((Rect) -> Unit)? = null,
    onArtworkBoundsChanged: ((Rect) -> Unit)? = null,
    artworkHiddenProvider: () -> Boolean = { false },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val radioMode by viewModel.radioModeFlow.collectAsStateWithLifecycle()
    if (uiState.currentTitle.isBlank()) return

    val fallbackProgress = remember { mutableFloatStateOf(0f) }
    val horizontalProgress = chromeMotion?.horizontalProgress ?: fallbackProgress
    val verticalProgress = chromeMotion?.verticalProgress ?: fallbackProgress
    val contentProgress = chromeMotion?.contentProgress ?: fallbackProgress

    val pagerState = rememberPagerState(
        initialPage = uiState.currentIndex.coerceAtLeast(0),
        pageCount = { uiState.playlist.size.coerceAtLeast(1) },
    )

    SyncMiniPlayerPager(
        pagerState = pagerState,
        currentIndex = uiState.currentIndex,
        currentSongmid = uiState.currentSongmid,
        playlistSize = uiState.playlist.size,
        onUserSelectPage = { page -> viewModel.playFromPlaylist(page) },
    )

    val colors = LocalGlassColors.current
    val artworkShape = remember { ContinuousRoundedRectangle(IanMiniPlayerArtworkCornerRadius) }
    val showNextButton by remember(contentProgress) {
        derivedStateOf { 1f - contentProgress.value.coerceIn(0f, 1f) > 0.001f }
    }
    val canSkipNext = uiState.playlist.size > 1 || radioMode
    val isTransitioning by remember(isTransitioningProvider) {
        derivedStateOf { isTransitioningProvider() }
    }

    // 外层 Box 不消费触摸，确保紧凑态两侧留白区域的点击穿透到下方 Tab 球与搜索球；
    // 禁止对胶囊施加非等比 scaleX/scaleY 压扁动画，由 GlassSurface 原生光学反馈承担按压手感。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .compactMiniPlayerHorizontalPadding(horizontalProgress)
            .miniPlayerChromeHint(chromeHint),
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .compactMiniPlayerHeight(verticalProgress)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val b = Rect(
                            coords.localToRoot(Offset.Zero),
                            coords.localToRoot(Offset(coords.size.width.toFloat(), coords.size.height.toFloat())),
                        )
                        if (b.isUsableBounds()) onCapsuleBoundsChanged?.invoke(b)
                    }
                },
            backdrop = backdrop,
            shape = Capsule(),
            style = GlassSurfaceStyle.Navigation,
            cancelPressFeedback = isTransitioning,
            morphProgress = contentProgress,
            morphVerticalTravel = IanMiniPlayerInlineVerticalTravel,
            onClick = { if (!isTransitioningProvider()) onExpand() },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            val b = Rect(
                                coords.localToRoot(Offset.Zero),
                                coords.localToRoot(Offset(coords.size.width.toFloat(), coords.size.height.toFloat())),
                            )
                            if (b.isUsableBounds()) onContentBoundsChanged?.invoke(b)
                        }
                    }
                    .drawWithContent {
                        val layer = contentLayer
                        val transitioning = isTransitioningProvider()
                        if (layer != null) {
                            layer.record { this@drawWithContent.drawContent() }
                            if (!transitioning) {
                                layer.alpha = 1f
                                drawLayer(layer)
                            }
                        } else if (!transitioning) {
                            drawContent()
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f),
                ) { page ->
                    val item = uiState.playlist.getOrNull(page)
                    val coverUrl = item?.albumUrl ?: uiState.currentAlbumUrl
                    val title = item?.title ?: uiState.currentTitle
                    val artist = item?.artist ?: uiState.currentArtist

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 2.dp, end = 4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .onGloballyPositioned { coords ->
                                    if (page == pagerState.currentPage && coords.isAttached) {
                                        val b = Rect(
                                            coords.localToRoot(Offset.Zero),
                                            coords.localToRoot(
                                                Offset(coords.size.width.toFloat(), coords.size.height.toFloat()),
                                            ),
                                        )
                                        if (b.isUsableBounds()) onArtworkBoundsChanged?.invoke(b)
                                    }
                                }
                                .drawWithContent {
                                    if (!artworkHiddenProvider()) drawContent()
                                }
                                .clip(artworkShape)
                                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                                .homeArtworkBorder(artworkShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            SfIcon(
                                symbol = SfSymbol.MusicNote,
                                contentDescription = null,
                                tint = colors.secondaryContent.copy(alpha = 0.5f),
                                size = 14.dp,
                            )
                            if (coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp),
                            verticalArrangement = Arrangement.spacedBy((-1).dp),
                        ) {
                            Text(
                                text = title,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.content,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (artist.isNotBlank()) {
                                Text(
                                    text = artist,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = colors.secondaryContent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                CompositionLocalProvider(LocalRippleConfiguration provides null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.offset(x = (-2).dp),
                    ) {
                        IconButton(
                            onClick = { viewModel.playOrPause() },
                            modifier = Modifier.size(38.dp),
                        ) {
                            AnimatedContent(
                                targetState = uiState.isBuffering to uiState.isPlaying,
                                contentAlignment = Alignment.Center,
                                transitionSpec = {
                                    ((scaleIn(tween(140)) + fadeIn(tween(140)))
                                        .togetherWith(scaleOut(tween(120)) + fadeOut(tween(110))))
                                        .using(SizeTransform(clip = false))
                                },
                                label = "MiniBufferingPlayPause",
                            ) { (buffering, playing) ->
                                if (buffering) {
                                    IanProgressIndicator(
                                        size = 18.dp,
                                        color = colors.content,
                                    )
                                } else {
                                    SfIcon(
                                        systemName = if (playing) "pause.fill" else "play.fill",
                                        contentDescription = stringResource(
                                            if (playing) R.string.player_pause else R.string.player_play,
                                        ),
                                        tint = colors.content,
                                        size = if (playing) 17.dp else 15.dp,
                                        weight = FontWeight.SemiBold,
                                        modifier = if (!playing) Modifier.offset(x = 1.dp) else Modifier,
                                    )
                                }
                            }
                        }

                        if (showNextButton) {
                            Box(
                                modifier = Modifier
                                    .compactNextButtonWidth(contentProgress)
                                    .graphicsLayer {
                                        val vis = 1f - contentProgress.value.coerceIn(0f, 1f)
                                        alpha = vis
                                        val scale = 0.82f + 0.18f * vis
                                        scaleX = scale
                                        scaleY = scale
                                        clip = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                IconButton(
                                    onClick = { viewModel.skipToNext() },
                                    enabled = canSkipNext,
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    SfIcon(
                                        systemName = "forward.fill",
                                        contentDescription = stringResource(R.string.player_next),
                                        tint = colors.content.copy(alpha = if (canSkipNext) 1f else 0.35f),
                                        size = 19.dp,
                                        weight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
