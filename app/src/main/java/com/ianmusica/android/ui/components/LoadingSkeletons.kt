package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList

private val SkeletonTextShape = ContinuousRoundedRectangle(5.dp)
private val SkeletonSongCoverShape = ContinuousRoundedRectangle(6.dp)
private val SkeletonChatBubbleShape = ContinuousRoundedRectangle(18.dp)

/** 统一骨架块：仅在绘制期读取 [LocalShimmerProgress]，120fps 零重组。 */
@Composable
fun SkeletonBox(
    modifier: Modifier,
    shape: Shape = SkeletonTextShape,
) {
    val placeholder = skeletonPlaceholderColor(LocalGlassColors.current.isDark)
    Box(
        modifier = modifier
            .clip(shape)
            .background(placeholder)
            .shimmerEffect(),
    )
}

/** 与 [SongListItem] 几何 1:1 齐平的歌曲行骨架（60dp 最小高 + 48dp 6dp圆角封面 + 双行文案 + 对齐分割线）。 */
@Composable
fun SkeletonSongRow(
    modifier: Modifier = Modifier,
    showIndex: Boolean = false,
    showArtwork: Boolean = true,
    artworkSize: Dp = 48.dp,
    artworkCornerRadius: Dp = 6.dp,
    horizontalPadding: Dp = 16.dp,
    showDivider: Boolean = true,
    titleWidthFraction: Float = 0.62f,
    subtitleWidthFraction: Float = 0.38f,
) {
    val coverShape = if (artworkCornerRadius == 6.dp) SkeletonSongCoverShape
    else ContinuousRoundedRectangle(artworkCornerRadius)
    val dividerStart = horizontalPadding +
        (if (showIndex) 42.dp else 0.dp) +
        (if (showArtwork) artworkSize + 12.dp else 0.dp)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = horizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showIndex) {
                Box(modifier = Modifier.width(34.dp), contentAlignment = Alignment.Center) {
                    SkeletonBox(modifier = Modifier.width(16.dp).height(13.dp))
                }
                Spacer(Modifier.width(8.dp))
            }
            if (showArtwork) {
                SkeletonBox(
                    modifier = Modifier.size(artworkSize),
                    shape = coverShape,
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkeletonBox(modifier = Modifier.fillMaxWidth(titleWidthFraction).height(14.dp))
                SkeletonBox(modifier = Modifier.fillMaxWidth(subtitleWidthFraction).height(11.dp))
            }
            Spacer(Modifier.width(12.dp))
            SkeletonBox(modifier = Modifier.width(18.dp).height(6.dp), shape = Capsule())
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = dividerStart, end = horizontalPadding),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

/** 与歌单/专辑/发现网格卡片 1:1 齐平的方形封面卡骨架。 */
@Composable
fun SkeletonSquareCard(
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    imageBottomGap: Dp = 7.dp,
    titleLines: Int = 2,
    titleMinHeight: Dp = if (titleLines >= 2) 36.dp else 18.dp,
    showSubtitle: Boolean = false,
) {
    Column(modifier = modifier) {
        SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = ContinuousRoundedRectangle(cornerRadius),
        )
        if (titleLines > 0 || showSubtitle) {
            Spacer(Modifier.height(imageBottomGap))
        }
        if (titleLines > 0) {
            Column(
                modifier = Modifier.heightIn(min = titleMinHeight),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkeletonBox(modifier = Modifier.fillMaxWidth(0.84f).height(13.dp))
                if (titleLines >= 2) {
                    SkeletonBox(modifier = Modifier.fillMaxWidth(0.56f).height(13.dp))
                }
            }
        }
        if (showSubtitle) {
            Spacer(Modifier.height(4.dp))
            SkeletonBox(modifier = Modifier.fillMaxWidth(0.46f).height(11.dp))
        }
    }
}

/** 与 `SingerPlazaAvatarCard` 1:1 齐平的圆形歌手头像卡骨架。 */
@Composable
fun SkeletonAvatarCard(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = CircleShape,
        )
        SkeletonBox(modifier = Modifier.fillMaxWidth(0.68f).height(12.dp))
    }
}

