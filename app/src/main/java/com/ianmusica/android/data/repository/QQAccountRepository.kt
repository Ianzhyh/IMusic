package com.ianmusica.android.data.repository

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.CloudAlbum
import com.ianmusica.android.domain.CloudArtist
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.ListenRankEntry
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.QQUserProfile
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.network.QQMusicJsonParser
import com.ianmusica.android.network.QQUserCloudProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐账号与云端曲库双向同步协调器（云端为主 + 本地缓存离线可用 + 双向写回）：
 * - 监听 Cookie 变化：登录后自动拉取用户资料/头像/VIP、云端「我喜欢」（合并入本地 Favorites 缓存离线可读）、
 *   云端自建/收藏歌单、收藏专辑、关注歌手与最近播放；
 * - 双向写回：收藏红心、歌单创建/删除/收藏时自动写回 QQ 音乐云端，同时本地立即可见；
 * - 退出登录时自动清空云端状态并无缝回退纯本地曲库。
 */
@Singleton
class QQAccountRepository @Inject constructor(
    private val appPreferences: AppPreferences,
    private val cloudProtocol: QQUserCloudProtocol,
    private val musicRepository: MusicRepository,
    private val jsonParser: QQMusicJsonParser,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _profile = MutableStateFlow<QQUserProfile?>(null)
    val profile: StateFlow<QQUserProfile?> = _profile.asStateFlow()

    private val _cloudCreatedPlaylists = MutableStateFlow<List<CloudPlaylist>>(emptyList())
    val cloudCreatedPlaylists: StateFlow<List<CloudPlaylist>> = _cloudCreatedPlaylists.asStateFlow()

    private val _cloudCollectedPlaylists = MutableStateFlow<List<CloudPlaylist>>(emptyList())
    val cloudCollectedPlaylists: StateFlow<List<CloudPlaylist>> = _cloudCollectedPlaylists.asStateFlow()

    private val _cloudAlbums = MutableStateFlow<List<CloudAlbum>>(emptyList())
    val cloudAlbums: StateFlow<List<CloudAlbum>> = _cloudAlbums.asStateFlow()

    private val _cloudArtists = MutableStateFlow<List<CloudArtist>>(emptyList())
    val cloudArtists: StateFlow<List<CloudArtist>> = _cloudArtists.asStateFlow()

    private val _weekListenRank = MutableStateFlow<List<ListenRankEntry>>(emptyList())
    val weekListenRank: StateFlow<List<ListenRankEntry>> = _weekListenRank.asStateFlow()

    private val _monthListenRank = MutableStateFlow<List<ListenRankEntry>>(emptyList())
    val monthListenRank: StateFlow<List<ListenRankEntry>> = _monthListenRank.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastSyncTimeMs = MutableStateFlow(0L)
    val lastSyncTimeMs: StateFlow<Long> = _lastSyncTimeMs.asStateFlow()

    companion object {
        private const val TAG = "QQAccountRepository"

        /** 「常听种子」按需补拉的最小间隔，避免每次回首页都打一次榜单接口。 */
        private const val RANK_SEED_COOLDOWN_MS = 60_000L

        /**
         * 云端同步条数上限。写在这里而不是协议层，是为了让「拉多少」成为仓库层的显式决策：
         * 协议层另有硬上限兜底，防止任何调用方传入天文数字把接口翻爆。
         */
        object CloudLimits {
            const val LIKED = 10_000
            const val RECENT = 5_000
        }
    }

    /** 保证「常听种子」补拉不会并发触发（首页与下拉刷新可能同时进来）。 */
    private val rankSeedMutex = Mutex()

    @Volatile
    private var lastRankSeedFetchAtMs = 0L

    /**
     * 上一次同步归属的账号 uin。
     *
     * 用途：待同步红心队列是**跨账号共享**的一张表，若用户在 A 账号离线点了红心、随后换登 B 账号，
     * 补推就会把 A 的喜欢写进 B 的云端。因此 uin 一变就清空队列。
     */
    @Volatile
    private var lastSyncedUin: String = ""

    val isLoggedIn: Boolean
        get() = jsonParser.isLoggedIn()

    init {
        scope.launch {
            var isInitialBootEmission = true
            appPreferences.cookieStateFlow
                .collect { cookie ->
                    val bootDelay = isInitialBootEmission
                    isInitialBootEmission = false
                    if (cookie.isBlank() || !jsonParser.isLoggedIn()) {
                        clearCloudState()
                    } else {
                        syncAllFromCloud(
                            attemptRefresh = true,
                            deferHeavySyncMs = if (bootDelay) 1800L else 0L,
                        )
                    }
                }
        }
    }

    /** 拉取账号全部云端数据并与本地缓存合并。 */
    suspend fun syncAllFromCloud(
        attemptRefresh: Boolean = false,
        deferHeavySyncMs: Long = 0L,
    ): Boolean {
        if (!jsonParser.isLoggedIn()) {
            clearCloudState()
            return false
        }
        if (_isSyncing.value) return false
        _isSyncing.value = true
        return try {
            var loadedProfile = cloudProtocol.fetchUserProfile()
            if (loadedProfile == null && attemptRefresh) {
                val refreshedCookie = cloudProtocol.refreshCredentialIfPossible()
                if (!refreshedCookie.isNullOrBlank()) {
                    appPreferences.saveCookie(refreshedCookie)
                    loadedProfile = cloudProtocol.fetchUserProfile()
                }
            }
            _profile.value = loadedProfile
            val euin = loadedProfile?.encryptUin.orEmpty()

            // 冷启动首次自动同步时先展示头像，延后 1.8s 再跑重型千曲 Room 合并，避免首屏掉帧
            if (deferHeavySyncMs > 0L) {
                delay(deferHeavySyncMs)
            }

            coroutineScope {
                val likedDef = async { cloudProtocol.fetchCloudLikedSongs(encryptUin = euin, limit = CloudLimits.LIKED) }
                val createdDef = async { cloudProtocol.fetchCloudCreatedPlaylists() }
                val collectedDef = async { cloudProtocol.fetchCloudCollectedPlaylists() }
                val albumsDef = async { cloudProtocol.fetchCloudCollectedAlbums() }
                val artistsDef = async { cloudProtocol.fetchCloudFollowedArtists() }
                val recentWithCountsDef = async { cloudProtocol.fetchCloudRecentSongsWithCounts(limit = CloudLimits.RECENT) }
                val cloudPlayCountsDef = async { cloudProtocol.fetchCloudPlayCounts() }
                val listenRankDef = async { cloudProtocol.fetchListenRankSongs() }

                val likedSongs = likedDef.await()
                val createdPlaylists = createdDef.await()
                val collectedPlaylists = collectedDef.await()
                val albums = albumsDef.await()
                val artists = artistsDef.await()
                val (recentSongs, recentCounts) = recentWithCountsDef.await()
                val rankPlayCounts = cloudPlayCountsDef.await()
                val (weekRank, monthRank) = listenRankDef.await()

                _cloudCreatedPlaylists.value = createdPlaylists
                _cloudCollectedPlaylists.value = collectedPlaylists
                _cloudAlbums.value = albums
                _cloudArtists.value = artists
                _weekListenRank.value = weekRank
                _monthListenRank.value = monthRank

                // 先将云端「我喜欢」与「最近播放」写入本地曲库，确保歌曲行存在
                if (likedSongs.isNotEmpty()) {
                    musicRepository.mergeFavoriteSongs(likedSongs.map { it.toPlaylistItem() })
                } else {
                    // 云端红心为空而本地已有收藏：首次登录把本地红心回推云端，避免「本地点过的心」永远不上云
                    backfillLocalFavoritesToCloud(cloudLikedCount = 0)
                }
                if (recentSongs.isNotEmpty()) {
                    musicRepository.mergeRecentSongs(recentSongs.map { it.toPlaylistItem() })
                }

                // 补建/补绑本地自建歌单与云端歌单的关联，并回推曲目（修复历史遗留的「云端空壳歌单」）
                repairLocalPlaylistCloudBindings(createdPlaylists)

                // 合并云端听歌排行 + 最近播放自带的播放次数至本地歌曲表（保留本地/云端较大值）
                val mergedCounts = HashMap<String, Int>(recentCounts.size + rankPlayCounts.size)
                recentCounts.forEach { (mid, cnt) -> mergedCounts[mid] = cnt }
                rankPlayCounts.forEach { (mid, cnt) ->
                    mergedCounts[mid] = maxOf(mergedCounts[mid] ?: 0, cnt)
                }
                if (mergedCounts.isNotEmpty()) {
                    musicRepository.mergePlayCounts(mergedCounts)
                }
            }
            _lastSyncTimeMs.value = System.currentTimeMillis()
            // 云端链路已验证可用，立刻把离线期间积累的红心意图补推上去
            flushPendingLikesQuietly()
            true
        } catch (e: Exception) {
            Log.w("QQAccountRepository", "syncAllFromCloud failed", e)
            false
        } finally {
            _isSyncing.value = false
        }
    }

    /**
     * 修复历史遗留的「云端空壳歌单」：把未绑定 cloudDirId 的本地自建歌单
     * 按同名匹配到云端自建歌单（没有就新建一份），绑定后把本地曲目补推上去。
     *
     * 只在同步时跑一次，且对单个歌单失败完全容错 —— 这是数据修复而非主流程。
     */
    private suspend fun repairLocalPlaylistCloudBindings(cloudCreated: List<CloudPlaylist>) {
        if (!jsonParser.isLoggedIn()) return
        val localPlaylists = runCatching { musicRepository.customPlaylistsFlow.first() }
            .getOrDefault(emptyList())
        if (localPlaylists.isEmpty()) return

        // 云端同名歌单索引（大小写/空白不敏感），命中即复用，避免重复建同名歌单
        val cloudByName = cloudCreated
            .filter { it.dirId > 0 }
            .associateBy { it.title.trim().lowercase() }

        for (local in localPlaylists) {
            if (local.cloudDirId > 0) continue
            val key = local.name.trim().lowercase()
            val matched = cloudByName[key]
            val bound: CloudPlaylist? = matched ?: runCatching {
                cloudProtocol.createCloudPlaylist(local.name)?.let { (dissId, dirId) ->
                    CloudPlaylist(dissId = dissId, dirId = dirId, title = local.name)
                }
            }.getOrNull()
            if (bound == null || bound.dirId <= 0) continue

            musicRepository.bindPlaylistToCloud(local.id, bound.dirId, bound.dissId)

            val localSongs = runCatching { musicRepository.getSongsInPlaylistFlow(local.id).first() }
                .getOrDefault(emptyList())
                .map { it.songmid }
                .filter { it.isNotBlank() && !it.startsWith("local_") }
            // 云端歌单为空时才回推，避免把用户已在云端整理过的歌重复写一遍
            if (localSongs.isNotEmpty() && bound.songCount == 0) {
                localSongs.chunked(50).forEach { chunk ->
                    cloudProtocol.syncPlaylistTracks(dirId = bound.dirId, songmids = chunk, add = true)
                }
            }
        }
    }
    private suspend fun flushPendingLikesQuietly() {
        runCatching { flushPendingLikeSync() }
            .onFailure { Log.w("QQAccountRepository", "flushPendingLikeSync 异常", it) }
    }

    /** 红心喜欢/取消喜欢双向同步：先更新本地缓存，登录态下异步通过 ag-1 签名通道写回 QQ 音乐云端 dirId=201。 */
    fun pushLikeChangeToCloud(
        songmid: String,
        liked: Boolean,
        onResult: ((Boolean) -> Unit)? = null,
    ) {
        if (songmid.startsWith("local_") || songmid.isBlank()) {
            onResult?.invoke(false)
            return
        }
        // 离线 / 未登录：把意图落盘到待同步队列，登录或恢复网络后自动补推，绝不静默丢弃
        if (!jsonParser.isLoggedIn()) {
            scope.launch {
                musicRepository.enqueuePendingLikeSync(songmid, liked)
            }
            onResult?.invoke(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.syncLikeSong(songmid, liked)
            if (!ok) {
                // 云端写回失败（弱网 / 凭据临期）：同样落盘，等下一次自动补推
                musicRepository.enqueuePendingLikeSync(songmid, liked)
                Log.w("QQAccountRepository", "pushLikeChangeToCloud 失败已入队: $songmid liked=$liked")
            } else {
                musicRepository.removePendingLikeSync(songmid)
            }
            onResult?.invoke(ok)
        }
    }

    /**
     * 把落盘的待同步红心意图逐批补推到云端（登录成功 / 冷启动自动同步 / 手动刷新时触发）：
     * - 成功的条目出队；
     * - 失败的条目累加重试次数，超过 [MusicRepository.MAX_LIKE_SYNC_ATTEMPTS] 后丢弃，避免堵住队列。
     */
    suspend fun flushPendingLikeSync(): Int {
        if (!jsonParser.isLoggedIn()) return 0
        // 换账号则丢弃上一账号遗留的意图，绝不把 A 的喜欢写进 B 的云端
        val currentUin = jsonParser.extractUin()
        if (lastSyncedUin.isNotEmpty() && currentUin.isNotEmpty() && currentUin != lastSyncedUin) {
            musicRepository.clearPendingLikeSync()
            Log.i("QQAccountRepository", "账号切换 ${lastSyncedUin}→$currentUin，已清空待同步红心队列")
        }
        lastSyncedUin = currentUin
        var synced = 0
        while (true) {
            val batch = musicRepository.takePendingLikeSync()
            if (batch.isEmpty()) break
            var progressed = false
            for (entry in batch) {
                val ok = cloudProtocol.syncLikeSong(entry.songmid, entry.liked)
                if (ok) {
                    musicRepository.removePendingLikeSync(entry.songmid)
                    synced++
                    progressed = true
                } else {
                    musicRepository.bumpPendingLikeSyncAttempt(entry.songmid)
                }
            }
            // 整批都没推成功说明云端仍不可用，直接退出等待下次触发，避免空转
            if (!progressed) break
        }
        if (synced > 0) {
            Log.i("QQAccountRepository", "flushPendingLikeSync 已补推 $synced 条红心")
            _lastSyncTimeMs.value = System.currentTimeMillis()
        }
        return synced
    }

    /**
     * 首次登录时把本地已有的红心收藏回推云端「我喜欢」：
     * 仅在云端 `dirId=201` 为空而本地收藏非空时执行一次，避免把云端已有数据重复写一遍。
     */
    private suspend fun backfillLocalFavoritesToCloud(cloudLikedCount: Int) {
        if (!jsonParser.isLoggedIn() || cloudLikedCount > 0) return
        val localFavorites = runCatching { musicRepository.favoriteSongsFlow.first() }
            .getOrDefault(emptyList())
            .map { it.songmid }
            .filter { it.isNotBlank() && !it.startsWith("local_") }
            .distinct()
        if (localFavorites.isEmpty()) return
        // 每批 50 首合并成一次写请求
        localFavorites.chunked(50).forEach { chunk ->
            val ok = cloudProtocol.syncPlaylistTracks(dirId = 201, songmids = chunk, add = true)
            if (!ok) {
                // 失败则转入待同步队列，后续 flush 会继续补推
                chunk.forEach { musicRepository.enqueuePendingLikeSync(it, liked = true) }
            }
        }
        Log.i("QQAccountRepository", "backfillLocalFavoritesToCloud 回推 ${localFavorites.size} 首本地红心")
    }

    /** 批量喜欢/取消喜欢写回 QQ 音乐云端 dirId=201（合并单次网络请求）。 */
    fun pushLikeChangesToCloud(
        songmids: List<String>,
        liked: Boolean,
        onResult: ((Boolean) -> Unit)? = null,
    ) {
        val onlineIds = songmids.filter { it.isNotBlank() && !it.startsWith("local_") }.distinct()
        if (onlineIds.isEmpty()) {
            onResult?.invoke(false)
            return
        }
        if (!jsonParser.isLoggedIn()) {
            // 未登录同样落盘，登录后自动补推
            scope.launch {
                onlineIds.forEach { musicRepository.enqueuePendingLikeSync(it, liked) }
            }
            onResult?.invoke(false)
            return
        }
        scope.launch {
            val ok = if (onlineIds.size == 1) {
                cloudProtocol.syncLikeSong(onlineIds.first(), liked)
            } else {
                cloudProtocol.syncPlaylistTracks(dirId = 201, songmids = onlineIds, add = liked)
            }
            if (ok) {
                onlineIds.forEach { musicRepository.removePendingLikeSync(it) }
            } else {
                onlineIds.forEach { musicRepository.enqueuePendingLikeSync(it, liked) }
            }
            onResult?.invoke(ok)
        }
    }

    /**
     * 本地歌单增删歌时把同样的变更写回它绑定的云端自建歌单。
     *
     * 未登录、未绑定或本地曲目一律跳过（静默），因为这是「顺带同步」而不是用户主动发起的操作。
     */
    fun pushPlaylistTracksToCloud(
        localPlaylistId: Long,
        songmids: List<String>,
        add: Boolean,
        onResult: ((Boolean) -> Unit)? = null,
    ) {
        val onlineIds = songmids.filter { it.isNotBlank() && !it.startsWith("local_") }.distinct()
        if (!jsonParser.isLoggedIn() || onlineIds.isEmpty() || localPlaylistId <= 0L) {
            onResult?.invoke(false)
            return
        }
        scope.launch {
            val entity = runCatching { musicRepository.getPlaylistEntity(localPlaylistId) }.getOrNull()
            val dirId = entity?.cloudDirId ?: 0
            if (dirId <= 0) {
                // 还没绑定云端歌单（离线建的 / 建时未登录），等下次同步时再补
                onResult?.invoke(false)
                return@launch
            }
            val ok = cloudProtocol.syncPlaylistTracks(dirId = dirId, songmids = onlineIds, add = add)
            onResult?.invoke(ok)
        }
    }

    /**
     * 新建本地歌单后立刻在云端建一份并把 dirId 绑回本地。
     *
     * 返回绑定成功与否；失败时本地歌单仍然可用，只是暂不与云端关联（后续补建靠 [syncAllFromCloud]）。
     */
    fun createCloudPlaylistAndBind(localPlaylistId: Long, name: String, onDone: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn() || localPlaylistId <= 0L) {
            onDone(false)
            return
        }
        scope.launch {
            val created = cloudProtocol.createCloudPlaylist(name)
            if (created != null) {
                musicRepository.bindPlaylistToCloud(
                    playlistId = localPlaylistId,
                    dirId = created.second,
                    dissId = created.first,
                )
                _cloudCreatedPlaylists.value = cloudProtocol.fetchCloudCreatedPlaylists()
                onDone(true)
            } else {
                onDone(false)
            }
        }
    }

    /** 播放记录静默上报至 QQ 音乐云端最近播放。 */
    fun reportRecentPlay(songmid: String) {
        if (!jsonParser.isLoggedIn() || songmid.isBlank() || songmid.startsWith("local_")) return
        scope.launch {
            cloudProtocol.reportRecentPlay(songmid)
        }
    }

    /**
     * 「常听」真实数据：云端个人听歌排行（周榜 ∪ 月榜）按 `listenCnt` 降序的 (曲目, 次数)。
     *
     * 首页首屏早于全量云同步（重型 Room 合并被刻意延后 1.8s）时榜单还是空的，此时按需拉一次
     * `ListenReportSvr.GetRank` 并回填，保证「常听」用的是账号真实数据而不是退化成热门榜。
     * 带 60s 冷却，避免反复进入首页时重复打网络。
     */
    suspend fun fetchFrequentEntries(limit: Int = 24): List<Pair<Song, Int>> {
        if (!jsonParser.isLoggedIn()) return emptyList()
        var merged = mergeRankEntries()
        if (merged.isEmpty()) {
            val now = System.currentTimeMillis()
            if (now - lastRankSeedFetchAtMs >= RANK_SEED_COOLDOWN_MS && rankSeedMutex.tryLock()) {
                try {
                    val (week, month) = runCatching { cloudProtocol.fetchListenRankSongs() }
                        .getOrDefault(emptyList<ListenRankEntry>() to emptyList())
                    if (week.isNotEmpty() || month.isNotEmpty()) {
                        if (_weekListenRank.value.isEmpty()) _weekListenRank.value = week
                        if (_monthListenRank.value.isEmpty()) _monthListenRank.value = month
                    }
                    lastRankSeedFetchAtMs = System.currentTimeMillis()
                } finally {
                    rankSeedMutex.unlock()
                }
                merged = mergeRankEntries()
            }
        }
        return merged.take(limit.coerceAtLeast(1))
    }

    /** 周榜 ∪ 月榜，按真实 listenCnt 降序去重，返回 (曲目, 次数)。 */
    private fun mergeRankEntries(): List<Pair<Song, Int>> {
        val byId = LinkedHashMap<String, Pair<Song, Int>>()
        (_weekListenRank.value + _monthListenRank.value).forEach { entry ->
            val mid = entry.song.id
            if (mid.isBlank()) return@forEach
            val prev = byId[mid]
            if (prev == null || entry.listenCount > prev.second) {
                byId[mid] = entry.song to entry.listenCount
            }
        }
        return byId.values
            .sortedWith(compareByDescending<Pair<Song, Int>> { it.second }.thenBy { it.first.id })
    }

    /** 「常听」种子 songmid（[fetchFrequentEntries] 的 songmid 投影）。 */
    suspend fun fetchFrequentSeedSongmids(limit: Int = 5): List<String> =
        fetchFrequentEntries(limit).map { it.first.id }

    /** 收藏/取消收藏歌单双向写回云端并刷新云端歌单列表。 */
    fun toggleCollectOnlinePlaylist(dissId: String, save: Boolean, onResult: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn()) {
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.favPlaylistCloud(dissId, save)
            if (ok) {
                _cloudCollectedPlaylists.value = cloudProtocol.fetchCloudCollectedPlaylists()
            }
            onResult(ok)
        }
    }

    /** 云端新建歌单并刷新云端列表。 */
    fun createCloudPlaylist(name: String, onDone: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn()) {
            onDone(false)
            return
        }
        scope.launch {
            val created = cloudProtocol.createCloudPlaylist(name)
            if (created != null) {
                _cloudCreatedPlaylists.value = cloudProtocol.fetchCloudCreatedPlaylists()
                onDone(true)
            } else {
                onDone(false)
            }
        }
    }

    /** 云端删除自建歌单并刷新。 */
    fun deleteCloudPlaylist(dirId: Int, onDone: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn() || dirId <= 0) {
            onDone(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.deleteCloudPlaylist(dirId)
            if (ok) {
                _cloudCreatedPlaylists.value = cloudProtocol.fetchCloudCreatedPlaylists()
            }
            onDone(ok)
        }
    }

    /** 关注 / 取消关注云端歌手并刷新关注歌手列表。 */
    fun toggleFollowArtist(singerMid: String, follow: Boolean, onResult: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn() || singerMid.isBlank()) {
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.setArtistFollowed(singerMid, follow)
            if (ok) {
                _cloudArtists.value = cloudProtocol.fetchCloudFollowedArtists()
            }
            onResult(ok)
        }
    }

    /** 退出登录：清除保存的 Cookie 并重置云端状态（本地自建歌单与历史保留）。 */
    suspend fun logout() {
        appPreferences.saveCookie("")
        clearCloudState()
    }

    private fun clearCloudState() {
        _profile.value = null
        _cloudCreatedPlaylists.value = emptyList()
        _cloudCollectedPlaylists.value = emptyList()
        _cloudAlbums.value = emptyList()
        _cloudArtists.value = emptyList()
        _weekListenRank.value = emptyList()
        _monthListenRank.value = emptyList()
        _isSyncing.value = false
        // 退出登录不清队列（用户可能只是临时登出，重新登录还是同一账号即可继续补推），
        // 但要把账号标记清掉，让下次登录重新判定归属。
        lastSyncedUin = ""
    }
}
