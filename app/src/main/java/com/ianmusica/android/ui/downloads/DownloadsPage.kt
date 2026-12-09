package com.ianmusica.android.ui.downloads

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.DownloadedSong
import com.ianmusica.android.domain.formatBytes
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanSmallArtworkLoadingSize
import com.ianmusica.android.ui.components.ExpandableTopSearchOverlay
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.LiquidDropletPresence
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.expandableSearchSource
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.rememberExpandableSearchAnchor
import com.ianmusica.android.ui.components.songListDividerColor
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle

/**
 * 离线下载管理页（纯正 Apple Music / iOS 26 Glasmio 视觉，零原生 Material3 残留）：
 * - 纯净白/深黑画布 + [IanPinnedListPage] 可折叠大标题 + 左边缘右滑返回 [iosSwipeBack]；
 * - 空态采用标准 iOS 26 分组存储摘要卡 + 极简无圆底 ContentUnavailableView；
 * - 全部进度条、均衡器与交互采用 [Capsule] / [ContinuousRoundedRectangle] 及绘制期 0 重组动画。
 */
@Composable
fun DownloadsPage(
    viewModel: DownloadsViewModel,
    onBack: () -> Unit,
    onPlay: (DownloadedSong) -> Unit,
    onPlayAll: (List<DownloadedSong>, Int) -> Unit,
    currentSongmid: String = "",
    isPlaying: Boolean = false,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    val totalSize by viewModel.totalSize.collectAsStateWithLifecycle()
    val colors = LocalGlassColors.current
    var showClearDialog by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf(TextFieldValue()) }
    val searchAnchor = rememberExpandableSearchAnchor()
    val searchShowing = searchActive || searchAnchor.isMorphingOrActive

    val filteredDownloads = remember(downloads, searchQuery.text) {
        val q = searchQuery.text.trim().lowercase()
        if (q.isEmpty()) downloads else {
            downloads.filter {
                it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
            }
        }
    }

    BackHandler(enabled = searchActive) {
        searchActive = false
        searchQuery = TextFieldValue()
    }

    val downloadsTitle = stringResource(R.string.downloads_title)
    val searchDesc = stringResource(R.string.nav_search)
    val searchPlaceholder = stringResource(R.string.playlist_search_placeholder)
    val cancelLabel = stringResource(R.string.action_cancel)
    val noMatchingSongs = stringResource(R.string.lib_no_matching_songs)
    val summary = if (downloads.isNotEmpty()) {
        stringResource(R.string.downloads_summary, downloads.size, formatBytes(totalSize))
    } else null
    val pageCanvas = if (colors.isDark) colors.groupedBackground else Color.White
    val actionBackdrop = rememberCanvasBackdrop { drawRect(pageCanvas) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .iosSwipeBack(enabled = !searchShowing, onBack = onBack),
    ) {
        IanPinnedListPage(
            title = if (searchShowing) "" else downloadsTitle,
            subtitle = if (searchShowing) null else summary,
            bottomPadding = bottomPadding,
            horizontalContentPadding = 0.dp,
            largeTitleHorizontalPadding = IanHomeRowHorizontalPadding,
            verticalArrangement = Arrangement.spacedBy(0.dp),
            backgroundColor = pageCanvas,
            onNavigateBack = if (searchShowing) null else onBack,
            registerBottomBarViewport = false,
            actions = {
                LiquidDropletPresence(
                    visible = !searchShowing && downloads.isNotEmpty(),
                    expandFromEnd = true,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlasmioIconButton(
                            onClick = { searchActive = true },
                            nativeNavigationFlex = true,
                            modifier = Modifier.expandableSearchSource(searchAnchor),
                        ) {
                            SfIcon(symbol = SfSymbol.Search, contentDescription = searchDesc)
                        }
                        GlasmioIconButton(
                            onClick = { showClearDialog = true },
                            nativeNavigationFlex = true,
                        ) {
                            SfIcon(
                                systemName = "trash",
                                contentDescription = stringResource(R.string.downloads_clear_all),
                                tint = colors.destructive,
                                size = 18.dp,
                            )
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            if (downloads.isEmpty() && active.isEmpty()) {
                // ── 纯正 iOS 26 分组信息卡 + 极简 ContentUnavailableView（绝无原生安卓粉色大圆底）──
                item(key = "downloads-empty-summary") {
                    GlasmioGroupedList(
                        modifier = Modifier.padding(
                            horizontal = IanHomeRowHorizontalPadding,
                            vertical = 8.dp,
                        ),
                    ) {
                        GlasmioListRow(
                            title = stringResource(R.string.downloads_storage_title),
                            detail = stringResource(R.string.downloads_storage_empty_value),
                            showTopSeparator = false,
                            leading = {
                                SfIcon(
                                    systemName = "internaldrive",
                                    contentDescription = null,
                                    tint = colors.accent,
                                    size = 20.dp,
                                )
                            },
                        )
                        GlasmioListRow(
                            title = stringResource(R.string.downloads_tip_title),
                            subtitle = stringResource(R.string.downloads_tip_subtitle),
                            showTopSeparator = true,
                            leading = {
                                SfIcon(
                                    systemName = "arrow.down.circle",
                                    contentDescription = null,
                                    tint = colors.secondaryContent,
                                    size = 20.dp,
                                )
                            },
                        )
                    }
                }
                item(key = "downloads-empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp, bottom = 32.dp, start = 36.dp, end = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SfIcon(
                            systemName = "arrow.down.circle",
                            contentDescription = null,
                            tint = colors.tertiaryContent,
                            size = 46.dp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.downloads_empty_title),
                            style = IosTypography.title3,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.content,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.downloads_empty_hint),
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                if (active.isNotEmpty()) {
                    item(key = "downloads-active-title") {
                        GlasmioSectionTitle(
                            title = stringResource(R.string.downloads_active_count, active.size),
                            modifier = Modifier.padding(
                                start = IanHomeRowHorizontalPadding + 4.dp,
                                end = IanHomeRowHorizontalPadding,
                                top = 8.dp,
                                bottom = 6.dp,
                            ),
                        )
                    }
                    item(key = "downloads-active-group") {
                        val activeTasks = active.values.toList()
                        GlasmioGroupedList(
                            modifier = Modifier.padding(horizontal = IanHomeRowHorizontalPadding),
                        ) {
                            activeTasks.forEachIndexed { idx, task ->
                                ActiveDownloadRow(
                                    task = task,
                                    onCancel = { viewModel.cancel(task.songmid) },
                                )
                                if (idx < activeTasks.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = 0.5.dp,
                                        color = colors.separator,
                                    )
                                }
                            }
                        }
                    }
                    item(key = "downloads-active-spacer") {
                        Spacer(Modifier.height(14.dp))
                    }
                }

                if (downloads.isNotEmpty()) {
                    item(key = "downloads-actions") {
                        // 双液态胶囊（播放全部 / 随机播放）：静止 8dp 清爽分离，长按/按压原生膨胀水滴粘连
                        CompositionLocalProvider(
                            LocalIosToolbarActionGroup provides null,
                            LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
                        ) {
                            BottomNavigationContact(
                                backdrop = actionBackdrop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 10.dp)
                                    .height(46.dp),
                            ) {
                                GlassSurface(
                                    onClick = { onPlayAll(downloads, 0) },
                                    emphasis = GlassEmphasis.Regular,
                                    style = GlassSurfaceStyle.Navigation,
                                    shape = Capsule(),
                                    navigationSurfaceColor = colors.accent.copy(alpha = 0.18f),
                                    backdrop = actionBackdrop,
                                    nativeNavigationFlex = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SfIcon(
                                            systemName = "play.fill",
                                            contentDescription = null,
                                            tint = colors.accent,
                                            size = 16.dp,
                                        )
                                        Text(
                                            text = stringResource(R.string.browse_play_all),
                                            style = IosTypography.subheadline,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.accent,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }

                                Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                                GlassSurface(
                                    onClick = { onPlayAll(downloads.shuffled(), 0) },
                                    emphasis = GlassEmphasis.Regular,
                                    style = GlassSurfaceStyle.Navigation,
                                    shape = Capsule(),
                                    backdrop = actionBackdrop,
                                    nativeNavigationFlex = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SfIcon(
                                            systemName = "shuffle",
                                            contentDescription = null,
                                            tint = colors.content,
                                            size = 16.dp,
                                        )
                                        Text(
                                            text = stringResource(R.string.action_shuffle),
                                            style = IosTypography.subheadline,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.content,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filteredDownloads.isEmpty() && searchQuery.text.isNotBlank()) {
                        item(key = "downloads-no-match") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = noMatchingSongs,
                                    style = IosTypography.subheadline,
                                    color = colors.secondaryContent,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredDownloads,
                            key = { idx, item -> "dl_${item.songmid}_$idx" },
                        ) { index, download ->
                            DownloadedRow(
                                download = download,
                                isCurrentSong = download.songmid == currentSongmid,
                                isPlaying = isPlaying,
                                showDivider = index < filteredDownloads.lastIndex,
                                onPlay = { onPlay(download) },
                                onDelete = { viewModel.delete(download.songmid) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }

        ExpandableTopSearchOverlay(
            visible = searchActive,
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            onDismiss = {
                searchActive = false
                searchQuery = TextFieldValue()
            },
            placeholder = searchPlaceholder,
            cancelLabel = cancelLabel,
            backdropColor = pageCanvas,
            anchor = searchAnchor,
        )

        if (showClearDialog) {
            GlasmioAlertDialog(
                title = stringResource(R.string.downloads_clear_all),
                message = stringResource(R.string.downloads_clear_dialog_message, downloads.size),
                buttons = listOf(
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.action_cancel),
                        role = GlasmioAlertButtonRole.Cancel,
                        onClick = { showClearDialog = false },
                    ),
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.downloads_clear_all),
                        role = GlasmioAlertButtonRole.Destructive,
                        onClick = {
                            showClearDialog = false
                            viewModel.clearAll()
                        },
                    ),
                ),
                onDismissRequest = { showClearDialog = false },
            )
        }
    }
}

@Composable
private fun ActiveDownloadRow(
    task: SongDownloadManagerActive,
    onCancel: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(10.dp) }
    val trackShape = remember { Capsule() }
    val progressState = animateFloatAsState(
        targetValue = task.fraction.coerceIn(0f, 1f),
        animationSpec = SpringPresets.standard(),
        label = "activeDownloadProgress",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(coverShape)
                .background(colors.content.copy(alpha = 0.06f))
                .homeArtworkBorder(coverShape),
            contentAlignment = Alignment.Center,
        ) {
            if (task.albumUrl.isNotBlank()) {
                IanAsyncImage(
                    loadingSize = IanSmallArtworkLoadingSize,
                    model = task.albumUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                SfIcon(
                    systemName = "arrow.down.circle",
                    contentDescription = null,
                    tint = colors.accent,
                    size = 20.dp,
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = IosTypography.body,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))

            if (task.totalBytes > 0L) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(trackShape)
                        .background(colors.content.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                scaleX = progressState.value.coerceIn(0f, 1f)
                            }
                            .clip(trackShape)
                            .background(colors.accent),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildString {
                        if (task.artist.isNotBlank()) {
                            append(task.artist)
                            append(" · ")
                        }
                        append(formatBytes(task.bytesRead))
                        append(" / ")
                        append(formatBytes(task.totalBytes))
                    },
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                IndeterminateDownloadBar()
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.downloads_downloading, formatBytes(task.bytesRead)),
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "xmark.circle.fill",
                contentDescription = stringResource(R.string.action_cancel),
                tint = colors.secondaryContent,
                size = 20.dp,
            )
        }
    }
}

@Composable
private fun IndeterminateDownloadBar() {
    val infiniteTransition = rememberInfiniteTransition(label = "indeterminateDownload")
    val shiftState = infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shift",
    )
    val colors = LocalGlassColors.current
    val trackShape = remember { Capsule() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(trackShape)
            .background(colors.content.copy(alpha = 0.12f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.35f)
                .fillMaxHeight()
                .graphicsLayer {
                    // 仅在绘制期读取 shiftState，避免无限动画触发组合期重组
                    translationX = size.width / 0.35f * shiftState.value
                }
                .clip(trackShape)
                .background(colors.accent),
        )
    }
}

@Composable
private fun MiniEqualizerBars(
    isPlaying: Boolean,
    tint: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "downloadEqualizer")
    val h1State = infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(tween(450, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "h1",
    )
    val h2State = infiniteTransition.animateFloat(
        initialValue = 0.80f,
        targetValue = 0.20f,
        animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "h2",
    )
    val h3State = infiniteTransition.animateFloat(
        initialValue = 0.38f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "h3",
    )
    val barShape = remember { Capsule() }

    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(h1State to 0.28f, h2State to 0.55f, h3State to 0.36f).forEach { (animState, pausedFraction) ->
            Box(
                Modifier
                    .width(2.5.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        scaleY = if (isPlaying) animState.value else pausedFraction
                    }
                    .clip(barShape)
                    .background(tint),
            )
        }
    }
}

