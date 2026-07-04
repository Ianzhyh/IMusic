package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerDialog(
    onDismiss: () -> Unit,
    onTimerSet: (Int) -> Unit,
    backdrop: Backdrop? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    
    var timerEnabled by remember { mutableStateOf(false) }
    var smartEnabled by remember { mutableStateOf(false) }
    var playUntilEnd by remember { mutableStateOf(false) }
    
    val options = listOf(10, 20, 30, 45, 60, 90)
    var selectedOption by remember { mutableStateOf(30) }
    
    var showCustomTimeDialog by remember { mutableStateOf(false) }
    var customTimeInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = null // We will draw our own drag handle over the glass
    ) {
        val isLightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
        val containerColor = if (isLightTheme) Color.White.copy(alpha = 0.75f) else Color.Black.copy(alpha = 0.65f)
        val textColor = if (isLightTheme) Color.Black else Color.White
        val cardColor = if (isLightTheme) Color.Black.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.08f)
        val circleColor = if (isLightTheme) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.12f)
        
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) },
                            effects = {
                                colorControls(
                                    brightness = if (isLightTheme) 0.3f else -0.1f,
                                    saturation = 1.3f
                                )
                                blur(if (isLightTheme) 32f.dp.toPx() else 48f.dp.toPx())
                            },
                            onDrawSurface = { drawRect(containerColor) }
                        )
                    } else {
                        Modifier.background(containerColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .navigationBarsPadding()
            ) {
                // Drag Handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(textColor.copy(alpha = 0.2f))
                    )
                }

                Text(
                    text = "定时关闭",
                    style = IanMusicTypography.Title2.copy(fontWeight = FontWeight.Bold),
                    color = textColor,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                // Select Time Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardColor)
                        .padding(20.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("选择时间", style = IanMusicTypography.Headline.copy(fontWeight = FontWeight.Bold), color = textColor)
                            if (backdrop != null) {
                                com.ianmusica.android.ui.components.LiquidToggle(
                                    selected = { timerEnabled },
                                    onSelect = { 
                                        timerEnabled = it 
                                        if (it) onTimerSet(selectedOption) else onTimerSet(0)
                                    },
                                    backdrop = backdrop
                                )
                            } else {
                                Switch(
                                    checked = timerEnabled,
                                    onCheckedChange = { 
                                        timerEnabled = it 
                                        if (it) onTimerSet(selectedOption) else onTimerSet(0)
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = IanMusicTheme.extendedColors.accent,
                                        uncheckedThumbColor = textColor.copy(alpha = 0.5f),
                                        uncheckedTrackColor = cardColor,
                                        uncheckedBorderColor = Color.Transparent
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            options.forEach { min ->
                                val isSelected = selectedOption == min && timerEnabled
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) IanMusicTheme.extendedColors.accent else circleColor)
                                        .clickable { 
                                            selectedOption = min
                                            timerEnabled = true
                                            onTimerSet(min)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = min.toString(),
                                        style = IanMusicTypography.Headline.copy(fontWeight = FontWeight.Medium),
                                        color = if (isSelected) Color.White else textColor
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Text(
                            text = "自定义",
                            style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                            color = textColor.copy(alpha = 0.6f),
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { showCustomTimeDialog = true }
                                )
                                .padding(8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Smart Close Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardColor)
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("智能关闭", style = IanMusicTypography.Headline.copy(fontWeight = FontWeight.Bold), color = textColor)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("根据睡眠状况动态调整定时", style = IanMusicTypography.Footnote, color = textColor.copy(alpha = 0.5f))
                        }
                        if (backdrop != null) {
                            com.ianmusica.android.ui.components.LiquidToggle(
                                selected = { smartEnabled },
                                onSelect = { smartEnabled = it },
                                backdrop = backdrop
                            )
                        } else {
                            Switch(
                                checked = smartEnabled,
                                onCheckedChange = { smartEnabled = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = IanMusicTheme.extendedColors.accent,
                                    uncheckedThumbColor = textColor.copy(alpha = 0.5f),
                                    uncheckedTrackColor = cardColor,
                                    uncheckedBorderColor = Color.Transparent
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Play Until End
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { playUntilEnd = !playUntilEnd }
                        )
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (playUntilEnd) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = "Play until end",
                        tint = if (playUntilEnd) IanMusicTheme.extendedColors.accent else textColor.copy(alpha = 0.3f),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "播完整首歌再停止播放",
                        style = IanMusicTypography.Body,
                        color = textColor.copy(alpha = 0.6f)
                    )
                }
                
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
        
        if (showCustomTimeDialog) {
            AlertDialog(
                onDismissRequest = { showCustomTimeDialog = false },
                title = { Text("自定义时间", color = textColor) },
                text = {
                    OutlinedTextField(
                        value = customTimeInput,
                        onValueChange = { if (it.isEmpty() || it.all { char -> char.isDigit() }) customTimeInput = it },
                        label = { Text("分钟", color = textColor.copy(alpha = 0.5f)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = textColor,
                            unfocusedTextColor = textColor,
                            focusedBorderColor = IanMusicTheme.extendedColors.accent,
                            unfocusedBorderColor = textColor.copy(alpha = 0.3f),
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        )
                    )
                },
                confirmButton = {
                    TextButton(onClick = { 
                        val min = customTimeInput.toIntOrNull()
                        if (min != null && min > 0) {
                            selectedOption = min
                            timerEnabled = true
                            onTimerSet(min)
                        }
                        showCustomTimeDialog = false
                    }) { Text("确定", color = IanMusicTheme.extendedColors.accent) }
                },
                dismissButton = {
                    TextButton(onClick = { showCustomTimeDialog = false }) { Text("取消", color = textColor.copy(alpha = 0.6f)) }
                },
                containerColor = if (isLightTheme) Color(0xFFFAFAFA) else Color(0xFF1E1E1E)
            )
        }
    }
}
