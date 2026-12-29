package com.ianmusica.android.ui.browse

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.ToplistGroup
import com.ianmusica.android.domain.ToplistPreview
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanBottomSheet
import com.ianmusica.android.ui.components.IanHomeCardSpacing
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.shouldUseTabletLayout
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

/**
 * 发现页「全部排行榜」液态玻璃抽屉（完整呈现 `ToplistInfoServer.GetAll` 四大分栏：巅峰榜 / 地区榜 / 特色榜 / 全球榜）。
 */
@Composable
fun AllToplistsSheet(
    groups: List<ToplistGroup>,
    onSelectToplist: (ToplistPreview) -> Unit,
    onDismiss: () -> Unit,
    isLoading: Boolean = false,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false)
    val colors = LocalGlassColors.current
    val widthSizeClass = rememberWindowWidthSizeClass()
    val columns = if (shouldUseTabletLayout(widthSizeClass)) 4 else 2
    val shimmerProgress = if (isLoading && groups.isEmpty()) {
        com.ianmusica.android.ui.components.rememberShimmerProgress()
    } else null

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        skipPartiallyExpanded = false,
        title = stringResource(R.string.browse_all_toplists_title),
    ) {
        if (isLoading && groups.isEmpty()) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.ianmusica.android.ui.components.LocalShimmerProgress provides shimmerProgress,
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = false,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    repeat(2) { gIdx ->
                        item(key = "tl_skel_hdr_$gIdx") {
                            com.ianmusica.android.ui.components.SkeletonBox(
                                modifier = Modifier
                                    .padding(top = if (gIdx == 0) 2.dp else 10.dp)
                                    .width(96.dp)
                                    .height(20.dp),
                            )
                        }
                        items(2, key = { "tl_skel_${gIdx}_$it" }) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                            ) {
                                repeat(columns) {
                                    com.ianmusica.android.ui.components.SkeletonSquareCard(
                                        cornerRadius = 14.dp,
                                        imageBottomGap = 6.dp,
                                        titleLines = 1,
                                        titleMinHeight = 18.dp,
                                        showSubtitle = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.browse_no_results),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                groups.forEachIndexed { groupIdx, group ->
                    item(key = "tl_group_hdr_${groupIdx}_${group.groupName}", contentType = "group_header") {
                        Text(
                            text = group.groupName,
                            style = IosTypography.title3,
                            fontWeight = FontWeight.Bold,
                            color = colors.content,
                            modifier = Modifier.padding(top = if (groupIdx == 0) 2.dp else 10.dp),
                        )
                    }
                    val rows = group.toplists.chunked(columns)
                    itemsIndexed(
                        items = rows,
                        key = { rowIdx, row -> "tl_group_${groupIdx}_row_${row.first().id}_$rowIdx" },
                        contentType = { _, _ -> "toplist_grid_row" },
                    ) { _, row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        ) {
                            row.forEach { tl ->
                                AllToplistGridItem(
                                    toplist = tl,
                                    onClick = {
                                        onDismiss()
                                        onSelectToplist(tl)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - row.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                item(key = "tl_bottom_spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun AllToplistGridItem(
    toplist: ToplistPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(14.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "AllToplistCardScale",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                val s = scale.value
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                .homeArtworkBorder(shape),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                symbol = SfSymbol.MusicNote,
                contentDescription = null,
                tint = colors.secondaryContent.copy(alpha = 0.45f),
                size = 32.dp,
            )
            if (toplist.coverUrl.isNotBlank()) {
                IanAsyncImage(
                    model = toplist.coverUrl,
                    contentDescription = toplist.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = toplist.title,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val previewLine = toplist.topSongs.firstOrNull().orEmpty()
        if (previewLine.isNotBlank()) {
            Text(
                text = previewLine,
                style = IosTypography.caption1,
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
