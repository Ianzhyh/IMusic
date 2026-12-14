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
import androidx.compose.foundation.layout.heightIn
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
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.SongQualityAvailability
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.utils.TimeUtils
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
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
    onQualityChange: (AudioQuality) -> Unit,
    onCommentsClick: () -> Unit = {},
    onSongInfoClick: () -> Unit = {},
    onRelationsClick: () -> Unit = {},
    radioMode: Boolean = true,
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
    // 这首歌实际支持哪些档位。null = 信息未知（尚未取过流），此时显示全部可播放档位。
    val currentSongmid = viewModel.uiState.collectAsStateWithLifecycle().value.currentSongmid
    val supportedQualities = remember(currentSongmid) {
        viewModel.availableQualitiesFor(currentSongmid)?.toSet()
    }
    /**
     * 菜单内容：**只显示这首歌真的能放的档位**。
     *
     * 规则集中在 [computeAudioMenuOptions]，此处只负责取当前曲目的可用集合。
     */
    val audioOptions = remember(currentSongmid, supportedQualities) {
        computeAudioMenuOptions(supportedQualities)
    }
    val showTranslation by viewModel.showTranslationFlow.collectAsStateWithLifecycle(initialValue = true)
    val floatingLyrics by viewModel.floatingLyricsSettingsFlow.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.domain.FloatingLyricsSettings(),
    )
    var translationStyleMenuExpanded by remember { mutableStateOf(false) }
    val overlayPermissionToast = stringResource(R.string.floating_lyrics_permission_toast)
    val toggleFloatingLyrics: (Boolean) -> Unit = { targetEnabled ->
        if (targetEnabled && !com.ianmusica.android.playback.floating.FloatingLyricsPermission.hasOverlayPermission(context)) {
            coroutineScope.launch {
                appPreferences.saveFloatingLyricsSettings(floatingLyrics.copy(enabled = true, locked = false))
            }
            AppToastManager.show(overlayPermissionToast)
            com.ianmusica.android.playback.floating.FloatingLyricsPermission.openOverlayPermissionSettings(context)
        } else {
            coroutineScope.launch {
                appPreferences.saveFloatingLyricsSettings(
                    floatingLyrics.copy(enabled = targetEnabled, locked = if (!targetEnabled) false else floatingLyrics.locked),
                )
            }
        }
    }
    val coverShape = remember { ContinuousRoundedRectangle(10.dp) }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = stringResource(R.string.player_options),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 与 AddToPlaylistDialog 同款高度上限：不设上限时 verticalScroll 会把内容高度吃满
                // 抽屉容器，Glasmio 便判定为"内容撑满"→ 走不透明分支（glassFraction = 0 / vibrancy = 0），
                // 而"定时关闭"没有滚动容器 → 走玻璃分支，于是两张抽屉材质不一致。
                .heightIn(max = 520.dp)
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
                        IanAsyncImage(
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
                    title = stringResource(R.string.player_relations),
                    leading = {
                        SfIcon("point.3.connected.trianglepath.dotted", null, tint = colors.accent, size = 19.dp)
                    },
                    onClick = {
                        onDismiss()
                        onRelationsClick()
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
                    subtitle = stringResource(R.string.player_radio_mode_desc),
                    leading = {
                        SfIcon("infinity", null, tint = colors.accent, size = 19.dp)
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
                        SfIcon("translate", null, tint = colors.accent, size = 19.dp)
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
                    title = stringResource(R.string.floating_lyrics_title),
                    subtitle = stringResource(
                        if (floatingLyrics.enabled && floatingLyrics.locked) {
                            R.string.floating_lyrics_status_locked
                        } else {
                            R.string.floating_lyrics_desc
                        },
                    ),
                    leading = {
                        SfIcon("quote.bubble", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = floatingLyrics.enabled,
                            onCheckedChange = toggleFloatingLyrics,
                        )
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = { toggleFloatingLyrics(!floatingLyrics.enabled) },
                )
                if (floatingLyrics.enabled && floatingLyrics.locked) {
                    GlasmioListRow(
                        title = stringResource(R.string.floating_lyrics_unlock),
                        leading = {
                            SfIcon("lock.open.fill", null, tint = colors.accent, size = 19.dp)
                        },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = {
                            coroutineScope.launch {
                                appPreferences.saveFloatingLyricsSettings(floatingLyrics.copy(locked = false))
                            }
                        },
                    )
                }
                if (uiState.availableTranslationStyles.isNotEmpty()) {
                    val defaultStyleLabel = stringResource(R.string.player_translation_style_default)
                    val activeStyleLabel = uiState.availableTranslationStyles
                        .firstOrNull { it.styleId == uiState.selectedTranslationStyleId }
                        ?.styleName
                        ?: defaultStyleLabel
                    GlasmioListRow(
                        title = stringResource(R.string.player_translation_style),
                        leading = {
                            SfIcon("text.bubble", null, tint = colors.accent, size = 19.dp)
                        },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { translationStyleMenuExpanded = true },
                        trailing = {
                            GlasmioMenu(
                                expanded = translationStyleMenuExpanded,
                                onExpandedChange = { translationStyleMenuExpanded = it },
                                itemCount = uiState.availableTranslationStyles.size + 1,
                                exportChildBackdrop = false,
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
                                            text = activeStyleLabel,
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
                            ) { _, close ->
                                GlasmioMenuItem(
                                    title = defaultStyleLabel,
                                    checked = uiState.selectedTranslationStyleId == null,
                                    onClick = {
                                        close()
                                        viewModel.selectTranslationStyle(null)
                                    },
                                )
                                uiState.availableTranslationStyles.forEach { style ->
                                    GlasmioMenuItem(
                                        title = style.styleName.ifBlank { style.styleId },
                                        checked = uiState.selectedTranslationStyleId == style.styleId,
                                        onClick = {
                                            close()
                                            viewModel.selectTranslationStyle(style.styleId)
                                        },
                                    )
                                }
                            }
                        },
                    )
                }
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
                            // 菜单材质由 IanBottomSheet 的 LocalBlurBackdrop 决定（= presenter +
                            // 抽屉内容录制层，即折射「抽屉」本身）；这里不额外导出菜单自身材质面。
                            exportChildBackdrop = false,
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
                        ) { _, close ->
                            audioOptions.forEach { quality ->
                                // 菜单里只会出现这首歌真的能放的档位（audioOptions 已过滤），
                                // 因此这里不需要再标注「不支持」——直接给出干净列表。
                                GlasmioMenuItem(
                                    title = quality.label,
                                    checked = currentQuality == quality,
                                    onClick = {
                                        close()
                                        coroutineScope.launch {
                                            appPreferences.saveAudioQuality(quality.prefKey)
                                            onQualityChange(quality)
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
    /** 扩展资料：收藏数 / 制作人 / 标签，未加载完时为空。 */
    insight: com.ianmusica.android.domain.SongInsight? = null,
    /** 当前动态封面来源/比例/异常诊断状态，非空时在信息分组展示并支持点击复制。 */
    dynamicCoverStatus: String = "",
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
                // 同 PlayerOptionsBottomSheet：限制高度上限，保持与"定时关闭"同一 Glasmio 材质分支。
                .heightIn(max = 520.dp)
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
                        IanAsyncImage(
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
                // 收藏数 / 制作人 / 标签：来自 QQ 音乐单曲详情接口，加载完才出现
                if (!insight?.favCountText.isNullOrBlank()) {
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_fav_count),
                        subtitle = insight?.favCountText.orEmpty(),
                        leading = { SfIcon("heart", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { copyValue(insight?.favCountText.orEmpty()) },
                    )
                }
                insight?.producers.orEmpty().take(6).forEach { credit ->
                    GlasmioListRow(
                        title = credit.role,
                        subtitle = credit.names,
                        leading = { SfIcon("person.2", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { copyValue("${credit.role}：${credit.names}") },
                    )
                }
                if (!insight?.labels.isNullOrEmpty()) {
                    val labelText = insight?.labels.orEmpty().joinToString(" · ")
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_labels),
                        subtitle = labelText,
                        leading = { SfIcon("tag", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { copyValue(labelText) },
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
                if (dynamicCoverStatus.isNotBlank()) {
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_dynamic_cover),
                        subtitle = dynamicCoverStatus,
                        leading = { SfIcon("sparkles", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { copyValue(dynamicCoverStatus) },
                    )
                }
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

/**
 * 「相似与相关」抽屉：相似歌曲 / 其他版本 / 相关歌单，数据来自 [com.ianmusica.android.domain.SongInsight]。
 *
 * 三块都可能为空（新歌、纯音乐），空态直接说明，不显示空白列表。
 */
@Composable
fun SongRelationsBottomSheet(
    insight: com.ianmusica.android.domain.SongInsight?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSongClick: (com.ianmusica.android.domain.Song) -> Unit,
    onPlaylistClick: (com.ianmusica.android.domain.PlaylistPreview) -> Unit,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current
    val similar = insight?.similar.orEmpty()
    val otherVersions = insight?.otherVersions.orEmpty()
    val relatedPlaylists = insight?.relatedPlaylists.orEmpty()
    val isEmpty = similar.isEmpty() && otherVersions.isEmpty() && relatedPlaylists.isEmpty()

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        fitContent = true,
        title = stringResource(R.string.player_relations),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (isLoading && isEmpty) {
                Text(
                    text = stringResource(R.string.song_relations_loading),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 24.dp),
                )
                return@Column
            }

            if (isEmpty) {
                Text(
                    text = stringResource(R.string.song_relations_empty),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 24.dp),
                )
                return@Column
            }

            if (similar.isNotEmpty()) {
                RelationsSectionTitle(stringResource(R.string.song_relations_similar))
                GlasmioGroupedList {
                    similar.take(10).forEachIndexed { index, song ->
                        GlasmioListRow(
                            title = song.title,
                            subtitle = song.artist,
                            leading = { SfIcon("music.note", null, tint = colors.accent, size = 18.dp) },
                            showTopSeparator = index > 0,
                            showDisclosure = false,
                            onClick = {
                                onDismiss()
                                onSongClick(song)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            if (otherVersions.isNotEmpty()) {
                RelationsSectionTitle(stringResource(R.string.song_relations_other_versions))
                GlasmioGroupedList {
                    otherVersions.take(10).forEachIndexed { index, song ->
                        GlasmioListRow(
                            title = song.title,
                            subtitle = song.artist,
                            leading = { SfIcon("arrow.triangle.2.circlepath", null, tint = colors.accent, size = 18.dp) },
                            showTopSeparator = index > 0,
                            showDisclosure = false,
                            onClick = {
                                onDismiss()
                                onSongClick(song)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            if (relatedPlaylists.isNotEmpty()) {
                RelationsSectionTitle(stringResource(R.string.song_relations_playlists))
                GlasmioGroupedList {
                    relatedPlaylists.take(10).forEachIndexed { index, playlist ->
                        GlasmioListRow(
                            title = playlist.title,
                            leading = { SfIcon("music.note.list", null, tint = colors.accent, size = 18.dp) },
                            showTopSeparator = index > 0,
                            showDisclosure = true,
                            onClick = {
                                onDismiss()
                                onPlaylistClick(playlist)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun RelationsSectionTitle(text: String) {
    Text(
        text = text,
        style = IosTypography.subheadline,
        fontWeight = FontWeight.SemiBold,
        color = LocalGlassColors.current.secondaryContent,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
    )
}
