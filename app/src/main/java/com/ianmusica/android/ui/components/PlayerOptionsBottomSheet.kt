package com.ianmusica.android.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.utils.TimeUtils
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState
import kotlinx.coroutines.launch

/**
 * 播放器更多选项弹窗（纯 Glasmio 分组列表，音质选择采用原地展开的液体玻璃弹出菜单 [GlasmioMenu]）。
 */
@Composable
fun PlayerOptionsBottomSheet(
    uiState: PlaybackUiState,
    viewModel: MusicPlayerViewModel,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onQualityChange: () -> Unit,
    onCommentsClick: () -> Unit = {},
    onSongInfoClick: () -> Unit = {},
    radioMode: Boolean = false,
    onToggleRadioMode: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val appPreferences = viewModel.appPreferences
    val context = LocalContext.current
    val colors = LocalGlassColors.current
    val savedQualityStr by viewModel.audioQualityFlow.collectAsStateWithLifecycle(initialValue = "high")
    val currentQuality = AudioQuality.fromPrefKey(savedQualityStr)
    val audioOptions = remember { AudioQuality.SELECTABLE_TIERS }
    val showTranslation by viewModel.showTranslationFlow.collectAsStateWithLifecycle(initialValue = true)
    val coverShape = remember { ContinuousRoundedRectangle(10.dp) }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = stringResource(R.string.player_options),
    ) {
        val menuBackdrop = LocalBlurBackdrop.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            // 歌曲信息头部
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(coverShape)
                        .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .homeArtworkBorder(coverShape),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        symbol = SfSymbol.MusicNote,
                        contentDescription = null,
                        tint = colors.secondaryContent.copy(alpha = 0.45f),
                        size = 22.dp,
                    )
                    if (uiState.currentAlbumUrl.isNotBlank()) {
                        AsyncImage(
                            model = uiState.currentAlbumUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.currentTitle,
                        style = IosTypography.headline,
                        fontWeight = FontWeight.Bold,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = uiState.currentArtist,
                        style = IosTypography.subheadline,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // 常用操作分组（统一使用 GlasmioListRow 内置居中对称分割线，杜绝偏右与双线）
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.player_add_to_playlist),
                    leading = {
                        SfIcon("text.badge.plus", null, tint = colors.accent, size = 19.dp)
                    },
                    onClick = {
                        onDismiss()
                        onAddToPlaylist()
                    },
                    showTopSeparator = false,
                    showDisclosure = true,
                )
                GlasmioListRow(
                    title = stringResource(R.string.player_sleep_timer),
                    leading = {
                        SfIcon("moon.zzz", null, tint = colors.accent, size = 19.dp)
                    },
                    onClick = {
                        onDismiss()
                        onSleepTimerClick()
                    },
                    showTopSeparator = true,
                    showDisclosure = true,
                )
                GlasmioListRow(
                    title = stringResource(R.string.comments_title),
                    leading = {
                        SfIcon("bubble.left", null, tint = colors.accent, size = 19.dp)
                    },
                    onClick = {
                        onDismiss()
                        onCommentsClick()
                    },
                    showTopSeparator = true,
                    showDisclosure = true,
                )
                GlasmioListRow(
                    title = stringResource(R.string.player_song_info),
                    leading = {
                        SfIcon("info.circle", null, tint = colors.accent, size = 19.dp)
                    },
                    onClick = {
                        onDismiss()
                        onSongInfoClick()
                    },
                    showTopSeparator = true,
                    showDisclosure = true,
                )
                GlasmioListRow(
                    title = stringResource(R.string.player_download),
                    leading = {
                        SfIcon("arrow.down.circle", null, tint = colors.accent, size = 19.dp)
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = {
                        onDismiss()
                        onDownloadClick()
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.action_share),
                    leading = {
                        SfIcon("square.and.arrow.up", null, tint = colors.accent, size = 19.dp)
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = {
                        onDismiss()
                        val shareText = context.getString(
                            R.string.share_song_text_template,
                            uiState.currentTitle,
                            uiState.currentArtist,
                            "https://y.qq.com/n/ryqq/songDetail/${uiState.currentSongmid}",
                        )
                        val shareIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_TEXT, shareText)
                            type = "text/plain"
                        }
                        context.startActivity(
                            Intent.createChooser(
                                shareIntent,
                                context.getString(R.string.share_song_chooser_title),
                            ),
                        )
                    },
                )
            }

            Spacer(Modifier.height(12.dp))

            // 播放与歌词偏好分组
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.player_radio_mode),
                    leading = {
                        SfIcon("dot.radiowaves.left.and.right", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = radioMode,
                            onCheckedChange = { onToggleRadioMode() },
                        )
                    },
                    showTopSeparator = false,
                    showDisclosure = false,
                    onClick = onToggleRadioMode,
                )
                GlasmioListRow(
                    title = stringResource(R.string.player_enable_translation),
                    leading = {
                        SfIcon("character.book.closed", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = showTranslation,
                            onCheckedChange = { checked ->
                                coroutineScope.launch { appPreferences.saveShowTranslation(checked) }
                            },
                        )
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = {
                        coroutineScope.launch { appPreferences.saveShowTranslation(!showTranslation) }
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_quality_selection),
                    leading = {
                        SfIcon("waveform", null, tint = colors.accent, size = 19.dp)
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = { qualityMenuExpanded = true },
                    trailing = {
                        GlasmioMenu(
                            expanded = qualityMenuExpanded,
                            onExpandedChange = { qualityMenuExpanded = it },
                            itemCount = audioOptions.size,
                            backdrop = menuBackdrop,
                            exportChildBackdrop = true,
                            anchor = { onOpen ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.clickable(
                                        interactionSource = null,
                                        indication = null,
                                        role = Role.Button,
                                        onClick = onOpen,
                                    ),
                                ) {
                                    Text(
                                        text = currentQuality.label,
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
                            audioOptions.forEach { quality ->
                                GlasmioMenuItem(
                                    title = quality.label,
                                    checked = currentQuality == quality,
                                    backdrop = childBackdrop,
                                    onClick = {
                                        close()
                                        coroutineScope.launch {
                                            appPreferences.saveAudioQuality(quality.prefKey)
                                            onQualityChange()
                                        }
                                    },
                                )
                            }
                        }
                    },
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * 歌曲信息抽屉（由播放器「…」抽屉进入）：
 * 展示歌名、歌手（可点击直达歌手页）、专辑、当前实际命中音质、时长与曲目 ID，点击任意只读行可复制。
 */
@Composable
fun SongInfoBottomSheet(
    uiState: PlaybackUiState,
    isDownloaded: Boolean,
    onDismiss: () -> Unit,
    onArtistClick: () -> Unit,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val copiedToast = stringResource(R.string.comments_copied)
    val coverShape = remember { ContinuousRoundedRectangle(12.dp) }
    val qualityValue = buildString {
        append(uiState.audioQualityLabel.ifBlank { stringResource(R.string.song_info_quality_default) })
        if (isDownloaded) {
            append(" · ")
            append(stringResource(R.string.song_info_downloaded))
        }
    }

    fun copyValue(value: String) {
        if (value.isBlank()) return
        clipboard.setText(AnnotatedString(value))
        AppToastManager.show(copiedToast)
    }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = stringResource(R.string.player_song_info),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(coverShape)
                        .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .homeArtworkBorder(coverShape),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        symbol = SfSymbol.MusicNote,
                        contentDescription = null,
                        tint = colors.secondaryContent.copy(alpha = 0.45f),
                        size = 24.dp,
                    )
                    if (uiState.currentAlbumUrl.isNotBlank()) {
                        AsyncImage(
                            model = uiState.currentAlbumUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.currentTitle,
                        style = IosTypography.headline,
                        fontWeight = FontWeight.Bold,
                        color = colors.content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (uiState.currentArtist.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = uiState.currentArtist,
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.song_info_title),
                    subtitle = uiState.currentTitle,
                    leading = { SfIcon("music.note", null, tint = colors.accent, size = 18.dp) },
                    showTopSeparator = false,
                    showDisclosure = false,
                    onClick = { copyValue(uiState.currentTitle) },
                )
                if (uiState.currentArtist.isNotBlank()) {
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_artist),
                        subtitle = uiState.currentArtist,
                        leading = { SfIcon("person.crop.circle", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = true,
                        onClick = {
                            onDismiss()
                            onArtistClick()
                        },
                    )
                }
                if (uiState.currentAlbumName.isNotBlank()) {
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_album),
                        subtitle = uiState.currentAlbumName,
                        leading = { SfIcon("square.stack", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { copyValue(uiState.currentAlbumName) },
                    )
                }
                GlasmioListRow(
                    title = stringResource(R.string.song_info_quality),
                    subtitle = qualityValue,
                    leading = { SfIcon("waveform", null, tint = colors.accent, size = 18.dp) },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = { copyValue(qualityValue) },
                )
                if (uiState.durationMs > 0L) {
                    val durationText = TimeUtils.formatIntervalMs(uiState.durationMs)
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_duration),
                        subtitle = durationText,
                        leading = { SfIcon("clock", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { copyValue(durationText) },
                    )
                }
                if (uiState.currentSongmid.isNotBlank()) {
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_id),
                        subtitle = uiState.currentSongmid,
                        leading = { SfIcon("number", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { copyValue(uiState.currentSongmid) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
