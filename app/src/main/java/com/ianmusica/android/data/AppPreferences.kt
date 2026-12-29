package com.ianmusica.android.data

import javax.inject.Inject
import javax.inject.Singleton
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.toJson
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted

@Singleton
class AppPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @ApplicationScope private val scope: CoroutineScope,
    private val cookieCipher: CookieCipher,
) {

    companion object {
        private const val MAX_SEARCH_HISTORY = 20
        val QQ_MUSIC_COOKIE = stringPreferencesKey("qq_music_cookie")
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        const val DOWNLOAD_QUALITY_ASK = "ask"
        const val DOWNLOAD_QUALITY_FOLLOW_PLAYBACK = "follow_playback"
        val GAPLESS_PLAYBACK = androidx.datastore.preferences.core.booleanPreferencesKey("gapless_playback")

        val BG_DRIFT_SPEED = androidx.datastore.preferences.core.floatPreferencesKey("bg_drift_speed")
        val BG_COLOR_INTENSITY = androidx.datastore.preferences.core.floatPreferencesKey("bg_color_intensity")
        val FLOATING_ORB_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("floating_orb_enabled")
        val HOME_LAYOUT = stringPreferencesKey("home_layout")
        val RADIO_MODE = androidx.datastore.preferences.core.booleanPreferencesKey("radio_mode")
        const val DEFAULT_RADIO_MODE = true
        val AUDIO_EFFECTS = stringPreferencesKey("audio_effects")
        val LYRIC_SETTINGS = stringPreferencesKey("lyric_settings")
        val PLAYER_BACKGROUND_STYLE = stringPreferencesKey("player_background_style")
        val FULLSCREEN_LAYOUT_MODE = stringPreferencesKey("fullscreen_layout_mode")
        val FULLSCREEN_SHADER_STYLE = stringPreferencesKey("fullscreen_shader_style")
        val FULLSCREEN_FONT_SCALE = androidx.datastore.preferences.core.floatPreferencesKey("fullscreen_font_scale")
        val FULLSCREEN_DISC_COVER = androidx.datastore.preferences.core.booleanPreferencesKey("fullscreen_disc_cover")
        val OPTICAL_LYRICS_SERIF = androidx.datastore.preferences.core.booleanPreferencesKey("optical_lyrics_serif")
        val OPTICAL_LYRICS_COMPANION_COVER = androidx.datastore.preferences.core.booleanPreferencesKey("optical_lyrics_companion_cover")
        val DYNAMIC_COVER_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("dynamic_cover_enabled")
        val DYNAMIC_COVER_WIFI_ONLY = androidx.datastore.preferences.core.booleanPreferencesKey("dynamic_cover_wifi_only")
        val PLAYER_FULL_BLEED_STATIC_COVER = androidx.datastore.preferences.core.booleanPreferencesKey("player_full_bleed_static_cover")
        val GLASS_EFFECT_MODE = stringPreferencesKey("glass_effect_mode")
        val SHEET_GLASS_QUALITY = stringPreferencesKey("sheet_glass_quality")
        val CLIPBOARD_LINK_AUTO_DETECT = androidx.datastore.preferences.core.booleanPreferencesKey("clipboard_link_auto_detect")
        val SHOW_SETTINGS_TAB = androidx.datastore.preferences.core.booleanPreferencesKey("show_settings_tab")
        val VENDOR_ISLAND_SETTINGS = stringPreferencesKey("vendor_island_settings")
        val FLOATING_LYRICS_SETTINGS = stringPreferencesKey("floating_lyrics_settings")
        val LYRIC_CACHE_VERSION = androidx.datastore.preferences.core.intPreferencesKey("lyric_cache_version")
        val AUDIO_CACHE_LIMIT_MB = androidx.datastore.preferences.core.intPreferencesKey("audio_cache_limit_mb")
        val LAST_SYNCED_ACCOUNT_UIN = stringPreferencesKey("last_synced_account_uin")
        val PLAYER_VOLUME = androidx.datastore.preferences.core.floatPreferencesKey("player_volume")
        val CROSSFADE_SECONDS = androidx.datastore.preferences.core.intPreferencesKey("crossfade_seconds")
        const val DEFAULT_PLAYER_VOLUME = 1f
        const val DEFAULT_CROSSFADE_SECONDS = 0
        const val MAX_CROSSFADE_SECONDS = 8
        const val DEFAULT_AUDIO_CACHE_LIMIT_MB = 512

        /** 将 0..1 滑块位置映射为符合人耳响度感知的 ExoPlayer 线性增益（0=静音、1=原电平 1.0）。 */
        fun appVolumeToGain(fraction: Float): Float {
            val f = fraction.coerceIn(0f, 1f)
            return when {
                f <= 0f -> 0f
                f >= 1f -> 1f
                else -> f.pow(1.6f)
            }
        }
        val AUDIO_CACHE_LIMIT_PRESETS_MB = listOf(200, 512, 1024, 2048)

        /** 搜索历史反序列化用的泛型 Type，提前解析避免 R8 剥掉匿名 TypeToken 的泛型签名。 */
        private val SEARCH_HISTORY_TYPE: java.lang.reflect.Type =
            object : TypeToken<List<String>>() {}.type

        /** 从搜索历史列表中删除单条匹配项（保留其余条目的原始先后顺序）。 */
        internal fun removeSearchHistoryEntry(current: List<String>, target: String): List<String> =
            current.filterNot { it == target }
    }

    /** 使用 JSON 序列化，避免分隔符与歌曲名/艺术家名冲突 */
    private val gson = Gson()

    /** DataStore 安全读取：文件损坏时 emit 空偏好而非崩溃 */
    private val safeData: Flow<Preferences> = dataStore.data
        .catch { e ->
            Log.e("AppPreferences", "DataStore 读取失败，重置为默认值", e)
            emit(androidx.datastore.preferences.core.emptyPreferences())
        }

    /**
     * QQ 音乐登录 Cookie。
     *
     * 落盘前经 [CookieCipher]（Keystore AES-GCM）加密；历史明文值读取时透明兼容，
     * 下次 [saveCookie] 会自动升级成密文。
     */
    val cookieFlow: Flow<String> = safeData
        .map { preferences -> preferences[QQ_MUSIC_COOKIE] ?: "" }
        .distinctUntilChanged()
        .map { stored -> cookieCipher.decrypt(stored) }
        .distinctUntilChanged()
    
    private val _cookieHydrated = MutableStateFlow(false)
    /** DataStore 首次读取并完成 Cookie 解密后变为 true；冷启动用于避免先按游客态拉取首页、水合后再重复拉第二次。 */
    val cookieHydratedFlow: StateFlow<Boolean> = _cookieHydrated.asStateFlow()

    private val _cookieState = MutableStateFlow("")
    val cookieStateFlow: StateFlow<String> = _cookieState.asStateFlow()

    init {
        scope.launch {
            cookieFlow.collect { cookie ->
                // 先更新 Cookie 再标记 hydrated，确保观察者在 hydrated == true 时读到的一定是解密后的真实值。
                _cookieState.value = cookie
                _cookieHydrated.value = true
            }
        }
    }

    suspend fun saveCookie(cookie: String) {
        val stored = cookieCipher.encrypt(cookie)
        dataStore.edit { preferences ->
            preferences[QQ_MUSIC_COOKIE] = stored
        }
        // 同步更新内存态快照，避免紧随 saveCookie 的续期重试或并发刷新仍读到旧 Cookie。
        _cookieState.value = cookie
        _cookieHydrated.value = true
    }

    val themeModeFlow: Flow<String> = safeData
        .map { preferences -> preferences[THEME_MODE] ?: "system" }
        .distinctUntilChanged()

    suspend fun saveThemeMode(mode: String) {
        dataStore.edit { preferences ->
            preferences[THEME_MODE] = mode
        }
    }

    val audioQualityFlow: Flow<String> = safeData
        .map { preferences -> preferences[AUDIO_QUALITY] ?: com.ianmusica.android.domain.AudioQuality.PREF_AUTO }
        .distinctUntilChanged()
    
    val audioQualityStateFlow: StateFlow<String> = audioQualityFlow.stateIn(scope, SharingStarted.Eagerly, com.ianmusica.android.domain.AudioQuality.PREF_AUTO)

    /** 最近一次用户主动选择的音质键；取流和数据落盘必须先以它为准，不能等异步 DataStore 写入回显。 */
    private val selectedAudioQuality = MutableStateFlow<String?>(null)
    val activeAudioQualityFlow: StateFlow<String?> = selectedAudioQuality.asStateFlow()

    /** 设置页/播放器选择后立刻更新取流模式，再持久化；DataStore 写入完成前不再误用旧档位。 */
    fun selectAudioQuality(quality: String) {
        selectedAudioQuality.value = quality
    }

    /** 写入成功后同步选择快照；仅当没有更新的一次选择时清空，避免较慢的旧写覆盖新选择。 */
    fun confirmSelectedAudioQuality(quality: String) {
        selectedAudioQuality.compareAndSet(quality, null)
    }
    
    suspend fun saveAudioQuality(quality: String) {
        selectAudioQuality(quality)
        try {
            dataStore.edit { preferences -> preferences[AUDIO_QUALITY] = quality }
        } finally {
            confirmSelectedAudioQuality(quality)
        }
    }

    /** 歌曲下载默认音质偏好：`ask`=每次询问（默认），`follow_playback`=跟随播放音质，其余为 `AudioQuality.prefKey`。 */
    val downloadQualityFlow: Flow<String> = safeData
        .map { preferences -> preferences[DOWNLOAD_QUALITY] ?: DOWNLOAD_QUALITY_ASK }
        .distinctUntilChanged()

    val downloadQualityStateFlow: StateFlow<String> =
        downloadQualityFlow.stateIn(scope, SharingStarted.Eagerly, DOWNLOAD_QUALITY_ASK)

    suspend fun saveDownloadQuality(quality: String) {
        dataStore.edit { preferences ->
            preferences[DOWNLOAD_QUALITY] = quality
        }
    }

    val gaplessPlaybackFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[GAPLESS_PLAYBACK] ?: true }
        .distinctUntilChanged()
    suspend fun saveGaplessPlayback(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[GAPLESS_PLAYBACK] = enabled }
    }

    /**
     * 背景流动速度倍率。0=静止，1=默认速度，2=两倍速。
     * 实际漂移周期 = 基础周期 / 速度。
     */
    val bgDriftSpeedFlow: Flow<Float> = safeData
        .map { preferences -> preferences[BG_DRIFT_SPEED] ?: 1f }
        .distinctUntilChanged()

    suspend fun saveBgDriftSpeed(speed: Float) {
        dataStore.edit { preferences -> preferences[BG_DRIFT_SPEED] = speed.coerceIn(0f, 2f) }
    }

    /**
     * 背景色块饱和度/强度倍率。0=几乎无色（仅深灰），1=默认，1.5=浓郁。
     * 影响三个径向渐变的不透明度。
     */
    val bgColorIntensityFlow: Flow<Float> = safeData
        .map { preferences -> preferences[BG_COLOR_INTENSITY] ?: 1f }
        .distinctUntilChanged()

    suspend fun saveBgColorIntensity(intensity: Float) {
        dataStore.edit { preferences -> preferences[BG_COLOR_INTENSITY] = intensity.coerceIn(0f, 1.5f) }
    }

    /** 浮动圆球模式开关，默认 false */
    val floatingOrbEnabledFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[FLOATING_ORB_ENABLED] ?: false }
        .distinctUntilChanged()

    suspend fun saveFloatingOrbEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[FLOATING_ORB_ENABLED] = enabled }
    }

    /** 底部导航栏是否显示「设置」标签，默认 true；关闭后可从顶栏头像/更多菜单进入设置。 */
    val showSettingsTabFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[SHOW_SETTINGS_TAB] ?: true }
        .distinctUntilChanged()

    suspend fun saveShowSettingsTab(show: Boolean) {
        dataStore.edit { preferences -> preferences[SHOW_SETTINGS_TAB] = show }
    }

    // 搜索历史（使用 JSON 序列化，仅原始键变更时反序列化）
    val searchHistoryFlow: Flow<List<String>> = safeData
        .map { preferences -> preferences[SEARCH_HISTORY] ?: "" }
        .distinctUntilChanged()
        .map { raw -> deserializeSearchHistory(raw) }

    suspend fun addSearchHistory(query: String) {
        if (query.isBlank()) return
        dataStore.edit { preferences ->
            val raw = preferences[SEARCH_HISTORY] ?: ""
            val current = deserializeSearchHistory(raw)
            val updated = (listOf(query) + current.filter { it != query }).take(MAX_SEARCH_HISTORY)
            preferences[SEARCH_HISTORY] = gson.toJson(updated)
        }
    }

    private fun deserializeSearchHistory(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return if (raw.startsWith("[")) {
            try { gson.fromJson(raw, SEARCH_HISTORY_TYPE) ?: emptyList() }
            catch (e: Exception) { Log.e("AppPreferences", "搜索历史反序列化失败", e); emptyList() }
        } else {
            // 兼容旧格式
            raw.split(";;;").filter { it.isNotBlank() }
        }
    }

    suspend fun removeSearchHistory(query: String) {
        if (query.isBlank()) return
        dataStore.edit { preferences ->
            val raw = preferences[SEARCH_HISTORY] ?: ""
            val current = deserializeSearchHistory(raw)
            val updated = removeSearchHistoryEntry(current, query)
            preferences[SEARCH_HISTORY] = if (updated.isEmpty()) "" else gson.toJson(updated)
        }
    }

    suspend fun clearSearchHistory() {
        dataStore.edit { preferences ->
            preferences[SEARCH_HISTORY] = ""
        }
    }

    // 首页可编辑布局（JSON，仅原始键变化时反序列化）
    val homeLayoutFlow: Flow<com.ianmusica.android.domain.HomeLayout> = safeData
        .map { preferences -> preferences[HOME_LAYOUT] }
        .distinctUntilChanged()
        .map { raw -> com.ianmusica.android.domain.parseHomeLayout(raw) }
        .distinctUntilChanged()

    val homeLayoutStateFlow: StateFlow<com.ianmusica.android.domain.HomeLayout> =
        homeLayoutFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            com.ianmusica.android.domain.HomeLayout()
        )

    suspend fun saveHomeLayout(layout: com.ianmusica.android.domain.HomeLayout) {
        dataStore.edit { preferences ->
            preferences[HOME_LAYOUT] = layout.toJson()
        }
    }

    // 自动电台 / 相似歌曲无限续播（默认开启：队列即将播完时后台静默预加载相似曲目）
    val radioModeFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[RADIO_MODE] ?: DEFAULT_RADIO_MODE }
        .distinctUntilChanged()

    val radioModeStateFlow: StateFlow<Boolean> =
        radioModeFlow.stateIn(scope, SharingStarted.Eagerly, DEFAULT_RADIO_MODE)

    suspend fun saveRadioMode(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[RADIO_MODE] = enabled }
    }

    // 音效（均衡器 / 低音增强 / 声场 / 响度），JSON 存储（仅变更时反序列化，杜绝 5s 级无效 Binder IPC）
    val audioEffectsFlow: Flow<com.ianmusica.android.domain.AudioEffectSettings> = safeData
        .map { preferences -> preferences[AUDIO_EFFECTS] }
        .distinctUntilChanged()
        .map { raw -> com.ianmusica.android.domain.parseAudioEffectSettings(raw) }
        .distinctUntilChanged()

    val audioEffectsStateFlow: StateFlow<com.ianmusica.android.domain.AudioEffectSettings> =
        audioEffectsFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            com.ianmusica.android.domain.AudioEffectSettings()
        )

    suspend fun saveAudioEffects(settings: com.ianmusica.android.domain.AudioEffectSettings) {
        dataStore.edit { preferences ->
            preferences[AUDIO_EFFECTS] = settings.toJson()
        }
    }

    // 歌词外观（JSON，见 LyricSettings）
    val lyricSettingsFlow: Flow<com.ianmusica.android.domain.LyricSettings> = safeData
        .map { preferences -> preferences[LYRIC_SETTINGS] }
        .distinctUntilChanged()
        .map { raw -> com.ianmusica.android.domain.LyricSettings.parse(raw) }
        .distinctUntilChanged()

    val lyricSettingsStateFlow: StateFlow<com.ianmusica.android.domain.LyricSettings> =
        lyricSettingsFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            com.ianmusica.android.domain.LyricSettings()
        )

    suspend fun saveLyricSettings(settings: com.ianmusica.android.domain.LyricSettings) {
        dataStore.edit { preferences ->
            preferences[LYRIC_SETTINGS] = settings.sanitized().toJson()
        }
    }

    /**
     * 歌词翻译开关。与 [LyricSettings.showTranslation] 是同一份数据，
     * 播放器快捷开关和歌词外观设置里的开关必须读写这里，否则渲染链读到的值不会变。
     */
    val showTranslationFlow: Flow<Boolean> = lyricSettingsFlow
        .map { it.showTranslation }
        .distinctUntilChanged()

    suspend fun saveShowTranslation(enabled: Boolean) {
        dataStore.edit { preferences ->
            val current = com.ianmusica.android.domain.LyricSettings.parse(preferences[LYRIC_SETTINGS])
            preferences[LYRIC_SETTINGS] =
                current.copy(showTranslation = enabled).sanitized().toJson()
        }
    }

    /** 歌词注音/音译开关（粤语注音、日语罗马音、韩语音译等），与 [LyricSettings.showPhonetic] 共享同一份数据。 */
    val showPhoneticFlow: Flow<Boolean> = lyricSettingsFlow
        .map { it.showPhonetic }
        .distinctUntilChanged()

    suspend fun saveShowPhonetic(enabled: Boolean) {
        dataStore.edit { preferences ->
            val current = com.ianmusica.android.domain.LyricSettings.parse(preferences[LYRIC_SETTINGS])
            preferences[LYRIC_SETTINGS] =
                current.copy(showPhonetic = enabled).sanitized().toJson()
        }
    }

    val phoneticPositionFlow: Flow<com.ianmusica.android.domain.LyricPhoneticPosition> = lyricSettingsFlow
        .map { it.phoneticPosition }
        .distinctUntilChanged()

    suspend fun savePhoneticPosition(position: com.ianmusica.android.domain.LyricPhoneticPosition) {
        dataStore.edit { preferences ->
            val current = com.ianmusica.android.domain.LyricSettings.parse(preferences[LYRIC_SETTINGS])
            preferences[LYRIC_SETTINGS] =
                current.copy(phoneticPosition = position).sanitized().toJson()
        }
    }

    // 播放器背景样式（默认流光网格 MESH；旧版选择过 dynamic_cover 的用户自动平滑回迁至 MESH，由独立开关控制动态封面）
    val playerBackgroundStyleFlow: Flow<com.ianmusica.android.domain.PlayerBackgroundStyle> = safeData
        .map { preferences -> preferences[PLAYER_BACKGROUND_STYLE] }
        .distinctUntilChanged()
        .map { raw ->
            val parsed = raw
                ?.let { com.ianmusica.android.domain.PlayerBackgroundStyle.fromKey(it) }
                ?: com.ianmusica.android.domain.PlayerBackgroundStyle.MESH
            if (parsed == com.ianmusica.android.domain.PlayerBackgroundStyle.DYNAMIC_COVER) {
                com.ianmusica.android.domain.PlayerBackgroundStyle.MESH
            } else {
                parsed
            }
        }
        .distinctUntilChanged()

    val playerBackgroundStyleStateFlow: StateFlow<com.ianmusica.android.domain.PlayerBackgroundStyle> =
        playerBackgroundStyleFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            com.ianmusica.android.domain.PlayerBackgroundStyle.MESH
        )

    suspend fun savePlayerBackgroundStyle(
        style: com.ianmusica.android.domain.PlayerBackgroundStyle
    ) {
        dataStore.edit { preferences ->
            preferences[PLAYER_BACKGROUND_STYLE] = style.key
        }
    }

    /** 横屏/平板全屏歌词排版模式（默认景深唱片分栏 `disc_depth_split`）。 */
    val fullscreenLayoutModeFlow: Flow<String> = safeData
        .map { preferences -> preferences[FULLSCREEN_LAYOUT_MODE] ?: "disc_depth_split" }
        .distinctUntilChanged()

    suspend fun saveFullscreenLayoutMode(modeKey: String) {
        dataStore.edit { preferences ->
            preferences[FULLSCREEN_LAYOUT_MODE] = modeKey
        }
    }

    /** 全屏/横屏歌词舞台独立着色器偏好（与普通播放页背景彻底解耦，默认 AMLL OkLab 丝绸 `amll_isolation`）。 */
    val fullscreenShaderStyleFlow: Flow<String> = safeData
        .map { preferences -> preferences[FULLSCREEN_SHADER_STYLE] ?: "amll_isolation" }
        .distinctUntilChanged()

    suspend fun saveFullscreenShaderStyle(shaderKey: String) {
        dataStore.edit { preferences ->
            preferences[FULLSCREEN_SHADER_STYLE] = shaderKey
        }
    }

    /** 全屏/横屏歌词独立字号倍率（0.75× ~ 1.60×，默认 1.0×，不影响竖屏普通歌词字号）。 */
    val fullscreenFontScaleFlow: Flow<Float> = safeData
        .map { preferences -> (preferences[FULLSCREEN_FONT_SCALE] ?: 1.0f).coerceIn(0.75f, 1.60f) }
        .distinctUntilChanged()

    suspend fun saveFullscreenFontScale(scale: Float) {
        dataStore.edit { preferences ->
            preferences[FULLSCREEN_FONT_SCALE] = scale.coerceIn(0.75f, 1.60f)
        }
    }

    /** 全屏分栏/极简控台封面形态：true = 旋转黑胶圆盘（默认），false = 大圆角方形封面。 */
    val fullscreenDiscCoverFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[FULLSCREEN_DISC_COVER] ?: true }
        .distinctUntilChanged()

    suspend fun saveFullscreenDiscCover(useDisc: Boolean) {
        dataStore.edit { preferences ->
            preferences[FULLSCREEN_DISC_COVER] = useDisc
        }
    }

    /** 重影电影单句字体风格：true = 文艺衬线体（默认更契合电影字幕质感），false = 现代无衬线。 */
    val opticalLyricsSerifFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[OPTICAL_LYRICS_SERIF] ?: true }
        .distinctUntilChanged()

    suspend fun saveOpticalLyricsSerif(useSerif: Boolean) {
        dataStore.edit { preferences ->
            preferences[OPTICAL_LYRICS_SERIF] = useSerif
        }
    }

    /** 光学柔焦单句伴随信息：false = 极致纯享留白（默认），true = 顶部常驻极简轻封面与歌名。 */
    val opticalLyricsCompanionCoverFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[OPTICAL_LYRICS_COMPANION_COVER] ?: false }
        .distinctUntilChanged()

    suspend fun saveOpticalLyricsCompanionCover(showCover: Boolean) {
        dataStore.edit { preferences ->
            preferences[OPTICAL_LYRICS_COMPANION_COVER] = showCover
        }
    }

    // 动态歌曲封面开关（独立于播放器背景，默认开启，播放页封面与专辑详情页自适应生效）
    val dynamicCoverEnabledFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[DYNAMIC_COVER_ENABLED] ?: true }
        .distinctUntilChanged()

    val dynamicCoverEnabledStateFlow: StateFlow<Boolean> =
        dynamicCoverEnabledFlow.stateIn(scope, SharingStarted.Eagerly, true)

    suspend fun saveDynamicCoverEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[DYNAMIC_COVER_ENABLED] = enabled
        }
    }

    // 动态封面是否仅在 Wi-Fi / 非计量网络下加载（默认关闭，Wi-Fi 与 5G 蜂窝均可流畅生效；用户可随时手动开启省流）
    val dynamicCoverWifiOnlyFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[DYNAMIC_COVER_WIFI_ONLY] ?: false }
        .distinctUntilChanged()

    val dynamicCoverWifiOnlyStateFlow: StateFlow<Boolean> =
        dynamicCoverWifiOnlyFlow.stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun saveDynamicCoverWifiOnly(wifiOnly: Boolean) {
        dataStore.edit { preferences ->
            preferences[DYNAMIC_COVER_WIFI_ONLY] = wifiOnly
        }
    }

    // 播放页静态封面是否采用全宽沉浸顶部羽化融合样式（默认关闭，开启后同 Apple Music 沉浸构图）
    val playerFullBleedStaticCoverFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[PLAYER_FULL_BLEED_STATIC_COVER] ?: false }
        .distinctUntilChanged()

    val playerFullBleedStaticCoverStateFlow: StateFlow<Boolean> =
        playerFullBleedStaticCoverFlow.stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun savePlayerFullBleedStaticCover(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PLAYER_FULL_BLEED_STATIC_COVER] = enabled
        }
    }

    // 全局玻璃材质（通透 / 默认 / 高斯模糊 / 实心）
    val glassEffectModeFlow: Flow<com.ianmusica.android.domain.GlassEffectMode> = safeData
        .map { preferences -> preferences[GLASS_EFFECT_MODE] }
        .distinctUntilChanged()
        .map { com.ianmusica.android.domain.GlassEffectMode.fromKey(it) }
        .distinctUntilChanged()

    val glassEffectModeStateFlow: StateFlow<com.ianmusica.android.domain.GlassEffectMode> =
        glassEffectModeFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            com.ianmusica.android.domain.GlassEffectMode.DEFAULT,
        )

    suspend fun saveGlassEffectMode(mode: com.ianmusica.android.domain.GlassEffectMode) {
        dataStore.edit { preferences ->
            preferences[GLASS_EFFECT_MODE] = mode.key
        }
    }

    // 抽屉玻璃实时折射档位（自动 / 实时折射 / 流畅省电）
    val sheetGlassQualityFlow: Flow<com.ianmusica.android.domain.SheetGlassQuality> = safeData
        .map { preferences -> preferences[SHEET_GLASS_QUALITY] }
        .distinctUntilChanged()
        .map { com.ianmusica.android.domain.SheetGlassQuality.fromKey(it) }
        .distinctUntilChanged()

    val sheetGlassQualityStateFlow: StateFlow<com.ianmusica.android.domain.SheetGlassQuality> =
        sheetGlassQualityFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            com.ianmusica.android.domain.SheetGlassQuality.AUTO,
        )

    suspend fun saveSheetGlassQuality(quality: com.ianmusica.android.domain.SheetGlassQuality) {
        dataStore.edit { preferences ->
            preferences[SHEET_GLASS_QUALITY] = quality.key
        }
    }

    // 各厂商岛适配（小米 / vivo / ColorOS / 魅族 / Android 16 Live Updates），JSON 存储
    val vendorIslandSettingsFlow: Flow<com.ianmusica.android.domain.VendorIslandSettings> = safeData
        .map { preferences -> preferences[VENDOR_ISLAND_SETTINGS] }
        .distinctUntilChanged()
        .map { com.ianmusica.android.domain.VendorIslandSettings.parse(it) }
        .distinctUntilChanged()

    val vendorIslandSettingsStateFlow: StateFlow<com.ianmusica.android.domain.VendorIslandSettings> =
        vendorIslandSettingsFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            com.ianmusica.android.domain.VendorIslandSettings()
        )

    suspend fun saveVendorIslandSettings(settings: com.ianmusica.android.domain.VendorIslandSettings) {
        dataStore.edit { preferences ->
            preferences[VENDOR_ISLAND_SETTINGS] = settings.toJson()
        }
    }

    // 独立悬浮窗桌面歌词配置（默认关闭，开启需系统悬浮窗权限）
    val floatingLyricsSettingsFlow: Flow<com.ianmusica.android.domain.FloatingLyricsSettings> = safeData
        .map { preferences -> preferences[FLOATING_LYRICS_SETTINGS] }
        .distinctUntilChanged()
        .map { com.ianmusica.android.domain.FloatingLyricsSettings.parse(it) }
        .distinctUntilChanged()

    val floatingLyricsSettingsStateFlow: StateFlow<com.ianmusica.android.domain.FloatingLyricsSettings> =
        floatingLyricsSettingsFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            com.ianmusica.android.domain.FloatingLyricsSettings(),
        )

    suspend fun saveFloatingLyricsSettings(
        settings: com.ianmusica.android.domain.FloatingLyricsSettings,
    ) {
        dataStore.edit { preferences ->
            preferences[FLOATING_LYRICS_SETTINGS] = settings.sanitized().toJson()
        }
    }

    /** 歌词解析器缓存版本号：用于解析器升级后一次性自动清理历史截断缓存。 */
    val lyricCacheVersionFlow: Flow<Int> = safeData
        .map { preferences -> preferences[LYRIC_CACHE_VERSION] ?: 0 }
        .distinctUntilChanged()

    suspend fun saveLyricCacheVersion(version: Int) {
        dataStore.edit { preferences ->
            preferences[LYRIC_CACHE_VERSION] = version
        }
    }

    /** 在线音频磁盘缓存上限（MB，默认 512MB，设置页可实时切换 200/512/1024/2048MB 免重启生效）。 */
    val audioCacheLimitMbFlow: Flow<Int> = safeData
        .map { preferences ->
            val saved = preferences[AUDIO_CACHE_LIMIT_MB] ?: DEFAULT_AUDIO_CACHE_LIMIT_MB
            if (saved in AUDIO_CACHE_LIMIT_PRESETS_MB) saved else DEFAULT_AUDIO_CACHE_LIMIT_MB
        }
        .distinctUntilChanged()

    val audioCacheLimitMbStateFlow: StateFlow<Int> =
        audioCacheLimitMbFlow.stateIn(scope, SharingStarted.Eagerly, DEFAULT_AUDIO_CACHE_LIMIT_MB)

    suspend fun saveAudioCacheLimitMb(limitMb: Int) {
        val sanitized = if (limitMb in AUDIO_CACHE_LIMIT_PRESETS_MB) limitMb else DEFAULT_AUDIO_CACHE_LIMIT_MB
        dataStore.edit { preferences ->
            preferences[AUDIO_CACHE_LIMIT_MB] = sanitized
        }
    }

    /**
     * 最近一次成功与云端同步的账号 UIN（持久化落盘，退出登录与进程重启均不丢失）。
     * 用于严格隔离跨账号待同步队列与本地收藏，杜绝账号 A 退出后登录账号 B 发生数据污染。
     */
    val lastSyncedAccountUinFlow: Flow<String> = safeData
        .map { preferences -> preferences[LAST_SYNCED_ACCOUNT_UIN] ?: "" }
        .distinctUntilChanged()

    val lastSyncedAccountUinStateFlow: StateFlow<String> =
        lastSyncedAccountUinFlow.stateIn(scope, SharingStarted.Eagerly, "")

    suspend fun saveLastSyncedAccountUin(uin: String) {
        dataStore.edit { preferences ->
            preferences[LAST_SYNCED_ACCOUNT_UIN] = uin.trim()
        }
    }

    /** 应用内独立播放音量（0f..1f，默认 1f 满电平），不触碰系统媒体音量。 */
    val playerVolumeFlow: Flow<Float> = safeData
        .map { preferences -> (preferences[PLAYER_VOLUME] ?: DEFAULT_PLAYER_VOLUME).coerceIn(0f, 1f) }
        .distinctUntilChanged()

    val playerVolumeStateFlow: StateFlow<Float> =
        playerVolumeFlow.stateIn(scope, SharingStarted.Eagerly, DEFAULT_PLAYER_VOLUME)

    suspend fun savePlayerVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        dataStore.edit { preferences ->
            preferences[PLAYER_VOLUME] = clamped
        }
    }

    /** 切回前台时自动识别剪贴板中的 QQ 音乐 / IMusic 分享链接并弹出顶部液态提示条（默认开启）。 */
    val clipboardLinkAutoDetectFlow: Flow<Boolean> = safeData
        .map { preferences -> preferences[CLIPBOARD_LINK_AUTO_DETECT] ?: true }
        .distinctUntilChanged()

    val clipboardLinkAutoDetectStateFlow: StateFlow<Boolean> =
        clipboardLinkAutoDetectFlow.stateIn(scope, SharingStarted.Eagerly, true)

    suspend fun saveClipboardLinkAutoDetect(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[CLIPBOARD_LINK_AUTO_DETECT] = enabled
        }
    }

    /** 切歌平滑淡入淡出时长（0=关闭，1..8 秒），实时生效。 */
    val crossfadeSecondsFlow: Flow<Int> = safeData
        .map { preferences ->
            (preferences[CROSSFADE_SECONDS] ?: DEFAULT_CROSSFADE_SECONDS)
                .coerceIn(0, MAX_CROSSFADE_SECONDS)
        }
        .distinctUntilChanged()

    val crossfadeSecondsStateFlow: StateFlow<Int> =
        crossfadeSecondsFlow.stateIn(scope, SharingStarted.Eagerly, DEFAULT_CROSSFADE_SECONDS)

    suspend fun saveCrossfadeSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS)
        dataStore.edit { preferences ->
            preferences[CROSSFADE_SECONDS] = clamped
        }
    }
}
