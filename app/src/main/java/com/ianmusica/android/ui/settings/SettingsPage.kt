package com.ianmusica.android.ui.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.ImageLoader
import coil.compose.rememberAsyncImagePainter
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.ianmusica.android.BuildConfig
import com.ianmusica.android.R
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.GlassEffectMode
import com.ianmusica.android.domain.SheetGlassQuality
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.LyricStyle
import com.ianmusica.android.domain.PlayerBackgroundStyle
import com.ianmusica.android.domain.QQUserProfile
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.ChristmasSantaHat
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.IanRouteTransitionKind
import com.ianmusica.android.ui.components.IanSettingsSectionTitle
import com.ianmusica.android.ui.components.IosPushAnimatedContent
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.TabletReadableMaxWidthDp
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.ianRouteTransform
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.rememberChristmasEasterEggActive
import com.ianmusica.android.ui.components.rememberFullscreenShaderOptions
import com.ianmusica.android.ui.components.rememberPlayerBackgroundOptions
import com.ianmusica.android.ui.components.rememberSettledContentWidthDp
import com.ianmusica.android.ui.components.resolvePlayerBackgroundLabel
import com.ianmusica.android.ui.lyrics.FullscreenShaderStyle
import com.ianmusica.android.update.AppUpdateViewModel
import com.ianmusica.android.util.CrashLogger
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationLayout
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedPage
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioNavigationLayout
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarExpanded
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.GlasmioTextField

internal val LocalHideSectionTitle = compositionLocalOf { false }

/** 开源致谢条目：名称 + 用途（走 strings.xml 支持中英双语）+ 项目主页。 */
private class OpenSourceCredit(
    val name: String,
    @StringRes val roleRes: Int,
    val url: String? = null,
)

private const val OPEN_SOURCE_REPO_URL = "https://github.com/Ianzhyh/IMusic"

private val OpenSourceCredits = listOf(
    OpenSourceCredit("Glasmio", R.string.credit_glasmio, "https://github.com/NEORUAA/Glasmio"),
    OpenSourceCredit("MeiloX", R.string.credit_meilox, "https://github.com/NEORUAA/MeiloX"),
    OpenSourceCredit("QQMusicApi", R.string.credit_qqmusicapi, "https://github.com/L-1124/QQMusicApi"),
    OpenSourceCredit("AndroidX / Media3", R.string.credit_androidx),
    OpenSourceCredit("Jetpack Compose", R.string.credit_compose),
    OpenSourceCredit("Hilt / Room", R.string.credit_hilt_room),
    OpenSourceCredit("OkHttp / Retrofit", R.string.credit_okhttp),
    OpenSourceCredit("Coil", R.string.credit_coil),
)

private class SettingsNavEntry(
    val key: String,
    val title: String,
    val sfSymbol: String,
    val summary: String? = null,
    val content: @Composable () -> Unit,
)

private class SettingsNavGroup(
    val id: String,
    val title: String,
    val keys: List<String>,
)

