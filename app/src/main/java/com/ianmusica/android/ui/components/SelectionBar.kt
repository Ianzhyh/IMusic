package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioIconButton

@Stable
class SelectionState {
    var active by mutableStateOf(false)
        private set

    // O(1) 哈希索引负责 isSelected / count，配合保序列表维持 selectedIds 插入顺序与单测契约
    private val _selectedMap = mutableStateMapOf<String, Unit>()
    private val _selectedOrder = mutableStateListOf<String>()

    val selectedIds: List<String> get() = _selectedOrder
    val count: Int get() = _selectedMap.size

    fun isSelected(songmid: String): Boolean = _selectedMap.containsKey(songmid)

    fun toggle(songmid: String) {
        if (_selectedMap.remove(songmid) != null) {
            _selectedOrder.remove(songmid)
        } else {
            _selectedMap[songmid] = Unit
            _selectedOrder.add(songmid)
        }
    }

    fun selectAll(ids: List<String>) {
        _selectedMap.clear()
        _selectedOrder.clear()
        val unique = ArrayList<String>(ids.size)
        for (id in ids) {
            if (_selectedMap.put(id, Unit) == null) {
                unique.add(id)
            }
        }
        _selectedOrder.addAll(unique)
    }

    fun clearSelection() {
        _selectedMap.clear()
        _selectedOrder.clear()
    }

    fun enter() {
        active = true
    }

    fun exit() {
        active = false
        _selectedMap.clear()
        _selectedOrder.clear()
    }
}

@Composable
fun rememberSelectionState(): SelectionState = remember { SelectionState() }

@Composable
fun SelectionBar(
    count: Int,
    total: Int,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    val colors = LocalGlassColors.current
    val hasSelection = count > 0
    val pageCanvas = if (colors.isDark) colors.groupedBackground else Color.White
    val barBackdrop = rememberCanvasBackdrop { drawRect(pageCanvas) }

    CompositionLocalProvider(LocalIosToolbarActionGroup provides null) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassSurface(
                backdrop = barBackdrop,
                style = GlassSurfaceStyle.Navigation,
                emphasis = if (hasSelection) GlassEmphasis.Prominent else GlassEmphasis.Regular,
                navigationSurfaceColor = if (hasSelection) colors.accent else null,
                shape = Capsule(),
                modifier = Modifier.height(34.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$count",
                        style = IosTypography.footnote.copy(fontWeight = FontWeight.Bold),
                        color = if (hasSelection) Color.White else colors.secondaryContent,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.selection_total_suffix, total),
                        style = IosTypography.caption,
                        color = if (hasSelection) Color.White.copy(alpha = 0.85f) else colors.secondaryContent,
                    )
                }
            }

            SelectionBarButton(
                text = stringResource(
                    if (allSelected) R.string.selection_deselect_all else R.string.selection_select_all,
                ),
                icon = null,
                sfSymbol = if (allSelected) "checkmark.circle.fill" else "checkmark.circle",
                active = allSelected,
                enabled = total > 0,
                onClick = onToggleSelectAll,
            )

            Spacer(Modifier.weight(1f))

            actions()

            GlasmioIconButton(
                onClick = onExit,
                backdrop = barBackdrop,
                style = GlassSurfaceStyle.Navigation,
                size = 34.dp,
                nativeNavigationFlex = true,
            ) {
                SfIcon(
                    systemName = "xmark",
                    contentDescription = stringResource(R.string.selection_exit),
                    tint = colors.content,
                    size = 14.dp,
                    weight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun SelectionBarButton(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    danger: Boolean = false,
    accent: Color = LocalGlassColors.current.accent,
    sfSymbol: String? = null,
) {
    val colors = LocalGlassColors.current
    val pageCanvas = if (colors.isDark) colors.groupedBackground else Color.White
    val buttonBackdrop = rememberCanvasBackdrop { drawRect(pageCanvas) }
    val emphasis = when {
        !enabled -> GlassEmphasis.Regular
        danger -> GlassEmphasis.Prominent
        active -> GlassEmphasis.Prominent
        else -> GlassEmphasis.Regular
    }
    val surfaceColor = when {
        !enabled -> null
        danger -> colors.destructive
        active -> accent
        else -> null
    }
    val contentColor = when {
        !enabled -> colors.tertiaryContent
        danger || active -> Color.White
        else -> colors.content
    }

    CompositionLocalProvider(LocalIosToolbarActionGroup provides null) {
        GlassSurface(
            backdrop = buttonBackdrop,
            style = GlassSurfaceStyle.Navigation,
            emphasis = emphasis,
            navigationSurfaceColor = surfaceColor,
            shape = Capsule(),
            enabled = enabled,
            onClick = onClick,
            nativeNavigationFlex = true,
            modifier = Modifier.height(34.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (sfSymbol != null) {
                    SfIcon(
                        systemName = sfSymbol,
                        contentDescription = null,
                        tint = contentColor,
                        size = 14.dp,
                    )
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = text,
                    style = IosTypography.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                )
            }
        }
    }
}

@Composable
fun SelectionCheckbox(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val bgColorState = animateColorAsState(
        targetValue = if (selected) colors.accent else Color.Transparent,
        animationSpec = tween(180),
        label = "CheckboxBg",
    )
    val borderColorState = animateColorAsState(
        targetValue = if (selected) colors.accent else colors.tertiaryContent,
        animationSpec = tween(180),
        label = "CheckboxBorder",
    )
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .drawBehind {
                val bg = bgColorState.value
                if (bg.alpha > 0.001f) drawCircle(color = bg)
                val strokePx = 1.5.dp.toPx()
                drawCircle(
                    color = borderColorState.value,
                    radius = (size.minDimension - strokePx) * 0.5f,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Checkbox,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = selected,
            enter = scaleIn(SpringPresets.snappy()) + fadeIn(tween(140)),
            exit = scaleOut(SpringPresets.snappy()) + fadeOut(tween(100)),
        ) {
            SfIcon(
                systemName = "checkmark",
                contentDescription = null,
                tint = Color.White,
                size = 12.dp,
                weight = FontWeight.Bold,
            )
        }
    }
}
