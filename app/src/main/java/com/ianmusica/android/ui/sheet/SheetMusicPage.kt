package com.ianmusica.android.ui.sheet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.SheetMusic
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.SkeletonGroupedListCard
import com.ianmusica.android.ui.components.TabletReadableMaxWidthDp
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.rememberShimmerProgress
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle

/**
 * 曲谱列表页（iOS 26 Liquid Glass / Apple Music 风格）。
 *
 * - 采用 [IanPinnedListPage] + [GlasmioGroupedList] + [GlasmioListRow] 对称分隔线；
 * - 封面使用 `ContinuousRoundedRectangle(10.dp)` + `.homeArtworkBorder()`；
 * - 空态与失败态采用纯正 iOS 26 无圆底 `ContentUnavailableView`；
 * - 完整支持 `<` 返回、物理返回键与左边缘 `iosSwipeBack`。
 */
@Composable
fun SheetMusicPage(
    songMid: String,
    songTitle: String,
    onBack: () -> Unit,
    onOpenSheet: (SheetMusic) -> Unit,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
    viewModel: SheetMusicViewModel = hiltViewModel(),
) {
    LaunchedEffect(songMid) { viewModel.load(songMid) }
    BackHandler(onBack = onBack)

    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalGlassColors.current
    val listState = rememberLazyListState()
    val thumbShape = remember { ContinuousRoundedRectangle(10.dp) }
    val horizontalPadding = maxOf(
        IanHomeRowHorizontalPadding,
        adaptiveHorizontalPaddingDp(rememberWindowWidthSizeClass()).dp,
    )

    IanPinnedListPage(
        title = stringResource(R.string.sheet_music_title),
        subtitle = songTitle.takeIf { it.isNotBlank() },
        listState = listState,
        onNavigateBack = onBack,
        bottomPadding = bottomPadding,
        horizontalContentPadding = 0.dp,
        largeTitleHorizontalPadding = horizontalPadding,
        backgroundColor = if (colors.isDark) colors.groupedBackground else Color.White,
        modifier = modifier.iosSwipeBack(enabled = true, onBack = onBack),
        isRefreshing = false,
        onRefresh = if (state is SheetMusicUiState.Success) {
            { viewModel.retry() }
        } else {
            null
        },
        actions = {
            if (state is SheetMusicUiState.Success) {
                GlasmioIconButton(
                    onClick = { viewModel.retry() },
                    nativeNavigationFlex = true,
                ) {
                    SfIcon(
                        systemName = "arrow.clockwise",
                        contentDescription = stringResource(R.string.sheet_music_retry),
                    )
                }
            }
        },
    ) {
        when (val s = state) {
            is SheetMusicUiState.Loading -> item(key = "sheet-loading", contentType = "sheet_skeleton") {
                val shimmerProgress = rememberShimmerProgress()
                CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 12.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        SkeletonGroupedListCard(
                            rowCount = 5,
                            leadingSize = 48.dp,
                            leadingCircle = false,
                            leadingCornerRadius = 10.dp,
                            modifier = Modifier
                                .widthIn(max = TabletReadableMaxWidthDp.dp)
                                .fillMaxWidth(),
                        )
                    }
                }
            }

            is SheetMusicUiState.Empty -> item(key = "sheet-empty") {
                SheetContentUnavailable(
                    systemName = "music.note.list",
                    title = stringResource(R.string.sheet_music_empty_title),
                    subtitle = stringResource(R.string.sheet_music_empty),
                )
            }

            is SheetMusicUiState.Failed -> item(key = "sheet-failed") {
                SheetContentUnavailable(
                    systemName = "wifi.exclamationmark",
                    title = stringResource(R.string.sheet_music_empty_title),
                    subtitle = s.message.ifBlank { stringResource(R.string.sheet_music_empty) },
                    actionLabel = stringResource(R.string.sheet_music_retry),
                    onAction = { viewModel.retry() },
                )
            }

            is SheetMusicUiState.Success -> {
                item(key = "sheet-section-header") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        GlasmioSectionTitle(
                            title = stringResource(R.string.sheet_music_count_header, s.sheets.size),
                            modifier = Modifier
                                .widthIn(max = TabletReadableMaxWidthDp.dp)
                                .fillMaxWidth(),
                        )
                    }
                }
                item(key = "sheet-grouped-list") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        GlasmioGroupedList(
                            modifier = Modifier
                                .widthIn(max = TabletReadableMaxWidthDp.dp)
                                .fillMaxWidth(),
                        ) {
                        s.sheets.forEachIndexed { index, sheet ->
                            val meta = buildList {
                                sheet.instrumentType.trim().takeIf { it.isNotEmpty() }?.let(::add)
                                sheet.scoreType.trim().takeIf { it.isNotEmpty() }?.let(::add)
                                val pages = sheet.pageCount.takeIf { it > 0 } ?: sheet.pictureUrls.size
                                if (pages > 0) add(stringResource(R.string.sheet_music_page_count, pages))
                            }.joinToString(" · ")

                            GlasmioListRow(
                                title = sheet.scoreName.ifBlank { sheet.scoreMid },
                                subtitle = meta.takeIf { it.isNotBlank() },
                                showTopSeparator = index > 0,
                                onClick = { onOpenSheet(sheet) },
                                leading = {
                                    val thumbUrl = sheet.thumbnailUrl
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(thumbShape)
                                            .background(colors.content.copy(alpha = 0.06f))
                                            .homeArtworkBorder(thumbShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (thumbUrl.isNotBlank()) {
                                            IanAsyncImage(
                                                model = thumbUrl,
                                                contentDescription = sheet.scoreName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.matchParentSize(),
                                            )
                                        } else {
                                            SfIcon(
                                                systemName = "music.note.list",
                                                contentDescription = null,
                                                tint = colors.accent,
                                                size = 20.dp,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}

/** 纯正 iOS 26 无圆底 ContentUnavailableView。 */
@Composable
internal fun SheetContentUnavailable(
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
            .padding(top = 68.dp, start = 36.dp, end = 36.dp),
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
