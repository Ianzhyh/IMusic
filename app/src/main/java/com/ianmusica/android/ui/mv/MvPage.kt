package com.ianmusica.android.ui.mv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.MvFilter
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanProgressIndicator
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.icons.SfIcon

/**
 * MV 列表页。
 *
 * 复用 [IanPinnedListPage] 外壳与其它二级页保持一致；筛选用横向 chip 行，
 * 内容用两列网格（封面 4:3）。
 */
@Composable
fun MvPage(
    onBack: () -> Unit,
    onOpenMv: (MvPreview) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MvViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalGlassColors.current
    val success = state as? MvUiState.Success

    IanPinnedListPage(
        title = stringResource(R.string.mv_title),
        subtitle = stringResource(R.string.mv_subtitle),
        onNavigateBack = onBack,
        modifier = modifier,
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
        item(key = "filters") {
            MvFilterRow(
                area = success?.area ?: MvFilter.AREA_ALL,
                version = success?.version ?: MvFilter.VERSION_ALL,
                onArea = { viewModel.reload(newArea = it) },
                onVersion = { viewModel.reload(newVersion = it) },
            )
        }

        when (val s = state) {
            is MvUiState.Loading -> item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 56.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    IanProgressIndicator(color = colors.content, size = 24.dp)
                }
            }

            is MvUiState.Failed -> item(key = "failed") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = s.message.ifBlank { stringResource(R.string.mv_empty) },
                        style = IosTypography.footnote,
                        color = colors.secondaryContent,
                    )
                    GlasmioIconButton(onClick = { viewModel.reload() }) {
                        SfIcon(
                            systemName = "arrow.clockwise",
                            contentDescription = stringResource(R.string.mv_refresh),
                        )
                    }
                }
            }

            is MvUiState.Success -> {
                if (s.items.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.mv_empty),
                            style = IosTypography.footnote,
                            color = colors.secondaryContent,
                            modifier = Modifier.padding(vertical = 48.dp),
                        )
                    }
                } else {
                    // 两列网格：每行一个 item 承载两个 MV，避免引入 LazyVerticalGrid 嵌套问题。
                    // 分块在 LazyListScope 外一次算好（这里不能用 remember —— 已不在 @Composable 上下文）。
                    val rows = s.items.chunked(2)
                    items(rows, key = { row -> row.joinToString("|") { it.vid } }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { mv ->
                                MvCard(
                                    mv = mv,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpenMv(mv) },
                                )
                            }
                            // 奇数个时补一个空位，保持卡片宽度与偶数行一致。
                            if (row.size == 1) Box(Modifier.weight(1f))
                        }
                    }

                    if (s.loadingMore) {
                        item(key = "loading_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) { IanProgressIndicator(color = colors.content, size = 18.dp) }
                        }
                    }

                    // 触底加载：由最后一项的可见性触发，避免额外引入滚动监听。
                    item(key = "load_more_trigger") {
                        val shouldLoad by remember(s.page, s.hasMore) {
                            derivedStateOf { s.hasMore && !s.loadingMore }
                        }
                        androidx.compose.runtime.LaunchedEffect(shouldLoad) {
                            if (shouldLoad) viewModel.loadMore()
                        }
                        Box(Modifier.size(1.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MvFilterRow(
    area: Int,
    version: Int,
    onArea: (Int) -> Unit,
    onVersion: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            val areas = listOf(
                MvFilter.AREA_ALL to R.string.mv_area_all,
                MvFilter.AREA_MAINLAND to R.string.mv_area_mainland,
                MvFilter.AREA_HK_TW to R.string.mv_area_hk_tw,
                MvFilter.AREA_WEST to R.string.mv_area_west,
                MvFilter.AREA_KOREA to R.string.mv_area_korea,
                MvFilter.AREA_JAPAN to R.string.mv_area_japan,
            )
            items(areas, key = { it.first }) { (value, labelRes) ->
                FilterChip(
                    label = stringResource(labelRes),
                    selected = area == value,
                    onClick = { onArea(value) },
                )
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            val versions = listOf(
                MvFilter.VERSION_ALL to R.string.mv_version_all,
                MvFilter.VERSION_MV to R.string.mv_version_mv,
                MvFilter.VERSION_LIVE to R.string.mv_version_live,
                MvFilter.VERSION_COVER to R.string.mv_version_cover,
                MvFilter.VERSION_DANCE to R.string.mv_version_dance,
                MvFilter.VERSION_FILM to R.string.mv_version_film,
            )
            items(versions, key = { it.first }) { (value, labelRes) ->
                FilterChip(
                    label = stringResource(labelRes),
                    selected = version == value,
                    onClick = { onVersion(value) },
                )
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalGlassColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.content.copy(alpha = 0.14f) else colors.content.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = IosTypography.footnote,
            color = if (selected) colors.content else colors.secondaryContent,
        )
    }
}

@Composable
private fun MvCard(mv: MvPreview, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalGlassColors.current
    Column(
        modifier = modifier.clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        IanAsyncImage(
            model = mv.coverUrl,
            contentDescription = mv.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(12.dp)),
        )
        Text(
            text = mv.title,
            style = IosTypography.body,
            color = colors.content,
            maxLines = 2,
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
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 秒 → `m:ss`。 */
private fun formatDuration(seconds: Int): String {
    val minutes = seconds / 60
    val rest = seconds % 60
    return "$minutes:${rest.toString().padStart(2, '0')}"
}
