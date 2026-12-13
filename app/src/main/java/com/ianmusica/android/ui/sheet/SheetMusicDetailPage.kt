package com.ianmusica.android.ui.sheet

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.SheetMusic
import com.ianmusica.android.ui.components.FullscreenMediaViewerDialog
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.iosSwipeBack
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioIconButton

/**
 * 曲谱详情页（iOS 26 Liquid Glass / Apple Music 风格）：
 * - 全部使用 `ContinuousRoundedRectangle(16.dp)` + `.homeArtworkBorder()`，杜绝 `RoundedCornerShape`；
 * - 单击任意谱面即可打开 [FullscreenMediaViewerDialog] 双指缩放阅读与一键存图；
 * - 空谱面采用纯正 iOS 26 `ContentUnavailableView`，提供外链跳转按钮而非直接展示裸 URL；
 * - 完整配齐 `<` 返回按钮、`BackHandler` 与左边缘 `iosSwipeBack`。
 */
@Composable
fun SheetMusicDetailPage(
    sheet: SheetMusic,
    onBack: () -> Unit,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val colors = LocalGlassColors.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val pageShape = remember { ContinuousRoundedRectangle(16.dp) }
    var zoomedPage by remember { mutableStateOf<Pair<String, String>?>(null) }

    val subtitle = remember(sheet) {
        listOfNotNull(
            sheet.instrumentType.takeIf { it.isNotBlank() },
            sheet.scoreType.takeIf { it.isNotBlank() },
            sheet.tonality.takeIf { it.isNotBlank() },
            sheet.difficulty.takeIf { it.isNotBlank() },
            sheet.version.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }

    fun openExternalUrl(url: String) {
        if (url.isBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    IanPinnedListPage(
        title = sheet.scoreName.ifBlank { stringResource(R.string.sheet_music_detail_title) },
        subtitle = subtitle.takeIf { it.isNotBlank() },
        listState = listState,
        onNavigateBack = onBack,
        bottomPadding = bottomPadding,
        horizontalContentPadding = IanHomeRowHorizontalPadding,
        largeTitleHorizontalPadding = IanHomeRowHorizontalPadding,
        backgroundColor = if (colors.isDark) colors.groupedBackground else Color.White,
        modifier = modifier.iosSwipeBack(enabled = true, onBack = onBack),
        actions = {
            val externalLink = sheet.detailUrl.ifBlank { sheet.sheetFileUrl }
            if (externalLink.isNotBlank()) {
                GlasmioIconButton(
                    onClick = { openExternalUrl(externalLink) },
                    nativeNavigationFlex = true,
                ) {
                    SfIcon(
                        systemName = "safari",
                        contentDescription = stringResource(R.string.sheet_music_open_browser),
                    )
                }
            }
        },
    ) {
        if (sheet.pictureUrls.isEmpty()) {
            item(key = "sheet-no-content") {
                val externalLink = sheet.detailUrl.ifBlank { sheet.sheetFileUrl }
                SheetContentUnavailable(
                    systemName = "doc.text.magnifyingglass",
                    title = stringResource(R.string.sheet_music_empty_title),
                    subtitle = stringResource(R.string.sheet_music_no_content),
                    actionLabel = if (externalLink.isNotBlank()) {
                        stringResource(R.string.sheet_music_open_browser)
                    } else {
                        null
                    },
                    onAction = if (externalLink.isNotBlank()) {
                        { openExternalUrl(externalLink) }
                    } else {
                        null
                    },
                )
            }
        } else {
            item(key = "sheet-zoom-hint") {
                GlasmioGroupedTableFooter(
                    text = stringResource(R.string.sheet_music_tap_zoom_hint),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            itemsIndexed(
                items = sheet.pictureUrls,
                key = { index, url -> "$index|$url" },
            ) { index, url ->
                SheetPageCard(
                    url = url,
                    pageIndex = index,
                    totalPages = sheet.pictureUrls.size,
                    sheetName = sheet.scoreName,
                    shape = pageShape,
                    onClick = {
                        val pageTitle = "${sheet.scoreName} (${index + 1}/${sheet.pictureUrls.size})"
                        zoomedPage = url to pageTitle
                    },
                )
            }
        }
    }

    zoomedPage?.let { (url, title) ->
        FullscreenMediaViewerDialog(
            imageUrl = url,
            title = title,
            onDismiss = { zoomedPage = null },
        )
    }
}

@Composable
private fun SheetPageCard(
    url: String,
    pageIndex: Int,
    totalPages: Int,
    sheetName: String,
    shape: ContinuousRoundedRectangle,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.982f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "SheetPagePressScale",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clip(shape)
                .background(if (colors.isDark) Color(0xFF1C1C1E) else Color(0xFFF7F7F9))
                .homeArtworkBorder(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        ) {
            IanAsyncImage(
                model = url,
                contentDescription = "$sheetName ${pageIndex + 1}/$totalPages",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f),
            )
        }
        Text(
            text = "${pageIndex + 1} / $totalPages",
            style = IosTypography.footnote,
            fontWeight = FontWeight.Medium,
            color = colors.tertiaryContent,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}
