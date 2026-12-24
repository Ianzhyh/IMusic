package com.ianmusica.android.data.backup

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.domain.AudioEffectSettings
import com.ianmusica.android.domain.FloatingLyricsSettings
import com.ianmusica.android.domain.HomeLayout
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.parseAudioEffectSettings
import com.ianmusica.android.domain.parseHomeLayout
import com.ianmusica.android.domain.toJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class BackupTrackRecord(
    val songmid: String,
    val title: String,
    val artist: String,
    val albumUrl: String = "",
    val mediaMid: String = "",
)

data class BackupPlaylistRecord(
    val name: String,
    val tracks: List<BackupTrackRecord> = emptyList(),
)

data class LocalBackupSnapshot(
    val version: Int = CURRENT_VERSION,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val playlists: List<BackupPlaylistRecord> = emptyList(),
    val favorites: List<BackupTrackRecord> = emptyList(),
    val homeLayoutJson: String = "",
    val themeMode: String = "",
    val crossfadeSeconds: Int = 0,
    val fullBleedStaticCover: Boolean = false,
    val audioEffects: AudioEffectSettings? = null,
    val lyricSettings: LyricSettings? = null,
    val floatingLyrics: FloatingLyricsSettings? = null,
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

data class LocalBackupImportSummary(
    val playlistsRestored: Int,
    val tracksRestored: Int,
    val favoritesRestored: Int,
    val preferencesRestored: Boolean,
)

/** 纯函数编码：将快照序列化为稳定可读的 JSON 字符串（无 Android 依赖，供 JVM 单元测试验证）。 */
internal fun encodeLocalBackupJson(snapshot: LocalBackupSnapshot): String {
    val root = JSONObject()
    root.put("app", "IMusic")
    root.put("version", snapshot.version)
    root.put("exportedAtMs", snapshot.exportedAtMs)

    val playlistsArr = JSONArray()
    snapshot.playlists.forEach { pl ->
        val plObj = JSONObject()
        plObj.put("name", pl.name)
        val tracksArr = JSONArray()
        pl.tracks.forEach { t -> tracksArr.put(encodeTrack(t)) }
        plObj.put("tracks", tracksArr)
        playlistsArr.put(plObj)
    }
    root.put("playlists", playlistsArr)

    val favArr = JSONArray()
    snapshot.favorites.forEach { favArr.put(encodeTrack(it)) }
    root.put("favorites", favArr)

    val prefsObj = JSONObject()
    if (snapshot.homeLayoutJson.isNotBlank()) prefsObj.put("homeLayoutJson", snapshot.homeLayoutJson)
    if (snapshot.themeMode.isNotBlank()) prefsObj.put("themeMode", snapshot.themeMode)
    prefsObj.put("crossfadeSeconds", snapshot.crossfadeSeconds.coerceIn(0, AppPreferences.MAX_CROSSFADE_SECONDS))
    prefsObj.put("fullBleedStaticCover", snapshot.fullBleedStaticCover)
    snapshot.audioEffects?.let { prefsObj.put("audioEffectsJson", it.toJson()) }
    snapshot.lyricSettings?.let { prefsObj.put("lyricSettingsJson", it.toJson()) }
    snapshot.floatingLyrics?.let { prefsObj.put("floatingLyricsJson", it.toJson()) }
    root.put("preferences", prefsObj)
    return root.toString(2)
}

/** 纯函数解码：容错解析单文件备份 JSON；格式损坏或版本不兼容时返回 null。 */
internal fun decodeLocalBackupJson(rawJson: String): LocalBackupSnapshot? {
    if (rawJson.isBlank()) return null
    val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
    val version = root.optInt("version", 0)
    if (version <= 0 || version > LocalBackupSnapshot.CURRENT_VERSION) return null

    val playlists = mutableListOf<BackupPlaylistRecord>()
    val plArr = root.optJSONArray("playlists")
    if (plArr != null) {
        for (i in 0 until plArr.length()) {
            val obj = plArr.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val tracks = decodeTracks(obj.optJSONArray("tracks"))
            playlists += BackupPlaylistRecord(name = name, tracks = tracks)
        }
    }

    val favorites = decodeTracks(root.optJSONArray("favorites"))
    val prefsObj = root.optJSONObject("preferences")
    val homeLayoutJson = prefsObj?.optString("homeLayoutJson", "").orEmpty()
    val themeMode = prefsObj?.optString("themeMode", "").orEmpty()
    val crossfadeSeconds = prefsObj?.optInt("crossfadeSeconds", 0)?.coerceIn(0, AppPreferences.MAX_CROSSFADE_SECONDS) ?: 0
    val fullBleedStaticCover = prefsObj?.optBoolean("fullBleedStaticCover", false) ?: false
    val audioEffects = prefsObj?.optString("audioEffectsJson", "")
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { parseAudioEffectSettings(it) }.getOrNull() }
    val lyricSettings = prefsObj?.optString("lyricSettingsJson", "")
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { LyricSettings.parse(it) }.getOrNull() }
    val floatingLyrics = prefsObj?.optString("floatingLyricsJson", "")
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { FloatingLyricsSettings.parse(it) }.getOrNull() }

    return LocalBackupSnapshot(
        version = version,
        exportedAtMs = root.optLong("exportedAtMs", 0L),
        playlists = playlists,
        favorites = favorites,
        homeLayoutJson = homeLayoutJson,
        themeMode = themeMode,
        crossfadeSeconds = crossfadeSeconds,
        fullBleedStaticCover = fullBleedStaticCover,
        audioEffects = audioEffects,
        lyricSettings = lyricSettings,
        floatingLyrics = floatingLyrics,
    )
}

