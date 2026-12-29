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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.playback.RepeatMode
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

/** 平板/折叠屏宽幅迷你播放器高度（对齐 MeiloX `LandscapeMiniPlayerHeight`）。 */
val IanLandscapeMiniPlayerHeight = 58.dp

/** 手机紧凑横屏（height < 480dp）精简宽幅迷你播放器高度，减少纵高占用同时保留全部核心播控。 */
val IanCompactLandscapeMiniPlayerHeight = 48.dp

/**
 * 平板与折叠屏展开态宽版底部迷你播放器（仿 MeiloX `LandscapeMiniPlayer`）：
 *
 * - 居中 `maxWidth = 720.dp` 液态玻璃胶囊（`GlassSurfaceStyle.Navigation`）；
 * - 左侧集成「随机、上一首、播放/暂停(加载呼吸弧)、下一首、循环」纯图标播控；
 * - 中段为 42dp 连续圆角专辑封面（支持 Shared Hero 直飞与左右滑切歌）；
 * - 右侧集成「更多选项、展开歌词面板、展开播放队列」快捷入口。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LandscapeMiniPlayer(
    viewModel: MusicPlayerViewModel,
    onExpand: () -> Unit,
    onOptionsClick: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    compactHeight: Boolean = false,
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
    val artworkShape = remember { ContinuousRoundedRectangle(7.dp) }
    val canSkipNext = uiState.playlist.size > 1 || radioMode
    val canSkipPrev = uiState.playlist.isNotEmpty()
    val isTransitioning by remember(isTransitioningProvider) {
        derivedStateOf { isTransitioningProvider() }
    }

    val pillHeight = if (compactHeight) IanCompactLandscapeMiniPlayerHeight else IanLandscapeMiniPlayerHeight
    val artworkSize = if (compactHeight) 34.dp else 40.dp
    val sideButtonSize = if (compactHeight) 34.dp else 38.dp
    val transportButtonSize = if (compactHeight) 36.dp else 40.dp
    val playButtonSize = if (compactHeight) 38.dp else 42.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .height(pillHeight)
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
            onClick = { if (!isTransitioningProvider()) onExpand() },
        ) {
            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val pillWidth = maxWidth
                    val showModeToggles = pillWidth >= 560.dp
                    val showRightSecondary = pillWidth >= 460.dp
                    val showPrevButton = pillWidth >= 420.dp
                    val showQueueButton = pillWidth >= 380.dp
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 10.dp, end = 12.dp)
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached) {
                                    val b = Rect(
                                        coords.localToRoot(Offset.Zero),
                                        coords.localToRoot(
                                            Offset(coords.size.width.toFloat(), coords.size.height.toFloat()),
                                        ),
                                    )
                                    if (b.isUsableBounds()) onContentBoundsChanged?.invoke(b)
                                }
                            }
                            .drawWithContent {
                                val layer = contentLayer
                                val transitioning = isTransitioningProvider()
                                if (transitioning) {
                                    layer?.record { this@drawWithContent.drawContent() }
                                } else {
                                    drawContent()
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // ── 左侧播控（按胶囊实测宽度渐进退让，展开分栏侧边栏绝不挤扁曲名）──
                        if (showModeToggles) {
                            IconButton(
                                onClick = { viewModel.toggleShuffleMode() },
                                modifier = Modifier.size(sideButtonSize),
                            ) {
                                SfIcon(
                                    systemName = "shuffle",
                                    contentDescription = stringResource(R.string.action_shuffle),
                                    tint = if (uiState.shuffleMode) colors.accent else colors.secondaryContent,
                                    size = if (compactHeight) 15.dp else 17.dp,
                                    weight = FontWeight.SemiBold,
                                )
                            }
                        }

                        if (showPrevButton) {
                            IconButton(
                                onClick = { viewModel.skipToPrevious() },
                                enabled = canSkipPrev,
                                modifier = Modifier.size(transportButtonSize),
                            ) {
                                SfIcon(
                                    systemName = "backward.fill",
                                    contentDescription = stringResource(R.string.player_previous),
                                    tint = colors.content.copy(alpha = if (canSkipPrev) 1f else 0.35f),
                                    size = if (compactHeight) 17.dp else 19.dp,
                                    weight = FontWeight.SemiBold,
                                )
                            }
                        }

                        IconButton(
                            onClick = { viewModel.playOrPause() },
                            modifier = Modifier.size(playButtonSize),
                        ) {
                            AnimatedContent(
                                targetState = uiState.isBuffering to uiState.isPlaying,
                                contentAlignment = Alignment.Center,
                                transitionSpec = {
                                    ((scaleIn(tween(140)) + fadeIn(tween(140)))
                                        .togetherWith(scaleOut(tween(120)) + fadeOut(tween(110))))
                                        .using(SizeTransform(clip = false))
                                },
                                label = "LandscapeMiniBufferingPlayPause",
                            ) { (buffering, playing) ->
                                if (buffering) {
                                    IanProgressIndicator(size = if (compactHeight) 17.dp else 19.dp, color = colors.content)
                                } else {
                                    SfIcon(
                                        systemName = if (playing) "pause.fill" else "play.fill",
                                        contentDescription = stringResource(
                                            if (playing) R.string.player_pause else R.string.player_play,
                                        ),
                                        tint = colors.content,
                                        size = if (compactHeight) 20.dp else 22.dp,
                                        weight = FontWeight.Bold,
                                        modifier = if (!playing) Modifier.offset(x = 1.dp) else Modifier,
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { viewModel.skipToNext() },
                            enabled = canSkipNext,
                            modifier = Modifier.size(transportButtonSize),
                        ) {
                            SfIcon(
                                systemName = "forward.fill",
                                contentDescription = stringResource(R.string.player_next),
                                tint = colors.content.copy(alpha = if (canSkipNext) 1f else 0.35f),
                                size = if (compactHeight) 17.dp else 19.dp,
                                weight = FontWeight.SemiBold,
                            )
                        }

                        if (showModeToggles) {
                            IconButton(
                                onClick = { viewModel.toggleRepeatMode() },
                                modifier = Modifier.size(sideButtonSize),
                            ) {
                                val repeatActive = uiState.repeatMode != RepeatMode.OFF
                                SfIcon(
                                    systemName = if (uiState.repeatMode == RepeatMode.ONE) "repeat.1" else "repeat",
                                    contentDescription = stringResource(R.string.player_repeat_mode),
                                    tint = if (repeatActive) colors.accent else colors.secondaryContent,
                                    size = if (compactHeight) 15.dp else 17.dp,
                                    weight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Spacer(Modifier.width(if (showModeToggles) 8.dp else 4.dp))

                        // ── 中间封面与滑切曲目信息 ──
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
                                    .padding(horizontal = 4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(artworkSize)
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
                                        size = 17.dp,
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
                                        .padding(horizontal = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy((-1).dp),
                                ) {
                                    Text(
                                        text = title,
                                        fontSize = 14.sp,
                                        lineHeight = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.content,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (artist.isNotBlank()) {
                                        Text(
                                            text = artist,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            color = colors.secondaryContent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        // ── 右侧快捷工具（更多 / 歌词 / 队列） ──
                        if (showRightSecondary) {
                            IconButton(
                                onClick = onOptionsClick,
                                modifier = Modifier.size(transportButtonSize),
                            ) {
                                SfIcon(
                                    symbol = SfSymbol.Ellipsis,
                                    contentDescription = stringResource(R.string.player_options),
                                    tint = colors.content,
                                    size = if (compactHeight) 16.dp else 18.dp,
                                )
                            }
                            IconButton(
                                onClick = onOpenLyrics,
                                modifier = Modifier.size(transportButtonSize),
                            ) {
                                SfIcon(
                                    systemName = "quote.bubble",
                                    contentDescription = stringResource(R.string.player_lyrics),
                                    tint = colors.content,
                                    size = if (compactHeight) 16.dp else 18.dp,
                                )
                            }
                        }
                        if (showQueueButton) {
                            IconButton(
                                onClick = onOpenQueue,
                                modifier = Modifier.size(transportButtonSize),
                            ) {
                                SfIcon(
                                    systemName = "list.bullet",
                                    contentDescription = stringResource(R.string.player_queue),
                                    tint = colors.content,
                                    size = if (compactHeight) 16.dp else 18.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
