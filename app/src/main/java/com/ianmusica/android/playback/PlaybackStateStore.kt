package com.ianmusica.android.playback

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class PlaybackStateData(
    val playlist: List<PlaylistItem>,
    val currentIndex: Int,
    val positionMs: Long
)

@Singleton
class PlaybackStateStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @ApplicationScope private val scope: CoroutineScope
) {
    companion object {
        private val PLAYBACK_STATE = stringPreferencesKey("playback_state")
    }

    private val gson = Gson()

    val playbackStateFlow: Flow<PlaybackStateData?> = dataStore.data.map { preferences ->
        val raw = preferences[PLAYBACK_STATE] ?: ""
        if (raw.isBlank()) null
        else try {
            gson.fromJson(raw, PlaybackStateData::class.java)
        } catch (e: Exception) {
            // 兼容旧格式（||| 分段）
            val parts = raw.split("|||")
            if (parts.size >= 3) {
                val data = PlaybackStateData(
                    deserializePlaylist(parts[0]),
                    parts[1].toIntOrNull() ?: 0,
                    parts[2].toLongOrNull() ?: 0L
                )
                // 一次性迁移：读到旧格式后立即用新 JSON 写回
                scope.launch { save(data.playlist, data.currentIndex, data.positionMs) }
                data
            } else null
        }
    }

    suspend fun save(playlist: List<PlaylistItem>, currentIndex: Int, positionMs: Long) {
        dataStore.edit { preferences ->
            val data = PlaybackStateData(playlist = playlist, currentIndex = currentIndex, positionMs = positionMs)
            preferences[PLAYBACK_STATE] = gson.toJson(data)
        }
    }

    // 旧格式播放列表反序列化（;;; 分隔条目，::: 分隔字段）
    private fun deserializePlaylist(raw: String): List<PlaylistItem> {
        if (raw.isBlank()) return emptyList()
        // 兼容旧格式（;;;分隔符）
        if (raw.contains(":::") && !raw.startsWith("[")) {
            return raw.split(";;;").mapNotNull { entry ->
                val parts = entry.split(":::")
                if (parts.size >= 4) {
                    PlaylistItem(
                        songmid = parts[0],
                        title = parts[1],
                        artist = parts[2],
                        albumUrl = parts[3],
                        streamUrl = parts.getOrElse(4) { "" }
                    )
                } else null
            }
        }
        return try {
            val type = object : TypeToken<List<PlaylistItem>>() {}.type
            gson.fromJson(raw, type) ?: emptyList()
        } catch (e: Exception) {
            Log.e("PlaybackStateStore", "播放列表反序列化失败", e)
            emptyList()
        }
    }
}
