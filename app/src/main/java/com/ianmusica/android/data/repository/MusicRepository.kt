@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.data.repository

import javax.inject.Inject
import javax.inject.Singleton
import com.ianmusica.android.data.local.CustomPlaylistSummary
import com.ianmusica.android.data.local.IanMusicDatabase
import com.ianmusica.android.data.local.PlaylistEntity
import com.ianmusica.android.data.local.PlaylistSongCrossRef
import com.ianmusica.android.data.local.SongEntity
import com.ianmusica.android.data.local.PendingCloudOpEntity
import com.ianmusica.android.domain.LocalTrackIds
import com.ianmusica.android.domain.PendingCloudOp
import com.ianmusica.android.domain.PendingOpType
import com.ianmusica.android.domain.PlaylistItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.domain.TimedSongMid
import com.ianmusica.android.domain.UnifiedPlaylistMerger

import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.data.local.PendingLikeSyncEntity
import com.ianmusica.android.di.ApplicationScope
import androidx.room.withTransaction

/**
 * 歌单仓库：管理系统歌单（Favorites/Recent）初始化、收藏/最近播放歌曲管理、自定义歌单 CRUD。
 *
 * 歌词缓存见 [LyricsCacheRepository]，流地址缓存见 [StreamUrlCacheRepository]。
 */
