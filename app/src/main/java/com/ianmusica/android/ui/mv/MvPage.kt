package com.ianmusica.android.ui.mv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.MvFilter
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.SkeletonBox
import com.ianmusica.android.ui.components.SkeletonMvCard
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.rememberSettledContentWidthDp
import com.ianmusica.android.ui.components.rememberShimmerProgress
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.core.swipeBackExcluded
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl

/**
 * MV 音乐视频广场页（Apple Music / iOS 26 Liquid Glass 风格）：
 * - 原生 `GlasmioSegmentedControl` 最热/最新切换 + 连续胶囊地区/类型筛选条；
 * - 首条编辑精选 16:9 Spotlight 大画幅卡 + 响应式 2/3/4 列 16:10 画廊网格；
 * - 全部使用 `ContinuousRoundedRectangle` / `Capsule` + `.homeArtworkBorder()` + 0 重组 `SpringPresets` 按压反馈；
 * - 点击任意 MV 自动暂停背景音乐并打开原生全屏影院播放弹层 [MvPlayerDialog]。
 */
@Composable
fun MvPage(
    onBack: () -> Unit,
    onPauseMusic: () -> Unit = {},
    userEncryptUin: String = "",
    showBackButton: Boolean = true,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
    viewModel: MvViewModel = hiltViewModel(),
) {
    BackHandler(onBack = onBack)

    val state by viewModel.state.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isCompactLandscape = com.ianmusica.android.ui.components.isCompactLandscape(
        configuration.screenWidthDp,
        configuration.screenHeightDp,
    )
    val widthSizeClass = rememberWindowWidthSizeClass()
    val contentWidthDp = rememberSettledContentWidthDp()
    val horizontalPadding = maxOf(IanHomeRowHorizontalPadding, adaptiveHorizontalPaddingDp(widthSizeClass).dp)
    val columns = when {
        contentWidthDp >= 1040 -> 4
        contentWidthDp >= 680 -> 3
        else -> 2
    }
    val spotlightHeight = remember(contentWidthDp, horizontalPadding, isCompactLandscape, configuration.screenHeightDp) {
        val innerWidth = (contentWidthDp - horizontalPadding.value * 2f).coerceAtLeast(280f)
        val maxH = if (isCompactLandscape) (configuration.screenHeightDp * 0.50f).coerceIn(148f, 196f) else 340f
        (innerWidth * (9f / 16f)).coerceIn(if (isCompactLandscape) 140f else 180f, maxH).dp
    }

    val heroShape = remember { ContinuousRoundedRectangle(20.dp) }
    val cardShape = remember { ContinuousRoundedRectangle(14.dp) }
    val badgeShape = remember { Capsule() }

    val activeOrder = state.order
    val activeArea = state.area
    val activeVersion = state.version

    IanPinnedListPage(
        title = stringResource(R.string.mv_title),
        subtitle = stringResource(R.string.mv_subtitle),
        listState = listState,
        onNavigateBack = if (showBackButton) onBack else null,
        bottomPadding = bottomPadding,
        horizontalContentPadding = 0.dp,
        largeTitleHorizontalPadding = horizontalPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        backgroundColor = if (colors.isDark) colors.groupedBackground else Color.White,
        modifier = modifier.iosSwipeBack(enabled = showBackButton, onBack = onBack),
        onRefresh = { viewModel.reload() },
        isRefreshing = false,
        actions = {
            GlasmioIconButton(onClick = { viewModel.reload() }, nativeNavigationFlex = true) {
                SfIcon(
                    systemName = "arrow.clockwise",
                    contentDescription = stringResource(R.string.mv_refresh),
                )
            }
        },
    ) {
        item(key = "mv-order-segmented") {
            val segments = buildList {
                add(MvFilter.ORDER_HOT to stringResource(R.string.mv_order_hot))
                add(MvFilter.ORDER_LATEST to stringResource(R.string.mv_order_latest))
                if (userEncryptUin.isNotBlank()) {
                    add(MvFilter.ORDER_FAVORITES to stringResource(R.string.mv_order_favorites))
                }
            }
            GlasmioSegmentedControl(
                items = segments,
                selected = activeOrder,
                onSelected = { newOrder ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.reload(newOrder = newOrder, encryptUin = userEncryptUin)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding),
            )
        }

        if (activeOrder != MvFilter.ORDER_FAVORITES) {
            item(key = "mv-filters") {
                MvFilterRows(
                    area = activeArea,
                    version = activeVersion,
                    horizontalPadding = horizontalPadding,
                    onArea = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.reload(newArea = it)
                    },
                    onVersion = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.reload(newVersion = it)
                    },
                )
            }
        }

        when (val s = state) {
            is MvUiState.Loading -> item(key = "mv-loading", contentType = "mv_skeleton") {
                val shimmerProgress = rememberShimmerProgress()
                CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(spotlightHeight),
                            shape = heroShape,
                        )
                        repeat(3) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                repeat(columns) {
                                    SkeletonMvCard(
                                        modifier = Modifier.weight(1f),
                                        aspectRatio = 16f / 10f,
                                        cornerRadius = 14.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is MvUiState.Failed -> item(key = "mv-failed") {
                MvContentUnavailable(
                    systemName = "film",
                    title = stringResource(R.string.mv_empty_title),
                    subtitle = s.message.ifBlank { stringResource(R.string.mv_empty) },
                    actionLabel = stringResource(R.string.mv_refresh),
                    onAction = { viewModel.reload() },
                )
            }

            is MvUiState.Success -> {
                if (s.items.isEmpty()) {
                    item(key = "mv-empty") {
                        MvContentUnavailable(
                            systemName = "film",
                            title = stringResource(R.string.mv_empty_title),
                            subtitle = stringResource(R.string.mv_empty),
                        )
                    }
                } else {
                    val spotlight = s.items.first()
                    item(key = "mv-spotlight-${spotlight.vid}", contentType = "mv_spotlight") {
                        MvSpotlightHeroCard(
                            mv = spotlight,
                            shape = heroShape,
                            badgeShape = badgeShape,
                            cardHeight = spotlightHeight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding),
                            onClick = {
                                onPauseMusic()
                                viewModel.openMv(spotlight)
                            },
                        )
                    }

                    val gridItems = s.items.drop(1)
                    val rows = gridItems.chunked(columns)
                    itemsIndexed(rows, key = { rowIndex, row -> "${rowIndex}_${row.joinToString("|") { it.vid }}" }) { _, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { mv ->
                                MvGridCard(
                                    mv = mv,
                                    shape = cardShape,
                                    badgeShape = badgeShape,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onPauseMusic()
                                        viewModel.openMv(mv)
                                    },
                                )
                            }
                            repeat(columns - row.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (s.loadingMore) {
                        item(key = "mv-loading-more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                IanProgressIndicator(color = colors.content, size = 20.dp)
                            }
                        }
                    }

                    item(key = "mv-load-more-trigger") {
                        val shouldLoad by remember(s.page, s.hasMore, s.loadingMore) {
                            derivedStateOf { s.hasMore && !s.loadingMore }
                        }
                        LaunchedEffect(shouldLoad) {
                            if (shouldLoad) viewModel.loadMore()
                        }
                        Spacer(Modifier.height(1.dp))
                    }
                }
            }
        }
    }

    playerState?.let { active ->
        MvPlayerDialog(
            state = active,
            onSelectQuality = { viewModel.selectQuality(it) },
            onRetry = { viewModel.openMv(active.mv) },
            onDismiss = { viewModel.closeMv() },
        )
    }
}

