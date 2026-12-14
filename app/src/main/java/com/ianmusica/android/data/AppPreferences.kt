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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

import kotlinx.coroutines.flow.StateFlow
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
        val DYNAMIC_COVER_ENABLED = androidx.datastore.preferences.core.booleanPreferencesKey("dynamic_cover_enabled")
        val DYNAMIC_COVER_WIFI_ONLY = androidx.datastore.preferences.core.booleanPreferencesKey("dynamic_cover_wifi_only")
        val PLAYER_FULL_BLEED_STATIC_COVER = androidx.datastore.preferences.core.booleanPreferencesKey("player_full_bleed_static_cover")
        val GLASS_EFFECT_MODE = stringPreferencesKey("glass_effect_mode")
        val SHOW_SETTINGS_TAB = androidx.datastore.preferences.core.booleanPreferencesKey("show_settings_tab")
        val VENDOR_ISLAND_SETTINGS = stringPreferencesKey("vendor_island_settings")
        val FLOATING_LYRICS_SETTINGS = stringPreferencesKey("floating_lyrics_settings")
        val LYRIC_CACHE_VERSION = androidx.datastore.preferences.core.intPreferencesKey("lyric_cache_version")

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
    val cookieFlow: Flow<String> = safeData.map { preferences ->
        cookieCipher.decrypt(preferences[QQ_MUSIC_COOKIE] ?: "")
    }
    
    val cookieStateFlow: StateFlow<String> = cookieFlow.stateIn(scope, SharingStarted.Eagerly, "")

    suspend fun saveCookie(cookie: String) {
        val stored = cookieCipher.encrypt(cookie)
        dataStore.edit { preferences ->
            preferences[QQ_MUSIC_COOKIE] = stored
        }
    }

    val themeModeFlow: Flow<String> = safeData.map { preferences ->
        preferences[THEME_MODE] ?: "system" // "system", "dark", "light"
    }

    suspend fun saveThemeMode(mode: String) {
        dataStore.edit { preferences ->
            preferences[THEME_MODE] = mode
        }
    }

    val audioQualityFlow: Flow<String> = safeData.map { preferences ->
        preferences[AUDIO_QUALITY] ?: "high"
    }
    
    val audioQualityStateFlow: StateFlow<String> = audioQualityFlow.stateIn(scope, SharingStarted.Eagerly, "high")
    
    suspend fun saveAudioQuality(quality: String) {
        dataStore.edit { preferences -> preferences[AUDIO_QUALITY] = quality }
    }





    
    val gaplessPlaybackFlow: Flow<Boolean> = safeData.map { preferences ->
        preferences[GAPLESS_PLAYBACK] ?: true
    }
    suspend fun saveGaplessPlayback(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[GAPLESS_PLAYBACK] = enabled }
    }

    /**
     * 背景流动速度倍率。0=静止，1=默认速度，2=两倍速。
     * 实际漂移周期 = 基础周期 / 速度。
     */
    val bgDriftSpeedFlow: Flow<Float> = safeData.map { preferences ->
        preferences[BG_DRIFT_SPEED] ?: 1f
    }

    suspend fun saveBgDriftSpeed(speed: Float) {
        dataStore.edit { preferences -> preferences[BG_DRIFT_SPEED] = speed.coerceIn(0f, 2f) }
    }

    /**
     * 背景色块饱和度/强度倍率。0=几乎无色（仅深灰），1=默认，1.5=浓郁。
     * 影响三个径向渐变的不透明度。
     */
    val bgColorIntensityFlow: Flow<Float> = safeData.map { preferences ->
        preferences[BG_COLOR_INTENSITY] ?: 1f
    }

    suspend fun saveBgColorIntensity(intensity: Float) {
        dataStore.edit { preferences -> preferences[BG_COLOR_INTENSITY] = intensity.coerceIn(0f, 1.5f) }
    }

    /** 浮动圆球模式开关，默认 false */
    val floatingOrbEnabledFlow: Flow<Boolean> = safeData.map { preferences ->
        preferences[FLOATING_ORB_ENABLED] ?: false
    }

    suspend fun saveFloatingOrbEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[FLOATING_ORB_ENABLED] = enabled }
    }

    /** 底部导航栏是否显示「设置」标签，默认 true；关闭后可从顶栏头像/更多菜单进入设置。 */
    val showSettingsTabFlow: Flow<Boolean> = safeData.map { preferences ->
        preferences[SHOW_SETTINGS_TAB] ?: true
    }

    suspend fun saveShowSettingsTab(show: Boolean) {
        dataStore.edit { preferences -> preferences[SHOW_SETTINGS_TAB] = show }
    }

    // 搜索历史（使用 JSON 序列化）
    val searchHistoryFlow: Flow<List<String>> = safeData.map { preferences ->
        val raw = preferences[SEARCH_HISTORY] ?: ""
        deserializeSearchHistory(raw)
    }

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

    // 首页可编辑布局（JSON，对齐桌面端 melodix-home-layout）
    val homeLayoutFlow: Flow<com.ianmusica.android.domain.HomeLayout> = safeData.map { preferences ->
        com.ianmusica.android.domain.parseHomeLayout(preferences[HOME_LAYOUT])
    }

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
    val radioModeFlow: Flow<Boolean> = safeData.map { preferences ->
        preferences[RADIO_MODE] ?: DEFAULT_RADIO_MODE
    }

    val radioModeStateFlow: StateFlow<Boolean> =
        radioModeFlow.stateIn(scope, SharingStarted.Eagerly, DEFAULT_RADIO_MODE)

    suspend fun saveRadioMode(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[RADIO_MODE] = enabled }
    }

    // 音效（均衡器 / 低音增强 / 声场 / 响度），JSON 存储
    val audioEffectsFlow: Flow<com.ianmusica.android.domain.AudioEffectSettings> =
        safeData.map { preferences ->
            com.ianmusica.android.domain.parseAudioEffectSettings(preferences[AUDIO_EFFECTS])
        }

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
    val lyricSettingsFlow: Flow<com.ianmusica.android.domain.LyricSettings> =
        safeData.map { preferences ->
            com.ianmusica.android.domain.LyricSettings.parse(preferences[LYRIC_SETTINGS])
        }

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
    val showTranslationFlow: Flow<Boolean> = safeData.map { preferences ->
        com.ianmusica.android.domain.LyricSettings.parse(preferences[LYRIC_SETTINGS]).showTranslation
    }

    suspend fun saveShowTranslation(enabled: Boolean) {
        dataStore.edit { preferences ->
            val current = com.ianmusica.android.domain.LyricSettings.parse(preferences[LYRIC_SETTINGS])
            preferences[LYRIC_SETTINGS] =
                current.copy(showTranslation = enabled).sanitized().toJson()
        }
    }

    // 播放器背景样式（默认流光网格 MESH；旧版选择过 dynamic_cover 的用户自动平滑回迁至 MESH，由独立开关控制动态封面）
    val playerBackgroundStyleFlow: Flow<com.ianmusica.android.domain.PlayerBackgroundStyle> =
        safeData.map { preferences ->
            val parsed = preferences[PLAYER_BACKGROUND_STYLE]
                ?.let { com.ianmusica.android.domain.PlayerBackgroundStyle.fromKey(it) }
                ?: com.ianmusica.android.domain.PlayerBackgroundStyle.MESH
            if (parsed == com.ianmusica.android.domain.PlayerBackgroundStyle.DYNAMIC_COVER) {
                com.ianmusica.android.domain.PlayerBackgroundStyle.MESH
            } else {
                parsed
            }
        }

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

    // 动态歌曲封面开关（独立于播放器背景，默认开启，播放页封面与专辑详情页自适应生效）
    val dynamicCoverEnabledFlow: Flow<Boolean> = safeData.map { preferences ->
        preferences[DYNAMIC_COVER_ENABLED] ?: true
    }

    val dynamicCoverEnabledStateFlow: StateFlow<Boolean> =
        dynamicCoverEnabledFlow.stateIn(scope, SharingStarted.Eagerly, true)

    suspend fun saveDynamicCoverEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[DYNAMIC_COVER_ENABLED] = enabled
        }
    }

    // 动态封面是否仅在 Wi-Fi / 非计量网络下加载（默认关闭，Wi-Fi 与 5G 蜂窝均可流畅生效；用户可随时手动开启省流）
    val dynamicCoverWifiOnlyFlow: Flow<Boolean> = safeData.map { preferences ->
        preferences[DYNAMIC_COVER_WIFI_ONLY] ?: false
    }

    val dynamicCoverWifiOnlyStateFlow: StateFlow<Boolean> =
        dynamicCoverWifiOnlyFlow.stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun saveDynamicCoverWifiOnly(wifiOnly: Boolean) {
        dataStore.edit { preferences ->
            preferences[DYNAMIC_COVER_WIFI_ONLY] = wifiOnly
        }
    }

    // 播放页静态封面是否采用全宽沉浸顶部羽化融合样式（默认关闭，开启后同 Apple Music 沉浸构图）
    val playerFullBleedStaticCoverFlow: Flow<Boolean> = safeData.map { preferences ->
        preferences[PLAYER_FULL_BLEED_STATIC_COVER] ?: false
    }

    val playerFullBleedStaticCoverStateFlow: StateFlow<Boolean> =
        playerFullBleedStaticCoverFlow.stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun savePlayerFullBleedStaticCover(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PLAYER_FULL_BLEED_STATIC_COVER] = enabled
        }
    }

    // 全局玻璃材质（通透 / 默认 / 高斯模糊 / 实心）
    val glassEffectModeFlow: Flow<com.ianmusica.android.domain.GlassEffectMode> =
        safeData.map { preferences ->
            com.ianmusica.android.domain.GlassEffectMode.fromKey(preferences[GLASS_EFFECT_MODE])
        }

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

    // 各厂商岛适配（小米 / vivo / ColorOS / 魅族 / Android 16 Live Updates），JSON 存储
    val vendorIslandSettingsFlow: Flow<com.ianmusica.android.domain.VendorIslandSettings> =
        safeData.map { preferences ->
            com.ianmusica.android.domain.VendorIslandSettings.parse(preferences[VENDOR_ISLAND_SETTINGS])
        }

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
    val floatingLyricsSettingsFlow: Flow<com.ianmusica.android.domain.FloatingLyricsSettings> =
        safeData.map { preferences ->
            com.ianmusica.android.domain.FloatingLyricsSettings.parse(preferences[FLOATING_LYRICS_SETTINGS])
        }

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
    val lyricCacheVersionFlow: Flow<Int> = safeData.map { preferences ->
        preferences[LYRIC_CACHE_VERSION] ?: 0
    }

    suspend fun saveLyricCacheVersion(version: Int) {
        dataStore.edit { preferences ->
            preferences[LYRIC_CACHE_VERSION] = version
        }
    }
}
