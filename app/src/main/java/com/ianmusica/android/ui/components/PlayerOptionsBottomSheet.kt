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
import androidx.compose.runtime.CompositionLocalProvider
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
import com.ianmusica.android.domain.PlayerBackgroundStyle
import com.ianmusica.android.domain.SongQualityAvailability
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.ui.lyrics.FullscreenShaderStyle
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

/** 设置页与播放页「更多」弹窗共用的常规播放页背景样式选项列表（默认流光网格居首 + 7 套 GPU 着色器 + 原有样式）。 */
@Composable
fun rememberPlayerBackgroundOptions(): List<Pair<PlayerBackgroundStyle, String>> = listOf(
    PlayerBackgroundStyle.MESH to stringResource(R.string.appearance_background_mesh),
    PlayerBackgroundStyle.AMLL_ISOLATION to stringResource(R.string.fullscreen_shader_isolation),
    PlayerBackgroundStyle.PAPER_ECHO_RINGS to stringResource(R.string.fullscreen_shader_echo_rings),
    PlayerBackgroundStyle.PAPER_SOFT_PASTEL to stringResource(R.string.fullscreen_shader_soft_pastel),
    PlayerBackgroundStyle.PAPER_MESH to stringResource(R.string.fullscreen_shader_mesh),
    PlayerBackgroundStyle.PAPER_GOD_RAYS to stringResource(R.string.fullscreen_shader_god_rays),
    PlayerBackgroundStyle.PAPER_GRAIN to stringResource(R.string.fullscreen_shader_grain),
    PlayerBackgroundStyle.PAPER_SMOKE_RING to stringResource(R.string.fullscreen_shader_smoke_ring),
    PlayerBackgroundStyle.AMBIENT to stringResource(R.string.appearance_background_ambient),
    PlayerBackgroundStyle.COVER_BLUR to stringResource(R.string.appearance_background_cover_blur),
    PlayerBackgroundStyle.AURORA to stringResource(R.string.appearance_background_aurora),
    PlayerBackgroundStyle.CLASSIC to stringResource(R.string.appearance_background_classic),
)

/** 设置页「全屏歌词背景」独立选项列表（7 套 GPU 动态着色器，默认 AMLL OkLab 丝绸居首）。 */
@Composable
fun rememberFullscreenShaderOptions(): List<Pair<FullscreenShaderStyle, String>> = listOf(
    FullscreenShaderStyle.AMLL_ISOLATION to stringResource(R.string.fullscreen_shader_isolation),
    FullscreenShaderStyle.ECHO_RINGS to stringResource(R.string.fullscreen_shader_echo_rings),
    FullscreenShaderStyle.SOFT_PASTEL to stringResource(R.string.fullscreen_shader_soft_pastel),
    FullscreenShaderStyle.MESH_GRADIENT to stringResource(R.string.fullscreen_shader_mesh),
    FullscreenShaderStyle.GOD_RAYS to stringResource(R.string.fullscreen_shader_god_rays),
    FullscreenShaderStyle.GRAIN_GRADIENT to stringResource(R.string.fullscreen_shader_grain),
    FullscreenShaderStyle.SMOKE_RING to stringResource(R.string.fullscreen_shader_smoke_ring),
)

/** 解析当前 [PlayerBackgroundStyle] 对应的展示标签（兼容旧版 `DYNAMIC_COVER` 回迁）。 */
fun resolvePlayerBackgroundLabel(
    style: PlayerBackgroundStyle,
    options: List<Pair<PlayerBackgroundStyle, String>>,
): String {
    val normalized = if (style == PlayerBackgroundStyle.DYNAMIC_COVER) PlayerBackgroundStyle.MESH else style
    return options.firstOrNull { it.first == normalized }?.second
        ?: options.firstOrNull()?.second.orEmpty()
}

/**
 * 播放器更多选项弹窗（纯 Glasmio 分组列表，音质与背景选择均采用原地展开的液体玻璃弹出菜单 [GlasmioMenu]）。
 */