@Composable
private fun MvFilterRows(
    area: Int,
    version: Int,
    horizontalPadding: Dp,
    onArea: (Int) -> Unit,
    onVersion: (Int) -> Unit,
) {
    val areas = remember {
        listOf(
            MvFilter.AREA_ALL to R.string.mv_area_all,
            MvFilter.AREA_MAINLAND to R.string.mv_area_mainland,
            MvFilter.AREA_HK_TW to R.string.mv_area_hk_tw,
            MvFilter.AREA_WEST to R.string.mv_area_west,
            MvFilter.AREA_KOREA to R.string.mv_area_korea,
            MvFilter.AREA_JAPAN to R.string.mv_area_japan,
        )
    }
    val versions = remember {
        listOf(
            MvFilter.VERSION_ALL to R.string.mv_version_all,
            MvFilter.VERSION_MV to R.string.mv_version_mv,
            MvFilter.VERSION_LIVE to R.string.mv_version_live,
            MvFilter.VERSION_COVER to R.string.mv_version_cover,
            MvFilter.VERSION_DANCE to R.string.mv_version_dance,
            MvFilter.VERSION_FILM to R.string.mv_version_film,
        )
    }
    val pillShape = remember { Capsule() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .glasmioHorizontalEdgeToEdge()
                .swipeBackExcluded(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
        ) {
            items(areas, key = { "area_${it.first}" }) { (value, labelRes) ->
                MvFilterCapsule(
                    label = stringResource(labelRes),
                    selected = area == value,
                    shape = pillShape,
                    onClick = { onArea(value) },
                )
            }
        }
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .glasmioHorizontalEdgeToEdge()
                .swipeBackExcluded(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
        ) {
            items(versions, key = { "ver_${it.first}" }) { (value, labelRes) ->
                MvFilterCapsule(
                    label = stringResource(labelRes),
                    selected = version == value,
                    shape = pillShape,
                    onClick = { onVersion(value) },
                )
            }
        }
    }
}

