package com.ianmusica.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ianmusica.android.theme.Corners
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography

/**
 * 胶囊分段控件（搜索的类型切换 / 资料库的分组切换）。
 *
 * 视觉对齐桌面端：选中项用 **主色**填充（`var(--color-primary)`）+ 白字，
 * 未选中是低对比的玻璃底 + 次级文字。
 *
 * 之前的实现是「深灰底上再盖一层浅灰」（surfaceTertiary 0.9 叠在 surfaceSecondary 0.6 上），
 * 两者明度太接近，选中态几乎看不出来，整块显得又闷又重 —— 已改掉。
 *
 * @param horizontalPadding 组件自身的左右外边距。默认 20dp，与页面其它元素对齐。
 */
@Composable
fun AppleMusicSegmentedControl(
    tabs: List<String>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: androidx.compose.ui.unit.Dp = 20.dp
) {
    val colors = IanMusicTheme.extendedColors

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = horizontalPadding)
            .clip(Corners.full)
            // 轨道用很轻的底色 + 一圈描边：比实心灰块透气得多
            .background(colors.glassBg)
            .border(0.5.dp, colors.glassBorder, Corners.full)
            // 静态边缘柔光（轨道不可点击）
            .flatGlassLight(Corners.full)
            .padding(3.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val itemWidth = maxWidth / tabs.size

            // 滑动胶囊指示器
            val animatedOffsetState = animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "segmentIndicatorOffset"
            )

            Box(
                modifier = Modifier
                    .width(itemWidth)
                    .fillMaxHeight()
                    .offset { androidx.compose.ui.unit.IntOffset(animatedOffsetState.value.roundToPx(), 0) }
                    .clip(Corners.full)
                    // 选中态用动态主色：与开关/滑块/选中项保持同一套强调色
                    .background(IanMusicTheme.primary)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEachIndexed { index, title ->
                    val selected = index == selectedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (selected) Color.White else colors.textSecondary,
                        animationSpec = tween(durationMillis = 200),
                        label = "segmentTextColor"
                    )

                    // 每个标签复用自身 interactionSource，触点柔光跟随按下位置
                    val source = remember { MutableInteractionSource() }
                    val pressed by source.collectIsPressedAsState()
                    val pressProgress = animateFloatAsState(
                        targetValue = if (pressed) 1f else 0f,
                        animationSpec = spring(dampingRatio = 0.5f, stiffness = 300f),
                        label = "segmentLabelPress"
                    ).value
                    val pressPos = rememberPressPosition(source)

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(Corners.full)
                            // 标签自身不画边缘光，避免每段一圈白边；只加触点柔光
                            .glassPressGlow(Corners.full, { pressProgress }, { pressPos })
                            .clickable(
                                interactionSource = source,
                                indication = null,
                                onClick = { onTabSelected(index) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            style = IanMusicTypography.Footnote,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