@Composable
fun PlayerOptionsBottomSheet(
    uiState: PlaybackUiState,
    viewModel: MusicPlayerViewModel,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSleepTimerClick: () -> Unit,
    /** null 表示切回「自动 · AAC 优先」，由取流层重新按自动策略解析。 */
    onQualityChange: (AudioQuality?) -> Unit,
    onCommentsClick: () -> Unit = {},
    onAlbumClick: (() -> Unit)? = null,
    onSongInfoClick: () -> Unit = {},
    onRelationsClick: () -> Unit = {},
    onSheetMusicClick: (() -> Unit)? = null,
    onAiDictClick: (() -> Unit)? = null,
    onDislikeClick: (() -> Unit)? = null,
    radioMode: Boolean = true,
    onToggleRadioMode: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false)
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var backgroundMenuExpanded by remember { mutableStateOf(false) }
    val backgroundOptions = rememberPlayerBackgroundOptions()
    val currentBackgroundStyle by viewModel.playerBackgroundStyleFlow.collectAsStateWithLifecycle(
        initialValue = PlayerBackgroundStyle.MESH,
    )
    val normalizedBackgroundStyle = if (currentBackgroundStyle == PlayerBackgroundStyle.DYNAMIC_COVER) {
        PlayerBackgroundStyle.MESH
    } else {
        currentBackgroundStyle
    }
    val activeBackgroundLabel = resolvePlayerBackgroundLabel(normalizedBackgroundStyle, backgroundOptions)
    val coroutineScope = rememberCoroutineScope()
    val appPreferences = viewModel.appPreferences
    val context = LocalContext.current
    val colors = LocalGlassColors.current
    val savedQualityStr by viewModel.audioQualityFlow.collectAsStateWithLifecycle(initialValue = "high")
    val savedDownloadQualityStr by viewModel.downloadQualityFlow.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK,
    )
    val isAutoQuality = AudioQuality.isAutoPreference(savedQualityStr)
    val currentQuality = AudioQuality.clampToDeviceCapability(
        AudioQuality.fromPrefKey(savedQualityStr),
        viewModel.currentOutputChannels(),
    )
    val autoQualityLabel = stringResource(R.string.audio_quality_auto)
    // 这首歌实际支持哪些档位。null = 信息未知（尚未取过流），此时显示设备支持的可播放档位。
    val currentSongmid = uiState.currentSongmid
    val supportedQualities = remember(currentSongmid) {
        viewModel.availableQualitiesFor(currentSongmid)?.toSet()
    }
    val deviceOutputChannels = viewModel.currentOutputChannels()
    /**
     * 菜单内容：**只显示这首歌和当前设备都真的能放的档位**（不支持 12ch 的立体声设备自动隐藏 7.1）。
     *
     * 规则集中在 [computeAudioMenuOptions]，此处只负责取当前曲目与设备声道能力。
     */
    val audioOptions = remember(currentSongmid, supportedQualities, deviceOutputChannels) {
        computeAudioMenuOptions(supportedQualities, deviceOutputChannels)
    }
    val showTranslation by viewModel.showTranslationFlow.collectAsStateWithLifecycle(initialValue = true)
    val showPhonetic by viewModel.showPhoneticFlow.collectAsStateWithLifecycle(initialValue = true)
    val phoneticPosition by viewModel.phoneticPositionFlow.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.domain.LyricPhoneticPosition.AUTO,
    )
    var phoneticPosMenuExpanded by remember { mutableStateOf(false) }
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
        skipPartiallyExpanded = false,
        title = stringResource(R.string.player_options),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                if (uiState.aiDictEntries.isNotEmpty() && onAiDictClick != null) {
                    GlasmioListRow(
                        title = stringResource(R.string.player_ai_lyric_dict),
                        subtitle = stringResource(R.string.player_ai_lyric_dict_count, uiState.aiDictEntries.size),
                        leading = {
                            SfIcon("book.closed", null, tint = colors.accent, size = 19.dp)
                        },
                        onClick = {
                            onDismiss()
                            onAiDictClick()
                        },
                        showTopSeparator = true,
                        showDisclosure = true,
                    )
                }
                if (onAlbumClick != null) {
                    GlasmioListRow(
                        title = stringResource(R.string.player_view_album),
                        subtitle = uiState.currentAlbumName.takeIf { it.isNotBlank() },
                        leading = {
                            SfIcon("square.stack", null, tint = colors.accent, size = 19.dp)
                        },
                        onClick = {
                            onDismiss()
                            onAlbumClick()
                        },
                        showTopSeparator = true,
                        showDisclosure = true,
                    )
                }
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
                if (onSheetMusicClick != null) {
                    GlasmioListRow(
                        title = stringResource(R.string.player_sheet_music),
                        leading = {
                            SfIcon("music.quarternote.3", null, tint = colors.accent, size = 19.dp)
                        },
                        onClick = {
                            onDismiss()
                            onSheetMusicClick()
                        },
                        showTopSeparator = true,
                        showDisclosure = true,
                    )
                }
                val downloadHintLabel = when (savedDownloadQualityStr) {
                    com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK ->
                        stringResource(R.string.download_quality_pick_short)
                    com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_FOLLOW_PLAYBACK ->
                        stringResource(R.string.download_quality_follow_playback)
                    else -> AudioQuality.fromPrefKeyOrNull(savedDownloadQualityStr)?.label
                        ?: stringResource(R.string.download_quality_pick_short)
                }
                GlasmioListRow(
                    title = stringResource(R.string.player_download),
                    leading = {
                        SfIcon("arrow.down.circle", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        Text(
                            text = downloadHintLabel,
                            style = IosTypography.footnote,
                            color = colors.secondaryContent,
                            maxLines = 1,
                        )
                    },
                    showTopSeparator = true,
                    showDisclosure = savedDownloadQualityStr == com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK,
                    onClick = {
                        onDismiss()
                        onDownloadClick()
                    },
                )
                if (onDislikeClick != null) {
                    GlasmioListRow(
                        title = stringResource(R.string.player_dislike_and_skip),
                        leading = {
                            SfIcon("hand.thumbsdown", null, tint = colors.accent, size = 19.dp)
                        },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = {
                            onDismiss()
                            onDislikeClick()
                        },
                    )
                }
                GlasmioListRow(
                    title = stringResource(R.string.action_share),
                    leading = {
                        SfIcon("square.and.arrow.up", null, tint = colors.accent, size = 19.dp)
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = {
                        onDismiss()
                        val shareMid = uiState.effectiveOnlineSongmid.ifBlank { uiState.currentSongmid }
                        val isLocalTrack = com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(shareMid)
                        val shareText = if (isLocalTrack) {
                            "${uiState.currentTitle} - ${uiState.currentArtist}"
                        } else {
                            context.getString(
                                R.string.share_song_dual_template,
                                uiState.currentTitle,
                                uiState.currentArtist,
                                com.ianmusica.android.utils.ShareLinkParser.buildSongShareUrl(shareMid),
                                com.ianmusica.android.utils.ShareLinkParser.buildSongDeepLink(shareMid),
                            )
                        }
                        com.ianmusica.android.utils.ShareLinkClipboardGuard.markSelfShared(shareText)
                        val shareIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_TEXT, shareText)
                            type = "text/plain"
                        }
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(
                                    shareIntent,
                                    context.getString(R.string.share_song_chooser_title),
                                ),
                            )
                        }
                    },
                )
            }

            Spacer(Modifier.height(12.dp))

            // 播放与歌词偏好分组
            GlasmioGroupedList {
                val speedPresets = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }
                val activeSpeedLabel = remember(uiState.playbackSpeed) {
                    "${uiState.playbackSpeed.toString().removeSuffix(".0")}×"
                }
                GlasmioListRow(
                    title = stringResource(R.string.player_playback_speed),
                    leading = {
                        SfIcon("gauge.with.needle", null, tint = colors.accent, size = 19.dp)
                    },
                    showTopSeparator = false,
                    showDisclosure = false,
                    onClick = { speedMenuExpanded = true },
                    trailing = {
                        GlasmioMenu(
                            expanded = speedMenuExpanded,
                            onExpandedChange = { speedMenuExpanded = it },
                            itemCount = speedPresets.size,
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
                                        text = activeSpeedLabel,
                                        style = IosTypography.body,
                                        color = if (kotlin.math.abs(uiState.playbackSpeed - 1.0f) > 0.01f) {
                                            colors.accent
                                        } else colors.secondaryContent,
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
                            speedPresets.forEach { spd ->
                                val label = "${spd.toString().removeSuffix(".0")}×"
                                GlasmioMenuItem(
                                    title = label,
                                    checked = kotlin.math.abs(uiState.playbackSpeed - spd) < 0.01f,
                                    onClick = {
                                        close()
                                        viewModel.setPlaybackSpeed(spd)
                                    },
                                )
                            }
                        }
                    },
                )
                val abSubtitle = when {
                    uiState.abLoopStartMs != null && uiState.abLoopEndMs != null ->
                        stringResource(
                            R.string.player_ab_loop_active,
                            TimeUtils.formatIntervalMs(uiState.abLoopStartMs),
                            TimeUtils.formatIntervalMs(uiState.abLoopEndMs),
                        )
                    uiState.abLoopStartMs != null ->
                        stringResource(
                            R.string.player_ab_loop_wait_b,
                            TimeUtils.formatIntervalMs(uiState.abLoopStartMs),
                        )
                    else -> stringResource(R.string.player_ab_loop_idle)
                }
                GlasmioListRow(
                    title = stringResource(R.string.player_ab_loop_title),
                    subtitle = abSubtitle,
                    leading = {
                        SfIcon("repeat", null, tint = colors.accent, size = 19.dp)
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    trailing = {
                        val actionRes = when {
                            uiState.abLoopStartMs == null -> R.string.player_ab_set_a
                            uiState.abLoopEndMs == null -> R.string.player_ab_set_b
                            else -> R.string.player_ab_clear
                        }
                        Text(
                            text = stringResource(actionRes),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.Medium,
                            color = colors.accent,
                        )
                    },
                    onClick = { viewModel.stepAbLoop() },
                )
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
                    showTopSeparator = true,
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
                    title = stringResource(R.string.lyrics_show_phonetic),
                    subtitle = stringResource(R.string.lyrics_show_phonetic_desc),
                    leading = {
                        SfIcon("character.phonetic", null, tint = colors.accent, size = 19.dp)
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = showPhonetic,
                            onCheckedChange = { checked ->
                                coroutineScope.launch { appPreferences.saveShowPhonetic(checked) }
                            },
                        )
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = {
                        coroutineScope.launch { appPreferences.saveShowPhonetic(!showPhonetic) }
                    },
                )
                if (showPhonetic) {
                    val autoLabel = stringResource(R.string.lyrics_phonetic_position_auto)
                    val belowLabel = stringResource(R.string.lyrics_phonetic_position_below)
                    val aboveLabel = stringResource(R.string.lyrics_phonetic_position_above)
                    val activePosLabel = when (phoneticPosition) {
                        com.ianmusica.android.domain.LyricPhoneticPosition.AUTO -> autoLabel
                        com.ianmusica.android.domain.LyricPhoneticPosition.BELOW_LINE -> belowLabel
                        com.ianmusica.android.domain.LyricPhoneticPosition.ABOVE_SYLLABLE -> aboveLabel
                    }
                    val positionOptions = listOf(
                        com.ianmusica.android.domain.LyricPhoneticPosition.AUTO to autoLabel,
                        com.ianmusica.android.domain.LyricPhoneticPosition.BELOW_LINE to belowLabel,
                        com.ianmusica.android.domain.LyricPhoneticPosition.ABOVE_SYLLABLE to aboveLabel,
                    )
                    GlasmioListRow(
                        title = stringResource(R.string.lyrics_phonetic_position_title),
                        leading = {
                            SfIcon("text.alignleft", null, tint = colors.accent, size = 19.dp)
                        },
                        showTopSeparator = true,
                        showDisclosure = false,
                        onClick = { phoneticPosMenuExpanded = true },
                        trailing = {
                            GlasmioMenu(
                                expanded = phoneticPosMenuExpanded,
                                onExpandedChange = { phoneticPosMenuExpanded = it },
                                itemCount = positionOptions.size,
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
                                            text = activePosLabel,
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
                                positionOptions.forEach { (pos, label) ->
                                    GlasmioMenuItem(
                                        title = label,
                                        checked = phoneticPosition == pos,
                                        onClick = {
                                            close()
                                            coroutineScope.launch {
                                                appPreferences.savePhoneticPosition(pos)
                                            }
                                        },
                                    )
                                }
                            }
                        },
                    )
                }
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
                    title = stringResource(R.string.player_options_background_title),
                    leading = {
                        SfIcon("paintpalette", null, tint = colors.accent, size = 19.dp)
                    },
                    showTopSeparator = true,
                    showDisclosure = false,
                    onClick = { backgroundMenuExpanded = true },
                    trailing = {
                        GlasmioMenu(
                            expanded = backgroundMenuExpanded,
                            onExpandedChange = { backgroundMenuExpanded = it },
                            itemCount = backgroundOptions.size,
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
                                        text = activeBackgroundLabel,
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
                            backgroundOptions.forEach { (bgStyle, label) ->
                                GlasmioMenuItem(
                                    title = label,
                                    checked = normalizedBackgroundStyle == bgStyle,
                                    onClick = {
                                        close()
                                        coroutineScope.launch {
                                            appPreferences.savePlayerBackgroundStyle(bgStyle)
                                        }
                                    },
                                )
                            }
                        }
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
                            itemCount = audioOptions.size + 1,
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
                                        text = if (isAutoQuality) autoQualityLabel else currentQuality.label,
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
                                title = autoQualityLabel,
                                checked = isAutoQuality,
                                onClick = {
                                    close()
                                    coroutineScope.launch {
                                        appPreferences.saveAudioQuality(AudioQuality.PREF_AUTO)
                                        onQualityChange(null)
                                    }
                                },
                            )
                            audioOptions.forEach { quality ->
                                // 菜单里只会出现这首歌真的能放的档位（audioOptions 已过滤），
                                // 因此这里不需要再标注「不支持」——直接给出干净列表。
                                GlasmioMenuItem(
                                    title = quality.label,
                                    checked = !isAutoQuality && currentQuality == quality,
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
    onAlbumClick: (() -> Unit)? = null,
    /** 扩展资料：收藏数 / 制作人 / 标签，未加载完时为空。 */
    insight: com.ianmusica.android.domain.SongInsight? = null,
    /** 当前动态封面来源/比例/异常诊断状态，非空时在信息分组展示并支持点击复制。 */
    dynamicCoverStatus: String = "",
    /** 打开该歌曲关联的 MV 播放弹层。 */
    onMvClick: ((com.ianmusica.android.domain.MvPreview) -> Unit)? = null,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false)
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
        skipPartiallyExpanded = false,
        title = stringResource(R.string.player_song_info),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                val primaryMv = insight?.relatedMvs?.firstOrNull()
                if (primaryMv != null && onMvClick != null) {
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_watch_mv),
                        subtitle = primaryMv.title,
                        leading = { SfIcon("play.rectangle", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = true,
                        onClick = {
                            onDismiss()
                            onMvClick(primaryMv)
                        },
                    )
                }
                if (uiState.currentAlbumName.isNotBlank()) {
                    GlasmioListRow(
                        title = stringResource(R.string.song_info_album),
                        subtitle = uiState.currentAlbumName,
                        leading = { SfIcon("square.stack", null, tint = colors.accent, size = 18.dp) },
                        showTopSeparator = true,
                        showDisclosure = onAlbumClick != null,
                        onClick = {
                            if (onAlbumClick != null) {
                                onDismiss()
                                onAlbumClick()
                            } else {
                                copyValue(uiState.currentAlbumName)
                            }
                        },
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
    onMvClick: ((com.ianmusica.android.domain.MvPreview) -> Unit)? = null,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false)
    val colors = LocalGlassColors.current
    val similar = insight?.similar.orEmpty()
    val otherVersions = insight?.otherVersions.orEmpty()
    val relatedPlaylists = insight?.relatedPlaylists.orEmpty()
    val relatedMvs = insight?.relatedMvs.orEmpty()
    val isEmpty = similar.isEmpty() && otherVersions.isEmpty() && relatedPlaylists.isEmpty() && relatedMvs.isEmpty()

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        skipPartiallyExpanded = false,
        title = stringResource(R.string.player_relations),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (isLoading && isEmpty) {
                val shimmerProgress = rememberShimmerProgress()
                CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        SkeletonBox(modifier = Modifier.width(84.dp).height(14.dp))
                        SkeletonGroupedListCard(
                            rowCount = 4,
                            leadingSize = 36.dp,
                            leadingCircle = false,
                            leadingCornerRadius = 8.dp,
                        )
                        SkeletonBox(modifier = Modifier.width(96.dp).height(14.dp))
                        SkeletonGroupedListCard(
                            rowCount = 3,
                            leadingSize = 36.dp,
                            leadingCircle = false,
                            leadingCornerRadius = 8.dp,
                        )
                    }
                }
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

            if (relatedMvs.isNotEmpty() && onMvClick != null) {
                RelationsSectionTitle(stringResource(R.string.song_relations_mv))
                GlasmioGroupedList {
                    relatedMvs.take(5).forEachIndexed { index, mv ->
                        val meta = listOfNotNull(
                            mv.artist.takeIf { it.isNotBlank() },
                            mv.durationSeconds.takeIf { it > 0 }?.let { TimeUtils.formatIntervalMs(it * 1000L) },
                        ).joinToString(" · ")
                        GlasmioListRow(
                            title = mv.title,
                            subtitle = meta.takeIf { it.isNotBlank() },
                            leading = { SfIcon("play.rectangle", null, tint = colors.accent, size = 18.dp) },
                            showTopSeparator = index > 0,
                            showDisclosure = true,
                            onClick = {
                                onDismiss()
                                onMvClick(mv)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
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

/**
 * AI 歌词词典抽屉（直连 `music.musichallSong.PlayLyricInfo.GetAIDictInfo`）：
 * 展示外语/粤语/古风歌曲的高频词句释义；带时间戳词条可一键跳转至对应唱段。
 */
@Composable
fun AiLyricDictBottomSheet(
    songTitle: String,
    entries: List<com.ianmusica.android.domain.AiDictEntry>,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false)
    val colors = LocalGlassColors.current
    val pillShape = remember { com.kyant.shapes.Capsule() }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        skipPartiallyExpanded = false,
        title = stringResource(R.string.player_ai_lyric_dict),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (songTitle.isNotBlank()) {
                Text(
                    text = songTitle,
                    style = IosTypography.footnote,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            if (entries.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_ai_lyric_dict_empty),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 24.dp),
                )
            } else {
                GlasmioGroupedList {
                    entries.forEachIndexed { index, entry ->
                        GlasmioListRow(
                            title = entry.word,
                            subtitle = entry.meaning.takeIf { it.isNotBlank() },
                            leading = {
                                SfIcon("character.book.closed", null, tint = colors.accent, size = 18.dp)
                            },
                            trailing = if (entry.startMs > 0L) {
                                {
                                    Row(
                                        modifier = Modifier
                                            .clip(pillShape)
                                            .background(colors.accent.copy(alpha = 0.14f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        SfIcon("play.fill", null, tint = colors.accent, size = 9.dp)
                                        Text(
                                            text = TimeUtils.formatIntervalMs(entry.startMs),
                                            style = IosTypography.caption2,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.accent,
                                        )
                                    }
                                }
                            } else null,
                            showTopSeparator = index > 0,
                            showDisclosure = false,
                            onClick = {
                                if (entry.startMs > 0L) {
                                    onSeekTo(entry.startMs)
                                    onDismiss()
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
