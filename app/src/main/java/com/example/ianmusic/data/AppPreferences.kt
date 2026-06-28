package com.example.ianmusic.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.example.ianmusic.playback.PlaylistItem

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

data class PlaybackStateData(
    val playlist: List<PlaylistItem>,
    val currentIndex: Int,
    val positionMs: Long
)

@Singleton
class AppPreferences @Inject constructor(private val dataStore: DataStore<Preferences>) {
    
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        val QQ_MUSIC_COOKIE = stringPreferencesKey("qq_music_cookie")
        val METING_API_URL = stringPreferencesKey("meting_api_url")
        val PLAYBACK_STATE = stringPreferencesKey("playback_state")
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val GAPLESS_PLAYBACK = androidx.datastore.preferences.core.booleanPreferencesKey("gapless_playback")

        val SHOW_TRANSLATION = androidx.datastore.preferences.core.booleanPreferencesKey("show_translation")
        val SLEEP_TIMER_END_MS = androidx.datastore.preferences.core.longPreferencesKey("sleep_timer_end_ms")
    }

    /** 使用 JSON 序列化，避免分隔符与歌曲名/艺术家名冲突 */
    private val gson = Gson()

    val cookieFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[QQ_MUSIC_COOKIE] ?: ""
    }
    
    val cookieStateFlow: StateFlow<String> = cookieFlow.stateIn(scope, SharingStarted.Eagerly, "")

    suspend fun saveCookie(cookie: String) {
        dataStore.edit { preferences ->
            preferences[QQ_MUSIC_COOKIE] = cookie
        }
    }

    val themeModeFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[THEME_MODE] ?: "system" // "system", "dark", "light"
    }

    suspend fun saveThemeMode(mode: String) {
        dataStore.edit { preferences ->
            preferences[THEME_MODE] = mode
        }
    }

    val audioQualityFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[AUDIO_QUALITY] ?: "high"
    }
    
    val audioQualityStateFlow: StateFlow<String> = audioQualityFlow.stateIn(scope, SharingStarted.Eagerly, "high")
    
    suspend fun saveAudioQuality(quality: String) {
        dataStore.edit { preferences -> preferences[AUDIO_QUALITY] = quality }
    }





    
    val gaplessPlaybackFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[GAPLESS_PLAYBACK] ?: true
    }
    suspend fun saveGaplessPlayback(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[GAPLESS_PLAYBACK] = enabled }
    }

    val showTranslationFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[SHOW_TRANSLATION] ?: true
    }
    suspend fun saveShowTranslation(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[SHOW_TRANSLATION] = enabled }
    }

    val sleepTimerEndMsFlow: Flow<Long> = dataStore.data.map { preferences ->
        preferences[SLEEP_TIMER_END_MS] ?: 0L
    }

    suspend fun saveSleepTimerEndMs(endMs: Long) {
        dataStore.edit { preferences -> preferences[SLEEP_TIMER_END_MS] = endMs }
    }

    val metingApiUrlFlow: Flow<String> = dataStore.data.map { preferences ->
        preferences[METING_API_URL] ?: ""
    }

    suspend fun saveMetingApiUrl(url: String) {
        dataStore.edit { preferences ->
            preferences[METING_API_URL] = url
        }
    }

    val playbackStateFlow: Flow<Triple<List<PlaylistItem>, Int, Long>?> = dataStore.data.map { preferences ->
        val raw = preferences[PLAYBACK_STATE] ?: ""
        if (raw.isBlank()) null
        else try {
            val data = gson.fromJson(raw, PlaybackStateData::class.java)
            Triple(data.playlist, data.currentIndex, data.positionMs)
        } catch (e: Exception) {
            // 兼容旧格式
            val parts = raw.split("|||")
            if (parts.size >= 3) {
                Triple(deserializePlaylist(parts[0]), parts[1].toIntOrNull() ?: 0, parts[2].toLongOrNull() ?: 0L)
            } else null
        }
    }

    suspend fun savePlaybackState(playlist: List<PlaylistItem>, currentIndex: Int, positionMs: Long) {
        dataStore.edit { preferences ->
            val data = PlaybackStateData(playlist = playlist, currentIndex = currentIndex, positionMs = positionMs)
            preferences[PLAYBACK_STATE] = gson.toJson(data)
        }
    }

    // 搜索历史（使用 JSON 序列化）
    val searchHistoryFlow: Flow<List<String>> = dataStore.data.map { preferences ->
        val raw = preferences[SEARCH_HISTORY] ?: ""
        if (raw.isBlank()) emptyList()
        else if (raw.startsWith("[")) {
            try { gson.fromJson(raw, object : TypeToken<List<String>>() {}.type) ?: emptyList() }
            catch (_: Exception) { emptyList() }
        } else {
            // 兼容旧格式
            raw.split(";;;").filter { it.isNotBlank() }
        }
    }

    suspend fun addSearchHistory(query: String) {
        if (query.isBlank()) return
        dataStore.edit { preferences ->
            val raw = preferences[SEARCH_HISTORY] ?: ""
            val current = if (raw.isBlank()) emptyList()
                else if (raw.startsWith("[")) {
                    try { gson.fromJson<List<String>>(raw, object : TypeToken<List<String>>() {}.type) ?: emptyList() }
                    catch (_: Exception) { emptyList() }
                } else raw.split(";;;").filter { it.isNotBlank() }
            val updated = (listOf(query) + current.filter { it != query }).take(20)
            preferences[SEARCH_HISTORY] = gson.toJson(updated)
        }
    }

    suspend fun clearSearchHistory() {
        dataStore.edit { preferences ->
            preferences[SEARCH_HISTORY] = ""
        }
    }

    private fun serializePlaylist(items: List<PlaylistItem>): String {
        return gson.toJson(items)
    }

    private fun deserializePlaylist(raw: String): List<PlaylistItem> {
        if (raw.isBlank()) return emptyList()
        // 兼容旧格式（;;;分隔符）
        if (raw.contains(":::") && !raw.startsWith("[")) {
            return raw.split(";;;").mapNotNull { entry ->
                val parts = entry.split(":::")
                if (parts.size >= 4) {
                    PlaylistItem(songmid = parts[0], title = parts[1], artist = parts[2], albumUrl = parts[3], streamUrl = parts.getOrElse(4) { "" })
                } else null
            }
        }
        return try {
            val type = object : TypeToken<List<PlaylistItem>>() {}.type
            gson.fromJson(raw, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}
