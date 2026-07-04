package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight

@Composable
fun SleepTimerDialog(
    onDismiss: () -> Unit,
    onTimerSet: (Int) -> Unit,
    backdrop: Backdrop? = null
) {
    val options = listOf(
        0 to "关闭",
        15 to "15分钟",
        30 to "30分钟",
        45 to "45分钟",
        60 to "60分钟",
        90 to "90分钟"
    )
    var selectedOption by remember { mutableStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val isLightTheme = !androidx.compose.foundation.isSystemInDarkTheme()
        val containerColor =
            if (isLightTheme) Color(0xFFFAFAFA).copy(0.6f)
            else Color(0xFF121212).copy(0.4f)
            
            val textColor = if (isLightTheme) Color.Black else Color.White

        Box(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .padding(horizontal = 24.dp)
                .then(
                    if (backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedCornerShape(24.dp) },
                            effects = {
                                colorControls(
                                    brightness = if (isLightTheme) 0.2f else 0f,
                                    saturation = 1.5f
                                )
                                blur(if (isLightTheme) 16f.dp.toPx() else 8f.dp.toPx())
                                lens(24f.dp.toPx(), 48f.dp.toPx(), depthEffect = true)
                            },
                            highlight = { Highlight.Plain },
                            onDrawSurface = { drawRect(containerColor) }
                        )
                    } else {
                        Modifier.background(IanMusicTheme.extendedColors.surfaceSecondary, RoundedCornerShape(24.dp))
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Text(
                    text = "睡眠定时",
                    style = IanMusicTypography.Title2.copy(fontWeight = FontWeight.Bold),
                    color = textColor,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    options.forEachIndexed { index, (minutes, label) ->
                        val isSelected = selectedOption == minutes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedOption = minutes }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = IanMusicTypography.Body.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal),
                                color = if (isSelected) IanMusicTheme.extendedColors.accent else textColor
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = IanMusicTheme.extendedColors.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (index < options.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .padding(horizontal = 16.dp)
                                    .background(textColor.copy(alpha = 0.1f))
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidButton(
                        onClick = onDismiss,
                        backdrop = LocalGlassBackdrop.current,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "取消",
                            style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                            color = textColor
                        )
                    }
                    LiquidButton(
                        onClick = { onTimerSet(selectedOption) },
                        backdrop = LocalGlassBackdrop.current,
                        tint = IanMusicTheme.extendedColors.accent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "确定",
                            style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