@Composable
private fun DownloadedRow(
    download: DownloadedSong,
    isCurrentSong: Boolean = false,
    isPlaying: Boolean = false,
    showDivider: Boolean = true,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(10.dp) }
    val titleColor by animateColorAsState(
        targetValue = if (isCurrentSong) colors.accent else colors.content,
        animationSpec = tween(220),
        label = "downloadedRowTitleColor",
    )
    val deleteSource = remember { MutableInteractionSource() }
    val deletePressed by deleteSource.collectIsPressedAsState()
    val deleteScaleState = animateFloatAsState(
        targetValue = if (deletePressed) 0.84f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "deleteBtnScale",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clickable(role = Role.Button, onClick = onPlay)
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(coverShape)
                    .background(colors.content.copy(alpha = 0.06f))
                    .homeArtworkBorder(coverShape),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    symbol = SfSymbol.MusicNote,
                    contentDescription = null,
                    tint = colors.secondaryContent.copy(alpha = 0.45f),
                    size = 20.dp,
                )
                if (download.albumUrl.isNotBlank()) {
                    IanAsyncImage(
                        loadingSize = IanSmallArtworkLoadingSize,
                        model = download.albumUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                if (isCurrentSong) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MiniEqualizerBars(isPlaying = isPlaying, tint = Color.White)
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = download.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (isCurrentSong) FontWeight.SemiBold else FontWeight.Normal,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SfIcon(
                        systemName = "checkmark.circle.fill",
                        contentDescription = null,
                        tint = colors.accent,
                        size = 12.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = buildString {
                            append(download.artist.ifBlank { "—" })
                            append(" · ")
                            append(formatBytes(download.sizeBytes))
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .graphicsLayer {
                        val s = deleteScaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clickable(
                        interactionSource = deleteSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onDelete,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "trash",
                    contentDescription = stringResource(R.string.selection_remove),
                    tint = colors.secondaryContent,
                    size = 18.dp,
                )
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = IanHomeRowHorizontalPadding + 48.dp + 12.dp,
                    end = IanHomeRowHorizontalPadding,
                ),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

/** 类型别名：保持对底层 ActiveDownload 类型的显式依赖。 */
typealias SongDownloadManagerActive = com.ianmusica.android.playback.SongDownloadManager.ActiveDownload
