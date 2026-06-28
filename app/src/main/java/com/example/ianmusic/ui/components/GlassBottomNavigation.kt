package com.example.ianmusic.ui.components

import android.os.Build
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.example.ianmusic.navigation.Screen
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import com.example.ianmusic.theme.Motion
import com.example.ianmusic.theme.Spacing
import com.example.ianmusic.ui.components.utils.DampedDragAnimation
import com.example.ianmusic.ui.components.utils.InteractiveHighlight
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

data class BottomNavItem(
    val route: Screen,
    val title: String,
    val selectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val unselectedIcon: androidx.compose.ui.graphics.vector.ImageVector
)

val BottomNavItems = listOf(
    BottomNavItem(Screen.Listen, "现在就听", Icons.Filled.Home, Icons.Outlined.Home),
    BottomNavItem(Screen.Browse, "浏览", Icons.Filled.Explore, Icons.Outlined.Explore),
    BottomNavItem(Screen.Library, "资料库", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)
)

private val IconTextGap = Dp(2f)

val LocalLiquidBottomTabScale = compositionLocalOf { 1f }

@androidx.compose.foundation.ExperimentalFoundationApi
@Composable
fun GlassBottomNavigation(
    items: List<BottomNavItem>,
    currentRoute: Screen,
    onItemClick: (BottomNavItem) -> Unit,
    isFloating: Boolean = false,
    isOrbPressed: Boolean = false,
    onFloatingChange: (Boolean) -> Unit = {},
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier
) {
    val isLightTheme = !isSystemInDarkTheme()
    val accentColor = IanMusicTheme.extendedColors.accent
    val containerColor = if (isLightTheme) Color(0xFFFAFAFA).copy(0.4f) else Color(0xFF121212).copy(0.4f)
    
    Box(
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = isFloating,
            label = "FloatingContent",
            transitionSpec = {
                fadeIn(animationSpec = tween(Motion.durationMedium)) togetherWith fadeOut(animationSpec = tween(Motion.durationMedium))
            }
        ) { floating ->
            if (floating) {
                val pressProgress by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (isOrbPressed) 1f else 0f,
                    animationSpec = androidx.compose.animation.core.spring(
                        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                        stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
                    ),
                    label = "orbPress"
                )
                var dragOffset by remember { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { dragOffset = Offset.Zero },
                                onDragEnd = { dragOffset = Offset.Zero },
                                onDragCancel = { dragOffset = Offset.Zero },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffset = dragOffset + dragAmount
                                }
                            )
                        }
                        .graphicsLayer {
                            val progress = pressProgress
                            scaleX = 1f - 0.05f * progress
                            scaleY = 1f - 0.05f * progress
                            val maxOffsetPx = size.width
                            translationX = dampenDragOffset(dragOffset.x, maxOffsetPx)
                            val (scaleXDelta, scaleYDelta) = directionalStretch(dragOffset, 0.15f)
                            scaleX += scaleXDelta
                            scaleY += scaleYDelta
                        }
                        .then(
                            if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { CircleShape },
                                    effects = {
                                        vibrancy()
                                        blur(8f.dp.toPx())
                                        lens(24f.dp.toPx(), 24f.dp.toPx())
                                    },
                                    onDrawSurface = { drawRect(containerColor) }
                                )
                            } else {
                                Modifier.background(containerColor, CircleShape)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val selectedItem = items.find { it.route == currentRoute } ?: items.first()
                    Icon(
                        imageVector = selectedItem.selectedIcon,
                        contentDescription = selectedItem.title,
                        tint = accentColor,
                        modifier = Modifier.size(28.dp)
                    )
                }
            } else {
                val tabsCount = items.size
                val selectedTabIndex = items.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
                
                if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val tabsBackdrop = rememberLayerBackdrop()
                    
                    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                        val density = LocalDensity.current
                        val tabWidth = with(density) {
                            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount
                        }
                        val currentTabWidth by rememberUpdatedState(tabWidth)
                        
                        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
                        val animationScope = rememberCoroutineScope()
                        
                        val offsetAnimation = remember { androidx.compose.animation.core.Animatable(0f) }
                        val panelOffset by remember(density) {
                            derivedStateOf {
                                val fraction = (offsetAnimation.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                                with(density) {
                                    4f.dp.toPx() * kotlin.math.sign(fraction) * androidx.compose.animation.core.EaseOut.transform(kotlin.math.abs(fraction))
                                }
                            }
                        }
                        
                        var currentIndex by remember { mutableIntStateOf(selectedTabIndex) }
                        
                        val dampedDragAnimation = remember(animationScope) {
                            DampedDragAnimation(
                                animationScope = animationScope,
                                initialValue = selectedTabIndex.toFloat(),
                                valueRange = 0f..(tabsCount - 1).toFloat(),
                                visibilityThreshold = 0.001f,
                                initialScale = 1f,
                                pressedScale = 78f / 56f,
                                onDragStarted = {},
                                onDragStopped = {
                                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                                    currentIndex = targetIndex
                                    animateToValue(targetIndex.toFloat())
                                    animationScope.launch {
                                        offsetAnimation.animateTo(
                                            0f,
                                            spring(1f, 300f, 0.5f)
                                        )
                                    }
                                    if (items.indices.contains(targetIndex)) {
                                        onItemClick(items[targetIndex])
                                    }
                                },
                                onDrag = { _, dragAmount ->
                                    updateValue(
                                        (targetValue + dragAmount.x / currentTabWidth * if (isLtr) 1f else -1f)
                                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                                    )
                                    animationScope.launch {
                                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                                    }
                                }
                            )
                        }
                        
                        LaunchedEffect(selectedTabIndex) {
                            snapshotFlow { selectedTabIndex }
                                .collectLatest { index ->
                                    currentIndex = index
                                }
                        }
                        
                        LaunchedEffect(dampedDragAnimation) {
                            snapshotFlow { currentIndex }
                                .drop(1)
                                .collectLatest { index ->
                                    dampedDragAnimation.animateToValue(index.toFloat())
                                }
                        }
                        
                        val interactiveHighlight = remember(animationScope) {
                            InteractiveHighlight(
                                animationScope = animationScope,
                                position = { size, _ ->
                                    Offset(
                                        if (isLtr) (dampedDragAnimation.value + 0.5f) * currentTabWidth + panelOffset
                                        else size.width - (dampedDragAnimation.value + 0.5f) * currentTabWidth + panelOffset,
                                        size.height / 2f
                                    )
                                }
                            )
                        }
                        
                        // Layer 1: Base Row
                        Row(
                            Modifier
                                .graphicsLayer {
                                    translationX = panelOffset
                                }
                                .drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { CircleShape },
                                    effects = {
                                        vibrancy()
                                        blur(8f.dp.toPx())
                                        lens(24f.dp.toPx(), 24f.dp.toPx())
                                    },
                                    layerBlock = {
                                        val progress = dampedDragAnimation.pressProgress
                                        val scale = lerp(1f, 1f + 16f.dp.toPx() / size.width, progress)
                                        scaleX = scale
                                        scaleY = scale
                                    },
                                    onDrawSurface = { drawRect(containerColor) }
                                )
                                .then(interactiveHighlight.modifier)
                                .height(64f.dp)
                                .fillMaxWidth()
                                .padding(4f.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            items.forEachIndexed { index, item ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {
                                            Log.d("NavDebug", "GlassBottomNav onClick: index=$index, item=${items[index].route}")
                                            currentIndex = index
                                            onItemClick(items[index])
                                        }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = item.unselectedIcon,
                                            contentDescription = item.title,
                                            tint = IanMusicTheme.extendedColors.textTertiary,
                                            modifier = Modifier.size(Spacing.xl)
                                        )
                                        Spacer(modifier = Modifier.height(IconTextGap))
                                        Text(
                                            text = item.title,
                                            style = IanMusicTypography.Caption1,
                                            color = IanMusicTheme.extendedColors.textTertiary,
                                            fontWeight = FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                        
                        // Layer 2: Highlighted Row
                        CompositionLocalProvider(
                            LocalLiquidBottomTabScale provides lerp(1f, 1.2f, dampedDragAnimation.pressProgress)
                        ) {
                            Row(
                                Modifier
                                    .clearAndSetSemantics {}
                                    .alpha(0f)
                                    .layerBackdrop(tabsBackdrop)
                                    .graphicsLayer {
                                        translationX = panelOffset
                                    }
                                    .drawBackdrop(
                                        backdrop = backdrop,
                                        shape = { CircleShape },
                                        effects = {
                                            val progress = dampedDragAnimation.pressProgress
                                            vibrancy()
                                            blur(8f.dp.toPx())
                                            lens(
                                                24f.dp.toPx() * progress,
                                                24f.dp.toPx() * progress
                                            )
                                        },
                                        highlight = {
                                            val progress = dampedDragAnimation.pressProgress
                                            Highlight.Default.copy(alpha = progress)
                                        },
                                        onDrawSurface = { drawRect(containerColor) }
                                    )
                                    .then(interactiveHighlight.modifier)
                                    .height(56f.dp)
                                    .fillMaxWidth()
                                    .padding(horizontal = 4f.dp)
                                    .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                items.forEachIndexed { index, item ->
                                    val scale = LocalLiquidBottomTabScale.current
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                            modifier = Modifier.graphicsLayer {
                                                scaleX = scale
                                                scaleY = scale
                                            }
                                        ) {
                                            Icon(
                                                imageVector = item.selectedIcon,
                                                contentDescription = item.title,
                                                tint = accentColor,
                                                modifier = Modifier.size(Spacing.xl)
                                            )
                                            Spacer(modifier = Modifier.height(IconTextGap))
                                            Text(
                                                text = item.title,
                                                style = IanMusicTypography.Caption1,
                                                color = accentColor,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        
                        // Layer 3: Floating indicator pill
                        Box(
                            Modifier
                                .padding(horizontal = 4f.dp)
                                .graphicsLayer {
                                    translationX =
                                        if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                                        else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                                }
                                .then(interactiveHighlight.gestureModifier)
                                .then(dampedDragAnimation.modifier)
                                .drawBackdrop(
                                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                                    shape = { CircleShape },
                                    effects = {
                                        val progress = dampedDragAnimation.pressProgress
                                        lens(
                                            10f.dp.toPx() * progress,
                                            14f.dp.toPx() * progress,
                                            chromaticAberration = true
                                        )
                                    },
                                    highlight = {
                                        val progress = dampedDragAnimation.pressProgress
                                        Highlight.Default.copy(alpha = progress)
                                    },
                                    shadow = {
                                        val progress = dampedDragAnimation.pressProgress
                                        Shadow(alpha = progress)
                                    },
                                    innerShadow = {
                                        val progress = dampedDragAnimation.pressProgress
                                        InnerShadow(
                                            radius = 8f.dp * progress,
                                            alpha = progress
                                        )
                                    },
                                    layerBlock = {
                                        scaleX = dampedDragAnimation.scaleX
                                        scaleY = dampedDragAnimation.scaleY
                                        val velocity = dampedDragAnimation.velocity / 10f
                                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                                    },
                                    onDrawSurface = {
                                        val progress = dampedDragAnimation.pressProgress
                                        drawRect(
                                            if (isLightTheme) Color.Black.copy(0.1f)
                                            else Color.White.copy(0.1f),
                                            alpha = 1f - progress
                                        )
                                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                                    }
                                )
                                .height(56f.dp)
                                .fillMaxWidth(1f / tabsCount)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items.forEach { item ->
                            val selected = item.route == currentRoute
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable { onItemClick(item) },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.title,
                                        tint = if (selected) accentColor else IanMusicTheme.extendedColors.textTertiary,
                                        modifier = Modifier.size(Spacing.xl)
                                    )
                                    Spacer(modifier = Modifier.height(IconTextGap))
                                    Text(
                                        text = item.title,
                                        style = IanMusicTypography.Caption1,
                                        color = if (selected) accentColor else IanMusicTheme.extendedColors.textTertiary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