/** 与 MV 网格卡（16:10 + 双行文案）1:1 齐平的骨架。 */
@Composable
fun SkeletonMvCard(
    modifier: Modifier = Modifier,
    aspectRatio: Float = 16f / 10f,
    cornerRadius: Dp = 14.dp,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio),
            shape = ContinuousRoundedRectangle(cornerRadius),
        )
        SkeletonBox(modifier = Modifier.fillMaxWidth(0.82f).height(13.dp))
        SkeletonBox(modifier = Modifier.fillMaxWidth(0.48f).height(11.dp))
    }
}

/** 与 `CommentHeaderItem`（36dp 圆形头像 + 昵称/点赞 + 多行正文 + 68dp 缩进分割线）1:1 齐平的评论行骨架。 */
@Composable
fun SkeletonCommentRow(
    showDivider: Boolean = true,
    bodyLines: Int = 2,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            SkeletonBox(modifier = Modifier.size(36.dp), shape = CircleShape)
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonBox(modifier = Modifier.width(96.dp).height(12.dp))
                    SkeletonBox(modifier = Modifier.width(34.dp).height(12.dp), shape = Capsule())
                }
                SkeletonBox(modifier = Modifier.fillMaxWidth(0.92f).height(13.dp))
                if (bodyLines >= 2) {
                    SkeletonBox(modifier = Modifier.fillMaxWidth(0.74f).height(13.dp))
                }
                if (bodyLines >= 3) {
                    SkeletonBox(modifier = Modifier.fillMaxWidth(0.46f).height(13.dp))
                }
                SkeletonBox(modifier = Modifier.width(64.dp).height(10.dp))
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 68.dp, end = 20.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

/** 与 `GlasmioGroupedList` 内标准列表行（社交/排行榜/私信列表/屏蔽/曲谱/相关推荐）1:1 齐平的分组骨架卡。 */
@Composable
fun SkeletonGroupedListCard(
    rowCount: Int,
    modifier: Modifier = Modifier,
    leadingSize: Dp = 44.dp,
    leadingCircle: Boolean = true,
    leadingCornerRadius: Dp = 10.dp,
    showRankSlot: Boolean = false,
    showTrailingPill: Boolean = false,
) {
    val colors = LocalGlassColors.current
    val leadingShape = if (leadingCircle) CircleShape else ContinuousRoundedRectangle(leadingCornerRadius)
    GlasmioGroupedList(modifier = modifier) {
        repeat(rowCount) { index ->
            Column(modifier = Modifier.fillMaxWidth()) {
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = colors.separator,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (showRankSlot) {
                        SkeletonBox(modifier = Modifier.width(22.dp).height(14.dp))
                    }
                    if (leadingSize > 0.dp) {
                        SkeletonBox(modifier = Modifier.size(leadingSize), shape = leadingShape)
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth(if (index % 2 == 0) 0.58f else 0.72f)
                                .height(14.dp),
                        )
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth(if (index % 2 == 0) 0.36f else 0.48f)
                                .height(11.dp),
                        )
                    }
                    if (showTrailingPill) {
                        SkeletonBox(modifier = Modifier.width(52.dp).height(26.dp), shape = Capsule())
                    }
                }
            }
        }
    }
}

/** 与私信单会话聊天页 1:1 齐平的左右交替聊天气泡骨架。 */
@Composable
fun SkeletonChatBubbles(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SkeletonBox(modifier = Modifier.width(64.dp).height(10.dp), shape = Capsule())
        }
        val specs = listOf(
            Triple(false, 0.62f, 44.dp),
            Triple(true, 0.48f, 40.dp),
            Triple(false, 0.70f, 58.dp),
            Triple(true, 0.56f, 44.dp),
            Triple(true, 0.38f, 38.dp),
        )
        specs.forEach { (isSelf, widthFrac, h) ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = if (isSelf) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                SkeletonBox(
                    modifier = Modifier
                        .fillMaxWidth(widthFrac)
                        .height(h),
                    shape = SkeletonChatBubbleShape,
                )
            }
        }
    }
}
