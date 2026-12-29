package com.ianmusica.android.ui.settings

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.network.DynamicCoverProtocol
import com.ianmusica.android.playback.SongDownloadManager
import com.ianmusica.android.ui.lyrics.FullscreenShaderStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** 应用存储空间分类占用快照（供设置页 iOS 风格分段存储可视化与精准清理使用）。 */
@Immutable
data class AppStorageUsage(
    val downloadedBytes: Long = 0L,
    val downloadedCount: Int = 0,
    val audioCacheBytes: Long = 0L,
    val imageCacheBytes: Long = 0L,
    val dynamicCoverBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val loaded: Boolean = false,
) {
    /** 图片 + 动态封面合集缓存（可视化缓存层）。 */
    val visualCacheBytes: Long get() = imageCacheBytes + dynamicCoverBytes

    /** 可安全一键释放的全部缓存（不含用户主动下载的离线歌曲与核心数据库）。 */
    val reclaimableBytes: Long get() = audioCacheBytes + visualCacheBytes

    /** 应用托管总空间。 */
    val totalManagedBytes: Long get() = downloadedBytes + audioCacheBytes + visualCacheBytes + databaseBytes
}

/** 纯函数格式化字节大小（B / KB / MB / GB），JVM 单元测试友好。 */
internal fun formatStorageSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe == 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        safe >= gb -> String.format(java.util.Locale.US, "%.2f GB", safe / gb)
        safe >= mb -> String.format(java.util.Locale.US, "%.1f MB", safe / mb)
        safe >= kb -> String.format(java.util.Locale.US, "%.0f KB", safe / kb)
        else -> "$safe B"
    }
}

