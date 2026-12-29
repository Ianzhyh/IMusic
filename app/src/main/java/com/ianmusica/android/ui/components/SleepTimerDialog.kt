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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
 *
 * 开关与选中档位由调用方传入的 [timerActive] / [remainingMs] 驱动 —— 旧实现用本地
 * `remember` 存开关，每次打开弹窗都会重置成「未开启」，即使定时器仍在跑。
 */
@Composable
fun SleepTimerDialog(
    onDismiss: () -> Unit,
    onTimerSet: (Int) -> Unit,
    playUntilEndActive: Boolean = false,
    onPlayUntilEndChange: (Boolean) -> Unit = {},
    fadeOutEnabled: Boolean = true,
    onFadeOutChange: (Boolean) -> Unit = {},
    /** 分钟定时是否生效（由 ViewModel 的 activeFlow 推导）。 */
    timerActive: Boolean = false,
    /** 分钟定时剩余毫秒数；0 = 未设置或已到期。 */
    remainingMs: Long = 0L,
    @Suppress("UNUSED_PARAMETER") backdrop: Backdrop? = null,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current

    val options = remember { listOf(10, 20, 30, 45, 60, 90) }
    // 选中档位跟随实际剩余时间：定时在跑时高亮「设定时的档位」，否则默认 30
    var selectedOption by remember { mutableIntStateOf(30) }

    var showCustomTimeDialog by remember { mutableStateOf(false) }
    var customTimeInput by remember { mutableStateOf(TextFieldValue("")) }

    val remainingMinutes = remember(remainingMs) {
        if (remainingMs <= 0L) 0 else ((remainingMs + 59_999L) / 60_000L).toInt()
    }
    // 定时生效期间，把选中档位对齐到最接近的预设档，避免「已开启但高亮在 30」
    LaunchedEffect(timerActive, remainingMinutes) {
        if (timerActive && remainingMinutes > 0) {
            val nearest = options.minByOrNull { kotlin.math.abs(it - remainingMinutes) } ?: remainingMinutes
            selectedOption = nearest
        }
    }

    val titleText = stringResource(R.string.sleep_timer_title)
    val selectTimeText = stringResource(R.string.sleep_timer_select_time)
    val customText = stringResource(R.string.sleep_timer_custom)
    val finishSongText = stringResource(R.string.sleep_timer_finish_song)
    val fadeOutTitleText = stringResource(R.string.sleep_timer_fade_out)
    val fadeOutDescText = stringResource(R.string.sleep_timer_fade_out_desc)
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
                .verticalScroll(rememberScrollState())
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
                    subtitle = if (timerActive && remainingMinutes > 0) {
                        stringResource(R.string.sleep_timer_remaining_minutes, remainingMinutes)
                    } else {
                        null
                    },
                    showTopSeparator = false,
                    leading = {
                        SfIcon("moon.zzz", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = timerActive,
                            onCheckedChange = { enabled ->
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
                        val isSelected = selectedOption == min && timerActive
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
                                    onTimerSet(min)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = min.toString(),
                                style = IosTypography.headline,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) androidx.compose.ui.graphics.Color.White else colors.content,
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

                GlasmioListRow(
                    title = fadeOutTitleText,
                    subtitle = fadeOutDescText,
                    showTopSeparator = true,
                    leading = {
                        SfIcon("waveform", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = fadeOutEnabled,
                            onCheckedChange = onFadeOutChange,
                        )
                    },
                    onClick = { onFadeOutChange(!fadeOutEnabled) },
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
