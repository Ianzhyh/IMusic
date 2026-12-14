package com.ianmusica.android.playback

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.PlaylistItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

data class PlaybackStateData(
    val playlist: List<PlaylistItem>,
    val currentIndex: Int,
    val positionMs: Long
)

/**
 * 播放状态持久化。
 *
 * ## 为什么不用 Gson
 *
 * 之前用 `Gson().fromJson(raw, PlaybackStateData::class.java)` + `TypeToken<List<PlaylistItem>>`，
 * release 包（R8 full mode）把 `playlist` 字段的泛型签名
 * `Ljava/util/List<Lcom/ianmusica/android/domain/PlaylistItem;>;` 剥掉了，
 * Gson 只能按 `List<Object>` 解析出 `LinkedTreeMap`，随后在
 * `PlaybackStateRestorer.applyTo` 里强转 `PlaylistItem` 时抛
 * `ClassCastException: LinkedTreeMap cannot be cast to PlaylistItem`，启动即闪退。
 *
 * 这里改成手写 JSON 编解码：字段名显式写死、逐字段读取并做类型校验，
 * 完全不依赖反射与泛型签名，R8 再怎么裁都不会影响。
 *
 * ## 兼容三种历史格式
 *
 * 1. **新格式**（本版本写入）：`{"playlist":[{"songmid":..,"title":..}],"currentIndex":..,"positionMs":..}`
 * 2. **混淆格式**（上一版 release 写入 Gson 时字段已被混淆）：
 *    `{"a":[{ "a":..,"b":..}],"b":..,"c":..}` —— 必须继续可读，否则用户播放列表丢失。
 * 3. **旧分隔符格式**：`playlist|||currentIndex|||positionMs`，条目用 `;;;` / `:::` 分隔。
 */
