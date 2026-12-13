package com.ianmusica.android.ui.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.ImageLoader
import coil.compose.rememberAsyncImagePainter
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.imageLoader
import coil.request.ImageRequest
import com.ianmusica.android.BuildConfig
import com.ianmusica.android.R
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.GlassEffectMode
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.PlayerBackgroundStyle
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanRouteTransitionKind
import com.ianmusica.android.ui.components.IanSettingsSectionTitle
import com.ianmusica.android.ui.components.IosPushAnimatedContent
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.ianRouteTransform
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.shouldUseDualPaneDetail
import com.ianmusica.android.update.AppUpdateViewModel
import com.ianmusica.android.util.CrashLogger
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationLayout
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedPage
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioNavigationLayout
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarExpanded
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.GlasmioTextField

internal val LocalHideSectionTitle = compositionLocalOf { false }

/** 开源致谢条目：名称 + 用途（走 strings.xml 支持中英双语）+ 项目主页。 */
private class OpenSourceCredit(
    val name: String,
    @StringRes val roleRes: Int,
    /** 项目主页；null 表示该条目不可点开。 */
    val url: String? = null,
)

/** 本项目仓库地址（关于页「源代码」行）。 */
private const val OPEN_SOURCE_REPO_URL = "https://github.com/Ianzhyh/IMusic"

/**
 * 关于页展示的开源致谢清单，与 README 的「开源致谢」保持一致。
 *
 * 名称是专有名词不翻译；用途说明走 `strings.xml`（中英各一份）。
 */
private val OpenSourceCredits = listOf(
    OpenSourceCredit(
        "Glasmio",
        R.string.credit_glasmio,
        "https://github.com/NEORUAA/Glasmio",
    ),
    OpenSourceCredit(
        "MeiloX",
        R.string.credit_meilox,
        "https://github.com/NEORUAA/MeiloX",
    ),
    OpenSourceCredit(
        "QQMusicApi",
        R.string.credit_qqmusicapi,
        "https://github.com/L-1124/QQMusicApi",
    ),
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
    val content: @Composable () -> Unit,
)

/**
 * 设置页 —— 完整对齐 MeiloX `SettingScreen` + Glasmio 原生 iOS 27 列表体系：
 * - 一级页：`IanPinnedListPage` 可折叠大标题「设置」+ 渐进顶栏模糊 + 底部导航滚动收折；
 * - 二级页：点击返回箭头先回到一级页（修复旧版直接退出设置页的 bug），并且不再被列表遮挡；
 * - 所有控件均采用 Glasmio 原生 `GlasmioGroupedList` / `GlasmioListRow` / `GlasmioSwitch` /
 *   `GlasmioSlider` / `GlasmioSegmentedControl` / `GlasmioTextField` / `GlasmioButton`。
 */