private val SettingsVipBadgeStyle = TextStyle(
    fontSize = 10.sp,
    fontWeight = FontWeight.SemiBold,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

/**
 * iOS 26 风格设置页：
 * - 顶置 Apple ID 风格个人账号名片（头像 + 昵称 + VIP/同步状态，点开直达账号主页）；
 * - 4 大逻辑清晰、零标题重复的分组（音乐与听感 / 外观与交互 / 数据与安全 / 应用信息），
 *   每一行右侧均带实时状态摘要，手机单栏与平板双栏左栏保持完全一致的编排；
 * - 视觉化三连主题外观选择器、所见即所得歌词实时预览卡、以及接入真实磁盘统计的分段式「存储与缓存」管理页。
 */
@Composable
fun SettingsPage(
    onBack: () -> Unit,
    showBackButton: Boolean = false,
    bottomPadding: Dp = 0.dp,
    userProfile: QQUserProfile? = null,
    isSyncingCloud: Boolean = false,
    onOpenAccount: (() -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null,
    /** 单栏推入二级设置子页时回调 true，方便外层平板隐藏顶部 TabBar 避免顶栏冲突。 */
    onSinglePaneSubPageOpenChange: (Boolean) -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val colors = LocalGlassColors.current
    val cookieSavedToast = stringResource(R.string.toast_cookie_saved)
    val cacheClearedToast = stringResource(R.string.toast_cache_cleared)
    val audioCacheClearedToast = stringResource(R.string.settings_storage_audio_cleared_toast)
    val allCacheClearedToast = stringResource(R.string.settings_storage_all_cleared_toast)
    val searchHistoryClearedToast = stringResource(R.string.toast_search_history_cleared)
    val easterEggNoUpdateClicked = stringResource(R.string.easter_egg_no_update_clicked)
    val easterEggNoUpdateRemaining = stringResource(R.string.easter_egg_no_update_remaining)
    val backText = stringResource(R.string.action_back)
    val settingsTitle = stringResource(R.string.settings_title)
    val sectionPlaybackQuality = stringResource(R.string.settings_section_playback_quality)
    val qualitySelection = stringResource(R.string.settings_quality_selection)
    val gaplessPlaybackTitle = stringResource(R.string.settings_gapless_playback)
    val gaplessPlaybackDesc = stringResource(R.string.settings_gapless_playback_desc)
    val lyricsTranslationTitle = stringResource(R.string.settings_lyrics_translation)
    val lyricsTranslationDesc = stringResource(R.string.settings_lyrics_translation_desc)
    val sectionAppearance = stringResource(R.string.settings_section_appearance)
    val sectionIsland = stringResource(R.string.settings_section_island)
    val themeSystem = stringResource(R.string.settings_theme_system)
    val themeLight = stringResource(R.string.settings_theme_light)
    val themeDark = stringResource(R.string.settings_theme_dark)
    val bgFlowSpeedTitle = stringResource(R.string.settings_bg_flow_speed)
    val bgFlowSpeedDesc = stringResource(R.string.settings_bg_flow_speed_desc)
    val bgColorIntensityTitle = stringResource(R.string.settings_bg_color_intensity)
    val bgColorIntensityDesc = stringResource(R.string.settings_bg_color_intensity_desc)
    val keepBarExpandedTitle = stringResource(R.string.settings_floating_orb_mode)
    val keepBarExpandedDesc = stringResource(R.string.settings_floating_orb_mode_desc)
    val showSettingsTabTitle = stringResource(R.string.settings_show_settings_tab)
    val showSettingsTabDesc = stringResource(R.string.settings_show_settings_tab_desc)
    val sectionStorage = stringResource(R.string.settings_storage_management)
    val clearSearchHistoryTitle = stringResource(R.string.settings_clear_search_history)
    val clearSearchHistoryDesc = stringResource(R.string.settings_clear_search_history_desc)
    val sectionCredentials = stringResource(R.string.settings_advanced_credentials)
    val qqCookieTitle = stringResource(R.string.settings_qq_cookie)
    val qqCookieHint = stringResource(R.string.settings_qq_cookie_hint)
    val qqLoginButton = stringResource(R.string.settings_qq_login)
    val saveButton = stringResource(R.string.action_save)
    val sectionAbout = stringResource(R.string.settings_section_about)
    val checkUpdate = stringResource(R.string.settings_check_update)
    val sectionDiagnostics = stringResource(R.string.settings_section_diagnostics)
    val sectionEffects = stringResource(R.string.settings_section_effects)
    val lyricsSettingsTitle = stringResource(R.string.lyrics_settings_title)
    val exportCrashLogsTitle = stringResource(R.string.settings_export_crash_logs)
    val exportCrashLogsDesc = stringResource(R.string.settings_export_crash_logs_desc)
    val shareReadFailed = stringResource(R.string.share_read_failed)
    val shareCrashLogSubject = stringResource(R.string.share_crash_log_subject)
    val shareCrashLogChooserTitle = stringResource(R.string.share_crash_log_chooser_title)

    val isCompactLandscape = com.ianmusica.android.ui.components.rememberIsCompactLandscape()
    val contentWidthDp = rememberSettledContentWidthDp()
    val useDualPane = com.ianmusica.android.ui.components.shouldUseSettingsDualPane(contentWidthDp, isCompactLandscape)

    val savedCookie by viewModel.savedCookie.collectAsStateWithLifecycle(initialValue = "")
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle(initialValue = "system")
    val audioQuality by viewModel.audioQuality.collectAsStateWithLifecycle(initialValue = "high")
    val downloadQuality by viewModel.downloadQuality.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK,
    )
    val gaplessPlayback by viewModel.gaplessPlayback.collectAsStateWithLifecycle(initialValue = true)
    val crossfadeSeconds by viewModel.crossfadeSeconds.collectAsStateWithLifecycle(initialValue = 0)
    val radioMode by viewModel.radioMode.collectAsStateWithLifecycle(initialValue = true)
    val backupExportOkToast = stringResource(R.string.settings_backup_export_ok)
    val backupExportFailToast = stringResource(R.string.settings_backup_export_fail)
    val backupImportFailToast = stringResource(R.string.settings_backup_import_fail)
    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(uri) { ok ->
                AppToastManager.show(if (ok) backupExportOkToast else backupExportFailToast)
            }
        }
    }
    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri) { summary ->
                if (summary != null) {
                    AppToastManager.show(
                        context.getString(
                            R.string.settings_backup_import_ok,
                            summary.playlistsRestored,
                            summary.tracksRestored,
                        ),
                    )
                } else {
                    AppToastManager.show(backupImportFailToast)
                }
            }
        }
    }
    val showTranslation by viewModel.showTranslation.collectAsStateWithLifecycle(initialValue = true)
    val bgDriftSpeed by viewModel.bgDriftSpeed.collectAsStateWithLifecycle(initialValue = 1f)
    val bgColorIntensity by viewModel.bgColorIntensity.collectAsStateWithLifecycle(initialValue = 1f)
    val keepBarExpanded by viewModel.floatingOrbEnabled.collectAsStateWithLifecycle(initialValue = false)
    val showSettingsTab by viewModel.showSettingsTab.collectAsStateWithLifecycle(initialValue = true)
    val backgroundStyle by viewModel.playerBackgroundStyle.collectAsStateWithLifecycle(
        initialValue = PlayerBackgroundStyle.MESH,
    )
    val fullscreenShaderStyle by viewModel.fullscreenShaderStyle.collectAsStateWithLifecycle(
        initialValue = FullscreenShaderStyle.AMLL_ISOLATION,
    )
    val dynamicCoverEnabled by viewModel.dynamicCoverEnabled.collectAsStateWithLifecycle(
        initialValue = true,
    )
    val dynamicCoverWifiOnly by viewModel.dynamicCoverWifiOnly.collectAsStateWithLifecycle(
        initialValue = false,
    )
    val fullBleedStaticCover by viewModel.fullBleedStaticCover.collectAsStateWithLifecycle(
        initialValue = false,
    )
    val glassEffectMode by viewModel.glassEffectMode.collectAsStateWithLifecycle(
        initialValue = GlassEffectMode.DEFAULT,
    )
    val sheetGlassQuality by viewModel.sheetGlassQuality.collectAsStateWithLifecycle()
    val clipboardLinkAutoDetect by viewModel.clipboardLinkAutoDetect.collectAsStateWithLifecycle()
    val audioEffectSettings by viewModel.audioEffects.collectAsStateWithLifecycle()
    val effectBands by viewModel.effectBands.collectAsStateWithLifecycle(initialValue = emptyList())
    val effectsAvailable by viewModel.effectsAvailable.collectAsStateWithLifecycle(initialValue = true)
    val lyricSettings by viewModel.lyricSettings.collectAsStateWithLifecycle(initialValue = LyricSettings())
    val floatingLyricsSettings by viewModel.floatingLyricsSettings.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.domain.FloatingLyricsSettings(),
    )
    val vendorIslandSettings by viewModel.vendorIslandSettings.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.domain.VendorIslandSettings(),
    )
    val storageUsage by viewModel.storageUsage.collectAsStateWithLifecycle()
    val audioCacheLimitMb by viewModel.audioCacheLimitMb.collectAsStateWithLifecycle()
    val isCleaningStorage by viewModel.isCleaningStorage.collectAsStateWithLifecycle()

    var cookieInput by remember { mutableStateOf("") }
    var showQQLogin by rememberSaveable { mutableStateOf(false) }
    var showClearAllCacheConfirm by remember { mutableStateOf(false) }
    var updateClickCount by remember { mutableIntStateOf(0) }
    var currentUpdateToast by remember { mutableStateOf<android.widget.Toast?>(null) }
    var showUpdateEasterEgg by remember { mutableStateOf(false) }
    var hasCrashLogs by remember { mutableStateOf(false) }
    var selectedSectionIndex by rememberSaveable { mutableIntStateOf(0) }
    var openedSectionIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    val updateViewModel: AppUpdateViewModel = hiltViewModel()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val alreadyLatestToast = stringResource(
        R.string.toast_already_latest,
        updateViewModel.currentVersionName,
    )
    LaunchedEffect(updateState) {
        if (updateState is com.ianmusica.android.update.UpdateUiState.UpToDate) {
            AppToastManager.show(alreadyLatestToast)
            updateViewModel.dismiss()
        }
    }
    val updateDialogShowing = updateState !is com.ianmusica.android.update.UpdateUiState.Idle &&
        updateState !is com.ianmusica.android.update.UpdateUiState.Checking &&
        updateState !is com.ianmusica.android.update.UpdateUiState.UpToDate

    LaunchedEffect(useDualPane) {
        if (useDualPane) {
            openedSectionIndex?.let { selectedSectionIndex = it }
            openedSectionIndex = null
        }
    }
    LaunchedEffect(useDualPane, openedSectionIndex) {
        onSinglePaneSubPageOpenChange(!useDualPane && openedSectionIndex != null)
    }
    DisposableEffect(Unit) {
        onDispose { onSinglePaneSubPageOpenChange(false) }
    }

    BackHandler(enabled = !updateDialogShowing && !useDualPane && openedSectionIndex != null) {
        openedSectionIndex = null
    }
    BackHandler(
        enabled = !updateDialogShowing && showBackButton && (useDualPane || openedSectionIndex == null),
        onBack = onBack,
    )

    var lastSyncedCookie by remember { mutableStateOf("") }
    LaunchedEffect(savedCookie) {
        if (cookieInput.isEmpty() || cookieInput == lastSyncedCookie) {
            cookieInput = savedCookie
        }
        lastSyncedCookie = savedCookie
    }
    LaunchedEffect(Unit) {
        hasCrashLogs = CrashLogger.hasCrashLogs(context)
        viewModel.refreshStorageUsage()
    }

    if (showQQLogin) {
        QQLoginScreen(
            onCookieIntercepted = { cookie ->
                cookieInput = cookie
                viewModel.saveCookie(cookie)
                AppToastManager.show(cookieSavedToast)
                showQQLogin = false
            },
            onClose = { showQQLogin = false },
        )
        return
    }

    val deviceOutputChannels = viewModel.currentOutputChannels()
    val effectiveSavedQuality = AudioQuality.clampToDeviceCapability(
        AudioQuality.fromPrefKey(audioQuality),
        deviceOutputChannels,
    )
    val autoQualityLabel = stringResource(R.string.audio_quality_auto)
    val currentQualityLabel = if (AudioQuality.isAutoPreference(audioQuality)) {
        autoQualityLabel
    } else effectiveSavedQuality.label
    val themeModeSummary = when (themeMode) {
        "light" -> themeLight
        "dark" -> themeDark
        else -> themeSystem
    }
    val lyricsSummary = if (lyricSettings.style == LyricStyle.KARAOKE) {
        stringResource(R.string.lyrics_style_karaoke)
    } else {
        stringResource(R.string.lyrics_style_jelly)
    }
    val effectsSummary = stringResource(
        if (audioEffectSettings.enabled || audioEffectSettings.bassBoostPercent > 0 || audioEffectSettings.virtualizerPercent > 0 || audioEffectSettings.loudnessEnabled) {
            R.string.settings_theme_on
        } else {
            R.string.settings_theme_off
        },
    )
    val islandSummary = stringResource(
        if (vendorIslandSettings.enabled) R.string.settings_theme_on else R.string.settings_theme_off,
    )
    val storageSummary = if (storageUsage.loaded) formatStorageSize(storageUsage.totalManagedBytes) else null
    val credentialSummary = stringResource(
        if (savedCookie.isNotBlank()) R.string.settings_credential_configured else R.string.settings_credential_unconfigured,
    )

    // ── 各二级分节内容 ──
    val playbackQualitySection: @Composable () -> Unit = {
        val qualityOptions = remember(autoQualityLabel, deviceOutputChannels) {
            listOf(AudioQuality.PREF_AUTO to autoQualityLabel) +
                AudioQuality.selectableTiersForDevice(deviceOutputChannels).map { it.prefKey to it.label }
        }
        val downloadAskLabel = stringResource(R.string.download_quality_ask)
        val downloadFollowLabel = stringResource(R.string.download_quality_follow_playback)
        val downloadQualityOptions = remember(downloadAskLabel, downloadFollowLabel, deviceOutputChannels) {
            listOf(
                com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK to downloadAskLabel,
                com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_FOLLOW_PLAYBACK to downloadFollowLabel,
            ) + AudioQuality.selectableTiersForDevice(deviceOutputChannels)
                .sortedByDescending { it.level }
                .map { it.prefKey to it.label }
        }
        val currentDownloadQualityValue = when (downloadQuality) {
            com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK,
            com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_FOLLOW_PLAYBACK,
            -> downloadQuality
            else -> AudioQuality.fromPrefKeyOrNull(downloadQuality)
                ?.let { AudioQuality.clampToDeviceCapability(it, deviceOutputChannels).prefKey }
                ?: com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK
        }
        val currentDownloadQualityLabel = downloadQualityOptions
            .firstOrNull { it.first == currentDownloadQualityValue }
            ?.second
            ?: downloadAskLabel
        Column(modifier = Modifier.fillMaxWidth()) {
            GlasmioGroupedList {
                SettingsChoiceRow(
                    title = qualitySelection,
                    valueLabel = currentQualityLabel,
                    options = qualityOptions,
                    current = if (AudioQuality.isAutoPreference(audioQuality)) AudioQuality.PREF_AUTO else effectiveSavedQuality.prefKey,
                    onSelect = { viewModel.saveAudioQuality(it) },
                    sfSymbol = "waveform",
                    showTopSeparator = false,
                )
                SettingsChoiceRow(
                    title = stringResource(R.string.settings_download_quality),
                    valueLabel = currentDownloadQualityLabel,
                    options = downloadQualityOptions,
                    current = currentDownloadQualityValue,
                    onSelect = { viewModel.saveDownloadQuality(it) },
                    sfSymbol = "arrow.down.circle",
                    showTopSeparator = true,
                )
                GlasmioListRow(
                    title = gaplessPlaybackTitle,
                    subtitle = gaplessPlaybackDesc,
                    systemName = "forward.end.fill",
                    trailing = {
                        GlasmioSwitch(
                            checked = gaplessPlayback,
                            onCheckedChange = { viewModel.saveGaplessPlayback(it) },
                        )
                    },
                )
                val crossfadeOffText = stringResource(R.string.settings_crossfade_off)
                val crossfadeSecTemplate = stringResource(R.string.settings_crossfade_seconds, 1)
                GlasmioSettingsSliderRow(
                    title = stringResource(R.string.settings_crossfade_title),
                    description = stringResource(R.string.settings_crossfade_desc),
                    systemName = "waveform.path.ecg",
                    value = crossfadeSeconds.toFloat(),
                    valueRange = 0f..8f,
                    valueLabel = { raw ->
                        val sec = kotlin.math.round(raw).toInt().coerceIn(0, 8)
                        if (sec == 0) crossfadeOffText else crossfadeSecTemplate.replace("1", sec.toString())
                    },
                    onValueChange = { raw ->
                        viewModel.saveCrossfadeSeconds(kotlin.math.round(raw).toInt().coerceIn(0, 8))
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.player_radio_mode),
                    subtitle = stringResource(R.string.player_radio_mode_desc),
                    systemName = "infinity",
                    trailing = {
                        GlasmioSwitch(
                            checked = radioMode,
                            onCheckedChange = { viewModel.saveRadioMode(it) },
                        )
                    },
                )
                GlasmioListRow(
                    title = lyricsTranslationTitle,
                    subtitle = lyricsTranslationDesc,
                    systemName = "translate",
                    trailing = {
                        GlasmioSwitch(
                            checked = showTranslation,
                            onCheckedChange = { viewModel.saveShowTranslation(it) },
                        )
                    },
                )
            }
        }
    }

    val effectsSection: @Composable () -> Unit = {
        AudioEffectSection(
            settings = audioEffectSettings,
            bands = effectBands,
            available = effectsAvailable,
            onUpdate = { viewModel.updateAudioEffects(it) },
        )
    }

    val lyricsSection: @Composable () -> Unit = {
        LyricsSettingsSection(
            settings = lyricSettings,
            floatingLyrics = floatingLyricsSettings,
            backdrop = null,
            onSave = { viewModel.saveLyricSettings(it) },
            onSaveFloatingLyrics = { viewModel.saveFloatingLyricsSettings(it) },
        )
    }

    val islandSection: @Composable () -> Unit = {
        val settings = vendorIslandSettings
        val save: (com.ianmusica.android.domain.VendorIslandSettings) -> Unit = {
            viewModel.saveVendorIslandSettings(it)
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.settings_island_enabled),
                    subtitle = stringResource(R.string.settings_island_enabled_desc),
                    systemName = "sparkles",
                    showTopSeparator = false,
                    trailing = {
                        GlasmioSwitch(
                            checked = settings.enabled,
                            onCheckedChange = { save(settings.copy(enabled = it)) },
                        )
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_island_xiaomi),
                    subtitle = stringResource(R.string.settings_island_xiaomi_desc),
                    systemName = "circle.hexagongrid.fill",
                    trailing = {
                        GlasmioSwitch(
                            checked = settings.xiaomi,
                            onCheckedChange = { save(settings.copy(xiaomi = it)) },
                        )
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_island_vivo_superx),
                    systemName = "waveform",
                    trailing = {
                        GlasmioSwitch(
                            checked = settings.vivoSuperX,
                            onCheckedChange = { save(settings.copy(vivoSuperX = it)) },
                        )
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_island_vivo_card),
                    systemName = "music.note",
                    trailing = {
                        GlasmioSwitch(
                            checked = settings.vivoMusicCard,
                            onCheckedChange = { save(settings.copy(vivoMusicCard = it)) },
                        )
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_island_oplus),
                    systemName = "text.alignleft",
                    trailing = {
                        GlasmioSwitch(
                            checked = settings.oplusLyrics,
                            onCheckedChange = { save(settings.copy(oplusLyrics = it)) },
                        )
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_island_meizu),
                    systemName = "bolt.fill",
                    trailing = {
                        GlasmioSwitch(
                            checked = settings.meizu,
                            onCheckedChange = { save(settings.copy(meizu = it)) },
                        )
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_island_live_update),
                    subtitle = stringResource(R.string.settings_island_live_update_desc),
                    systemName = "rectangle.expand.vertical",
                    trailing = {
                        GlasmioSwitch(
                            checked = settings.liveUpdate,
                            onCheckedChange = { save(settings.copy(liveUpdate = it)) },
                        )
                    },
                )
            }
        }
    }

    val appearanceSection: @Composable () -> Unit = {
        val backgroundOptions = rememberPlayerBackgroundOptions()
        val currentBackgroundLabel = resolvePlayerBackgroundLabel(backgroundStyle, backgroundOptions)
        val fullscreenShaderOptions = rememberFullscreenShaderOptions()
        val currentFullscreenShaderLabel = fullscreenShaderOptions
            .firstOrNull { it.first == fullscreenShaderStyle }?.second
            ?: fullscreenShaderOptions.first().second
        val glassClearLabel = stringResource(R.string.settings_glass_mode_clear)
        val glassDefaultLabel = stringResource(R.string.settings_glass_mode_default)
        val glassGaussianLabel = stringResource(R.string.settings_glass_mode_gaussian)
        val glassSolidLabel = stringResource(R.string.settings_glass_mode_solid)
        val glassOptions = listOf(
            GlassEffectMode.CLEAR to glassClearLabel,
            GlassEffectMode.DEFAULT to glassDefaultLabel,
            GlassEffectMode.GAUSSIAN_BLUR to glassGaussianLabel,
            GlassEffectMode.SOLID to glassSolidLabel,
        )
        val currentGlassLabel = when (glassEffectMode) {
            GlassEffectMode.CLEAR -> glassClearLabel
            GlassEffectMode.DEFAULT -> glassDefaultLabel
            GlassEffectMode.GAUSSIAN_BLUR -> glassGaussianLabel
            GlassEffectMode.SOLID -> glassSolidLabel
        }
        val sheetGlassAutoLabel = stringResource(R.string.settings_sheet_glass_auto)
        val sheetGlassLiveLabel = stringResource(R.string.settings_sheet_glass_realtime)
        val sheetGlassSmoothLabel = stringResource(R.string.settings_sheet_glass_performance)
        val sheetGlassOptions = listOf(
            SheetGlassQuality.AUTO to sheetGlassAutoLabel,
            SheetGlassQuality.REALTIME to sheetGlassLiveLabel,
            SheetGlassQuality.PERFORMANCE to sheetGlassSmoothLabel,
        )
        val currentSheetGlassLabel = when (sheetGlassQuality) {
            SheetGlassQuality.AUTO -> sheetGlassAutoLabel
            SheetGlassQuality.REALTIME -> sheetGlassLiveLabel
            SheetGlassQuality.PERFORMANCE -> sheetGlassSmoothLabel
        }
        val showFluidTuning = backgroundStyle != PlayerBackgroundStyle.CLASSIC

        Column(modifier = Modifier.fillMaxWidth()) {
            // ── 1. iOS 三连可视化主题外观卡片 ──
            IanSettingsSectionTitle(stringResource(R.string.settings_appearance_theme_group))
            ThemeAppearanceSelectorCard(
                selectedMode = themeMode,
                systemLabel = themeSystem,
                lightLabel = themeLight,
                darkLabel = themeDark,
                onSelect = { viewModel.saveThemeMode(it) },
            )

            // ── 2. 播放器背景与视效 ──
            IanSettingsSectionTitle(stringResource(R.string.settings_appearance_player_group))
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.appearance_dynamic_cover_title),
                    subtitle = stringResource(R.string.appearance_dynamic_cover_desc),
                    systemName = "play.square.stack",
                    showTopSeparator = false,
                    showDisclosure = false,
                    trailing = {
                        GlasmioSwitch(
                            checked = dynamicCoverEnabled,
                            onCheckedChange = { viewModel.saveDynamicCoverEnabled(it) },
                        )
                    },
                )
                if (dynamicCoverEnabled) {
                    GlasmioListRow(
                        title = stringResource(R.string.appearance_dynamic_cover_wifi_only),
                        subtitle = stringResource(R.string.appearance_dynamic_cover_wifi_only_desc),
                        systemName = "wifi",
                        showTopSeparator = true,
                        showDisclosure = false,
                        trailing = {
                            GlasmioSwitch(
                                checked = dynamicCoverWifiOnly,
                                onCheckedChange = { viewModel.saveDynamicCoverWifiOnly(it) },
                            )
                        },
                    )
                }
                GlasmioListRow(
                    title = stringResource(R.string.appearance_full_bleed_static_cover_title),
                    subtitle = stringResource(R.string.appearance_full_bleed_static_cover_desc),
                    systemName = "rectangle.expand.vertical",
                    showTopSeparator = true,
                    showDisclosure = false,
                    trailing = {
                        GlasmioSwitch(
                            checked = fullBleedStaticCover,
                            onCheckedChange = { viewModel.saveFullBleedStaticCover(it) },
                        )
                    },
                )
                SettingsChoiceRow(
                    title = stringResource(R.string.appearance_player_background),
                    description = stringResource(R.string.appearance_player_background_desc),
                    valueLabel = currentBackgroundLabel,
                    options = backgroundOptions,
                    current = if (backgroundStyle == PlayerBackgroundStyle.DYNAMIC_COVER) {
                        PlayerBackgroundStyle.MESH
                    } else {
                        backgroundStyle
                    },
                    sfSymbol = "paintpalette",
                    showTopSeparator = true,
                    onSelect = { viewModel.savePlayerBackgroundStyle(it) },
                )
                SettingsChoiceRow(
                    title = stringResource(R.string.appearance_fullscreen_background),
                    description = stringResource(R.string.appearance_fullscreen_background_desc),
                    valueLabel = currentFullscreenShaderLabel,
                    options = fullscreenShaderOptions,
                    current = fullscreenShaderStyle,
                    sfSymbol = "wand.and.stars",
                    showTopSeparator = true,
                    onSelect = { viewModel.saveFullscreenShaderStyle(it) },
                )
                if (showFluidTuning) {
                    GlasmioSettingsSliderRow(
                        title = bgFlowSpeedTitle,
                        description = bgFlowSpeedDesc,
                        systemName = "wind",
                        value = bgDriftSpeed,
                        valueRange = 0f..2f,
                        valueLabel = { "%.1f×".format(it) },
                        onValueChange = { viewModel.saveBgDriftSpeed(it) },
                    )
                    GlasmioSettingsSliderRow(
                        title = bgColorIntensityTitle,
                        description = bgColorIntensityDesc,
                        systemName = "drop.halffull",
                        value = bgColorIntensity,
                        valueRange = 0f..1.5f,
                        valueLabel = { "%.0f%%".format(it * 100) },
                        onValueChange = { viewModel.saveBgColorIntensity(it) },
                    )
                }
            }

            // ── 3. 玻璃材质与导航 ──
            IanSettingsSectionTitle(stringResource(R.string.settings_appearance_glass_nav_group))
            GlasmioGroupedList {
                SettingsChoiceRow(
                    title = stringResource(R.string.settings_glass_effect_title),
                    description = stringResource(R.string.settings_glass_effect_desc),
                    valueLabel = currentGlassLabel,
                    options = glassOptions,
                    current = glassEffectMode,
                    sfSymbol = "sparkles.rectangle.stack",
                    showTopSeparator = false,
                    onSelect = { viewModel.saveGlassEffectMode(it) },
                )
                SettingsChoiceRow(
                    title = stringResource(R.string.settings_sheet_glass_title),
                    description = stringResource(R.string.settings_sheet_glass_desc),
                    valueLabel = currentSheetGlassLabel,
                    options = sheetGlassOptions,
                    current = sheetGlassQuality,
                    sfSymbol = "rectangle.stack",
                    showTopSeparator = true,
                    onSelect = { viewModel.saveSheetGlassQuality(it) },
                )
                GlasmioListRow(
                    title = showSettingsTabTitle,
                    subtitle = showSettingsTabDesc,
                    systemName = "rectangle.bottomthird.inset.filled",
                    trailing = {
                        GlasmioSwitch(
                            checked = showSettingsTab,
                            onCheckedChange = { viewModel.saveShowSettingsTab(it) },
                        )
                    },
                )
                GlasmioListRow(
                    title = keepBarExpandedTitle,
                    subtitle = keepBarExpandedDesc,
                    systemName = "dock.rectangle",
                    trailing = {
                        GlasmioSwitch(
                            checked = keepBarExpanded,
                            onCheckedChange = { viewModel.saveFloatingOrbEnabled(it) },
                        )
                    },
                )
            }
        }
    }

    val storageSection: @Composable () -> Unit = {
        LaunchedEffect(Unit) {
            viewModel.refreshStorageUsage()
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            // ── 1. iOS 风格可视化分段存储空间概览卡 ──
            StorageOverviewCard(
                usage = storageUsage,
                isBusy = isCleaningStorage,
            )

            // ── 2. 分类明细与按项清理 ──
            IanSettingsSectionTitle(stringResource(R.string.settings_storage_breakdown_title))
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.settings_storage_downloads),
                    subtitle = stringResource(R.string.settings_storage_downloads_desc, storageUsage.downloadedCount),
                    systemName = "arrow.down.circle",
                    showTopSeparator = false,
                    showDisclosure = onOpenDownloads != null,
                    onClick = onOpenDownloads,
                    trailing = {
                        Text(
                            text = formatStorageSize(storageUsage.downloadedBytes),
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                        )
                    },
                )
                val audioCacheLimitOptions = remember {
                    listOf(
                        200 to "200 MB",
                        512 to "512 MB",
                        1024 to "1 GB",
                        2048 to "2 GB",
                    )
                }
                val currentAudioCacheLimitLabel = audioCacheLimitOptions.firstOrNull { it.first == audioCacheLimitMb }?.second
                    ?: "${audioCacheLimitMb} MB"
                SettingsChoiceRow(
                    title = stringResource(R.string.settings_storage_audio_cache_limit),
                    description = stringResource(R.string.settings_storage_audio_cache_limit_desc),
                    valueLabel = currentAudioCacheLimitLabel,
                    options = audioCacheLimitOptions,
                    current = audioCacheLimitMb,
                    sfSymbol = "externaldrive",
                    showTopSeparator = true,
                    onSelect = { viewModel.saveAudioCacheLimitMb(it) },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_storage_audio_cache),
                    subtitle = stringResource(R.string.settings_storage_audio_cache_desc),
                    systemName = "waveform",
                    enabled = !isCleaningStorage,
                    showDisclosure = false,
                    onClick = {
                        viewModel.clearCache { AppToastManager.show(audioCacheClearedToast) }
                    },
                    trailing = {
                        Text(
                            text = formatStorageSize(storageUsage.audioCacheBytes),
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                        )
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_storage_visual_cache),
                    subtitle = stringResource(R.string.settings_storage_visual_cache_desc),
                    systemName = "photo.stack",
                    enabled = !isCleaningStorage,
                    showDisclosure = false,
                    onClick = {
                        viewModel.clearVisualCaches { AppToastManager.show(cacheClearedToast) }
                    },
                    trailing = {
                        Text(
                            text = formatStorageSize(storageUsage.visualCacheBytes),
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                        )
                    },
                )
                GlasmioListRow(
                    title = clearSearchHistoryTitle,
                    subtitle = clearSearchHistoryDesc,
                    systemName = "clock.arrow.circlepath",
                    showDisclosure = false,
                    onClick = {
                        viewModel.clearSearchHistory()
                        AppToastManager.show(searchHistoryClearedToast)
                    },
                )
            }

            // ── 2.5 本地歌单与设置 JSON 一键备份 / 恢复（SAF 零存储权限）──
            Spacer(Modifier.height(16.dp))
            IanSettingsSectionTitle(stringResource(R.string.settings_backup_section_title))
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.settings_backup_export_title),
                    subtitle = stringResource(R.string.settings_backup_export_desc),
                    systemName = "square.and.arrow.up",
                    showTopSeparator = false,
                    showDisclosure = true,
                    onClick = {
                        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US)
                            .format(java.util.Date())
                        backupExportLauncher.launch("imusic_backup_$stamp.json")
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_backup_import_title),
                    subtitle = stringResource(R.string.settings_backup_import_desc),
                    systemName = "square.and.arrow.down",
                    showTopSeparator = true,
                    showDisclosure = true,
                    onClick = {
                        backupImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                )
            }

            // ── 3. 一键清理全部可释放缓存（安全保留离线下载歌曲）──
            Spacer(Modifier.height(16.dp))
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.settings_storage_clear_all),
                    systemName = "trash",
                    titleColor = if (storageUsage.reclaimableBytes > 0L) colors.destructive else colors.secondaryContent,
                    enabled = !isCleaningStorage && storageUsage.reclaimableBytes > 0L,
                    showTopSeparator = false,
                    showDisclosure = false,
                    trailing = {
                        if (isCleaningStorage) {
                            IanProgressIndicator(color = colors.accent, size = 16.dp)
                        } else {
                            Text(
                                text = formatStorageSize(storageUsage.reclaimableBytes),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                            )
                        }
                    },
                    onClick = { showClearAllCacheConfirm = true },
                )
            }
            GlasmioGroupedTableFooter(stringResource(R.string.settings_storage_footer_safe))
        }
    }

    val credentialsSection: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            IanSettingsSectionTitle(stringResource(R.string.settings_link_section_title))
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.settings_clipboard_link_title),
                    subtitle = stringResource(R.string.settings_clipboard_link_desc),
                    systemName = "doc.on.clipboard",
                    showTopSeparator = false,
                    showDisclosure = false,
                    trailing = {
                        GlasmioSwitch(
                            checked = clipboardLinkAutoDetect,
                            onCheckedChange = { viewModel.saveClipboardLinkAutoDetect(it) },
                        )
                    },
                )
                GlasmioListRow(
                    title = stringResource(R.string.settings_default_links_title),
                    subtitle = stringResource(R.string.settings_default_links_desc),
                    systemName = "link",
                    showTopSeparator = true,
                    showDisclosure = true,
                    onClick = {
                        val pkgUri = android.net.Uri.parse("package:${context.packageName}")
                        val openDefaultIntent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, pkgUri)
                        } else {
                            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                        }
                        val launched = runCatching { context.startActivity(openDefaultIntent); true }.getOrDefault(false)
                        if (!launched) {
                            runCatching {
                                context.startActivity(
                                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
                                )
                            }
                        }
                    },
                )
            }
            GlasmioGroupedTableFooter(stringResource(R.string.settings_link_section_footer))
            Spacer(Modifier.height(16.dp))
            GlasmioSectionTitle(qqCookieTitle)
            GlasmioGroupedList {
                GlasmioTextField(
                    value = cookieInput,
                    onValueChange = { cookieInput = it },
                    placeholder = "uin=...; qm_keyst=...",
                )
            }
            GlasmioGroupedTableFooter(qqCookieHint)
            Spacer(Modifier.height(12.dp))
            val pageBg = if (colors.isDark) colors.groupedBackground else Color.White
            val credBackdrop = rememberCanvasBackdrop { drawRect(pageBg) }
            CompositionLocalProvider(
                LocalIosToolbarActionGroup provides null,
                LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
            ) {
                BottomNavigationContact(
                    backdrop = credBackdrop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                ) {
                    GlassSurface(
                        onClick = { showQQLogin = true },
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        backdrop = credBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Text(
                            text = qqLoginButton,
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.content,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))
                    GlassSurface(
                        onClick = {
                            viewModel.saveCookie(cookieInput)
                            AppToastManager.show(cookieSavedToast)
                        },
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        navigationSurfaceColor = colors.accent.copy(alpha = 0.22f),
                        backdrop = credBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Text(
                            text = saveButton,
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    val aboutSection: @Composable () -> Unit = {
        val iconShape = remember { ContinuousRoundedRectangle(18.dp) }
        val christmasActive by rememberChristmasEasterEggActive()
        val christmasQuotes = listOf(
            stringResource(R.string.christmas_egg_quote_1),
            stringResource(R.string.christmas_egg_quote_2),
            stringResource(R.string.christmas_egg_quote_3),
        )
        val eeQuotes = listOf(
            stringResource(R.string.ee_quote_1),
            stringResource(R.string.ee_quote_2),
            stringResource(R.string.ee_quote_3),
            stringResource(R.string.ee_quote_4),
            stringResource(R.string.ee_quote_5),
        )
        val eeNight = stringResource(R.string.ee_version_night)
        val eeMorning = stringResource(R.string.ee_version_morning)
        val eeDay = stringResource(R.string.ee_version_day)
        var iconTapCount by remember { mutableIntStateOf(0) }
        var lastIconTapAt by remember { mutableStateOf(0L) }
        var verTapCount by remember { mutableIntStateOf(0) }
        var lastVerTapAt by remember { mutableStateOf(0L) }
        val iconSpin = remember { androidx.compose.animation.core.Animatable(0f) }
        val iconPulse = remember { androidx.compose.animation.core.Animatable(1f) }
        val eeScope = rememberCoroutineScope()
        val eeHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(74.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = iconSpin.value
                            val s = iconPulse.value
                            scaleX = s
                            scaleY = s
                        }
                        .clip(iconShape)
                        .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .homeArtworkBorder(iconShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                        val now = android.os.SystemClock.elapsedRealtime()
                        iconTapCount = if (now - lastIconTapAt <= 2_500L) iconTapCount + 1 else 1
                        lastIconTapAt = now
                        eeHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        eeScope.launch {
                            iconPulse.snapTo(0.88f)
                            iconPulse.animateTo(1f, SpringPresets.liquidDroplet())
                        }
                        if (iconTapCount >= 5) {
                            iconTapCount = 0
                            eeHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            eeScope.launch {
                                iconSpin.animateTo(iconSpin.value + 720f, SpringPresets.liquidSheet())
                            }
                            AppToastManager.show(if (christmasActive) christmasQuotes.random() else eeQuotes.random())
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.app_icon),
                        contentDescription = "App Icon",
                        modifier = Modifier.size(58.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
                // 圣诞限定：仅本地 12/24–12/25 窗口给应用图标戴圣诞帽，到期自动消失（不写偏好）。
                // 用整层透明 Canvas 的锚点把帽檐中点对准图标中心（不再把帽子整体 -12° 拧歪）；帽檐水平压住图标上沿。
                if (christmasActive) {
                    ChristmasSantaHat(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = (-24).dp)
                            .size(48.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = IosTypography.title2,
                fontWeight = FontWeight.Bold,
                color = colors.accent,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.about_version_format, BuildConfig.VERSION_NAME),
                style = IosTypography.subheadline,
                color = colors.secondaryContent,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    verTapCount = if (now - lastVerTapAt <= 2_500L) verTapCount + 1 else 1
                    lastVerTapAt = now
                    if (verTapCount >= 5) {
                        verTapCount = 0
                        eeHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                        AppToastManager.show(
                            when (hour) {
                                in 0..5, 23 -> eeNight
                                in 6..10 -> eeMorning
                                else -> eeDay
                            },
                        )
                    }
                },
            )
            if (christmasActive) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .clip(Capsule())
                        .background(colors.accent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SfIcon(
                        systemName = "snowflake",
                        contentDescription = null,
                        tint = colors.accent,
                        size = 12.dp,
                    )
                    Text(
                        text = stringResource(R.string.christmas_egg_greeting),
                        style = IosTypography.footnote.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        maxLines = 1,
                    )
                    SfIcon(
                        systemName = "snowflake",
                        contentDescription = null,
                        tint = colors.accent,
                        size = 12.dp,
                    )
                }
            }
        }

        IanSettingsSectionTitle(stringResource(R.string.about_section_develop))
        GlasmioGroupedList {
            GlasmioListRow(
                title = checkUpdate,
                systemName = "arrow.clockwise",
                showTopSeparator = false,
                onClick = {
                    updateClickCount++
                    currentUpdateToast?.cancel()
                    if (updateClickCount >= 7) {
                        currentUpdateToast = android.widget.Toast.makeText(
                            context,
                            easterEggNoUpdateClicked,
                            android.widget.Toast.LENGTH_SHORT,
                        )
                        currentUpdateToast?.show()
                        updateClickCount = 0
                        showUpdateEasterEgg = true
                    } else {
                        if (updateClickCount >= 3) {
                            currentUpdateToast = android.widget.Toast.makeText(
                                context,
                                String.format(easterEggNoUpdateRemaining, 7 - updateClickCount),
                                android.widget.Toast.LENGTH_SHORT,
                            )
                            currentUpdateToast?.show()
                        }
                        updateViewModel.check()
                    }
                },
            )
            GlasmioListRow(
                title = stringResource(R.string.about_source_code),
                subtitle = stringResource(R.string.about_source_code_desc),
                systemName = "chevron.left.forwardslash.chevron.right",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(OPEN_SOURCE_REPO_URL)),
                        )
                    }
                },
            )
        }

        IanSettingsSectionTitle(stringResource(R.string.about_open_source_title))
        GlasmioGroupedList {
            OpenSourceCredits.forEachIndexed { index, credit ->
                GlasmioListRow(
                    title = credit.name,
                    subtitle = stringResource(credit.roleRes),
                    systemName = "shippingbox",
                    showTopSeparator = index > 0,
                    onClick = credit.url?.let { url ->
                        {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                            }
                        }
                    },
                )
            }
        }
        GlasmioGroupedTableFooter(stringResource(R.string.about_open_source_license))
    }

    val diagnosticsSection: @Composable () -> Unit = {
        GlasmioGroupedList {
            GlasmioListRow(
                title = exportCrashLogsTitle,
                subtitle = exportCrashLogsDesc,
                systemName = "exclamationmark.triangle",
                showTopSeparator = false,
                onClick = {
                    val logs = CrashLogger.listCrashLogs(context)
                    if (logs.isNotEmpty()) {
                        val logText = buildString {
                            logs.forEachIndexed { index, file ->
                                append("=== Crash Log ${index + 1}: ${file.name} ===\n")
                                runCatching { file.readText() }
                                    .onSuccess { append(it); append("\n\n") }
                                    .onFailure { append(String.format(shareReadFailed, it.message) + "\n\n") }
                            }
                        }
                        val sendIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_TEXT, logText)
                            putExtra(Intent.EXTRA_SUBJECT, shareCrashLogSubject)
                            type = "text/plain"
                        }
                        val shareIntent = Intent.createChooser(sendIntent, shareCrashLogChooserTitle)
                        shareIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(shareIntent) }
                    }
                },
            )
        }
    }

    val sections: List<SettingsNavEntry> = listOf(
        SettingsNavEntry("playback", sectionPlaybackQuality, "waveform", currentQualityLabel, playbackQualitySection),
        SettingsNavEntry("effects", sectionEffects, "slider.horizontal.3", effectsSummary, effectsSection),
        SettingsNavEntry("lyrics", lyricsSettingsTitle, "quote.bubble", lyricsSummary, lyricsSection),
        SettingsNavEntry("appearance", sectionAppearance, "paintbrush", themeModeSummary, appearanceSection),
        SettingsNavEntry("island", sectionIsland, "sparkles", islandSummary, islandSection),
        SettingsNavEntry("storage", sectionStorage, "internaldrive.fill", storageSummary, storageSection),
        SettingsNavEntry("credentials", sectionCredentials, "key.horizontal", credentialSummary, credentialsSection),
        SettingsNavEntry("about", sectionAbout, "info.circle", "v${BuildConfig.VERSION_NAME}", aboutSection),
    ) + if (hasCrashLogs) {
        listOf(SettingsNavEntry("diagnostics", sectionDiagnostics, "exclamationmark.triangle", null, diagnosticsSection))
    } else emptyList()

    val groups: List<SettingsNavGroup> = listOf(
        SettingsNavGroup("music_audio", stringResource(R.string.settings_group_music_audio), listOf("playback", "effects", "lyrics")),
        SettingsNavGroup("appearance_ux", stringResource(R.string.settings_group_appearance_interaction), listOf("appearance", "island")),
        SettingsNavGroup("data_security", stringResource(R.string.settings_group_data_security), listOf("storage", "credentials")),
        SettingsNavGroup(
            "app_info",
            stringResource(R.string.settings_group_app_info),
            listOf("about") + if (hasCrashLogs) listOf("diagnostics") else emptyList(),
        ),
    )

    fun sectionIndex(key: String): Int = sections.indexOfFirst { it.key == key }
    val safeSelectedIndex = selectedSectionIndex.coerceIn(0, sections.lastIndex)

    val handleAccountCardClick: () -> Unit = {
        if (onOpenAccount != null) {
            onOpenAccount()
        } else {
            val credIdx = sectionIndex("credentials")
            if (useDualPane) selectedSectionIndex = credIdx else openedSectionIndex = credIdx
        }
    }

    if (useDualPane) {
        val isTopTabsRoot = LocalGlasmioNavigationLayout.current == GlasmioNavigationLayout.TopTabs &&
            !showBackButton
        val sidebarExpanded = LocalGlasmioSidebarExpanded.current
        val leftListState = rememberLazyListState()
        val rightListState = rememberLazyListState()
        val leftScrollEdge = rememberGlasmioHeaderScrollEdgeState(leftListState)
        val rightScrollEdge = rememberGlasmioHeaderScrollEdgeState(rightListState)
        val leftPaneWidth = remember(contentWidthDp, isCompactLandscape) {
            (contentWidthDp * 0.34f).coerceIn(if (isCompactLandscape) 220f else 280f, 360f).dp
        }
        GlasmioPinnedPage(
            title = if (isTopTabsRoot && !sidebarExpanded) "" else settingsTitle,
            scrollBarState = null,
            bottomPadding = bottomPadding,
            modifier = if (showBackButton) Modifier.iosSwipeBack(enabled = true, onBack = onBack) else Modifier,
            onNavigateBack = if (showBackButton) onBack else null,
            navigateBackContentDescription = backText,
            topBarBlurProgressProvider = { maxOf(leftScrollEdge.value, rightScrollEdge.value) },
            backgroundColor = if (colors.isDark) colors.groupedBackground else Color.White,
        ) { pageContentPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = pageContentPadding.calculateTopPadding()),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                LazyColumn(
                    state = leftListState,
                    modifier = Modifier.width(leftPaneWidth).fillMaxHeight(),
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, bottom = 32.dp + bottomPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "exp_account_banner") {
                        SettingsAccountBannerCard(
                            userProfile = userProfile,
                            isSyncingCloud = isSyncingCloud,
                            onClick = handleAccountCardClick,
                        )
                    }
                    groups.forEach { group ->
                        item(key = "exp_title_${group.id}") {
                            IanSettingsSectionTitle(group.title)
                        }
                        item(key = "exp_group_${group.id}") {
                            GlasmioGroupedList {
                                group.keys.forEachIndexed { idxInGroup, key ->
                                    val entryIdx = sectionIndex(key)
                                    val entry = sections.getOrNull(entryIdx) ?: return@forEachIndexed
                                    val selected = entryIdx == safeSelectedIndex
                                    GlasmioListRow(
                                        title = entry.title,
                                        systemName = entry.sfSymbol,
                                        showTopSeparator = idxInGroup > 0,
                                        showDisclosure = false,
                                        titleColor = if (selected) colors.accent else Color.Unspecified,
                                        trailing = entry.summary?.let { value ->
                                            {
                                                Text(
                                                    text = value,
                                                    style = IosTypography.footnote,
                                                    color = if (selected) colors.accent else colors.tertiaryContent,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        },
                                        onClick = { selectedSectionIndex = entryIdx },
                                    )
                                }
                            }
                        }
                    }
                }
                AnimatedContent(
                    targetState = safeSelectedIndex,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    transitionSpec = { ianRouteTransform(IanRouteTransitionKind.SEARCH) },
                    label = "SettingsDualPaneDetailTransition",
                ) { sectionIdx ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        LazyColumn(
                            state = rightListState,
                            modifier = Modifier
                                .widthIn(max = TabletReadableMaxWidthDp.dp)
                                .fillMaxSize(),
                            contentPadding = PaddingValues(end = 20.dp, top = 16.dp, bottom = 32.dp + bottomPadding),
                        ) {
                            item(key = "exp_detail_header_$sectionIdx") {
                                Text(
                                    text = sections[sectionIdx].title,
                                    style = IosTypography.title2,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.content,
                                    modifier = Modifier.padding(start = 4.dp, bottom = 14.dp),
                                )
                            }
                            item(key = "exp_detail_$sectionIdx") {
                                sections[sectionIdx].content()
                            }
                        }
                    }
                }
            }
        }
    } else {
        val openedIndex = openedSectionIndex?.takeIf { it in sections.indices }
        val rootListState = rememberLazyListState()
        IosPushAnimatedContent(
            targetState = openedIndex,
            isForward = { initial, target -> initial == null && target != null },
            label = "SettingsHierarchyTransition",
        ) { activeIndex ->
            if (activeIndex == null) {
                IanPinnedListPage(
                    title = settingsTitle,
                    listState = rootListState,
                    bottomPadding = bottomPadding,
                    onNavigateBack = if (showBackButton) onBack else null,
                    navigateBackContentDescription = backText,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = if (showBackButton) Modifier.iosSwipeBack(enabled = true, onBack = onBack) else Modifier,
                ) {
                    // ── 顶部 Apple ID 风格个人账号名片 ──
                    item(key = "sec-account-banner") {
                        SettingsAccountBannerCard(
                            userProfile = userProfile,
                            isSyncingCloud = isSyncingCloud,
                            onClick = handleAccountCardClick,
                        )
                    }

                    groups.forEach { group ->
                        item(key = "sec-title-${group.id}") {
                            IanSettingsSectionTitle(group.title)
                        }
                        item(key = "sec-group-${group.id}") {
                            GlasmioGroupedList {
                                group.keys.forEachIndexed { idxInGroup, key ->
                                    val entryIdx = sectionIndex(key)
                                    val entry = sections.getOrNull(entryIdx) ?: return@forEachIndexed
                                    GlasmioListRow(
                                        title = entry.title,
                                        systemName = entry.sfSymbol,
                                        showTopSeparator = idxInGroup > 0,
                                        trailing = entry.summary?.let { value ->
                                            {
                                                Text(
                                                    text = value,
                                                    style = IosTypography.subheadline,
                                                    color = colors.secondaryContent,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        },
                                        onClick = { openedSectionIndex = entryIdx },
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val subListState = rememberLazyListState()
                IanPinnedListPage(
                    title = sections[activeIndex].title,
                    listState = subListState,
                    bottomPadding = bottomPadding,
                    onNavigateBack = { openedSectionIndex = null },
                    navigateBackContentDescription = backText,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.iosSwipeBack(
                        enabled = true,
                        onBack = { openedSectionIndex = null },
                    ),
                ) {
                    item(key = "detail_body_$activeIndex") {
                        sections[activeIndex].content()
                    }
                }
            }
        }
    }

    if (showClearAllCacheConfirm) {
        GlasmioAlertDialog(
            onDismissRequest = { showClearAllCacheConfirm = false },
            title = stringResource(R.string.settings_storage_clear_all_confirm_title),
            message = stringResource(
                R.string.settings_storage_clear_all_confirm_msg,
                formatStorageSize(storageUsage.reclaimableBytes),
            ),
            visible = true,
            buttons = listOf(
                GlasmioAlertButtonSpec(
                    label = stringResource(R.string.action_cancel),
                    onClick = { showClearAllCacheConfirm = false },
                    role = GlasmioAlertButtonRole.Cancel,
                ),
                GlasmioAlertButtonSpec(
                    label = stringResource(R.string.settings_storage_clear_confirm_action),
                    onClick = {
                        showClearAllCacheConfirm = false
                        viewModel.clearAllReclaimableCaches {
                            AppToastManager.show(allCacheClearedToast)
                        }
                    },
                    role = GlasmioAlertButtonRole.Destructive,
                ),
            ),
        )
    }

    if (showUpdateEasterEgg) {
        Dialog(onDismissRequest = { showUpdateEasterEgg = false }) {
            val imageLoader = remember(context) {
                ImageLoader.Builder(context)
                    .components {
                        if (android.os.Build.VERSION.SDK_INT >= 28) {
                            add(ImageDecoderDecoder.Factory())
                        } else {
                            add(GifDecoder.Factory())
                        }
                    }
                    .build()
            }
            androidx.compose.runtime.DisposableEffect(imageLoader) {
                onDispose { imageLoader.shutdown() }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ContinuousRoundedRectangle(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = rememberAsyncImagePainter(
                        ImageRequest.Builder(context)
                            .data(R.drawable.no_update_easter_egg)
                            .build(),
                        imageLoader = imageLoader,
                    ),
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
            }
        }
    }
}

/**
 * Apple ID 风格设置页顶部个人账号名片（点击直达账号主页）。
 */
@Composable
private fun SettingsAccountBannerCard(
    userProfile: QQUserProfile?,
    isSyncingCloud: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "SettingsAccountCardScale",
    )

    GlasmioGroupedList(
        modifier = Modifier.graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(colors.content.copy(alpha = if (colors.isDark) 0.08f else 0.05f))
                    .homeArtworkBorder(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val avatarUrl = userProfile?.avatarUrl
                if (!avatarUrl.isNullOrBlank()) {
                    IanAsyncImage(
                        model = avatarUrl,
                        contentDescription = userProfile.nickname,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    SfIcon(
                        systemName = "person.crop.circle.fill",
                        contentDescription = null,
                        tint = colors.accent,
                        size = 32.dp,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = userProfile?.nickname?.ifBlank { stringResource(R.string.account_profile_title) }
                            ?: stringResource(R.string.settings_account_banner_login_title),
                        style = IosTypography.headline,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (userProfile != null && userProfile.vipLabel.isNotBlank()) {
                        val badgeTint = if (userProfile.isVip) colors.accent else colors.secondaryContent
                        Box(
                            modifier = Modifier
                                .clip(Capsule())
                                .background(badgeTint.copy(alpha = if (colors.isDark) 0.18f else 0.11f))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = userProfile.vipLabel,
                                style = SettingsVipBadgeStyle,
                                color = badgeTint,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Text(
                    text = when {
                        userProfile == null -> stringResource(R.string.settings_account_banner_login_desc)
                        isSyncingCloud -> stringResource(R.string.account_syncing)
                        else -> stringResource(R.string.settings_account_banner_connected_desc)
                    },
                    style = IosTypography.footnote,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            SfIcon(
                systemName = "chevron.right",
                contentDescription = null,
                tint = colors.tertiaryContent,
                size = 13.dp,
                weight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * iOS 风格三连可视化主题外观卡片（跟随系统 / 浅色 / 深色）：
 * 微缩界面预览 + 绘制期按压弹簧，摒弃呆板三行打勾列表。
 */
@Composable
private fun ThemeAppearanceSelectorCard(
    selectedMode: String,
    systemLabel: String,
    lightLabel: String,
    darkLabel: String,
    onSelect: (String) -> Unit,
) {
    GlasmioGroupedList {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ThemePreviewOption(
                mode = "system",
                label = systemLabel,
                selected = selectedMode == "system",
                onClick = { onSelect("system") },
                modifier = Modifier.weight(1f),
            )
            ThemePreviewOption(
                mode = "light",
                label = lightLabel,
                selected = selectedMode == "light",
                onClick = { onSelect("light") },
                modifier = Modifier.weight(1f),
            )
            ThemePreviewOption(
                mode = "dark",
                label = darkLabel,
                selected = selectedMode == "dark",
                onClick = { onSelect("dark") },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ThemePreviewOption(
    mode: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val previewShape = remember { ContinuousRoundedRectangle(14.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "ThemePreviewScale",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(previewShape)
                .then(
                    if (selected) Modifier.border(2.dp, colors.accent, previewShape)
                    else Modifier.homeArtworkBorder(previewShape),
                ),
        ) {
            when (mode) {
                "light" -> {
                    ThemeMiniCanvas(isDarkCanvas = false, accent = colors.accent, modifier = Modifier.fillMaxSize())
                }
                "dark" -> {
                    ThemeMiniCanvas(isDarkCanvas = true, accent = colors.accent, modifier = Modifier.fillMaxSize())
                }
                else -> {
                    Row(modifier = Modifier.fillMaxSize()) {
                        ThemeMiniCanvas(
                            isDarkCanvas = false,
                            accent = colors.accent,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        ThemeMiniCanvas(
                            isDarkCanvas = true,
                            accent = colors.accent,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (selected) {
                SfIcon(
                    systemName = "checkmark.circle.fill",
                    contentDescription = null,
                    tint = colors.accent,
                    size = 13.dp,
                )
            }
            Text(
                text = label,
                style = IosTypography.footnote,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) colors.content else colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ThemeMiniCanvas(
    isDarkCanvas: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val bg = if (isDarkCanvas) Color(0xFF141417) else Color(0xFFF3F4F8)
    val card = if (isDarkCanvas) Color(0xFF26262B) else Color.White
    val line = if (isDarkCanvas) Color.White.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.14f)
    Column(
        modifier = modifier
            .background(bg)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .height(6.dp)
                .clip(Capsule())
                .background(accent.copy(alpha = 0.85f)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(ContinuousRoundedRectangle(6.dp))
                .background(card)
                .padding(6.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth(0.75f).height(4.dp).clip(Capsule()).background(line))
                Box(Modifier.fillMaxWidth(0.48f).height(4.dp).clip(Capsule()).background(line.copy(alpha = line.alpha * 0.65f)))
            }
        }
    }
}

/**
 * iOS「存储空间」风格可视化分段条卡片：
 * 展示应用总占用与可释放缓存，4 段彩色比例条由 `drawBehind` 弹簧动画绘制（0 重组）。
 */
@Composable
private fun StorageOverviewCard(
    usage: AppStorageUsage,
    isBusy: Boolean,
) {
    val colors = LocalGlassColors.current
    val fractions = remember(usage) { computeStorageSegmentFractions(usage) }
    val f0 = animateFloatAsState(fractions[0], SpringPresets.liquidSheet(), label = "StorageSeg0")
    val f1 = animateFloatAsState(fractions[1], SpringPresets.liquidSheet(), label = "StorageSeg1")
    val f2 = animateFloatAsState(fractions[2], SpringPresets.liquidSheet(), label = "StorageSeg2")
    val f3 = animateFloatAsState(fractions[3], SpringPresets.liquidSheet(), label = "StorageSeg3")

    val colorDownloads = colors.accent
    val colorAudio = Color(0xFF34C759)
    val colorVisual = Color(0xFF5AC8FA)
    val colorDb = colors.tertiaryContent
    val emptyTrackColor = colors.content.copy(alpha = if (colors.isDark) 0.10f else 0.06f)

    GlasmioGroupedList {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.settings_storage_total_title),
                        style = IosTypography.footnote,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.secondaryContent,
                    )
                    Text(
                        text = if (usage.loaded) formatStorageSize(usage.totalManagedBytes) else "…",
                        style = IosTypography.title1,
                        fontWeight = FontWeight.Bold,
                        color = colors.content,
                    )
                }
                if (isBusy) {
                    IanProgressIndicator(color = colors.accent, size = 18.dp)
                } else if (usage.loaded) {
                    Text(
                        text = stringResource(
                            R.string.settings_storage_reclaimable_summary,
                            formatStorageSize(usage.reclaimableBytes),
                        ),
                        style = IosTypography.footnote,
                        color = colors.secondaryContent,
                        maxLines = 1,
                    )
                }
            }

            // 10dp 苹果风格 4 段圆角胶囊存储条（绘制期读取，0 重组）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(Capsule())
                    .drawBehind {
                        drawRect(emptyTrackColor)
                        val segs = listOf(
                            f0.value to colorDownloads,
                            f1.value to colorAudio,
                            f2.value to colorVisual,
                            f3.value to colorDb,
                        )
                        val gapPx = 2.dp.toPx()
                        val activeCount = segs.count { it.first > 0.002f }
                        val usableWidth = (size.width - gapPx * (activeCount - 1).coerceAtLeast(0)).coerceAtLeast(0f)
                        var cursorX = 0f
                        segs.forEach { (frac, color) ->
                            if (frac <= 0.002f) return@forEach
                            val w = usableWidth * frac
                            drawRect(
                                color = color,
                                topLeft = Offset(cursorX, 0f),
                                size = Size(w, size.height),
                            )
                            cursorX += w + gapPx
                        }
                    },
            )

            // 2×2 克制图例
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StorageLegendDot(
                        color = colorDownloads,
                        label = stringResource(R.string.settings_storage_legend_downloads),
                        sizeText = formatStorageSize(usage.downloadedBytes),
                        modifier = Modifier.weight(1f),
                    )
                    StorageLegendDot(
                        color = colorAudio,
                        label = stringResource(R.string.settings_storage_legend_audio),
                        sizeText = formatStorageSize(usage.audioCacheBytes),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StorageLegendDot(
                        color = colorVisual,
                        label = stringResource(R.string.settings_storage_legend_visual),
                        sizeText = formatStorageSize(usage.visualCacheBytes),
                        modifier = Modifier.weight(1f),
                    )
                    StorageLegendDot(
                        color = colorDb,
                        label = stringResource(R.string.settings_storage_legend_db),
                        sizeText = formatStorageSize(usage.databaseBytes),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageLegendDot(
    color: Color,
    label: String,
    sizeText: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = IosTypography.caption1,
            color = colors.secondaryContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = sizeText,
            style = IosTypography.caption1,
            fontWeight = FontWeight.Medium,
            color = colors.tertiaryContent,
            maxLines = 1,
        )
    }
}
