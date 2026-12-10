package com.ianmusica.android.ui.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.SheetMusic
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanPinnedListPage
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors

/**
 * 曲谱详情页：显示**真实谱面**（逐页图片）。
 *
 * 之前曲谱页只有列表，点进去没有任何反应 —— 因为只解析了封面 `picUrl`，
 * 没解析上游真正的谱面数组 `picURLs`。这里把每一页谱子按原图比例铺开，
 * 支持纵向滚动阅读。
 */
@Composable
fun SheetMusicDetailPage(
    sheet: SheetMusic,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current

    IanPinnedListPage(
        title = sheet.scoreName.ifBlank { stringResource(R.string.sheet_music_detail_title) },
        subtitle = listOfNotNull(
            sheet.instrumentType.takeIf { it.isNotBlank() },
            sheet.tonality.takeIf { it.isNotBlank() },
            sheet.version.takeIf { it.isNotBlank() },
        ).joinToString(" · "),
        onNavigateBack = onBack,
        modifier = modifier,
    ) {
        if (sheet.pictureUrls.isEmpty()) {
            item(key = "no_content") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.sheet_music_no_content),
                            style = IosTypography.footnote,
                            color = colors.secondaryContent,
                            textAlign = TextAlign.Center,
                        )
                        if (sheet.detailUrl.isNotBlank()) {
                            Text(
                                text = sheet.detailUrl,
                                style = IosTypography.footnote,
                                color = colors.secondaryContent,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = sheet.pictureUrls,
                key = { index, url -> "$index|$url" },
            ) { index, url ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IanAsyncImage(
                        model = url,
                        contentDescription = "${sheet.scoreName} 第 ${index + 1} 页",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            // 谱面多为 A4 竖版，用固定比例占位避免图片加载时跳动
                            .aspectRatio(0.72f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.content.copy(alpha = 0.04f)),
                    )
                    Text(
                        text = "${index + 1} / ${sheet.pictureUrls.size}",
                        style = IosTypography.footnote,
                        color = colors.secondaryContent,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
