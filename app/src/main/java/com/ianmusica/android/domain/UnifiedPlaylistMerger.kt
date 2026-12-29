package com.ianmusica.android.domain

/**
 * 统一歌单视图快照：
 * - 已登录态：以云端自建/收藏歌单为主视图，仅保留尚未同步到云端的纯本地歌单（按 dirId / dissId / 规范化名称去重），
 *   消除登录前后本地与云端重复出现两份同名歌单的问题；
 * - 未登录 / 退出登录态：无缝回退到纯本地自建歌单。
 */
data class UnifiedPlaylistsSnapshot(
    val createdCloud: List<CloudPlaylist> = emptyList(),
    val collectedCloud: List<CloudPlaylist> = emptyList(),
    val unmergedLocal: List<PlaylistCard> = emptyList(),
) {
    val totalCount: Int
        get() = createdCloud.size + collectedCloud.size + unmergedLocal.size
}

/**
 * 最近播放带时间戳条目的纯合并算法（最新时间优先去重）：
 * 登录同步时将云端最近播放与本地最近播放按真实最新播放时间降序合并，保留最新数据。
 */
data class TimedSongMid(
    val songmid: String,
    val timestampMs: Long,
)

object UnifiedPlaylistMerger {

    internal fun normalizePlaylistName(raw: String): String =
        raw.trim().lowercase()

    /**
     * 按登录态产出资料库、侧边栏与加歌弹窗共用的统一歌单集合。
     */
    fun resolveVisiblePlaylists(
        isLoggedIn: Boolean,
        localPlaylists: List<PlaylistCard>,
        cloudCreated: List<CloudPlaylist>,
        cloudCollected: List<CloudPlaylist>,
    ): UnifiedPlaylistsSnapshot {
        if (!isLoggedIn) {
            return UnifiedPlaylistsSnapshot(
                createdCloud = emptyList(),
                collectedCloud = emptyList(),
                unmergedLocal = localPlaylists,
            )
        }
        val matchedDirIds = cloudCreated.mapNotNull { it.dirId.takeIf { id -> id > 0 } }.toHashSet()
        val matchedDissIds = buildSet {
            cloudCreated.forEach { if (it.dissId.isNotBlank()) add(it.dissId) }
            cloudCollected.forEach { if (it.dissId.isNotBlank()) add(it.dissId) }
        }
        val matchedNames = buildSet {
            cloudCreated.forEach { add(normalizePlaylistName(it.title)) }
            cloudCollected.forEach { add(normalizePlaylistName(it.title)) }
        }

        val unmergedLocal = localPlaylists.filterNot { local ->
            (local.cloudDirId > 0 && local.cloudDirId in matchedDirIds) ||
                (local.cloudDissId.isNotBlank() && local.cloudDissId in matchedDissIds) ||
                normalizePlaylistName(local.name) in matchedNames
        }

        return UnifiedPlaylistsSnapshot(
            createdCloud = cloudCreated,
            collectedCloud = cloudCollected,
            unmergedLocal = unmergedLocal,
        )
    }

    /**
     * 将云端与本地最近播放按「最新时间优先」合并去重，返回「最新在前」的 songmid 列表。
     * - 同一首曲目取云端与本地时间戳的较大值；
     * - 无有效时间戳（<= 0）的条目保持原相对顺序排在有时间戳条目之后（云端优先于本地）。
     */
    fun mergeRecentByNewestTimestamp(
        cloudEntries: List<TimedSongMid>,
        localEntries: List<TimedSongMid>,
        maxCount: Int,
    ): List<String> {
        if (maxCount <= 0) return emptyList()
        data class MergedEntry(
            val songmid: String,
            val timestampMs: Long,
            val tieBreakOrder: Int,
        )

        val map = LinkedHashMap<String, MergedEntry>(cloudEntries.size + localEntries.size)
        var order = 0
        fun ingest(entries: List<TimedSongMid>) {
            for (entry in entries) {
                val mid = entry.songmid
                if (mid.isBlank()) continue
                val safeTs = entry.timestampMs.coerceAtLeast(0L)
                val existing = map[mid]
                if (existing == null) {
                    map[mid] = MergedEntry(mid, safeTs, order++)
                } else if (safeTs > existing.timestampMs) {
                    map[mid] = existing.copy(timestampMs = safeTs)
                }
            }
        }
        ingest(cloudEntries)
        ingest(localEntries)

        val hasAnyTimestamp = map.values.any { it.timestampMs > 0L }
        if (!hasAnyTimestamp) {
            // LinkedHashMap 迭代顺序已严格等于 tieBreakOrder，直接 O(min(N, maxCount)) 取前 maxCount，零排序
            val out = ArrayList<String>(minOf(map.size, maxCount))
            for (entry in map.values) {
                if (out.size >= maxCount) break
                out.add(entry.songmid)
            }
            return out
        }
        val entryOrder = compareByDescending<MergedEntry> { it.timestampMs }
            .thenBy { it.tieBreakOrder }
        if (map.size <= maxCount) {
            return map.values.sortedWith(entryOrder).map { it.songmid }
        }
        // 大集合截断使用 O(N log K) 有界优先队列，避免全量 O(N log N) 排序
        val worstFirst = entryOrder.reversed()
        val heap = java.util.PriorityQueue<MergedEntry>(maxCount + 1, worstFirst)
        for (entry in map.values) {
            if (heap.size < maxCount) {
                heap.offer(entry)
            } else if (entryOrder.compare(entry, heap.peek()!!) < 0) {
                heap.poll()
                heap.offer(entry)
            }
        }
        val top = ArrayList<MergedEntry>(heap.size)
        while (heap.isNotEmpty()) top.add(heap.poll())
        top.sortWith(entryOrder)
        return top.map { it.songmid }
    }
}
