package com.example.ianmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.window.DialogProperties
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.ianmusic.network.AudioQuality
import com.example.ianmusic.playback.MusicPlayerViewModel
import com.example.ianmusic.playback.PlaybackUiState
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerOptionsBottomSheet(
    uiState: PlaybackUiState,
    viewModel: MusicPlayerViewModel,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onQualityChange: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showQualityDialog by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val appPreferences = viewModel.appPreferences

    val savedQualityStr by viewModel.audioQualityFlow.collectAsStateWithLifecycle(initialValue = "high")
    val currentQuality = when(savedQualityStr) {
        "lossless" -> AudioQuality.LOSSLESS
        "high" -> AudioQuality.HIGH
        else -> AudioQuality.STANDARD
    }

    val context = androidx.compose.ui.platform.LocalContext.current

    val sheetBgColor = IanMusicTheme.extendedColors.glassBgHeavy.copy(alpha = 0.85f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBgColor,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 8.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f))
            )
        },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
        ) {
            // Song info header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = uiState.currentAlbumUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.currentTitle,
                        style = IanMusicTypography.Title3,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = uiState.currentArtist,
                        style = IanMusicTypography.Subheadline,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(modifier = Modifier.height(16.dp))

            // Options
            OptionItem(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                text = "添加到歌单",
                onClick = {
                    onDismiss()
                    onAddToPlaylist()
                }
            )
            OptionItem(
                icon = Icons.Rounded.Bedtime,
                text = "睡眠定时",
                onClick = {
                    onDismiss()
                    onSleepTimerClick()
                }
            )
            OptionItem(
                icon = Icons.Rounded.Share,
                text = "分享",
                onClick = {
                    onDismiss()
                    val shareIntent = android.content.Intent().apply {
                        action = android.content.Intent.ACTION_SEND
                        putExtra(
                            android.content.Intent.EXTRA_TEXT,
                            "我正在使用IanMusic 听${uiState.currentTitle} - ${uiState.currentArtist}\nhttps://y.qq.com/n/ryqq/songDetail/${uiState.currentSongmid}"
                        )
                        type = "text/plain"
                    }
                    context.startActivity(android.content.Intent.createChooser(shareIntent, "分享歌曲"))
                }
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(modifier = Modifier.height(16.dp))

            val showTranslation by viewModel.showTranslationFlow.collectAsStateWithLifecycle(initialValue = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        coroutineScope.launch {
                            appPreferences.saveShowTranslation(!showTranslation)
                        }
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = "开启翻译",
                    style = IanMusicTypography.Headline,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                val backdrop = LocalGlassBackdrop.current
                if (backdrop != null) {
                    com.example.ianmusic.ui.components.LiquidToggle(
                        selected = { showTranslation },
                        onSelect = { checked ->
                            coroutineScope.launch {
                                appPreferences.saveShowTranslation(checked)
                            }
                        },
                        backdrop = backdrop
                    )
                } else {
                    androidx.compose.material3.Switch(
                        checked = showTranslation,
                        onCheckedChange = { checked ->
                            coroutineScope.launch {
                                appPreferences.saveShowTranslation(checked)
                            }
                        },
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = IanMusicTheme.extendedColors.accent,
                            uncheckedThumbColor = IanMusicTheme.extendedColors.textSecondary,
                            uncheckedTrackColor = IanMusicTheme.extendedColors.surfaceTertiary
                        )
                    )
                }
            }

            // Current Quality Display
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showQualityDialog = true }
                    .padding(vertical = 16.dp, horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("音质选择", style = IanMusicTypography.Body, color = Color.White)
                Text(currentQuality.label, style = IanMusicTypography.Subheadline, color = Color.White.copy(alpha = 0.6f))
            }
        }
    }

    if (showQualityDialog) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showQualityDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            val backdrop = LocalGlassBackdrop.current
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
                            Modifier.background(Color(0xFF0F1223).copy(alpha = 0.85f), RoundedCornerShape(24.dp))
                        }
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                ) {
                    Text(
                        text = "选择音质",
                        style = IanMusicTypography.Title2.copy(fontWeight = FontWeight.Bold),
                        color = textColor,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    val audioOptions = AudioQuality.values().filter { it.level >= 0 }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(textColor.copy(alpha = 0.06f))
                    ) {
                        audioOptions.forEachIndexed { index, q ->
                            val isSelected = currentQuality == q
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val qualityStr = when(q) {
                                            AudioQuality.LOSSLESS -> "lossless"
                                            AudioQuality.HIGH -> "high"
                                            else -> "standard"
                                        }
                                        coroutineScope.launch {
                                            appPreferences.saveAudioQuality(qualityStr)
                                            showQualityDialog = false
                                            onDismiss()
                                            onQualityChange()
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = q.label,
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
                            if (index < audioOptions.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .padding(horizontal = 16.dp)
                                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            Modifier
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(containerColor.copy(0.2f))
                                .clickable { showQualityDialog = false }
                                .height(48.dp)
                                .weight(1f)
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "取消",
                                style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Medium),
                                color = textColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionItem(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 16.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = text,
            style = IanMusicTypography.Body,
            color = Color.White
        )
    }
}
