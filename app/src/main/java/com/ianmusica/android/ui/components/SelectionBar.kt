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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import io.github.neoruaa.glasmio.icons.SfIcon

@Stable
class SelectionState {
    var active by mutableStateOf(false)
        private set

    private val _selected = mutableStateListOf<String>()

    val selectedIds: List<String> get() = _selected
    val count: Int get() = _selected.size

    fun isSelected(songmid: String): Boolean = _selected.contains(songmid)

    fun toggle(songmid: String) {
        if (_selected.contains(songmid)) _selected.remove(songmid) else _selected.add(songmid)
    }

    fun selectAll(ids: List<String>) {
        _selected.clear()
        _selected.addAll(ids.distinct())
    }

    fun clearSelection() {
        _selected.clear()
    }

    fun enter() {
        active = true
    }

    fun exit() {
        active = false
        _selected.clear()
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

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .clip(Capsule())
                .background(if (hasSelection) colors.accent else colors.segmentedControlBackground)
                .padding(horizontal = 12.dp),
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

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.segmentedControlBackground)
                .clickable(role = Role.Button, onClick = onExit),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "xmark",
                contentDescription = stringResource(R.string.selection_exit),
                tint = colors.secondaryContent,
                size = 14.dp,
                weight = FontWeight.SemiBold,
            )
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
    val bg = when {
        danger -> colors.destructive.copy(alpha = 0.14f)
        active -> accent.copy(alpha = 0.16f)
        else -> colors.segmentedControlBackground
    }
    val contentColor = when {
        !enabled -> colors.tertiaryContent
        danger -> colors.destructive
        active -> accent
        else -> colors.content
    }

    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(Capsule())
            .background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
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

@Composable
fun SelectionCheckbox(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.accent else Color.Transparent,
        animationSpec = tween(180),
        label = "CheckboxBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.tertiaryContent,
        animationSpec = tween(180),
        label = "CheckboxBorder",
    )
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(1.5.dp, borderColor, CircleShape)
            .clickable(role = Role.Checkbox, onClick = onClick),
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
