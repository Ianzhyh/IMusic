package com.ianmusica.android.ui.components.settings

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
import com.ianmusica.android.ui.components.IanMusicSlider
import com.ianmusica.android.ui.components.LiquidSlider
import com.ianmusica.android.ui.components.LiquidToggle
import com.ianmusica.android.ui.components.LocalGlassBackdrop

@Composable
internal fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = IanMusicTypography.Footnote.copy(fontWeight = FontWeight.SemiBold),
            color = IanMusicTheme.extendedColors.textSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        content()
    }
}

@Composable
internal fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.5f))
            .border(
                0.5.dp,
                IanMusicTheme.extendedColors.surfaceTertiary.copy(alpha = 0.3f),
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        content = content
    )
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        color = IanMusicTheme.extendedColors.surfaceTertiary.copy(alpha = 0.3f),
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
internal fun SettingsIcon(icon: ImageVector, color: Color) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.15f)),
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
    Row(verticalAlignment = Alignment.CenterVertically) {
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
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onToggle(!isChecked) }
            )
            .padding(vertical = 4.dp),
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
                Text(
                    text = description,
                    style = IanMusicTypography.Caption1,
                    color = IanMusicTheme.extendedColors.textSecondary
                )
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
                    checkedTrackColor = IanMusicTheme.extendedColors.accent,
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
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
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
            Text(
                text = description,
                style = IanMusicTypography.Caption1,
                color = IanMusicTheme.extendedColors.textSecondary
            )
        }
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
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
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
                style = IanMusicTypography.Caption1,
                color = IanMusicTheme.extendedColors.textSecondary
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
    backdrop: com.kyant.backdrop.Backdrop?,
    onValueChange: (Float) -> Unit
) {
    // localValue 缓冲拖拽期间的 UI 状态，拖拽中不写 DataStore
    // 这断开了拖拽→DataStore→ViewModel→recompose→LaunchedEffect的干扰环路
    var localValue by remember { mutableStateOf(value) }

    // 外部 value 变化时（首次进入、其他页面远程修改等）同步到 localValue
    LaunchedEffect(value) {
        localValue = value
    }

    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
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
                text = "%.2f".format(localValue),
                style = IanMusicTypography.Caption1,
                color = IanMusicTheme.extendedColors.textSecondary
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = description,
            style = IanMusicTypography.Caption2,
            color = IanMusicTheme.extendedColors.textSecondary,
            lineHeight = 14.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (backdrop != null) {
            LiquidSlider(
                value = { localValue },
                onValueChange = { localValue = it },   // 拖拽中只更新本地 UI
                onValueChangeFinished = { onValueChange(localValue) }, // 松手才写 DataStore
                valueRange = valueRange,
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