/** 计算分段存储条的 4 段占比（离线歌曲 / 音频缓存 / 视觉缓存 / 数据库），自动保底可见度并归一化至 1f。 */
internal fun computeStorageSegmentFractions(usage: AppStorageUsage): List<Float> {
    val raw = listOf(
        usage.downloadedBytes.coerceAtLeast(0L).toFloat(),
        usage.audioCacheBytes.coerceAtLeast(0L).toFloat(),
        usage.visualCacheBytes.coerceAtLeast(0L).toFloat(),
        usage.databaseBytes.coerceAtLeast(0L).toFloat(),
    )
    val total = raw.sum()
    if (total <= 0f) return listOf(0f, 0f, 0f, 0f)
    val minVisible = 0.045f
    val adjusted = raw.map { v -> if (v > 0f) maxOf(v / total, minVisible) else 0f }
    val adjTotal = adjusted.sum()
    return if (adjTotal > 0f) adjusted.map { it / adjTotal } else listOf(0f, 0f, 0f, 0f)
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appPreferences: AppPreferences,
    private val audioEffectsController: com.ianmusica.android.playback.AudioEffectsController,
    private val mediaDownloadCache: com.ianmusica.android.playback.MediaDownloadCache,
    private val dynamicCoverProtocol: DynamicCoverProtocol,
    private val songDownloadManager: SongDownloadManager,
    private val floatingLyricsManager: com.ianmusica.android.playback.floating.FloatingLyricsManager,
    private val localBackupManager: com.ianmusica.android.data.backup.LocalBackupManager,
    private val outputChannelProbe: com.ianmusica.android.audio.OutputChannelProbe,
) : ViewModel() {

    /** 当前音频输出设备支持的声道数（用于隐藏不支持的 7.1 空间音频档位）。 */
    fun currentOutputChannels(): Int = outputChannelProbe.currentOutputChannels()

    val savedCookie: StateFlow<String> = appPreferences.cookieFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val themeMode: StateFlow<String> = appPreferences.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "system")

    val audioQuality: StateFlow<String> = appPreferences.audioQualityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.ianmusica.android.domain.AudioQuality.PREF_AUTO)

    val downloadQuality: StateFlow<String> = appPreferences.downloadQualityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK)

    
    val showTranslation: StateFlow<Boolean> = appPreferences.showTranslationFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val gaplessPlayback: StateFlow<Boolean> = appPreferences.gaplessPlaybackFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    /** 切歌平滑淡入淡出时长（0=关闭，1..8 秒）。 */
    val crossfadeSeconds: StateFlow<Int> = appPreferences.crossfadeSecondsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** 自动电台 / 相似歌曲无限续播，默认开启 */
    val radioMode: StateFlow<Boolean> = appPreferences.radioModeStateFlow

    /** 背景流动速度倍率（0=静止, 1=默认, 2=两倍速） */
    val bgDriftSpeed: StateFlow<Float> = appPreferences.bgDriftSpeedFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1f)

    /** 背景色块强度倍率（0=几乎无色, 1=默认, 1.5=浓郁） */
    val bgColorIntensity: StateFlow<Float> = appPreferences.bgColorIntensityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1f)

    /** 浮动圆球模式开关，默认 false */
    val floatingOrbEnabled: StateFlow<Boolean> = appPreferences.floatingOrbEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** 底部导航栏是否显示「设置」入口，默认 true */
    val showSettingsTab: StateFlow<Boolean> = appPreferences.showSettingsTabFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    /** 歌词外观设置（含样式选择、字号、字重、动画开关、阅读位置）。 */
    val lyricSettings: StateFlow<com.ianmusica.android.domain.LyricSettings> =
        appPreferences.lyricSettingsStateFlow

    /** 常规播放器背景样式（默认经典流光网格，与全屏歌词背景完全独立）。 */
    val playerBackgroundStyle: StateFlow<com.ianmusica.android.domain.PlayerBackgroundStyle> =
        appPreferences.playerBackgroundStyleStateFlow

    /** 全屏/横屏歌词舞台独立着色器风格（默认 AMLL OkLab 丝绸，与常规播放页完全独立）。 */
    val fullscreenShaderStyle: StateFlow<FullscreenShaderStyle> =
        appPreferences.fullscreenShaderStyleFlow
            .map { FullscreenShaderStyle.fromKey(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FullscreenShaderStyle.AMLL_ISOLATION)

    /** 动态歌曲封面总开关（独立于背景样式，默认开启）。 */
    val dynamicCoverEnabled: StateFlow<Boolean> =
        appPreferences.dynamicCoverEnabledStateFlow

    /** 动态封面是否仅在 Wi-Fi / 非计量网络下加载。 */
    val dynamicCoverWifiOnly: StateFlow<Boolean> =
        appPreferences.dynamicCoverWifiOnlyStateFlow

    /** 无动态封面时是否将静态专辑封面铺满播放页上半屏并羽化融合。 */
    val fullBleedStaticCover: StateFlow<Boolean> =
        appPreferences.playerFullBleedStaticCoverStateFlow

    /** 全局玻璃效果档位（通透 / 默认 / 高斯模糊 / 实心）。 */
    val glassEffectMode: StateFlow<com.ianmusica.android.domain.GlassEffectMode> =
        appPreferences.glassEffectModeStateFlow

    /** 抽屉玻璃实时折射档位（自动 / 实时折射 / 流畅省电）。 */
    val sheetGlassQuality: StateFlow<com.ianmusica.android.domain.SheetGlassQuality> =
        appPreferences.sheetGlassQualityStateFlow

    /** 切回前台时自动识别剪贴板中的 QQ 音乐 / IMusic 分享链接（默认开启）。 */
    val clipboardLinkAutoDetect: StateFlow<Boolean> =
        appPreferences.clipboardLinkAutoDetectStateFlow

    /** 各厂商灵动岛 / 实况通知的开关与调试选项。 */
    val vendorIslandSettings: StateFlow<com.ianmusica.android.domain.VendorIslandSettings> =
        appPreferences.vendorIslandSettingsStateFlow

    /** 独立悬浮窗桌面歌词配置。 */
    val floatingLyricsSettings: StateFlow<com.ianmusica.android.domain.FloatingLyricsSettings> =
        appPreferences.floatingLyricsSettingsStateFlow

    fun saveVendorIslandSettings(settings: com.ianmusica.android.domain.VendorIslandSettings) {
        viewModelScope.launch { appPreferences.saveVendorIslandSettings(settings) }
    }

    fun saveFloatingLyricsSettings(settings: com.ianmusica.android.domain.FloatingLyricsSettings) {
        viewModelScope.launch {
            appPreferences.saveFloatingLyricsSettings(settings)
            floatingLyricsManager.recheckPermissionAndSync()
        }
    }

    fun saveLyricSettings(settings: com.ianmusica.android.domain.LyricSettings) {
        viewModelScope.launch { appPreferences.saveLyricSettings(settings) }
    }

    fun savePlayerBackgroundStyle(style: com.ianmusica.android.domain.PlayerBackgroundStyle) {
        viewModelScope.launch {
            appPreferences.savePlayerBackgroundStyle(style)
        }
    }

    fun saveFullscreenShaderStyle(style: FullscreenShaderStyle) {
        viewModelScope.launch {
            appPreferences.saveFullscreenShaderStyle(style.key)
        }
    }

    fun saveDynamicCoverEnabled(enabled: Boolean) {
        viewModelScope.launch { appPreferences.saveDynamicCoverEnabled(enabled) }
    }

    fun saveDynamicCoverWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch { appPreferences.saveDynamicCoverWifiOnly(wifiOnly) }
    }

    fun saveFullBleedStaticCover(enabled: Boolean) {
        viewModelScope.launch { appPreferences.savePlayerFullBleedStaticCover(enabled) }
    }

    fun saveRadioMode(enabled: Boolean) {
        viewModelScope.launch { appPreferences.saveRadioMode(enabled) }
    }

    fun saveGlassEffectMode(mode: com.ianmusica.android.domain.GlassEffectMode) {
        viewModelScope.launch { appPreferences.saveGlassEffectMode(mode) }
    }

    fun saveSheetGlassQuality(quality: com.ianmusica.android.domain.SheetGlassQuality) {
        viewModelScope.launch { appPreferences.saveSheetGlassQuality(quality) }
    }

    fun saveClipboardLinkAutoDetect(enabled: Boolean) {
        viewModelScope.launch { appPreferences.saveClipboardLinkAutoDetect(enabled) }
    }

    // ---- 音效（均衡器 / 低音增强 / 声场 / 响度）----

    /** 持久化的音效设置。 */
    val audioEffects: StateFlow<com.ianmusica.android.domain.AudioEffectSettings> =
        appPreferences.audioEffectsStateFlow

    /**
     * 设备实际支持的均衡器频段（由 [com.ianmusica.android.playback.AudioEffectsController]
     * 在绑定 audio session 后填入）。空表示尚未绑定或设备不支持。
     */
    val effectBands: StateFlow<List<com.ianmusica.android.playback.AudioEffectsController.BandInfo>> =
        audioEffectsController.supportedBands

    val effectsAvailable: StateFlow<Boolean> = audioEffectsController.available

    fun updateAudioEffects(settings: com.ianmusica.android.domain.AudioEffectSettings) {
        audioEffectsController.update(settings)
    }

    private val _storageUsage = MutableStateFlow(AppStorageUsage())
    val storageUsage: StateFlow<AppStorageUsage> = _storageUsage.asStateFlow()

    val audioCacheLimitMb: StateFlow<Int> = appPreferences.audioCacheLimitMbStateFlow

    private val _isCleaningStorage = MutableStateFlow(false)
    val isCleaningStorage: StateFlow<Boolean> = _isCleaningStorage.asStateFlow()

    fun saveAudioCacheLimitMb(limitMb: Int) {
        viewModelScope.launch {
            appPreferences.saveAudioCacheLimitMb(limitMb)
            withContext(Dispatchers.IO) { mediaDownloadCache.updateMaxSizeMb(limitMb) }
            _storageUsage.value = withContext(Dispatchers.IO) { measureStorageUsage() }
        }
    }

    init {
        refreshStorageUsage()
    }

    /** 异步测量离线歌曲、音频流缓存、封面/动态视频缓存与数据库占用。 */
    fun refreshStorageUsage() {
        viewModelScope.launch {
            val usage = withContext(Dispatchers.IO) { measureStorageUsage() }
            _storageUsage.value = usage
        }
    }

    /** 缓存占用（含媒体缓存），字节。 */
    fun cacheSizeBytes(): Long = mediaDownloadCache.sizeBytes()

    /**
     * 清音频播放缓存。
     *
     * 走 [com.ianmusica.android.playback.MediaDownloadCache.clearAll]（Cache API）。
     * **不能**直接删 `cacheDir`：那会把正在使用的 SimpleCache 目录连同它的
     * SQLite 索引一起删掉，之后播放读缓存就会出错。
     */
    fun clearCache(onDone: (() -> Unit)? = null) {
        if (_isCleaningStorage.value) return
        viewModelScope.launch {
            _isCleaningStorage.value = true
            var completed = false
            try {
                withContext(Dispatchers.IO) { mediaDownloadCache.clearAll() }
                _storageUsage.value = withContext(Dispatchers.IO) { measureStorageUsage() }
                completed = true
            } finally {
                _isCleaningStorage.value = false
                if (completed) onDone?.invoke()
            }
        }
    }

    /** 清空图片磁盘/内存缓存与动态封面循环视频缓存。 */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearVisualCaches(onDone: (() -> Unit)? = null) {
        if (_isCleaningStorage.value) return
        viewModelScope.launch {
            _isCleaningStorage.value = true
            var completed = false
            try {
                withContext(Dispatchers.IO) {
                    runCatching { context.imageLoader.diskCache?.clear() }
                    runCatching { context.imageLoader.memoryCache?.clear() }
                    dynamicCoverProtocol.clearDiskCache()
                }
                _storageUsage.value = withContext(Dispatchers.IO) { measureStorageUsage() }
                completed = true
            } finally {
                _isCleaningStorage.value = false
                if (completed) onDone?.invoke()
            }
        }
    }

    /** 一键释放全部可再生缓存（音频流缓存 + 图片与动态封面缓存，保留离线下载与账号数据）。 */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearAllReclaimableCaches(onDone: (() -> Unit)? = null) {
        if (_isCleaningStorage.value) return
        viewModelScope.launch {
            _isCleaningStorage.value = true
            var completed = false
            try {
                withContext(Dispatchers.IO) {
                    mediaDownloadCache.clearAll()
                    runCatching { context.imageLoader.diskCache?.clear() }
                    runCatching { context.imageLoader.memoryCache?.clear() }
                    dynamicCoverProtocol.clearDiskCache()
                }
                _storageUsage.value = withContext(Dispatchers.IO) { measureStorageUsage() }
                completed = true
            } finally {
                _isCleaningStorage.value = false
                if (completed) onDone?.invoke()
            }
        }
    }

    private fun measureStorageUsage(): AppStorageUsage {
        val downloadPaths = songDownloadManager.downloadedPaths.value
        val downloadsDir = File(context.filesDir, "downloads")
        val downloadedBytes = dirSizeBytes(downloadsDir)
        val audioCacheBytes = mediaDownloadCache.sizeBytes()
        val imageCacheBytes = dirSizeBytes(File(context.cacheDir, "image_cache"))
        val dynamicCoverBytes = dynamicCoverProtocol.diskCacheSizeBytes()
        val dbFile = context.getDatabasePath("ianmusic_database")
        val dbBytes = listOf(dbFile, File("${dbFile.path}-wal"), File("${dbFile.path}-shm"))
            .sumOf { if (it.exists() && it.isFile) it.length() else 0L }
        return AppStorageUsage(
            downloadedBytes = downloadedBytes,
            downloadedCount = downloadPaths.size,
            audioCacheBytes = audioCacheBytes,
            imageCacheBytes = imageCacheBytes,
            dynamicCoverBytes = dynamicCoverBytes,
            databaseBytes = dbBytes,
            loaded = true,
        )
    }

    private fun dirSizeBytes(file: File?): Long {
        if (file == null || !file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSizeBytes(it) } ?: 0L
    }

    fun saveShowTranslation(enabled: Boolean) {
        viewModelScope.launch {
            appPreferences.saveShowTranslation(enabled)
        }
    }

    fun saveGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch {
            appPreferences.saveGaplessPlayback(enabled)
        }
    }

    fun saveCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch {
            appPreferences.saveCrossfadeSeconds(seconds)
        }
    }

    fun exportBackupToUri(uri: android.net.Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = localBackupManager.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("无法打开目标文件")
                }.isSuccess
            }
            onResult(ok)
        }
    }

    fun importBackupFromUri(
        uri: android.net.Uri,
        onResult: (com.ianmusica.android.data.backup.LocalBackupImportSummary?) -> Unit,
    ) {
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    }.orEmpty()
                    localBackupManager.importBackupJson(raw)
                }.getOrNull()
            }
            onResult(summary)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            appPreferences.clearSearchHistory()
        }
    }

    fun saveCookie(cookie: String) {
        viewModelScope.launch {
            appPreferences.saveCookie(cookie)
        }
    }

    fun saveThemeMode(mode: String) {
        viewModelScope.launch {
            appPreferences.saveThemeMode(mode)
        }
    }

    fun saveAudioQuality(qualityId: String) {
        viewModelScope.launch {
            appPreferences.saveAudioQuality(qualityId)
        }
    }

    fun saveDownloadQuality(qualityId: String) {
        viewModelScope.launch {
            appPreferences.saveDownloadQuality(qualityId)
        }
    }

    fun saveBgDriftSpeed(speed: Float) {
        viewModelScope.launch {
            appPreferences.saveBgDriftSpeed(speed)
        }
    }

    fun saveBgColorIntensity(intensity: Float) {
        viewModelScope.launch {
            appPreferences.saveBgColorIntensity(intensity)
        }
    }

    fun saveFloatingOrbEnabled(enabled: Boolean) {
        viewModelScope.launch {
            appPreferences.saveFloatingOrbEnabled(enabled)
        }
    }

    fun saveShowSettingsTab(show: Boolean) {
        viewModelScope.launch {
            appPreferences.saveShowSettingsTab(show)
        }
    }
}
