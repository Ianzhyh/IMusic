package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

/**
 * 睡眠定时弹窗（基于 [GlasmioBottomSheet] + [GlasmioGroupedList] + [GlasmioAlertDialog]）。
 */
@Composable
fun SleepTimerDialog(
    onDismiss: () -> Unit,
    onTimerSet: (Int) -> Unit,
    playUntilEndActive: Boolean = false,
    onPlayUntilEndChange: (Boolean) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") backdrop: Backdrop? = null,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current

    var timerEnabled by remember { mutableStateOf(false) }
    val options = remember { listOf(10, 20, 30, 45, 60, 90) }
    var selectedOption by remember { mutableIntStateOf(30) }

    var showCustomTimeDialog by remember { mutableStateOf(false) }
    var customTimeInput by remember { mutableStateOf(TextFieldValue("")) }

    val titleText = stringResource(R.string.sleep_timer_title)
    val selectTimeText = stringResource(R.string.sleep_timer_select_time)
    val customText = stringResource(R.string.sleep_timer_custom)
    val finishSongText = stringResource(R.string.sleep_timer_finish_song)
    val customTimeText = stringResource(R.string.sleep_timer_custom_time)
    val minutesText = stringResource(R.string.sleep_timer_minutes)
    val confirmText = stringResource(R.string.action_confirm)
    val cancelText = stringResource(R.string.action_cancel)

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = titleText,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = titleText,
                style = IosTypography.title3,
                fontWeight = FontWeight.Bold,
                color = colors.content,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )

            GlasmioGroupedList {
                GlasmioListRow(
                    title = selectTimeText,
                    showTopSeparator = false,
                    leading = {
                        SfIcon("moon.zzz", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = timerEnabled,
                            onCheckedChange = { enabled ->
                                timerEnabled = enabled
                                if (enabled) onTimerSet(selectedOption) else onTimerSet(0)
                            },
                        )
                    },
                )

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = colors.separator,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    options.forEach { min ->
                        val isSelected = selectedOption == min && timerEnabled
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) colors.accent
                                    else colors.content.copy(alpha = if (colors.isDark) 0.12f else 0.08f),
                                )
                                .clickable(role = Role.Button) {
                                    selectedOption = min
                                    timerEnabled = true
                                    onTimerSet(min)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = min.toString(),
                                style = IosTypography.headline,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) androidx.compose.material3.MaterialTheme.colorScheme.onPrimary else colors.content,
                            )
                        }
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = colors.separator,
                )

                GlasmioListRow(
                    title = customText,
                    showTopSeparator = false,
                    leading = {
                        SfIcon("clock", null, tint = colors.accent, size = 19.dp)
                    },
                    showDisclosure = true,
                    onClick = {
                        customTimeInput = TextFieldValue("")
                        showCustomTimeDialog = true
                    },
                )
            }

            Spacer(Modifier.height(12.dp))

            GlasmioGroupedList {
                GlasmioListRow(
                    title = finishSongText,
                    showTopSeparator = false,
                    leading = {
                        SfIcon("music.note", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = playUntilEndActive,
                            onCheckedChange = onPlayUntilEndChange,
                        )
                    },
                    onClick = { onPlayUntilEndChange(!playUntilEndActive) },
                )
            }

            Spacer(Modifier.height(18.dp))
        }
    }

    if (showCustomTimeDialog) {
        val parsedMinutes = customTimeInput.text.toIntOrNull()
        GlasmioAlertDialog(
            onDismissRequest = { showCustomTimeDialog = false },
            title = customTimeText,
            visible = true,
            buttons = listOf(
                GlasmioAlertButtonSpec(
                    label = cancelText,
                    onClick = { showCustomTimeDialog = false },
                    role = GlasmioAlertButtonRole.Cancel,
                ),
                GlasmioAlertButtonSpec(
                    label = confirmText,
                    enabled = parsedMinutes != null && parsedMinutes > 0,
                    onClick = {
                        if (parsedMinutes != null && parsedMinutes > 0) {
                            selectedOption = parsedMinutes
                            timerEnabled = true
                            onTimerSet(parsedMinutes)
                        }
                        showCustomTimeDialog = false
                    },
                ),
            ),
        ) {
            GlasmioAlertFieldGroup {
                GlasmioAlertTextField(
                    value = customTimeInput,
                    onValueChange = { next ->
                        if (next.text.isEmpty() || next.text.all { it.isDigit() }) {
                            customTimeInput = next
                        }
                    },
                    placeholder = minutesText,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
    }
}