@Singleton
class PlaybackStateStore @Inject constructor(
    @Named("playback_state") private val dataStore: DataStore<Preferences>,
    private val legacySettingsDataStore: DataStore<Preferences>?,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /** 供纯 JVM 单测使用的双参重载（不挂载旧 settings DataStore）。 */
    internal constructor(
        dataStore: DataStore<Preferences>,
        scope: CoroutineScope,
    ) : this(dataStore, null, scope)

    companion object {
        private const val TAG = "PlaybackStateStore"
        private val PLAYBACK_STATE = stringPreferencesKey("playback_state")

        // 新格式字段名
        private const val KEY_PLAYLIST = "playlist"
        private const val KEY_INDEX = "currentIndex"
        private const val KEY_POSITION = "positionMs"

        private const val ITEM_SONGMID = "songmid"
        private const val ITEM_TITLE = "title"
        private const val ITEM_ARTIST = "artist"
        private const val ITEM_ALBUM_URL = "albumUrl"
        private const val ITEM_STREAM_URL = "streamUrl"
        private const val ITEM_MEDIA_MID = "mediaMid"
        private const val ITEM_PLAY_COUNT = "playCount"
        private const val ITEM_ARTIST_ID = "artistId"
        private const val ITEM_ALBUM_NAME = "albumName"
        private const val ITEM_ALBUM_ID = "albumId"
    }

    val playbackStateFlow: Flow<PlaybackStateData?> = dataStore.data
        .catch { e ->
            Log.e(TAG, "播放状态 DataStore 读取异常，降级为空状态", e)
            emit(emptyPreferences())
        }
        .map { preferences ->
            val raw = preferences[PLAYBACK_STATE] ?: ""
            if (raw.isNotBlank()) {
                val state = decode(raw)
                // 一次性迁移：读到旧格式（分隔符 / 混淆 key）后立即用新 JSON 写回
                if (state != null && needsMigration(raw)) {
                    scope.launch {
                        runCatching { save(state.playlist, state.currentIndex, state.positionMs) }
                            .onFailure { Log.w(TAG, "播放状态迁移写回失败", it) }
                    }
                }
                return@map state
            }
            // 新库为空时尝试从历史共享 settings DataStore 一次性无感回读迁移
            val legacyRaw = legacySettingsDataStore?.data
                ?.catch { emit(emptyPreferences()) }
                ?.firstOrNull()
                ?.get(PLAYBACK_STATE)
                .orEmpty()
            if (legacyRaw.isBlank()) return@map null
            val migrated = decode(legacyRaw)
            if (migrated != null) {
                scope.launch {
                    runCatching {
                        save(migrated.playlist, migrated.currentIndex, migrated.positionMs)
                        legacySettingsDataStore?.edit { it.remove(PLAYBACK_STATE) }
                    }.onFailure { Log.w(TAG, "旧播放状态迁移至独立存储失败", it) }
                }
            }
            migrated
        }

    /** 判断持久化内容是否仍是需要迁移的旧格式。 */
    internal fun needsMigration(raw: String): Boolean {
        if (raw.isBlank()) return false
        if (!raw.startsWith("{")) return true // 分隔符格式
        // 混淆格式：根对象用 a/b/c 作 key
        return try {
            val root = JSONObject(raw)
            !root.has(KEY_PLAYLIST) && (root.has("a") || root.has("b") || root.has("c"))
        } catch (_: Exception) {
            false
        }
    }

    suspend fun save(playlist: List<PlaylistItem>, currentIndex: Int, positionMs: Long) {
        dataStore.edit { preferences ->
            preferences[PLAYBACK_STATE] = encode(playlist, currentIndex, positionMs)
        }
    }

    // ==================== 编码 ====================

    internal fun encode(
        playlist: List<PlaylistItem>,
        currentIndex: Int,
        positionMs: Long,
    ): String {
        val items = JSONArray()
        playlist.forEach { item ->
            items.put(
                JSONObject().apply {
                    put(ITEM_SONGMID, item.songmid)
                    put(ITEM_TITLE, item.title)
                    put(ITEM_ARTIST, item.artist)
                    put(ITEM_ALBUM_URL, item.albumUrl)
                    put(ITEM_STREAM_URL, item.streamUrl)
                    item.mediaMid?.let { put(ITEM_MEDIA_MID, it) }
                    put(ITEM_PLAY_COUNT, item.playCount)
                    put(ITEM_ARTIST_ID, item.artistId)
                    put(ITEM_ALBUM_NAME, item.albumName)
                    if (item.albumId.isNotEmpty()) put(ITEM_ALBUM_ID, item.albumId)
                }
            )
        }
        return JSONObject().apply {
            put(KEY_PLAYLIST, items)
            put(KEY_INDEX, currentIndex)
            put(KEY_POSITION, positionMs)
        }.toString()
    }

    // ==================== 解码 ====================

    /**
     * 容错解码：任何异常都退化为 null / 空列表，绝不让解析错误冒泡到调用方造成闪退。
     */
    internal fun decode(raw: String?): PlaybackStateData? {
        if (raw.isNullOrBlank()) return null

        if (raw.startsWith("{")) {
            decodeJson(raw)?.let { return it }
            Log.w(TAG, "播放状态 JSON 解析失败，尝试旧分隔符格式")
        }
        return decodeLegacyDelimited(raw)
    }

    private fun decodeJson(raw: String): PlaybackStateData? = try {
        val root = JSONObject(raw)
        val playlistRaw = root.optJSONArray(KEY_PLAYLIST)
            ?: root.optJSONArray("a") // 混淆格式：PlaybackStateData.playlist -> a
            ?: JSONArray()

        val playlist = ArrayList<PlaylistItem>(playlistRaw.length())
        for (i in 0 until playlistRaw.length()) {
            playlistRaw.optJSONObject(i)?.let { obj -> decodeItem(obj)?.let(playlist::add) }
        }

        val index = root.optInt(KEY_INDEX, root.optInt("b", 0)).coerceAtLeast(0)
        val position = root.optLong(KEY_POSITION, root.optLong("c", 0L)).coerceAtLeast(0L)

        PlaybackStateData(
            playlist = playlist,
            currentIndex = if (playlist.isEmpty()) 0 else index.coerceAtMost(playlist.lastIndex),
            positionMs = position,
        )
    } catch (e: Exception) {
        Log.e(TAG, "播放状态 JSON 解析异常", e)
        null
    }

    /**
     * 读取单条曲目。同时接受新字段名与混淆字段名（`songmid -> a` … `artistId -> h`）。
     * `songmid` 为空的条目视为无效并丢弃。
     */
    private fun decodeItem(obj: JSONObject): PlaylistItem? {
        val songmid = obj.stringOrNull(ITEM_SONGMID, "a") ?: return null
        return PlaylistItem(
            songmid = songmid,
            title = obj.stringOrNull(ITEM_TITLE, "b").orEmpty(),
            artist = obj.stringOrNull(ITEM_ARTIST, "c").orEmpty(),
            albumUrl = obj.stringOrNull(ITEM_ALBUM_URL, "d").orEmpty(),
            streamUrl = obj.stringOrNull(ITEM_STREAM_URL, "e").orEmpty(),
            mediaMid = obj.stringOrNull(ITEM_MEDIA_MID, "f")?.takeIf { it.isNotBlank() },
            playCount = obj.intOrNull(ITEM_PLAY_COUNT, "g") ?: 0,
            artistId = obj.stringOrNull(ITEM_ARTIST_ID, "h").orEmpty(),
            albumName = obj.stringOrNull(ITEM_ALBUM_NAME, "i").orEmpty(),
            albumId = obj.stringOrNull(ITEM_ALBUM_ID, "j").orEmpty(),
        )
    }

    private fun JSONObject.stringOrNull(primary: String, obfuscated: String): String? {
        if (has(primary) && !isNull(primary)) return optString(primary, "").takeIf { it.isNotEmpty() }
        if (has(obfuscated) && !isNull(obfuscated)) return optString(obfuscated, "").takeIf { it.isNotEmpty() }
        return null
    }

    private fun JSONObject.intOrNull(primary: String, obfuscated: String): Int? = when {
        has(primary) && !isNull(primary) -> optInt(primary, 0)
        has(obfuscated) && !isNull(obfuscated) -> optInt(obfuscated, 0)
        else -> null
    }

    /** 旧分隔符格式：`playlist|||index|||position`，条目 `;;;`、字段 `:::`。 */
    private fun decodeLegacyDelimited(raw: String): PlaybackStateData? {
        val parts = raw.split("|||")
        if (parts.size < 3) return null
        return try {
            PlaybackStateData(
                playlist = deserializeLegacyPlaylist(parts[0]),
                currentIndex = parts[1].toIntOrNull() ?: 0,
                positionMs = parts[2].toLongOrNull() ?: 0L,
            )
        } catch (e: Exception) {
            Log.e(TAG, "旧分隔符格式解析失败", e)
            null
        }
    }

    private fun deserializeLegacyPlaylist(raw: String): List<PlaylistItem> {
        if (raw.isBlank()) return emptyList()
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
}
