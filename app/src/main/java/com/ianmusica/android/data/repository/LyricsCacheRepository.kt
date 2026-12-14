package com.ianmusica.android.data.repository

import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.local.LyricEntity
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.network.LyricsProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌词缓存仓库：从 Room 缓存读取歌词，缓存过期或解析器升级时自动自愈刷新；缓存缺失时网络获取并写入。
 */
@Singleton
class LyricsCacheRepository internal constructor(
    private val dao: MusicDao,
    private val lyricsProtocol: LyricsProtocol,
    private val scope: CoroutineScope,
) {
    private var appPreferences: AppPreferences? = null

    @Inject
    constructor(
        dao: MusicDao,
        lyricsProtocol: LyricsProtocol,
        @ApplicationScope scope: CoroutineScope,
        appPreferences: AppPreferences,
    ) : this(dao, lyricsProtocol, scope) {
        this.appPreferences = appPreferences
    }

    companion object {
        private const val LYRICS_CACHE_TTL_MS = 7 * 24 * 60 * 60 * 1000L
        /** v2：修复引号截断正则、XML 内普通 LRC 识别与经典 LRC 回退后的一次性旧缓存迁移版本。 */
        private const val CURRENT_LYRIC_CACHE_VERSION = 2
        private val QRC_LEAK_REGEX = Regex("""\(\d+,\d+\)""")

        /**
         * 泛型 Type 必须做成常量并提前解析。
         *
         * 之前写在方法体里 `object : TypeToken<List<LyricLine>>() {}.type`：R8 full mode
         * 会剥掉匿名子类的泛型父类签名（同 PlaybackStateStore 的崩溃成因），
         * `LyricLine.chars: List<LyricChar>` 会退化成 `LinkedTreeMap`，读到带逐字
         * 歌词的缓存时直接 ClassCastException。配合 proguard-rules 里对
         * `com.ianmusica.android.domain.**` 的 keep，这里能稳定拿到真实泛型。
         */
        private val LYRICS_LIST_TYPE: java.lang.reflect.Type =
            object : TypeToken<List<LyricLine>>() {}.type
    }

    private val gson = Gson()
    private val migrationMutex = Mutex()
    @Volatile
    private var cacheMigrationChecked = false

    private suspend fun ensureCacheVersionMigrated() {
        if (cacheMigrationChecked) return
        val prefs = appPreferences ?: run {
            cacheMigrationChecked = true
            return
        }
        migrationMutex.withLock {
            if (cacheMigrationChecked) return
            runCatching {
                val stored = prefs.lyricCacheVersionFlow.first()
                if (stored < CURRENT_LYRIC_CACHE_VERSION) {
                    dao.clearAllLyrics()
                    prefs.saveLyricCacheVersion(CURRENT_LYRIC_CACHE_VERSION)
                    Log.i("LyricsCacheRepository", "歌词解析器升级至 v$CURRENT_LYRIC_CACHE_VERSION，已清理历史旧缓存")
                }
            }.onFailure {
                Log.w("LyricsCacheRepository", "歌词缓存版本检查跳过", it)
            }
            cacheMigrationChecked = true
        }
    }

    suspend fun getLyrics(songmid: String): List<LyricLine> {
        ensureCacheVersionMigrated()
        val cached = dao.getLyric(songmid)
        if (cached != null) {
            val lyrics = try {
                gson.fromJson<List<LyricLine>>(cached.lyricsJson, LYRICS_LIST_TYPE) ?: emptyList()
            } catch (e: Exception) {
                Log.e("LyricsCacheRepository", "歌词JSON解析失败", e)
                emptyList()
            }
            // 自愈旧版解析器残留的数字标（如 ((2960,370)Gary Cao)）或缺失 endTimeMs 的旧 QRC 缓存
            if (isStaleOrCorruptedCache(lyrics)) {
                val refreshed = fetchAndCacheLyrics(songmid)
                if (refreshed.isNotEmpty()) return refreshed
            }
            // 缓存过期：后台刷新
            if (cached.fetchedAt > 0 && System.currentTimeMillis() - cached.fetchedAt > LYRICS_CACHE_TTL_MS) {
                scope.launch { fetchAndCacheLyrics(songmid) }
            }
            return lyrics
        }
        return fetchAndCacheLyrics(songmid)
    }

    private fun isStaleOrCorruptedCache(lyrics: List<LyricLine>): Boolean {
        if (lyrics.isEmpty()) return false
        val hasLeakedQrcTag = lyrics.any { line ->
            QRC_LEAK_REGEX.containsMatchIn(line.text) ||
                line.chars.orEmpty().any { QRC_LEAK_REGEX.containsMatchIn(it.text) }
        }
        if (hasLeakedQrcTag) return true
        val hasQrcSyllables = lyrics.any { !it.chars.isNullOrEmpty() }
        val missingEndTime = hasQrcSyllables && lyrics.all { it.endTimeMs <= 0L }
        return missingEndTime
    }

    private suspend fun fetchAndCacheLyrics(songmid: String): List<LyricLine> {
        val fetched = lyricsProtocol.getLyrics(songmid)
        if (fetched.isNotEmpty()) {
            val json = gson.toJson(fetched)
            dao.insertLyric(LyricEntity(songmid, json, System.currentTimeMillis()))
        }
        return fetched
    }

    /** 清除所有歌词缓存（用于翻译功能修复后强制刷新）。 */
    suspend fun clearLyricsCache() {
        dao.clearAllLyrics()
    }
}
