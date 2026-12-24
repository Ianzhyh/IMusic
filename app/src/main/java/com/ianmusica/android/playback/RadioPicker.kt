package com.ianmusica.android.playback

import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.Song
import kotlin.random.Random

/**
 * 自动电台 / 相似歌曲电台的纯函数选曲与去重引擎。
 *
 * - 支持单曲抽取（[pick]）与无缝预加载批量抽取（[pickBatch]）；
 * - 按 `songmid` 与标准化 `歌名|主歌手` 双重去重，避免同首歌的不同版本连播；
 * - 优先在上游高相关度前排候选中随机加权抽取，兼顾相似度与新鲜感；
 * - 支持本地曲目场景下的最近在线曲目种子回溯（[selectSeedTrack]）。
 */
internal object RadioPicker {

    /** 标准化歌名与主歌手键，用于过滤不同专辑/单曲版本的重复歌曲。 */
    fun normalizeTrackKey(title: String, artist: String): String {
        val cleanTitle = title.trim().lowercase().replace(Regex("\\s+"), " ")
        val primaryArtist = artist
            .substringBefore(" / ")
            .substringBefore("/")
            .substringBefore("、")
            .trim()
            .lowercase()
            .replace(Regex("\\s+"), " ")
        if (cleanTitle.isEmpty()) return ""
        return "$cleanTitle|$primaryArtist"
    }

    /**
     * 为当前队列挑选最合适的电台推荐种子：
     * 优先当前曲目（若为在线曲目），否则从当前位置向前/向后寻找最近的在线曲目。
     */
    fun selectSeedTrack(playlist: List<PlaylistItem>, currentIndex: Int): PlaylistItem? {
        if (playlist.isEmpty()) return null
        val safeIndex = currentIndex.coerceIn(0, playlist.lastIndex)
        val current = playlist[safeIndex]
        if (current.isOnlineRadioSeed()) return current

        for (offset in 1 until playlist.size) {
            val prev = playlist.getOrNull(safeIndex - offset)
            if (prev != null && prev.isOnlineRadioSeed()) return prev
            val next = playlist.getOrNull(safeIndex + offset)
            if (next != null && next.isOnlineRadioSeed()) return next
        }
        return null
    }

    private fun PlaylistItem.isOnlineRadioSeed(): Boolean =
        songmid.isNotBlank() && !com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(songmid)

    /**
     * 从 [pool] 中随机挑一首，排除当前曲 [currentSongmid] 与最近播过的 [recent]。
     *
     * @return 候选全部被排除时返回 null（调用方应停止续播而不是重播当前曲）
     */
    fun pick(
        pool: List<Song>,
        currentSongmid: String,
        recent: Collection<String>,
        random: Random = Random.Default
    ): Song? {
        if (pool.isEmpty()) return null
        val excluded = recent.toSet() + currentSongmid
        val candidates = pool.filter { it.id.isNotEmpty() && it.id !in excluded }
        if (candidates.isEmpty()) return null
        return candidates[random.nextInt(candidates.size)]
    }

    /**
     * 从有序候选池 [pool] 中批量挑选至多 [count] 首新鲜歌曲：
     * - 同时排除 [excludedSongmids] 与 [excludedTrackKeys]；
     * - 池内自动按 `id` 与标准化 `歌名|主歌手` 去重；
     * - 在保留上游相关度排序的前提下，从前 65% 高相关窗口中随机抽样，不足时向后顺延补足。
     */
    fun pickBatch(
        pool: List<Song>,
        excludedSongmids: Set<String>,
        excludedTrackKeys: Set<String> = emptySet(),
        count: Int = 3,
        random: Random = Random.Default,
    ): List<Song> {
        if (pool.isEmpty() || count <= 0) return emptyList()
        val seenIds = HashSet<String>(excludedSongmids.size + count)
        seenIds.addAll(excludedSongmids)
        val seenKeys = HashSet<String>(excludedTrackKeys.size + count)
        seenKeys.addAll(excludedTrackKeys)

        val candidates = ArrayList<Song>(pool.size)
        for (song in pool) {
            if (song.id.isBlank() || song.id in seenIds) continue
            val trackKey = normalizeTrackKey(song.title, song.artist)
            if (trackKey.isNotEmpty() && trackKey in seenKeys) continue
            seenIds.add(song.id)
            if (trackKey.isNotEmpty()) seenKeys.add(trackKey)
            candidates.add(song)
        }
        if (candidates.isEmpty()) return emptyList()
        if (candidates.size <= count) return candidates

        val highRelevanceSize = maxOf(count * 3, (candidates.size * 0.65f).toInt())
            .coerceIn(count, candidates.size)
        val preferred = candidates.subList(0, highRelevanceSize).toMutableList()
        preferred.shuffle(random)
        return preferred.take(count)
    }
}