@Singleton
class MusicRepository @Inject constructor(
    private val dao: MusicDao,
    private val db: IanMusicDatabase,
    @ApplicationScope private val scope: CoroutineScope
) {

    companion object {
        const val PLAYLIST_FAVORITES = "Favorites"
        const val PLAYLIST_RECENT = "Recent"
        /** 本地「最近播放」保留上限，与云端最近播放同步上限对齐（5000 首）。 */
        private const val MAX_RECENT_SONGS = 5000
        private const val SQLITE_BATCH_SIZE = 400

        /** 单条红心写回失败的最大重试次数；超过后丢弃该意图（用户可从云端同步纠正）。 */
        const val MAX_LIKE_SYNC_ATTEMPTS = 5

        /** 通用写回队列单条操作的最大重试次数。 */
        const val MAX_CLOUD_OP_ATTEMPTS = 5
    }

    private val _favoritesPlaylistId = MutableStateFlow(0L)
    private val _recentPlaylistId = MutableStateFlow(0L)
    private val systemPlaylistMutex = Mutex()

    /** 当前活跃登录账号的 UIN（空串表示未登录游客态），自动写入离线待同步队列以防跨号污染。 */
    @Volatile
    private var activeAccountUin: String = ""

    fun setActiveAccountUin(uin: String) {
        activeAccountUin = uin.trim()
    }

    init {
        scope.launch {
            try {
                ensureSystemPlaylistsInitialized()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 启动期异常时不锁死状态，后续任意读写会按需重试初始化
            }
        }
    }

    private suspend fun ensureSystemPlaylistsInitialized() {
        if (_favoritesPlaylistId.value > 0L && _recentPlaylistId.value > 0L) return
        systemPlaylistMutex.withLock {
            if (_favoritesPlaylistId.value > 0L && _recentPlaylistId.value > 0L) return
            val systemPlaylists = dao.getPlaylistsByNames(listOf(PLAYLIST_FAVORITES, PLAYLIST_RECENT))
            var fav = systemPlaylists.find { it.name == PLAYLIST_FAVORITES }
            if (fav == null) {
                val id = dao.insertPlaylist(PlaylistEntity(name = PLAYLIST_FAVORITES, isSystemPlaylist = true))
                fav = PlaylistEntity(id = id, name = PLAYLIST_FAVORITES, isSystemPlaylist = true)
            }
            _favoritesPlaylistId.value = fav.id

            var rec = systemPlaylists.find { it.name == PLAYLIST_RECENT }
            if (rec == null) {
                val id = dao.insertPlaylist(PlaylistEntity(name = PLAYLIST_RECENT, isSystemPlaylist = true))
                rec = PlaylistEntity(id = id, name = PLAYLIST_RECENT, isSystemPlaylist = true)
            }
            _recentPlaylistId.value = rec.id
        }
    }

    val favoriteSongsFlow: Flow<List<PlaylistItem>> = _favoritesPlaylistId
        .filter { it > 0L }
        .flatMapLatest { id ->
            dao.getSongsInPlaylistFlow(id).map { entities ->
                entities.map { it.toPlaylistItem() }
            }
        }
        .flowOn(Dispatchers.IO)

    val recentSongsFlow: Flow<List<PlaylistItem>> = _recentPlaylistId
        .filter { it > 0L }
        .flatMapLatest { id ->
            dao.getSongsInPlaylistFlow(id).map { entities ->
                entities.map { it.toPlaylistItem() }.reversed()
            }
        }
        .flowOn(Dispatchers.IO)

    /** 切换本地收藏状态并返回切换后是否已收藏（true=已收藏，false=已取消）。 */
    suspend fun toggleFavoriteSong(item: PlaylistItem): Boolean {
        ensureSystemPlaylistsInitialized()
        val id = _favoritesPlaylistId.value
        var nowFavorite = false

        db.withTransaction {
            dao.insertSongIfAbsent(item.toEntity())
            if (dao.isSongInPlaylist(id, item.songmid)) {
                dao.removeSongFromPlaylist(id, item.songmid)
                nowFavorite = false
            } else {
                val nextPos = dao.getMaxPositionInPlaylist(id) + 1
                dao.insertPlaylistSongCrossRef(PlaylistSongCrossRef(id, item.songmid, nextPos))
                nowFavorite = true
            }
        }
        return nowFavorite
    }

    /** 将云端「我喜欢」合并到本地收藏缓存（去重、分批事务写入，支持 1000+ 首无压力）。 */
    suspend fun mergeFavoriteSongs(items: List<PlaylistItem>) {
        if (items.isEmpty()) return
        ensureSystemPlaylistsInitialized()
        val id = _favoritesPlaylistId.value
        db.withTransaction {
            val existing = dao.getSongsInPlaylist(id).map { it.songmid }.toSet()
            val toInsert = items
                .filter { it.songmid.isNotBlank() && it.songmid !in existing }
                .distinctBy { it.songmid }
            if (toInsert.isEmpty()) return@withTransaction
            val basePos = dao.getMaxPositionInPlaylist(id) + 1
            toInsert.chunked(SQLITE_BATCH_SIZE).forEachIndexed { chunkIdx, chunk ->
                dao.insertSongsIfAbsent(chunk.map { it.toEntity() })
                val offset = basePos + chunkIdx * SQLITE_BATCH_SIZE
                dao.insertPlaylistSongCrossRefs(
                    chunk.mapIndexed { idx, item ->
                        PlaylistSongCrossRef(id, item.songmid, offset + idx)
                    }
                )
            }
        }
    }

    /**
     * 以完整云端「我喜欢」列表对齐本地在线收藏缓存：
     * - 始终保留本地歌曲（`local_*` / `local:`）；
     * - 若 [preservePendingLikes] 为 true，额外保留离线队列里待推送的「喜欢」意图；
     * - 移除已不在云端的旧在线红心（解决他端取消喜欢后本地反复复活，或切换账号后残留上一账号红心的问题）；
     * - 仅在云端分页完整拉取成功时调用，弱网半截页严禁调用本方法。
     */
    suspend fun reconcileFavoriteSongs(
        cloudItems: List<PlaylistItem>,
        preservePendingLikes: Boolean = true,
    ) {
        ensureSystemPlaylistsInitialized()
        val id = _favoritesPlaylistId.value
        val cloudClean = cloudItems.filter { it.songmid.isNotBlank() }.distinctBy { it.songmid }
        val cloudIds = cloudClean.mapTo(HashSet(cloudClean.size)) { it.songmid }
        db.withTransaction {
            val pendingLikedIds = if (preservePendingLikes) {
                dao.getAllPendingLikeSync()
                    .filter { it.liked }
                    .mapTo(HashSet()) { it.songmid }
            } else {
                emptySet()
            }
            val existingIds = dao.getSongsInPlaylist(id).map { it.songmid }.toSet()
            val toRemove = existingIds.filter { mid ->
                !LocalTrackIds.isLocalTrackId(mid) &&
                    mid !in cloudIds &&
                    mid !in pendingLikedIds
            }
            if (toRemove.isNotEmpty()) {
                toRemove.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
                    dao.removeSongsFromPlaylist(id, chunk)
                }
            }
            val toInsert = cloudClean.filter { it.songmid !in existingIds }
            if (toInsert.isNotEmpty()) {
                val basePos = dao.getMaxPositionInPlaylist(id) + 1
                toInsert.chunked(SQLITE_BATCH_SIZE).forEachIndexed { chunkIdx, chunk ->
                    dao.insertSongsIfAbsent(chunk.map { it.toEntity() })
                    val offset = basePos + chunkIdx * SQLITE_BATCH_SIZE
                    dao.insertPlaylistSongCrossRefs(
                        chunk.mapIndexed { idx, item ->
                            PlaylistSongCrossRef(id, item.songmid, offset + idx)
                        }
                    )
                }
            }
        }
    }

    /**
     * 将云端最近播放合并到本地历史缓存（按真实最新播放时间降序合并，确保云端与本地始终以最新数据为准）。
     *
     * @param items 云端最近播放（最新在前）
     * @param timestampsMs 可选的云端真实播放时间戳（毫秒，key=songmid），用于与本地 `addedAt` 精确比新
     */
    suspend fun mergeRecentSongs(
        items: List<PlaylistItem>,
        timestampsMs: Map<String, Long> = emptyMap(),
    ) {
        if (items.isEmpty()) return
        ensureSystemPlaylistsInitialized()
        val id = _recentPlaylistId.value
        db.withTransaction {
            val cloudClean = items.filter { it.songmid.isNotBlank() }.distinctBy { it.songmid }
            if (cloudClean.isEmpty()) return@withTransaction
            cloudClean.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
                dao.insertSongsIfAbsent(
                    chunk.map { item ->
                        val ts = timestampsMs[item.songmid]?.takeIf { it > 0L } ?: 0L
                        item.toEntity(addedAt = ts)
                    },
                )
            }
            if (timestampsMs.isNotEmpty()) {
                for ((mid, ts) in timestampsMs) {
                    if (mid.isNotBlank() && ts > 0L) {
                        dao.updateSongTimestampAtLeast(mid, ts)
                    }
                }
            }

            // 本地已有历史按「最新在前」展开，携带本地真实时间戳与云端最新时间合并排序
            val localNewestFirst = dao.getSongsInPlaylist(id).reversed()
            val cloudTimed = cloudClean.map { item ->
                TimedSongMid(
                    songmid = item.songmid,
                    timestampMs = timestampsMs[item.songmid] ?: 0L,
                )
            }
            val localTimed = localNewestFirst.map { entity ->
                TimedSongMid(
                    songmid = entity.songmid,
                    timestampMs = entity.addedAt,
                )
            }
            val mergedNewestFirst = UnifiedPlaylistMerger.mergeRecentByNewestTimestamp(
                cloudEntries = cloudTimed,
                localEntries = localTimed,
                maxCount = MAX_RECENT_SONGS,
            )

            dao.clearPlaylist(id)
            val oldestFirst = mergedNewestFirst.reversed()
            oldestFirst.chunked(SQLITE_BATCH_SIZE).forEachIndexed { chunkIdx, chunk ->
                val offset = chunkIdx * SQLITE_BATCH_SIZE
                dao.insertPlaylistSongCrossRefs(
                    chunk.mapIndexed { idx, mid ->
                        PlaylistSongCrossRef(id, mid, position = offset + idx)
                    }
                )
            }
        }
    }

    /**
     * O(1) 记录最近播放：单条索引 UPSERT 把目标曲目置顶到 `MAX(position) + 1`，
     * 仅在总数超上限 [MAX_RECENT_SONGS] 时裁剪尾部，彻底消除每次切歌重写 5000 行的 SQLite 写放大。
     */
    suspend fun addRecentSong(item: PlaylistItem) {
        if (item.songmid.isBlank()) return
        ensureSystemPlaylistsInitialized()
        val id = _recentPlaylistId.value
        val now = System.currentTimeMillis()

        db.withTransaction {
            dao.insertSongIfAbsent(item.toEntity(addedAt = now))
            dao.updateSongTimestampAtLeast(item.songmid, now)
            val nextPos = dao.getMaxPositionInPlaylist(id) + 1
            if (nextPos > 1_000_000_000) {
                // 极端长期运行防 Int 溢出：顺手重排紧凑索引
                val existing = dao.getSongsInPlaylist(id)
                    .map { it.songmid }
                    .filter { it != item.songmid } + item.songmid
                val trimmed = if (existing.size > MAX_RECENT_SONGS) existing.takeLast(MAX_RECENT_SONGS) else existing
                dao.clearPlaylist(id)
                trimmed.chunked(SQLITE_BATCH_SIZE).forEachIndexed { chunkIdx, chunk ->
                    val offset = chunkIdx * SQLITE_BATCH_SIZE
                    dao.insertPlaylistSongCrossRefs(
                        chunk.mapIndexed { idx, mid ->
                            PlaylistSongCrossRef(id, mid, position = offset + idx)
                        }
                    )
                }
            } else {
                dao.insertPlaylistSongCrossRef(PlaylistSongCrossRef(id, item.songmid, position = nextPos))
                if (dao.getPlaylistSongCount(id) > MAX_RECENT_SONGS) {
                    dao.trimPlaylistToLatest(id, MAX_RECENT_SONGS)
                }
            }
        }
    }

    // Custom Playlists
    val customPlaylistsFlow: Flow<List<PlaylistEntity>> = dao.getCustomPlaylistsFlow()
        .flowOn(Dispatchers.IO)
    val customPlaylistsWithCoverFlow: Flow<List<PlaylistCard>> = dao.getCustomPlaylistsSummaryFlow()
        .map { rows -> rows.map { it.toDomain() } }
        .flowOn(Dispatchers.IO)

    suspend fun createCustomPlaylist(name: String): Long {
        return dao.insertPlaylist(PlaylistEntity(name = name, isSystemPlaylist = false))
    }

    /** 把本地歌单与云端自建歌单绑定，绑定后本地增删歌才能同步写回云端。 */
    suspend fun bindPlaylistToCloud(playlistId: Long, dirId: Int, dissId: String) {
        if (playlistId <= 0L || dirId <= 0) return
        dao.bindPlaylistToCloud(playlistId, dirId, dissId)
    }

    /** 切换账号时解除旧账号的云端歌单绑定，避免新账号把操作写到旧账号的 dirId。 */
    suspend fun clearAllCloudPlaylistBindings() {
        dao.clearAllCloudPlaylistBindings()
    }

    suspend fun getPlaylistEntity(id: Long): PlaylistEntity? = dao.getPlaylist(id)

    suspend fun deleteCustomPlaylist(id: Long) {
        db.withTransaction {
            dao.clearPlaylist(id)
            dao.deletePlaylist(id)
        }
    }

    suspend fun addSongToPlaylist(playlistId: Long, item: PlaylistItem) {
        if (item.songmid.isBlank()) return
        db.withTransaction {
            dao.insertSongIfAbsent(item.toEntity())
            val nextPos = dao.getMaxPositionInPlaylist(playlistId) + 1
            dao.insertPlaylistSongCrossRef(PlaylistSongCrossRef(playlistId, item.songmid, nextPos))
        }
    }

    suspend fun addSongsToPlaylist(playlistId: Long, items: List<PlaylistItem>) {
        val clean = items.filter { it.songmid.isNotBlank() }.distinctBy { it.songmid }
        if (clean.isEmpty()) return
        db.withTransaction {
            val basePos = dao.getMaxPositionInPlaylist(playlistId) + 1
            clean.chunked(SQLITE_BATCH_SIZE).forEachIndexed { chunkIdx, chunk ->
                dao.insertSongsIfAbsent(chunk.map { it.toEntity() })
                val offset = basePos + chunkIdx * SQLITE_BATCH_SIZE
                dao.insertPlaylistSongCrossRefs(
                    chunk.mapIndexed { idx, item ->
                        PlaylistSongCrossRef(playlistId, item.songmid, offset + idx)
                    }
                )
            }
        }
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, songmid: String) {
        dao.removeSongFromPlaylist(playlistId, songmid)
    }

    /** 持久化本地歌单拖拽后的曲目顺序（直接更新 `PlaylistSongCrossRef.position`，零 Schema 迁移）。 */
    suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongmids: List<String>) {
        if (playlistId <= 0L || orderedSongmids.isEmpty()) return
        val clean = orderedSongmids.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return
        db.withTransaction {
            clean.chunked(SQLITE_BATCH_SIZE).forEachIndexed { chunkIdx, chunk ->
                val offset = chunkIdx * SQLITE_BATCH_SIZE
                dao.insertPlaylistSongCrossRefs(
                    chunk.mapIndexed { idx, mid ->
                        PlaylistSongCrossRef(playlistId, mid, position = offset + idx)
                    },
                )
            }
        }
    }

    /**
     * 批量从歌单移除（分批事务，支持 >999 首不触碰 SQLite 变量上限）。
     *
     * @return 实际移除的条数
     */
    suspend fun removeSongsFromPlaylist(playlistId: Long, songmids: List<String>): Int {
        if (songmids.isEmpty()) return 0
        val distinct = songmids.filter { it.isNotBlank() }.distinct()
        if (distinct.isEmpty()) return 0
        db.withTransaction {
            distinct.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
                dao.removeSongsFromPlaylist(playlistId, chunk)
            }
        }
        return distinct.size
    }

    /**
     * 批量取消收藏（对齐桌面端 `removeFavorites`）。
     *
     * @return 实际处理的条数
     */
    suspend fun removeFavorites(songmids: List<String>): Int {
        ensureSystemPlaylistsInitialized()
        return removeSongsFromPlaylist(_favoritesPlaylistId.value, songmids)
    }

    /** 批量从「最近播放」移除。 */
    suspend fun removeRecentSongs(songmids: List<String>): Int {
        ensureSystemPlaylistsInitialized()
        return removeSongsFromPlaylist(_recentPlaylistId.value, songmids)
    }

    /** 实时本地曲目播放计数表（songmid -> playCount），供首页「常听」与云端计数取较大值实时合并。 */
    val playCountsFlow: Flow<Map<String, Int>> = dao.getPlayCountsFlow()
        .map { rows -> rows.associate { it.songmid to it.playCount } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    /** 批量将云端常听排行曲目落盘至少达到云端播放次数（不存在则插入，已存在仅向上抬升，绝不覆盖本地更高计数）。 */
    suspend fun seedCloudPlayCounts(entries: List<Pair<com.ianmusica.android.domain.Song, Int>>) {
        val valid = entries.filter { it.first.id.isNotBlank() && it.second > 0 }
        if (valid.isEmpty()) return
        ensureSystemPlaylistsInitialized()
        db.withTransaction {
            valid.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
                dao.insertSongsIfAbsent(
                    chunk.map { (song, _) ->
                        SongEntity(
                            songmid = song.id,
                            title = song.title,
                            artist = song.artist,
                            albumUrl = song.albumUrl,
                            playCount = 0,
                        )
                    },
                )
                for ((song, count) in chunk) {
                    dao.updatePlayCountAtLeast(song.id, count)
                }
            }
        }
    }

    /** 批量合并云端播放量至本地歌曲表（仅当云端次数更大时提升，不覆盖更高本地播放量）。 */
    suspend fun mergePlayCounts(counts: Map<String, Int>) {
        if (counts.isEmpty()) return
        ensureSystemPlaylistsInitialized()
        val positiveEntries = counts.entries.filter { it.key.isNotBlank() && it.value > 0 }
        if (positiveEntries.isEmpty()) return
        db.withTransaction {
            positiveEntries.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
                for ((songmid, count) in chunk) {
                    dao.updatePlayCountAtLeast(songmid, count)
                }
            }
        }
    }

    fun getSongsInPlaylistFlow(playlistId: Long): Flow<List<PlaylistItem>> {
        return dao.getSongsInPlaylistFlow(playlistId).map { entities ->
            entities.map { it.toPlaylistItem() }
        }.flowOn(Dispatchers.IO)
    }

    private fun SongEntity.toPlaylistItem() = PlaylistItem(
        songmid = songmid,
        title = title,
        artist = artist,
        albumUrl = albumUrl,
        playCount = playCount
    )

    private fun PlaylistItem.toEntity(addedAt: Long = System.currentTimeMillis()) = SongEntity(
        songmid = songmid,
        title = title,
        artist = artist,
        albumUrl = albumUrl,
        addedAt = addedAt,
    )

    suspend fun incrementPlayCount(songmid: String) {
        dao.incrementPlayCount(songmid)
    }

    // ---- 待同步红心队列（云端写回失败时落盘，登录/联网后自动补推） ----

    /** 记录一条待写回云端「我喜欢」的意图；同一首歌以最后一次点击为准。 */
    suspend fun enqueuePendingLikeSync(songmid: String, liked: Boolean) {
        if (songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) return
        dao.upsertPendingLikeSync(
            PendingLikeSyncEntity(
                songmid = songmid,
                liked = liked,
                attempts = 0,
                updatedAt = System.currentTimeMillis(),
                accountUin = activeAccountUin,
            )
        )
    }

    /** 取一批待推送条目（按入队顺序，超过 [maxAttempts] 次的已被视为放弃）。 */
    suspend fun takePendingLikeSync(maxAttempts: Int = MAX_LIKE_SYNC_ATTEMPTS, limit: Int = 40): List<PendingLikeSyncEntity> =
        dao.getPendingLikeSync(maxAttempts, limit)

    suspend fun pendingLikeSyncCount(): Int = dao.countPendingLikeSync()

    suspend fun removePendingLikeSync(songmid: String) = dao.deletePendingLikeSync(songmid)

    /** 推送失败的条目累加重试次数；超过上限的条目会被清出队列，防止永久堵死后续推送。 */
    suspend fun bumpPendingLikeSyncAttempt(songmid: String) {
        dao.bumpPendingLikeSyncAttempt(songmid)
        dao.deleteExhaustedPendingLikeSync(MAX_LIKE_SYNC_ATTEMPTS)
    }

    suspend fun clearPendingLikeSync() = dao.clearPendingLikeSync()

    suspend fun pendingLikeSyncSnapshot(): List<PendingLikeSyncEntity> = dao.getAllPendingLikeSync()

    // ---- 通用离线写回队列（v12：歌单增删 / 收藏专辑·歌单 / 关注歌手 / 不喜欢） ----

    /**
     * 记录一条待写回的云端操作。
     *
     * 同类型同目标会**覆盖**（主键 REPLACE）：用户「加了又删」「收藏又取消」
     * 只保留最后一次意图，否则重放顺序一变就会把最终状态写反。
     */
    suspend fun enqueuePendingCloudOp(
        type: PendingOpType,
        targetId: String,
        enabled: Boolean,
        payload: String = "",
    ) {
        if (targetId.isBlank() || LocalTrackIds.isLocalTrackId(targetId)) return
        val opKey = PendingCloudOp.buildOpKey(type, targetId, payload)
        dao.upsertPendingCloudOp(
            PendingCloudOpEntity(
                opKey = opKey,
                type = type.name,
                targetId = targetId,
                enabled = enabled,
                payload = payload,
                attempts = 0,
                updatedAt = System.currentTimeMillis(),
                accountUin = activeAccountUin,
            )
        )
    }

    /** 在线写回成功后清理可能遗留的相反意图离线条目，防止后续补推把最新状态写反。 */
    suspend fun removePendingCloudOpFor(
        type: PendingOpType,
        targetId: String,
        payload: String = "",
    ) {
        if (targetId.isBlank()) return
        dao.deletePendingCloudOp(PendingCloudOp.buildOpKey(type, targetId, payload))
    }

    /** 取一批待派发条目（按入队顺序，已超限的被跳过）。 */
    suspend fun takePendingCloudOps(
        maxAttempts: Int = MAX_CLOUD_OP_ATTEMPTS,
        limit: Int = 40,
    ): List<PendingCloudOpEntity> = dao.getPendingCloudOps(maxAttempts, limit)

    suspend fun pendingCloudOpCount(): Int = dao.countPendingCloudOps()

    suspend fun removePendingCloudOp(opKey: String) = dao.deletePendingCloudOp(opKey)

    /** 失败累加；超限条目清出，避免一条坏数据永久堵死队列。 */
    suspend fun bumpPendingCloudOpAttempt(opKey: String) {
        dao.bumpPendingCloudOpAttempt(opKey)
        dao.deleteExhaustedPendingCloudOps(MAX_CLOUD_OP_ATTEMPTS)
    }

    suspend fun clearPendingCloudOps() = dao.clearPendingCloudOps()

    suspend fun pendingCloudOpSnapshot(): List<PendingCloudOpEntity> = dao.getAllPendingCloudOps()

    /** 换账号时清空通用队列（把 A 的操作写进 B 是灾难）。 */
    suspend fun clearPendingCloudOpsOnAccountSwitch() = dao.clearPendingCloudOps()

    private fun CustomPlaylistSummary.toDomain() = PlaylistCard(
        id = id,
        name = name,
        coverUrl = coverUrl ?: "",
        songCount = songCount,
        cloudDirId = cloudDirId,
        cloudDissId = cloudDissId,
    )
}
