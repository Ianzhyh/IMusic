package com.ianmusica.android.ui.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.SheetMusic
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanProgressIndicator
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.icons.SfIcon

/**
 * 曲谱页。
 *
 * 复用 [IanPinnedListPage] 外壳以保持与下载/歌单等二级页一致的顶栏、
 * 大标题折叠与返回手势行为。
 *
 * 曲谱详情（乐谱图片/PDF）交给系统浏览器打开：站内渲染需要自行解码图片或
 * 内嵌 PDF 查看器，超出本轮「打通协议」的范围。
 */
@Composable
fun SheetMusicPage(
    songMid: String,
    songTitle: String,
    onBack: () -> Unit,
    onOpenSheet: (SheetMusic) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SheetMusicViewModel = hiltViewModel(),
) {
    LaunchedEffect(songMid) { viewModel.load(songMid) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalGlassColors.current
    val listState = rememberLazyListState()

    IanPinnedListPage(
        title = stringResource(R.string.sheet_music_title),
        subtitle = songTitle.takeIf { it.isNotBlank() },
        listState = listState,
        onNavigateBack = onBack,
        modifier = modifier,
        // 空/加载/失败三态都不需要下拉刷新（有专门的「重试」按钮），
        // 只在成功态允许下拉重新拉取。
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
                    SfIcon(systemName = "arrow.clockwise", contentDescription = stringResource(R.string.sheet_music_retry))
                }
            }
        },
    ) {
        when (val s = state) {
            is SheetMusicUiState.Loading -> item(key = "loading") {
                CenteredStatus {
                    IanProgressIndicator(color = colors.content, size = 24.dp)
                }
            }

            is SheetMusicUiState.Empty -> item(key = "empty") {
                CenteredStatus {
                    Text(
                        text = stringResource(R.string.sheet_music_empty),
                        style = IosTypography.footnote,
                        color = colors.secondaryContent,
                    )
                }
            }

            is SheetMusicUiState.Failed -> item(key = "failed") {
                CenteredStatus {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = s.message.ifBlank { stringResource(R.string.sheet_music_empty) },
                            style = IosTypography.footnote,
                            color = colors.secondaryContent,
                        )
                        GlasmioIconButton(
                            onClick = { viewModel.retry() },
                        ) {
                            SfIcon(
                                systemName = "arrow.clockwise",
                                contentDescription = stringResource(R.string.sheet_music_retry),
                            )
                        }
                    }
                }
            }

            is SheetMusicUiState.Success -> {
                s.sheets.forEach { sheet ->
                    item(key = sheet.scoreMid.ifEmpty { sheet.scoreName }) {
                        SheetRow(sheet, onClick = { onOpenSheet(sheet) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetRow(sheet: SheetMusic, onClick: () -> Unit) {
    val colors = LocalGlassColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = sheet.scoreName.ifBlank { sheet.scoreMid },
            style = IosTypography.body,
            color = colors.content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        // 元信息行：乐器 / 来源 / 页数。三者为空时不渲染整行。
        val metaParts = buildList {
            sheet.instrumentType.trim().takeIf { it.isNotEmpty() }?.let { add(it) }
            sheet.scoreType.trim().takeIf { it.isNotEmpty() }?.let { add(it) }
            if (sheet.pageCount > 0) add(stringResource(R.string.sheet_music_page_count, sheet.pageCount))
        }
        val meta = metaParts.joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = IosTypography.footnote,
                color = colors.secondaryContent,
            )
        }
    }
}

/** 空/加载/失败三态的统一占位：撑满一屏并居中。 */
@Composable
private fun CenteredStatus(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}