@Composable
fun SettingsPage(
    onBack: () -> Unit,
    showBackButton: Boolean = false,
    bottomPadding: Dp = 0.dp,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val colors = LocalGlassColors.current
    val cookieSavedToast = stringResource(R.string.toast_cookie_saved)
    val cacheClearedToast = stringResource(R.string.toast_cache_cleared)
    val searchHistoryClearedToast = stringResource(R.string.toast_search_history_cleared)
    val easterEggNoUpdateClicked = stringResource(R.string.easter_egg_no_update_clicked)
    val easterEggNoUpdateRemaining = stringResource(R.string.easter_egg_no_update_remaining)
    val backText = stringResource(R.string.action_back)
    val settingsTitle = stringResource(R.string.settings_title)
    val sectionPlaybackQuality = stringResource(R.string.settings_section_playback_quality)
    val qualitySelection = stringResource(R.string.settings_quality_selection)
    val qualityStandard = stringResource(R.string.settings_quality_standard)
    val qualityHigh = stringResource(R.string.settings_quality_high)
    val qualityLossless = stringResource(R.string.settings_quality_lossless)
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
    val sectionStorage = stringResource(R.string.settings_section_storage)
    val clearImageCacheTitle = stringResource(R.string.settings_clear_image_cache)
    val clearImageCacheDesc = stringResource(R.string.settings_clear_image_cache_desc)
    val clearSearchHistoryTitle = stringResource(R.string.settings_clear_search_history)
    val clearSearchHistoryDesc = stringResource(R.string.settings_clear_search_history_desc)
    val sectionAccount = stringResource(R.string.settings_section_account)
    val qqCookieTitle = stringResource(R.string.settings_qq_cookie)
    val qqCookieHint = stringResource(R.string.settings_qq_cookie_hint)
    val qqLoginButton = stringResource(R.string.settings_qq_login)
    val saveButton = stringResource(R.string.action_save)
    val sectionAbout = stringResource(R.string.settings_section_about)
    val checkUpdate = stringResource(R.string.settings_check_update)
    val aboutDescription = stringResource(R.string.settings_about_description)
    val sectionDiagnostics = stringResource(R.string.settings_section_diagnostics)
    val sectionEffects = stringResource(R.string.settings_section_effects)
    val lyricsSettingsTitle = stringResource(R.string.lyrics_settings_title)
    val exportCrashLogsTitle = stringResource(R.string.settings_export_crash_logs)
    val exportCrashLogsDesc = stringResource(R.string.settings_export_crash_logs_desc)
    val shareReadFailed = stringResource(R.string.share_read_failed)
    val shareCrashLogSubject = stringResource(R.string.share_crash_log_subject)
    val shareCrashLogChooserTitle = stringResource(R.string.share_crash_log_chooser_title)

    val useDualPane = shouldUseDualPaneDetail(LocalConfiguration.current.screenWidthDp)

    val savedCookie by viewModel.savedCookie.collectAsStateWithLifecycle(initialValue = "")
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle(initialValue = "system")
    val audioQuality by viewModel.audioQuality.collectAsStateWithLifecycle(initialValue = "high")
    val gaplessPlayback by viewModel.gaplessPlayback.collectAsStateWithLifecycle(initialValue = true)
    val radioMode by viewModel.radioMode.collectAsStateWithLifecycle(initialValue = true)
    val showTranslation by viewModel.showTranslation.collectAsStateWithLifecycle(initialValue = true)
    val bgDriftSpeed by viewModel.bgDriftSpeed.collectAsStateWithLifecycle(initialValue = 1f)
    val bgColorIntensity by viewModel.bgColorIntensity.collectAsStateWithLifecycle(initialValue = 1f)
    val keepBarExpanded by viewModel.floatingOrbEnabled.collectAsStateWithLifecycle(initialValue = false)
    val showSettingsTab by viewModel.showSettingsTab.collectAsStateWithLifecycle(initialValue = true)
    val backgroundStyle by viewModel.playerBackgroundStyle.collectAsStateWithLifecycle(
        initialValue = PlayerBackgroundStyle.MESH,
    )
    val dynamicCoverWifiOnly by viewModel.dynamicCoverWifiOnly.collectAsStateWithLifecycle(
        initialValue = true,
    )
    val glassEffectMode by viewModel.glassEffectMode.collectAsStateWithLifecycle(
        initialValue = GlassEffectMode.DEFAULT,
    )
    val audioEffectSettings by viewModel.audioEffects.collectAsStateWithLifecycle()
    val effectBands by viewModel.effectBands.collectAsStateWithLifecycle(initialValue = emptyList())
    val effectsAvailable by viewModel.effectsAvailable.collectAsStateWithLifecycle(initialValue = true)
    val lyricSettings by viewModel.lyricSettings.collectAsStateWithLifecycle(initialValue = LyricSettings())
    val vendorIslandSettings by viewModel.vendorIslandSettings.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.domain.VendorIslandSettings(),
    )

    var cookieInput by remember { mutableStateOf("") }
    var showQQLogin by rememberSaveable { mutableStateOf(false) }
    var updateClickCount by remember { mutableIntStateOf(0) }
    var currentUpdateToast by remember { mutableStateOf<android.widget.Toast?>(null) }
    var showUpdateEasterEgg by remember { mutableStateOf(false) }
    var hasCrashLogs by remember { mutableStateOf(false) }
    var selectedSectionIndex by rememberSaveable { mutableIntStateOf(0) }
    var openedSectionIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    // 应用内更新：与 MainScreen 同一实例（同一 Activity 作用域），
    // 这里只负责触发检查；弹窗由 MainScreen 统一渲染，避免双弹窗
    val updateViewModel: AppUpdateViewModel = hiltViewModel()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val alreadyLatestToast = stringResource(
        R.string.toast_already_latest,
        updateViewModel.currentVersionName,
    )
    // 检查到「已是最新」时用 Toast 提示（弹窗只留给有新版 / 失败）
    LaunchedEffect(updateState) {
        if (updateState is com.ianmusica.android.update.UpdateUiState.UpToDate) {
            AppToastManager.show(alreadyLatestToast)
            updateViewModel.dismiss()
        }
    }
    // 更新弹窗显示期间返回键归 Dialog，否则会把设置页弹出栈（表现为「点检查更新后跳回首页」）
    val updateDialogShowing = updateState !is com.ianmusica.android.update.UpdateUiState.Idle &&
        updateState !is com.ianmusica.android.update.UpdateUiState.Checking &&
        updateState !is com.ianmusica.android.update.UpdateUiState.UpToDate

    BackHandler(enabled = !updateDialogShowing && openedSectionIndex != null) {
        openedSectionIndex = null
    }
    BackHandler(enabled = !updateDialogShowing && showBackButton && openedSectionIndex == null, onBack = onBack)

    LaunchedEffect(savedCookie) {
        if (cookieInput.isEmpty() && savedCookie.isNotEmpty()) {
            cookieInput = savedCookie
        }
    }
    LaunchedEffect(Unit) {
        hasCrashLogs = CrashLogger.hasCrashLogs(context)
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

    // ── 各二级分节内容 ──
    val playbackQualitySection: @Composable () -> Unit = {
        val currentQuality = AudioQuality.fromPrefKey(audioQuality)
        val qualityOptions = remember {
            AudioQuality.SELECTABLE_TIERS.map { it.prefKey to it.label }
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            GlasmioGroupedList {
                SettingsChoiceRow(
                    title = qualitySelection,
                    valueLabel = currentQuality.label,
                    options = qualityOptions,
                    current = currentQuality.prefKey,
                    onSelect = { viewModel.saveAudioQuality(it) },
                    sfSymbol = "waveform",
                    showTopSeparator = false,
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
            backdrop = null,
            onSave = { viewModel.saveLyricSettings(it) },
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
        val meshLabel = stringResource(R.string.appearance_background_mesh)
        val ambientLabel = stringResource(R.string.appearance_background_ambient)
        val coverBlurLabel = stringResource(R.string.appearance_background_cover_blur)
        val auroraLabel = stringResource(R.string.appearance_background_aurora)
        val classicLabel = stringResource(R.string.appearance_background_classic)
        val dynamicCoverLabel = stringResource(R.string.appearance_background_dynamic_cover)
        val backgroundOptions = listOf(
            PlayerBackgroundStyle.DYNAMIC_COVER to dynamicCoverLabel,
            PlayerBackgroundStyle.MESH to meshLabel,
            PlayerBackgroundStyle.AMBIENT to ambientLabel,
            PlayerBackgroundStyle.COVER_BLUR to coverBlurLabel,
            PlayerBackgroundStyle.AURORA to auroraLabel,
            PlayerBackgroundStyle.CLASSIC to classicLabel,
        )
        val currentBackgroundLabel = when (backgroundStyle) {
            PlayerBackgroundStyle.DYNAMIC_COVER -> dynamicCoverLabel
            PlayerBackgroundStyle.MESH -> meshLabel
            PlayerBackgroundStyle.AMBIENT -> ambientLabel
            PlayerBackgroundStyle.COVER_BLUR -> coverBlurLabel
            PlayerBackgroundStyle.AURORA -> auroraLabel
            PlayerBackgroundStyle.CLASSIC -> classicLabel
        }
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
        Column(modifier = Modifier.fillMaxWidth()) {
            GlasmioGroupedList {
                GlasmioListRow(
                    title = themeSystem,
                    systemName = "circle.lefthalf.filled",
                    showTopSeparator = false,
                    showDisclosure = false,
                    onClick = { viewModel.saveThemeMode("system") },
                    trailing = {
                        if (themeMode == "system") {
                            SfIcon("checkmark", null, tint = colors.accent, size = 18.dp, weight = FontWeight.SemiBold)
                        }
                    },
                )
                GlasmioListRow(
                    title = themeLight,
                    systemName = "sun.max",
                    showDisclosure = false,
                    onClick = { viewModel.saveThemeMode("light") },
                    trailing = {
                        if (themeMode == "light") {
                            SfIcon("checkmark", null, tint = colors.accent, size = 18.dp, weight = FontWeight.SemiBold)
                        }
                    },
                )
                GlasmioListRow(
                    title = themeDark,
                    systemName = "moon",
                    showDisclosure = false,
                    onClick = { viewModel.saveThemeMode("dark") },
                    trailing = {
                        if (themeMode == "dark") {
                            SfIcon("checkmark", null, tint = colors.accent, size = 18.dp, weight = FontWeight.SemiBold)
                        }
                    },
                )
            }

            Spacer(Modifier.height(14.dp))
            GlasmioGroupedList {
                SettingsChoiceRow(
                    title = stringResource(R.string.appearance_player_background),
                    description = stringResource(R.string.appearance_player_background_desc),
                    valueLabel = currentBackgroundLabel,
                    options = backgroundOptions,
                    current = backgroundStyle,
                    sfSymbol = "paintpalette",
                    showTopSeparator = false,
                    onSelect = { viewModel.savePlayerBackgroundStyle(it) },
                )
                if (backgroundStyle == PlayerBackgroundStyle.DYNAMIC_COVER) {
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
                SettingsChoiceRow(
                    title = stringResource(R.string.settings_glass_effect_title),
                    description = stringResource(R.string.settings_glass_effect_desc),
                    valueLabel = currentGlassLabel,
                    options = glassOptions,
                    current = glassEffectMode,
                    sfSymbol = "sparkles.rectangle.stack",
                    showTopSeparator = true,
                    onSelect = { viewModel.saveGlassEffectMode(it) },
                )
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

            Spacer(Modifier.height(14.dp))
            GlasmioGroupedList {
                GlasmioListRow(
                    title = showSettingsTabTitle,
                    subtitle = showSettingsTabDesc,
                    systemName = "rectangle.bottomthird.inset.filled",
                    showTopSeparator = false,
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
        GlasmioGroupedList {
            GlasmioListRow(
                title = clearImageCacheTitle,
                subtitle = clearImageCacheDesc,
                systemName = "photo.stack",
                showTopSeparator = false,
                onClick = {
                    @OptIn(coil.annotation.ExperimentalCoilApi::class)
                    context.imageLoader.diskCache?.clear()
                    context.imageLoader.memoryCache?.clear()
                    AppToastManager.show(cacheClearedToast)
                },
            )
            GlasmioListRow(
                title = clearSearchHistoryTitle,
                subtitle = clearSearchHistoryDesc,
                systemName = "clock.arrow.circlepath",
                onClick = {
                    viewModel.clearSearchHistory()
                    AppToastManager.show(searchHistoryClearedToast)
                },
            )
        }
    }

    val accountSection: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlasmioButton(
                    onClick = { showQQLogin = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(qqLoginButton)
                }
                GlasmioButton(
                    onClick = {
                        viewModel.saveCookie(cookieInput)
                        AppToastManager.show(cookieSavedToast)
                    },
                    emphasis = GlassEmphasis.Prominent,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(saveButton)
                }
            }
        }
    }

    val aboutSection: @Composable () -> Unit = {
        val iconShape = remember { ContinuousRoundedRectangle(18.dp) }
        // ── 头部：图标 + 名称（主题色）+ 版本号，仿 MeiloX 关于页 ──
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(iconShape)
                    .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                    .homeArtworkBorder(iconShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.app_icon),
                    contentDescription = "App Icon",
                    modifier = Modifier.size(58.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                // 展示名统一走 strings.xml 的 app_name（IMusic），不再硬编码旧品牌名
                text = stringResource(R.string.app_name),
                style = IosTypography.title2,
                fontWeight = FontWeight.Bold,
                // 名称跟随全局主题色，与启动图标主色呼应
                color = colors.accent,
            )
            Spacer(Modifier.height(4.dp))
            // 版本号来自 BuildConfig，永远与实际安装包一致
            Text(
                text = stringResource(R.string.about_version_format, BuildConfig.VERSION_NAME),
                style = IosTypography.subheadline,
                color = colors.secondaryContent,
            )
        }

        // ── 「开发」分组：检查更新 / 诊断日志 ──
        IanSettingsSectionTitle(stringResource(R.string.about_section_develop))
        GlasmioGroupedList {
            GlasmioListRow(
                title = checkUpdate,
                systemName = "arrow.clockwise",
                showTopSeparator = false,
                onClick = {
                    // 真实检查更新：拉清单比对 versionCode；连点 7 下保留彩蛋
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

        // ── 「开源致谢」分组：每项名称 + 用途副标题，可点开项目主页 ──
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
        SettingsNavEntry("playback", sectionPlaybackQuality, "waveform", playbackQualitySection),
        SettingsNavEntry("effects", sectionEffects, "slider.horizontal.3", effectsSection),
        SettingsNavEntry("lyrics", lyricsSettingsTitle, "quote.bubble", lyricsSection),
        SettingsNavEntry("appearance", sectionAppearance, "paintbrush", appearanceSection),
        SettingsNavEntry("island", sectionIsland, "sparkles", islandSection),
        SettingsNavEntry("storage", sectionStorage, "internaldrive.fill", storageSection),
        SettingsNavEntry("account", sectionAccount, "person.crop.circle", accountSection),
        SettingsNavEntry("about", sectionAbout, "info.circle", aboutSection),
    ) + if (hasCrashLogs) {
        listOf(SettingsNavEntry("diagnostics", sectionDiagnostics, "exclamationmark.triangle", diagnosticsSection))
    } else emptyList()

    // 手机单栏一级页的分组行必须按 key 取下标：写死数字会在插入新分区后整体错位
    // （之前新增「灵动岛」后，点「存储」打开的是灵动岛页）。
    fun sectionIndex(key: String): Int = sections.indexOfFirst { it.key == key }

    val safeSelectedIndex = selectedSectionIndex.coerceIn(0, sections.lastIndex)

    if (useDualPane) {
        // 平板双栏必须走 GlasmioPinnedPage：其内部 GlasmioPageBody 用
        // windowInsetsPadding(glasmioPageHorizontalInsets(includeSidebar = true)) 消费侧栏宽度，
        // 并以 statusBars + 62dp 工具条高度为顶部 TabBar 让位。
        // 裸 Row / LazyColumn 会让侧栏与顶部 TabBar 直接盖住设置内容（已实测）。
        // 标题隐藏规则与 IanPinnedListPage 保持一致：TopTabs 根页且侧栏收起时让位给 TabBar。
        val isTopTabsRoot = LocalGlasmioNavigationLayout.current == GlasmioNavigationLayout.TopTabs &&
            !showBackButton
        val sidebarExpanded = LocalGlasmioSidebarExpanded.current
        GlasmioPinnedPage(
            title = if (isTopTabsRoot && !sidebarExpanded) "" else settingsTitle,
            scrollBarState = null,
            bottomPadding = bottomPadding,
            modifier = if (showBackButton) Modifier.iosSwipeBack(enabled = true, onBack = onBack) else Modifier,
            onNavigateBack = if (showBackButton) onBack else null,
            navigateBackContentDescription = backText,
            backgroundColor = if (colors.isDark) colors.groupedBackground else Color.White,
        ) { pageContentPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = pageContentPadding.calculateTopPadding()),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LazyColumn(
                    modifier = Modifier.weight(0.34f).fillMaxHeight(),
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, bottom = 32.dp + bottomPadding),
                ) {
                    item(key = "exp_list") {
                        GlasmioGroupedList {
                            sections.forEachIndexed { index, entry ->
                                GlasmioListRow(
                                    title = entry.title,
                                    systemName = entry.sfSymbol,
                                    showTopSeparator = index > 0,
                                    showDisclosure = false,
                                    titleColor = if (index == safeSelectedIndex) colors.accent else Color.Unspecified,
                                    onClick = { selectedSectionIndex = index },
                                )
                            }
                        }
                    }
                }
                // 右栏内容切换：与全应用转场同源（IanRouteTransitionDefaults），
                // 之前是 item key 变化直接硬切 —— 平板下表现为"跳来跳去"。
                AnimatedContent(
                    targetState = safeSelectedIndex,
                    modifier = Modifier.weight(0.66f).fillMaxHeight(),
                    transitionSpec = { ianRouteTransform(IanRouteTransitionKind.SEARCH) },
                    label = "SettingsDualPaneDetailTransition",
                ) { sectionIndex ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
                        contentPadding = PaddingValues(end = 20.dp, top = 16.dp, bottom = 32.dp + bottomPadding),
                    ) {
                        item(key = "exp_detail_$sectionIndex") {
                            sections[sectionIndex].content()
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
                    item(key = "sec-playback-title") {
                        IanSettingsSectionTitle(sectionPlaybackQuality)
                    }
                    item(key = "sec-playback-group") {
                        GlasmioGroupedList {
                            GlasmioListRow(
                                title = sectionPlaybackQuality,
                                systemName = "waveform",
                                showTopSeparator = false,
                                onClick = { openedSectionIndex = sectionIndex("playback") },
                            )
                            GlasmioListRow(
                                title = sectionEffects,
                                systemName = "slider.horizontal.3",
                                onClick = { openedSectionIndex = sectionIndex("effects") },
                            )
                            GlasmioListRow(
                                title = lyricsSettingsTitle,
                                systemName = "quote.bubble",
                                onClick = { openedSectionIndex = sectionIndex("lyrics") },
                            )
                        }
                    }

                    item(key = "sec-appearance-title") {
                        IanSettingsSectionTitle(sectionAppearance)
                    }
                    item(key = "sec-appearance-group") {
                        GlasmioGroupedList {
                            GlasmioListRow(
                                title = sectionAppearance,
                                systemName = "paintbrush",
                                showTopSeparator = false,
                                onClick = { openedSectionIndex = sectionIndex("appearance") },
                            )
                            GlasmioListRow(
                                title = sectionIsland,
                                systemName = "sparkles",
                                onClick = { openedSectionIndex = sectionIndex("island") },
                            )
                        }
                    }

                    item(key = "sec-storage-title") {
                        IanSettingsSectionTitle(sectionStorage)
                    }
                    item(key = "sec-storage-group") {
                        GlasmioGroupedList {
                            GlasmioListRow(
                                title = sectionStorage,
                                systemName = "internaldrive.fill",
                                showTopSeparator = false,
                                onClick = { openedSectionIndex = sectionIndex("storage") },
                            )
                            GlasmioListRow(
                                title = sectionAccount,
                                systemName = "person.crop.circle",
                                onClick = { openedSectionIndex = sectionIndex("account") },
                            )
                        }
                    }

                    item(key = "sec-about-title") {
                        IanSettingsSectionTitle(sectionAbout)
                    }
                    item(key = "sec-about-group") {
                        GlasmioGroupedList {
                            GlasmioListRow(
                                title = sectionAbout,
                                systemName = "info.circle",
                                showTopSeparator = false,
                                onClick = { openedSectionIndex = sectionIndex("about") },
                            )
                            if (hasCrashLogs) {
                                GlasmioListRow(
                                    title = sectionDiagnostics,
                                    systemName = "exclamationmark.triangle",
                                    onClick = { openedSectionIndex = sectionIndex("diagnostics") },
                                )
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

    if (showUpdateEasterEgg) {
        Dialog(onDismissRequest = { showUpdateEasterEgg = false }) {
            val imageLoader = ImageLoader.Builder(context)
                .components {
                    if (android.os.Build.VERSION.SDK_INT >= 28) {
                        add(ImageDecoderDecoder.Factory())
                    } else {
                        add(GifDecoder.Factory())
                    }
                }
                .build()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(com.kyant.capsule.ContinuousRoundedRectangle(24.dp)),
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