private fun encodeTrack(t: BackupTrackRecord): JSONObject = JSONObject().apply {
    put("songmid", t.songmid)
    put("title", t.title)
    put("artist", t.artist)
    if (t.albumUrl.isNotBlank()) put("albumUrl", t.albumUrl)
    if (t.mediaMid.isNotBlank()) put("mediaMid", t.mediaMid)
}

private fun decodeTracks(arr: JSONArray?): List<BackupTrackRecord> {
    if (arr == null || arr.length() == 0) return emptyList()
    val out = ArrayList<BackupTrackRecord>(arr.length())
    val seen = HashSet<String>(arr.length())
    for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val mid = obj.optString("songmid", "").trim()
        val title = obj.optString("title", "").trim()
        if (mid.isEmpty() || title.isEmpty() || !seen.add(mid)) continue
        out += BackupTrackRecord(
            songmid = mid,
            title = title,
            artist = obj.optString("artist", "").trim(),
            albumUrl = obj.optString("albumUrl", "").trim(),
            mediaMid = obj.optString("mediaMid", "").trim(),
        )
    }
    return out
}

/**
 * 本地歌单与个性化设置 JSON 一键备份 / 恢复管理器（通过系统 SAF 文件选择器，零存储权限申请）。
 */
@Singleton
class LocalBackupManager @Inject constructor(
    private val musicRepository: MusicRepository,
    private val appPreferences: AppPreferences,
) {
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val customPlaylists = musicRepository.customPlaylistsFlow.first()
        val playlistRecords = customPlaylists.map { entity ->
            val items = musicRepository.getSongsInPlaylistFlow(entity.id).first()
            BackupPlaylistRecord(
                name = entity.name,
                tracks = items.map { it.toBackupTrack() },
            )
        }
        val favItems = musicRepository.favoriteSongsFlow.first().map { it.toBackupTrack() }
        val homeLayout = appPreferences.homeLayoutFlow.first()
        val snapshot = LocalBackupSnapshot(
            version = LocalBackupSnapshot.CURRENT_VERSION,
            exportedAtMs = System.currentTimeMillis(),
            playlists = playlistRecords,
            favorites = favItems,
            homeLayoutJson = homeLayout.toJson(),
            themeMode = appPreferences.themeModeFlow.first(),
            crossfadeSeconds = appPreferences.crossfadeSecondsStateFlow.value,
            fullBleedStaticCover = appPreferences.playerFullBleedStaticCoverFlow.first(),
            audioEffects = appPreferences.audioEffectsFlow.first(),
            lyricSettings = appPreferences.lyricSettingsFlow.first(),
            floatingLyrics = appPreferences.floatingLyricsSettingsFlow.first(),
        )
        encodeLocalBackupJson(snapshot)
    }

    suspend fun importBackupJson(rawJson: String): LocalBackupImportSummary? = withContext(Dispatchers.IO) {
        val snapshot = decodeLocalBackupJson(rawJson) ?: return@withContext null
        var playlistsRestored = 0
        var tracksRestored = 0

        val existingByName = musicRepository.customPlaylistsFlow.first().associateBy { it.name }
        snapshot.playlists.forEach { pl ->
            val targetId = existingByName[pl.name]?.id ?: musicRepository.createCustomPlaylist(pl.name)
            if (targetId > 0L) {
                playlistsRestored++
                if (pl.tracks.isNotEmpty()) {
                    val items = pl.tracks.map { it.toPlaylistItem() }
                    musicRepository.addSongsToPlaylist(targetId, items)
                    musicRepository.reorderPlaylistSongs(targetId, items.map { it.songmid })
                    tracksRestored += items.size
                }
            }
        }

        if (snapshot.favorites.isNotEmpty()) {
            musicRepository.mergeFavoriteSongs(snapshot.favorites.map { it.toPlaylistItem() })
        }

        var prefsRestored = false
        if (snapshot.homeLayoutJson.isNotBlank()) {
            val decodedLayout: HomeLayout = parseHomeLayout(snapshot.homeLayoutJson)
            appPreferences.saveHomeLayout(decodedLayout)
            prefsRestored = true
        }
        if (snapshot.themeMode in setOf("system", "light", "dark")) {
            appPreferences.saveThemeMode(snapshot.themeMode)
            prefsRestored = true
        }
        appPreferences.saveCrossfadeSeconds(snapshot.crossfadeSeconds)
        appPreferences.savePlayerFullBleedStaticCover(snapshot.fullBleedStaticCover)
        snapshot.audioEffects?.let {
            appPreferences.saveAudioEffects(it)
            prefsRestored = true
        }
        snapshot.lyricSettings?.let {
            appPreferences.saveLyricSettings(it)
            prefsRestored = true
        }
        snapshot.floatingLyrics?.let {
            appPreferences.saveFloatingLyricsSettings(it)
            prefsRestored = true
        }

        LocalBackupImportSummary(
            playlistsRestored = playlistsRestored,
            tracksRestored = tracksRestored,
            favoritesRestored = snapshot.favorites.size,
            preferencesRestored = prefsRestored,
        )
    }

    private fun PlaylistItem.toBackupTrack() = BackupTrackRecord(
        songmid = songmid,
        title = title,
        artist = artist,
        albumUrl = albumUrl,
        mediaMid = mediaMid.orEmpty(),
    )

    private fun BackupTrackRecord.toPlaylistItem() = PlaylistItem(
        songmid = songmid,
        title = title,
        artist = artist,
        albumUrl = albumUrl,
        mediaMid = mediaMid.ifBlank { songmid },
    )
}
