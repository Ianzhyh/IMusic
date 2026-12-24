package com.ianmusica.android.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ianmusica.android.ui.components.liquidPressFeedback
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.glasmioGroupedListSeparator

/**
 * iOS 27 原生风格下拉选择行：`GlasmioListRow` + `GlasmioMenu`（带对勾选中态与跨窗口折射）。
 */
@Composable
fun <T> SettingsChoiceRow(
    title: String,
    valueLabel: String,
    options: List<Pair<T, String>>,
    current: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    @Suppress("UNUSED_PARAMETER") icon: ImageVector? = null,
    sfSymbol: String? = null,
    showTopSeparator: Boolean = true,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = LocalGlassColors.current
    val menuBackdrop = LocalBlurBackdrop.current

    GlasmioListRow(
        title = title,
        subtitle = description?.takeIf { it.isNotBlank() },
        systemName = sfSymbol,
        showTopSeparator = showTopSeparator,
        enabled = enabled,
        showDisclosure = false,
        onClick = if (enabled) ({ expanded = true }) else null,
        modifier = modifier,
        trailing = {
            GlasmioMenu(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                itemCount = options.size,
                backdrop = menuBackdrop,
                anchor = { onOpen ->
                    val anchorInteraction = remember { MutableInteractionSource() }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .liquidPressFeedback(anchorInteraction, pressedScale = 0.94f, pressedAlpha = 0.72f)
                            .clickable(
                                enabled = enabled,
                                interactionSource = anchorInteraction,
                                indication = null,
                                role = Role.Button,
                                onClick = onOpen,
                            ),
                    ) {
                        Text(
                            text = valueLabel,
                            style = IosTypography.body,
                            color = colors.secondaryContent,
                        )
                        SfIcon(
                            systemName = "chevron.up.chevron.down",
                            contentDescription = null,
                            tint = colors.tertiaryContent,
                            size = 13.dp,
                        )
                    }
                },
            ) { childBackdrop, close ->
                options.forEach { (optionValue, label) ->
                    GlasmioMenuItem(
                        title = label,
                        checked = optionValue == current,
                        backdrop = childBackdrop,
                        onClick = {
                            close()
                            if (optionValue != current) onSelect(optionValue)
                        },
                    )
                }
            }
        },
    )
}

/**
 * Glasmio 分组列表内的滑块行：上方标题 + 当前数值（主色强调），下方原生液态 `GlasmioSlider`。
 */
@Composable
internal fun GlasmioSettingsSliderRow(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    systemName: String? = null,
    showTopSeparator: Boolean = true,
    valueLabel: (Float) -> String = { "%.2f".format(it) },
) {
    val colors = LocalGlassColors.current
    var localValue by remember(valueRange) { mutableFloatStateOf(value.coerceIn(valueRange)) }
    LaunchedEffect(value) {
        localValue = value.coerceIn(valueRange)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glasmioGroupedListSeparator(colors.separator, visible = showTopSeparator, horizontalInset = 16.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (systemName != null) {
                SfIcon(
                    systemName = systemName,
                    contentDescription = null,
                    size = 21.dp,
                    tint = colors.accent,
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = title,
                style = IosTypography.body,
                color = colors.content,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueLabel(localValue),
                style = IosTypography.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
            )
        }
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = description,
                style = IosTypography.caption,
                color = colors.secondaryContent,
            )
        }
        Spacer(Modifier.height(4.dp))
        GlasmioSlider(
            value = localValue,
            onValueChange = { localValue = it },
            onValueChangeFinished = { onValueChange(localValue) },
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 保留旧符号名供兼容调用方使用。 */
@Composable
internal fun SettingsRowIcon(
    icon: ImageVector?,
    sfSymbol: String?,
    tint: Color,
    alpha: Float = 1f,
) {
    if (sfSymbol != null) {
        SfIcon(
            systemName = sfSymbol,
            contentDescription = null,
            tint = tint.copy(alpha = alpha),
            size = 22.dp,
        )
    } else if (icon != null) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint.copy(alpha = alpha),
            modifier = Modifier.padding(1.dp),
        )
    }
}