@Composable
private fun MvFilterCapsule(
    label: String,
    selected: Boolean,
    shape: Capsule,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "MvChipScale",
    )

    Box(
        modifier = Modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .background(
                if (selected) colors.accent else colors.segmentedControlBackground,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = IosTypography.footnote,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else colors.secondaryContent,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun MvSpotlightHeroCard(
    mv: MvPreview,
    shape: ContinuousRoundedRectangle,
    badgeShape: Capsule,
    cardHeight: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.968f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "MvSpotlightScale",
    )
    val scrim = remember {
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.42f to Color.Black.copy(alpha = 0.14f),
            1f to Color.Black.copy(alpha = 0.80f),
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .height(cardHeight)
            .clip(shape)
            .homeArtworkBorder(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        IanAsyncImage(
            model = mv.coverUrl,
            contentDescription = mv.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrim),
        )

        // 左上编辑精选角标
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp)
                .clip(badgeShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.mv_spotlight_badge),
                style = IosTypography.caption2.copy(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                ),
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }

        // 底部标题 + 右下纯白播放球
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = mv.title,
                    style = IosTypography.title3,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    mv.artist.takeIf { it.isNotBlank() },
                    mv.durationSeconds.takeIf { it > 0 }?.let { formatDuration(it) },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = IosTypography.footnote,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(badgeShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "play.fill",
                    contentDescription = null,
                    tint = colors.accent,
                    size = 15.dp,
                )
            }
        }
    }
}

@Composable
private fun MvGridCard(
    mv: MvPreview,
    shape: ContinuousRoundedRectangle,
    badgeShape: Capsule,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.962f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "MvCardScale",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(shape)
                .homeArtworkBorder(shape),
        ) {
            IanAsyncImage(
                model = mv.coverUrl,
                contentDescription = mv.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (mv.durationSeconds > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(badgeShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = formatDuration(mv.durationSeconds),
                        style = IosTypography.caption2.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                LineHeightStyle.Alignment.Center,
                                LineHeightStyle.Trim.Both,
                            ),
                        ),
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                    )
                }
            }
        }
        Text(
            text = mv.title,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (mv.artist.isNotBlank()) {
            Text(
                text = mv.artist,
                style = IosTypography.footnote,
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MvContentUnavailable(
    systemName: String,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalGlassColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 64.dp, start = 36.dp, end = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = null,
            tint = colors.tertiaryContent,
            size = 46.dp,
        )
        Text(
            text = title,
            style = IosTypography.title3,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            style = IosTypography.subheadline,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            GlasmioButton(
                onClick = onAction,
                size = GlasmioButtonSize.Small,
                modifier = Modifier.padding(top = 6.dp),
            ) {
                Text(text = actionLabel, maxLines = 1, softWrap = false)
            }
        }
    }
}

private fun formatDuration(seconds: Int): String {
    val minutes = seconds / 60
    val rest = seconds % 60
    return "$minutes:${rest.toString().padStart(2, '0')}"
}
