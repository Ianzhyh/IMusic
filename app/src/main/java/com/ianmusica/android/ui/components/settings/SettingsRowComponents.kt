package com.ianmusica.android.ui.components.settings

import com.ianmusica.android.ui.icons.IanIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.theme.isLightThemeNow
import com.ianmusica.android.ui.components.GlassRole
import com.ianmusica.android.ui.components.IanMusicSlider
import com.ianmusica.android.ui.components.LiquidSlider
import com.ianmusica.android.ui.components.LiquidToggle
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.ianmusica.android.ui.components.bounceClick
import com.ianmusica.android.ui.components.glassSurface

@Composable
internal fun SettingsSection(
    title: String,
    /* 二级页模式：顶栏已经显示该组名，这里不再重复画一次小标题。 */
    showTitle: Boolean = true,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTitle) {
            Text(
                text = title,
                style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = IanMusicTheme.extendedColors.textSecondary,
                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
            )
        }
        content()
    }
}

@Composable
internal fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val backdrop = LocalGlassBackdrop.current
    val shape = RoundedCornerShape(20.dp)
    val colors = IanMusicTheme.extendedColors
    val isLight = isLightThemeNow()
    val cardTint = if (isLight) MelodixColors.LightGlassContainer else MelodixColors.GlassContainer

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassSurface(
                backdrop = backdrop,
                shape = shape,
                role = GlassRole.Control,
                tint = cardTint
            )
            .border(0.5.dp, colors.glassBorder, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content
    )
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        color = IanMusicTheme.extendedColors.glassBorder,
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = 44.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)
    )
}

@Composable
internal fun SettingsIcon(icon: ImageVector, color: Color) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(0.5.dp, color.copy(alpha = 0.28f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun SettingsRowWithIcon(icon: ImageVector, iconColor: Color, title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(icon, iconColor)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = IanMusicTypography.Headline,
            color = IanMusicTheme.extendedColors.textPrimary
        )
    }
}

@Composable
internal fun SettingsToggleRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    description: String,
    isChecked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .bounceClick(scaleDown = 0.98f) { onToggle(!isChecked) }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(icon, iconColor)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = IanMusicTheme.extendedColors.textPrimary
                )
                if (description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = description,
                        style = IanMusicTypography.Caption1,
                        color = IanMusicTheme.extendedColors.textSecondary,
                        lineHeight = 16.sp
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        val backdrop = LocalGlassBackdrop.current
        if (backdrop != null) {
            LiquidToggle(
                selected = { isChecked },
                onSelect = onToggle,
                backdrop = backdrop
            )
        } else {
            Switch(
                checked = isChecked,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = IanMusicTheme.primary,
                    uncheckedThumbColor = IanMusicTheme.extendedColors.textTertiary,
                    uncheckedTrackColor = IanMusicTheme.extendedColors.surfaceTertiary
                )
            )
        }
    }
}

@Composable
internal fun SettingsActionRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .bounceClick { onClick() }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(icon, iconColor)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = IanMusicTheme.extendedColors.textPrimary
            )
            if (description.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = IanMusicTypography.Caption1,
                    color = IanMusicTheme.extendedColors.textSecondary,
                    lineHeight = 16.sp
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = IanIcons.KeyboardArrowRight,
            contentDescription = null,
            tint = IanMusicTheme.extendedColors.textTertiary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
internal fun SettingsSliderRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(icon, iconColor)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = IanMusicTheme.extendedColors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${(value * 100).toInt()}%",
                style = IanMusicTypography.Caption1.copy(fontWeight = FontWeight.SemiBold),
                color = IanMusicTheme.primary
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        IanMusicSlider(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            trackHeight = 4.dp,
            thumbRadius = 8.dp,
            activeColor = iconColor,
            inactiveColor = IanMusicTheme.extendedColors.surfaceTertiary
        )
    }
}

@Composable
internal fun LiquidSettingsSliderRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    description: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop?,
    onValueChange: (Float) -> Unit,
    /**
     * 数值显示格式。
     *
     * 之前写死 `"%.2f".format(localValue)` —— 字号显示成「34.00」、缩放显示成「1.00」，
     * 读不出单位也分不清「34 是 sp 还是倍数」。MeiloX 的 `AppearanceChoice`
     * 是让每行自己给 `valueLabel`（如 `"${(it * 100).toInt()}%"`），这里对齐同一做法。
     */
    valueLabel: (Float) -> String = { "%.2f".format(it) },
) {
    var localValue by remember { mutableStateOf(value) }

    LaunchedEffect(value) {
        localValue = value
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(icon, iconColor)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = IanMusicTheme.extendedColors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueLabel(localValue),
                style = IanMusicTypography.Caption1.copy(fontWeight = FontWeight.SemiBold),
                color = IanMusicTheme.primary
            )
        }
        if (description.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = IanMusicTypography.Caption2,
                color = IanMusicTheme.extendedColors.textSecondary,
                lineHeight = 15.sp,
                modifier = Modifier.padding(start = 44.dp)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (backdrop != null) {
            LiquidSlider(
                value = { localValue },
                onValueChange = { localValue = it },
                onValueChangeFinished = { onValueChange(localValue) },
                valueRange = valueRange,
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            IanMusicSlider(
                value = ((localValue - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f),
                onValueChange = { fraction ->
                    localValue = valueRange.start + fraction * (valueRange.endInclusive - valueRange.start)
                    onValueChange(localValue)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}