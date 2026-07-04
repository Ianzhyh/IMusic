package com.ianmusica.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ianmusica.android.R
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.ui.components.LiquidButton
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight

@Composable
internal fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var newPlaylistName by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val backdrop = LocalGlassBackdrop.current
        val isLightTheme = !isSystemInDarkTheme()
        val containerColor =
            if (isLightTheme) Color(0xFFFAFAFA).copy(0.6f)
            else Color(0xFF121212).copy(0.4f)
        val textColor = IanMusicTheme.extendedColors.textPrimary

        androidx.compose.foundation.layout.Box(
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
                    text = stringResource(R.string.lib_new_playlist),
                    style = IanMusicTypography.Title2.copy(fontWeight = FontWeight.Bold),
                    color = textColor,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(textColor.copy(alpha = 0.1f))
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    BasicTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        singleLine = true,
                        textStyle = IanMusicTypography.Body.copy(color = textColor),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        decorationBox = { innerTextField ->
                            if (newPlaylistName.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.lib_enter_playlist_name),
                                    style = IanMusicTypography.Body,
                                    color = textColor.copy(alpha = 0.6f)
                                )
                            }
                            innerTextField()
                        }
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidButton(
                        onClick = onDismiss,
                        backdrop = backdrop,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            stringResource(R.string.action_cancel),
                            style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                            color = textColor
                        )
                    }
                    LiquidButton(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                onConfirm(newPlaylistName)
                            }
                        },
                        backdrop = backdrop,
                        tint = IanMusicTheme.extendedColors.accent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            stringResource(R.string.action_confirm),
                            style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ImportPlaylistDialog(
    isImporting: Boolean,
    importStatus: String,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var importUrl by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val backdrop = LocalGlassBackdrop.current
        val isLightTheme = !isSystemInDarkTheme()
        val containerColor =
            if (isLightTheme) Color(0xFFFAFAFA).copy(0.6f)
            else Color(0xFF121212).copy(0.4f)
        val textColor = IanMusicTheme.extendedColors.textPrimary

        androidx.compose.foundation.layout.Box(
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
                    text = "导入 QQ 音乐歌单",
                    style = IanMusicTypography.Title2.copy(fontWeight = FontWeight.Bold),
                    color = textColor,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    text = "粘贴 QQ 音乐歌单分享链接或歌单 ID",
                    style = IanMusicTypography.Footnote,
                    color = textColor.copy(alpha = 0.6f),
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(textColor.copy(alpha = 0.1f))
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    BasicTextField(
                        value = importUrl,
                        onValueChange = { importUrl = it },
                        singleLine = false,
                        maxLines = 3,
                        textStyle = IanMusicTypography.Body.copy(color = textColor),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        decorationBox = { innerTextField ->
                            if (importUrl.isEmpty()) {
                                Text(
                                    text = "https://i.y.qq.com/... 或歌单 ID",
                                    style = IanMusicTypography.Body,
                                    color = textColor.copy(alpha = 0.6f)
                                )
                            }
                            innerTextField()
                        }
                    )
                }
                if (importStatus.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isSuccess = importStatus.startsWith("导入成功")
                        Icon(
                            imageVector = if (isSuccess) Icons.Rounded.Check else Icons.Rounded.Close,
                            contentDescription = null,
                            tint = if (isSuccess) IanMusicTheme.extendedColors.accent else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = importStatus,
                            style = IanMusicTypography.Footnote,
                            color = if (isSuccess) IanMusicTheme.extendedColors.accent else MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (isImporting) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp)),
                        color = IanMusicTheme.extendedColors.accent,
                        trackColor = textColor.copy(alpha = 0.1f)
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidButton(
                        onClick = {
                            if (!isImporting) {
                                onDismiss()
                            }
                        },
                        backdrop = backdrop,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "关闭",
                            style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                            color = textColor
                        )
                    }
                    LiquidButton(
                        onClick = {
                            if (!isImporting && importUrl.isNotBlank()) {
                                onImport(importUrl)
                            }
                        },
                        backdrop = backdrop,
                        tint = IanMusicTheme.extendedColors.accent,
                        isInteractive = !isImporting && importUrl.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "导入",
                            style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
