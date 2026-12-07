package com.ianmusica.android.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ianmusica.android.theme.IanMusicTheme
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.GlassDimensions
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

/**
 * 悬浮玻璃圆钮（floating orb）—— Glasmio [GlassSurface] 原生材质。
 *
 * 按钮本身就是一块 Clear 玻璃：按下时透镜放大折射、白色镜面边缘光与内阴影同时上跳，
 * 而不是「半透明圆 + 手画高光」。这正是 iOS 27 控制件的 Clear 配方。
 *
 * @param symbol SF Symbols 语义名（参与透镜折射的真实字形）
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingOrb(
    symbol: SfSymbol,
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressProgress by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "orbPress"
    )
    val orbShape = ContinuousRoundedRectangle(GlassDimensions().iconButtonSize)

    GlassSurface(
        modifier = modifier
            .size(64.dp)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        backdrop = backdrop,
        shape = orbShape,
        emphasis = GlassEmphasis.Regular,
        pressHighlight = { null },
        pressResetKey = pressProgress,
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            symbol = symbol,
            contentDescription = null,
            tint = IanMusicTheme.primary,
            size = 28.dp
        )
    }
}