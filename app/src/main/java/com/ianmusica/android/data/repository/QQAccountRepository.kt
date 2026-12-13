package com.ianmusica.android.data.repository

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.CloudAlbum
import com.ianmusica.android.domain.CloudArtist
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.DislikeEntry
import com.ianmusica.android.domain.DislikeOverview
import com.ianmusica.android.domain.ListenRankEntry
import com.ianmusica.android.domain.PendingOpType
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.QQUserProfile
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.SoundPowerProfile
import com.ianmusica.android.domain.UserMusicGeneSummary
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
    /**
     * 通用写回队列派发器。
     *
     * 带默认值：既有单测的构造调用（5 参数）无需同步修改，
     * 且它依赖的 cloudProtocol/musicRepository 都在上面已注入。
     */
    private val pendingOpDispatcher: PendingCloudOpDispatcher = PendingCloudOpDispatcher(cloudProtocol),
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

    private val _isCredentialExpired = MutableStateFlow(false)
    val isCredentialExpired: StateFlow<Boolean> = _isCredentialExpired.asStateFlow()

    private val _soundPower = MutableStateFlow<SoundPowerProfile?>(null)
    val soundPower: StateFlow<SoundPowerProfile?> = _soundPower.asStateFlow()

    private val _musicGene = MutableStateFlow<UserMusicGeneSummary?>(null)
    val musicGene: StateFlow<UserMusicGeneSummary?> = _musicGene.asStateFlow()

    private val _isLoadingInsights = MutableStateFlow(false)
    val isLoadingInsights: StateFlow<Boolean> = _isLoadingInsights.asStateFlow()

    private val _dislikeOverview = MutableStateFlow(DislikeOverview())
    val dislikeOverview: StateFlow<DislikeOverview> = _dislikeOverview.asStateFlow()

    private val _isLoadingDislikes = MutableStateFlow(false)
    val isLoadingDislikes: StateFlow<Boolean> = _isLoadingDislikes.asStateFlow()

    companion object {
        private const val TAG = "QQAccountRepository"

        /** 「常听种子」按需补拉的最小间隔，避免每次回首页都打一次榜单接口。 */
        private const val RANK_SEED_COOLDOWN_MS = 60_000L

        /**
         * 全局歌曲菜单「不喜欢 / 减少推荐」后端已就绪，前端自动点亮入口。
         */
        const val DISLIKE_BACKEND_READY = true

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

            // 登录 / 重连优先把离线期间积累的最新红心意图推上云端，再拉取云端最新快照，确保最新数据胜出
            flushPendingLikesQuietly()

            coroutineScope {
                val likedDef = async { cloudProtocol.fetchCloudLikedSongs(encryptUin = euin, limit = CloudLimits.LIKED) }
                val createdDef = async { cloudProtocol.fetchCloudCreatedPlaylists() }
                val collectedDef = async { cloudProtocol.fetchCloudCollectedPlaylists() }
                val albumsDef = async { cloudProtocol.fetchCloudCollectedAlbums() }
                val artistsDef = async { cloudProtocol.fetchCloudFollowedArtists() }
                val recentMetaDef = async { cloudProtocol.fetchCloudRecentSongsWithMetadata(limit = CloudLimits.RECENT) }
                val cloudPlayCountsDef = async { cloudProtocol.fetchCloudPlayCounts() }
                val listenRankDef = async { cloudProtocol.fetchListenRankSongs() }

                val likedSongs = likedDef.await()
                val createdPlaylists = createdDef.await()
                val collectedPlaylists = collectedDef.await()
                val albums = albumsDef.await()
                val artists = artistsDef.await()
                val recentMeta = recentMetaDef.await()
                val recentSongs = recentMeta.songs
                val recentCounts = recentMeta.playCounts
                val rankPlayCounts = cloudPlayCountsDef.await()
                val (weekRank, monthRank) = listenRankDef.await()

                _cloudCreatedPlaylists.value = createdPlaylists
                _cloudCollectedPlaylists.value = collectedPlaylists
                _cloudAlbums.value = albums
                _cloudArtists.value = artists
                _weekListenRank.value = weekRank
                _monthListenRank.value = monthRank

                // 双向合并「我喜欢」：先把云端最新红心合并入本地，再把仅存在于本地的在线红心补推上云
                val cloudLikedIds = likedSongs.mapTo(HashSet(likedSongs.size)) { it.id }
                if (likedSongs.isNotEmpty()) {
                    musicRepository.mergeFavoriteSongs(likedSongs.map { it.toPlaylistItem() })
                }
                backfillLocalOnlyFavoritesToCloud(cloudLikedIds)

                // 按真实最新播放时间戳合并云端与本地「最近播放」
                if (recentSongs.isNotEmpty()) {
                    musicRepository.mergeRecentSongs(
                        items = recentSongs.map { it.toPlaylistItem() },
                        timestampsMs = recentMeta.lastPlayTimeMs,
                    )
                }

                // 合并本地自建歌单与云端自建歌单：同名绑定并补推本地曲目，有变更时立即刷新云端歌单快照
                val cloudPlaylistsUpdated = repairLocalPlaylistCloudBindings(createdPlaylists)
                if (cloudPlaylistsUpdated) {
                    val refreshedCreated = runCatching { cloudProtocol.fetchCloudCreatedPlaylists() }
                        .getOrDefault(emptyList())
                    if (refreshedCreated.isNotEmpty()) {
                        _cloudCreatedPlaylists.value = refreshedCreated
                    }
                }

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
            // 同步完成后预热音响力、勋章墙与音乐基因
            refreshAccountInsights()
            true
        } catch (e: Exception) {
            Log.w("QQAccountRepository", "syncAllFromCloud failed", e)
            false
        } finally {
            _isSyncing.value = false
        }
    }

    /**
     * 登录同步时将本地自建歌单与云端自建歌单合并：
     * - 未绑定 `cloudDirId` 的本地歌单按规范化同名匹配云端歌单（无同名则在云端新建并绑定）；
     * - 首次绑定时把本地歌单里的在线曲目合并写入云端（已绑定的歌单不重复回推，尊重用户在云端的最新删改）。
     *
     * @return 是否新建或向云端写入了歌单变更（用于决定是否立即刷新云端歌单列表）
     */
    private suspend fun repairLocalPlaylistCloudBindings(cloudCreated: List<CloudPlaylist>): Boolean {
        if (!jsonParser.isLoggedIn()) return false
        val localPlaylists = runCatching { musicRepository.customPlaylistsFlow.first() }
            .getOrDefault(emptyList())
        if (localPlaylists.isEmpty()) return false

        // 云端同名歌单索引（大小写/空白不敏感），命中即复用，避免重复建同名歌单
        val cloudByName = cloudCreated
            .filter { it.dirId > 0 }
            .associateBy { it.title.trim().lowercase() }

        var anyCloudMutated = false
        for (local in localPlaylists) {
            if (local.cloudDirId > 0) continue
            val key = local.name.trim().lowercase()
            val matched = cloudByName[key]
            val bound: CloudPlaylist? = matched ?: runCatching {
                cloudProtocol.createCloudPlaylist(local.name)?.let { (dissId, dirId) ->
                    anyCloudMutated = true
                    CloudPlaylist(dissId = dissId, dirId = dirId, title = local.name)
                }
            }.getOrNull()
            if (bound == null || bound.dirId <= 0) continue

            musicRepository.bindPlaylistToCloud(local.id, bound.dirId, bound.dissId)

            val localSongs = runCatching { musicRepository.getSongsInPlaylistFlow(local.id).first() }
                .getOrDefault(emptyList())
                .map { it.songmid }
                .filter { it.isNotBlank() && !it.startsWith("local_") }
                .distinct()
            // 首次绑定时把本地曲目合并进云端歌单（AddSonglist 对已存在曲目天然幂等）
            if (localSongs.isNotEmpty()) {
                localSongs.chunked(50).forEach { chunk ->
                    if (cloudProtocol.syncPlaylistTracks(dirId = bound.dirId, songmids = chunk, add = true)) {
                        anyCloudMutated = true
                    }
                }
            }
        }
        return anyCloudMutated
    }
    /**
     * 换账号保护：若当前登录 UIN 与上一次同步的 UIN 不同，**同时清空**红心与通用两张离线队列后再更新标记，
     * 避免先 flush 一张表把 `lastSyncedUin` 改写掉导致另一张表跨账号污染。
     */
    private suspend fun guardPendingQueuesForCurrentAccount() {
        val currentUin = jsonParser.extractUin()
        if (lastSyncedUin.isNotEmpty() && currentUin.isNotEmpty() && currentUin != lastSyncedUin) {
            musicRepository.clearPendingLikeSync()
            musicRepository.clearPendingCloudOps()
            Log.i("QQAccountRepository", "账号切换 ${lastSyncedUin}→$currentUin，已同时清空红心与通用离线写回队列")
        }
        if (currentUin.isNotEmpty()) {
            lastSyncedUin = currentUin
        }
    }

    private suspend fun flushPendingLikesQuietly() {
        runCatching { flushPendingLikeSync() }
            .onFailure { Log.w("QQAccountRepository", "flushPendingLikeSync 异常", it) }
        runCatching { flushPendingCloudOps() }
            .onFailure { Log.w("QQAccountRepository", "flushPendingCloudOps 异常", it) }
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
        guardPendingQueuesForCurrentAccount()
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
     * 补推通用写回队列（歌单增删 / 收藏专辑·歌单 / 关注歌手 / 不喜欢）。
     *
     * 与 [flushPendingLikeSync] 同样的策略：
     * - 换账号先清空（绝不把 A 的操作写进 B）；
     * - 成功出队、失败累加计数、超过上限丢弃，避免坏数据堵住队列；
     * - 整批都没推成功就退出，等下次触发，不空转。
     *
     * @return 本次成功推回的条数
     */
    suspend fun flushPendingCloudOps(): Int {
        if (!jsonParser.isLoggedIn()) return 0
        guardPendingQueuesForCurrentAccount()

        var synced = 0
        while (true) {
            val batch = musicRepository.takePendingCloudOps()
            if (batch.isEmpty()) break
            var progressed = false
            for (entry in batch) {
                val ok = pendingOpDispatcher.dispatch(entry)
                if (ok) {
                    musicRepository.removePendingCloudOp(entry.opKey)
                    synced++
                    progressed = true
                } else {
                    musicRepository.bumpPendingCloudOpAttempt(entry.opKey)
                }
            }
            if (!progressed) break
        }
        if (synced > 0) {
            Log.i("QQAccountRepository", "flushPendingCloudOps 已补推 $synced 条操作")
            _lastSyncTimeMs.value = System.currentTimeMillis()
        }
        return synced
    }

    /**
     * 登录合并本地独有的红心收藏到云端「我喜欢」（dirId=201）：
     * 排除待同步队列中标记为「取消喜欢」的曲目，仅在首次为当前账号合并时执行，避免覆盖云端已有删改。
     */
    @Volatile
    private var favoritesMergedForUin: String = ""

    private suspend fun backfillLocalOnlyFavoritesToCloud(cloudLikedIds: Set<String>) {
        if (!jsonParser.isLoggedIn()) return
        val currentUin = jsonParser.extractUin()
        if (currentUin.isNotEmpty() && currentUin == favoritesMergedForUin) return
        favoritesMergedForUin = currentUin

        val pendingUnlikes = runCatching { musicRepository.pendingLikeSyncSnapshot() }
            .getOrDefault(emptyList())
            .filter { !it.liked }
            .mapTo(HashSet()) { it.songmid }
        val localOnlyFavorites = runCatching { musicRepository.favoriteSongsFlow.first() }
            .getOrDefault(emptyList())
            .map { it.songmid }
            .filter {
                it.isNotBlank() &&
                    !it.startsWith("local_") &&
                    it !in cloudLikedIds &&
                    it !in pendingUnlikes
            }
            .distinct()
        if (localOnlyFavorites.isEmpty()) return
        localOnlyFavorites.chunked(50).forEach { chunk ->
            val ok = cloudProtocol.syncPlaylistTracks(dirId = 201, songmids = chunk, add = true)
            if (!ok) {
                chunk.forEach { musicRepository.enqueuePendingLikeSync(it, liked = true) }
            }
        }
        Log.i("QQAccountRepository", "backfillLocalOnlyFavoritesToCloud 合并回推 ${localOnlyFavorites.size} 首本地红心")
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
        if (onlineIds.isEmpty() || localPlaylistId <= 0L) {
            onResult?.invoke(false)
            return
        }
        val opType = if (add) PendingOpType.PLAYLIST_ADD else PendingOpType.PLAYLIST_REMOVE
        scope.launch {
            val entity = runCatching { musicRepository.getPlaylistEntity(localPlaylistId) }.getOrNull()
            val dirId = entity?.cloudDirId ?: 0
            if (dirId <= 0) {
                // 还没绑定云端歌单（离线建的 / 建时未登录），等下次同步时再补
                onResult?.invoke(false)
                return@launch
            }
            if (!jsonParser.isLoggedIn()) {
                onlineIds.forEach { mid ->
                    musicRepository.enqueuePendingCloudOp(opType, "$dirId:$mid", add)
                }
                onResult?.invoke(false)
                return@launch
            }
            val ok = cloudProtocol.syncPlaylistTracks(dirId = dirId, songmids = onlineIds, add = add)
            if (!ok) {
                onlineIds.forEach { mid ->
                    musicRepository.enqueuePendingCloudOp(opType, "$dirId:$mid", add)
                }
            }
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

    /** 收藏/取消收藏歌单双向写回云端并刷新云端歌单列表（离线/失败自动入队补推）。 */
    fun toggleCollectOnlinePlaylist(dissId: String, save: Boolean, onResult: (Boolean) -> Unit = {}) {
        if (dissId.isBlank()) {
            onResult(false)
            return
        }
        if (!jsonParser.isLoggedIn()) {
            scope.launch {
                musicRepository.enqueuePendingCloudOp(PendingOpType.PLAYLIST_FAV, dissId, save)
            }
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.favPlaylistCloud(dissId, save)
            if (ok) {
                _cloudCollectedPlaylists.value = cloudProtocol.fetchCloudCollectedPlaylists()
            } else {
                musicRepository.enqueuePendingCloudOp(PendingOpType.PLAYLIST_FAV, dissId, save)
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

    /** 云端删除自建歌单并同步清理本地同名/同 dirId 绑定副本后刷新。 */
    fun deleteCloudPlaylist(dirId: Int, onDone: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn() || dirId <= 0) {
            onDone(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.deleteCloudPlaylist(dirId)
            if (ok) {
                val locals = runCatching { musicRepository.customPlaylistsFlow.first() }
                    .getOrDefault(emptyList())
                locals.filter { it.cloudDirId == dirId }.forEach { boundLocal ->
                    runCatching { musicRepository.deleteCustomPlaylist(boundLocal.id) }
                }
                _cloudCreatedPlaylists.value = cloudProtocol.fetchCloudCreatedPlaylists()
            }
            onDone(ok)
        }
    }

    /** 登录态直接向云端自建歌单加歌，并同步更新已绑定的本地副本与云端歌单曲目数（失败/离线入队补推）。 */
    fun addSongToCloudPlaylist(
        dirId: Int,
        item: PlaylistItem,
        onDone: (Boolean) -> Unit = {},
    ) {
        if (dirId <= 0 || item.songmid.isBlank() || item.songmid.startsWith("local_")) {
            onDone(false)
            return
        }
        if (!jsonParser.isLoggedIn()) {
            scope.launch {
                musicRepository.enqueuePendingCloudOp(
                    PendingOpType.PLAYLIST_ADD,
                    "$dirId:${item.songmid}",
                    enabled = true,
                )
            }
            onDone(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.syncPlaylistTracks(dirId = dirId, songmids = listOf(item.songmid), add = true)
            if (ok) {
                val locals = runCatching { musicRepository.customPlaylistsFlow.first() }
                    .getOrDefault(emptyList())
                locals.firstOrNull { it.cloudDirId == dirId }?.let { boundLocal ->
                    runCatching { musicRepository.addSongToPlaylist(boundLocal.id, item) }
                }
                val refreshed = runCatching { cloudProtocol.fetchCloudCreatedPlaylists() }.getOrDefault(emptyList())
                if (refreshed.isNotEmpty()) {
                    _cloudCreatedPlaylists.value = refreshed
                }
            } else {
                musicRepository.enqueuePendingCloudOp(
                    PendingOpType.PLAYLIST_ADD,
                    "$dirId:${item.songmid}",
                    enabled = true,
                )
            }
            onDone(ok)
        }
    }

    /** 关注 / 取消关注云端歌手并刷新关注歌手列表。 */
    fun toggleFollowArtist(singerMid: String, follow: Boolean, onResult: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn() || singerMid.isBlank()) {
            // 即使未登录也把意图落盘：用户可能只是临时掉线/凭证过期，
            // 下次登录补推比「点了没反应」友好得多。
            if (singerMid.isNotBlank()) {
                scope.launch {
                    musicRepository.enqueuePendingCloudOp(
                        PendingOpType.ARTIST_FOLLOW, singerMid, follow,
                    )
                }
            }
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.setArtistFollowed(singerMid, follow)
            if (ok) {
                _cloudArtists.value = cloudProtocol.fetchCloudFollowedArtists()
            } else {
                musicRepository.enqueuePendingCloudOp(PendingOpType.ARTIST_FOLLOW, singerMid, follow)
            }
            onResult(ok)
        }
    }

    /** 收藏 / 取消收藏专辑双向写回云端并刷新云端专辑列表。 */
    fun toggleCollectAlbum(albumId: Long, save: Boolean, onResult: (Boolean) -> Unit = {}) {
        if (albumId <= 0L) {
            onResult(false)
            return
        }
        if (!jsonParser.isLoggedIn()) {
            scope.launch {
                musicRepository.enqueuePendingCloudOp(
                    PendingOpType.ALBUM_FAV, albumId.toString(), save,
                )
            }
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.favAlbumCloud(albumId, save)
            if (ok) {
                _cloudAlbums.value = cloudProtocol.fetchCloudCollectedAlbums()
            } else {
                musicRepository.enqueuePendingCloudOp(PendingOpType.ALBUM_FAV, albumId.toString(), save)
            }
            onResult(ok)
        }
    }

    /** 轻量探活当前登录凭证是否失效（不阻塞主流程）。 */
    fun checkCredentialStatus() {
        if (!jsonParser.isLoggedIn()) {
            _isCredentialExpired.value = false
            return
        }
        scope.launch {
            _isCredentialExpired.value = cloudProtocol.checkCredentialExpired()
        }
    }

    /** 懒加载账号主页洞察数据（音响力等级、今日听歌时长、勋章与音乐基因）。 */
    fun refreshAccountInsights() {
        if (!jsonParser.isLoggedIn() || _isLoadingInsights.value) return
        val encUin = _profile.value?.encryptUin.orEmpty()
            .ifBlank { jsonParser.extractEncryptUin() }
        scope.launch {
            _isLoadingInsights.value = true
            try {
                coroutineScope {
                    val powerDeferred = async { cloudProtocol.fetchSoundPowerAndMedals(encUin) }
                    val geneDeferred = async { cloudProtocol.fetchUserMusicGene(encUin) }
                    powerDeferred.await()?.let { _soundPower.value = it }
                    geneDeferred.await()?.let { _musicGene.value = it }
                }
            } finally {
                _isLoadingInsights.value = false
            }
        }
    }

    /** 拉取「不喜欢 / 推荐屏蔽」列表（category 为 null 时并发拉取全部三类）。 */
    fun refreshDislikeList(category: DislikeCategory? = null) {
        if (!jsonParser.isLoggedIn() || _isLoadingDislikes.value) return
        scope.launch {
            _isLoadingDislikes.value = true
            try {
                if (category == null) {
                    coroutineScope {
                        val songsDef = async { cloudProtocol.fetchDislikeList(DislikeCategory.SONGS) }
                        val artistsDef = async { cloudProtocol.fetchDislikeList(DislikeCategory.ARTISTS) }
                        val stylesDef = async { cloudProtocol.fetchDislikeList(DislikeCategory.STYLES) }
                        _dislikeOverview.value = DislikeOverview(
                            songs = songsDef.await(),
                            artists = artistsDef.await(),
                            styles = stylesDef.await(),
                        )
                    }
                } else {
                    val updated = cloudProtocol.fetchDislikeList(category)
                    val cur = _dislikeOverview.value
                    _dislikeOverview.value = when (category) {
                        DislikeCategory.SONGS -> cur.copy(songs = updated)
                        DislikeCategory.ARTISTS -> cur.copy(artists = updated)
                        DislikeCategory.STYLES -> cur.copy(styles = updated)
                    }
                }
            } finally {
                _isLoadingDislikes.value = false
            }
        }
    }

    /** 添加或移除单条不喜欢项（歌曲 / 歌手 / 风格；离线/失败入队补推）。 */
    fun setDislike(
        category: DislikeCategory,
        id: Long,
        dislike: Boolean,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (id <= 0L) {
            onResult(false)
            return
        }
        if (!jsonParser.isLoggedIn()) {
            scope.launch {
                musicRepository.enqueuePendingCloudOp(
                    type = PendingOpType.DISLIKE,
                    targetId = id.toString(),
                    enabled = dislike,
                    payload = category.name,
                )
            }
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.setDislike(category, listOf(id), dislike)
            if (ok) {
                val cur = _dislikeOverview.value
                if (!dislike) {
                    _dislikeOverview.value = when (category) {
                        DislikeCategory.SONGS -> cur.copy(songs = cur.songs.filterNot { it.id == id })
                        DislikeCategory.ARTISTS -> cur.copy(artists = cur.artists.filterNot { it.id == id })
                        DislikeCategory.STYLES -> cur.copy(styles = cur.styles.filterNot { it.id == id })
                    }
                } else {
                    val refreshed = cloudProtocol.fetchDislikeList(category)
                    _dislikeOverview.value = when (category) {
                        DislikeCategory.SONGS -> cur.copy(songs = refreshed)
                        DislikeCategory.ARTISTS -> cur.copy(artists = refreshed)
                        DislikeCategory.STYLES -> cur.copy(styles = refreshed)
                    }
                }
            } else {
                musicRepository.enqueuePendingCloudOp(
                    type = PendingOpType.DISLIKE,
                    targetId = id.toString(),
                    enabled = dislike,
                    payload = category.name,
                )
            }
            onResult(ok)
        }
    }

    /** 按 songmid 将歌曲标记为「不喜欢 / 减少推荐」（协议层先解析 numeric songId）。 */
    fun dislikeSongByMid(songmid: String, onResult: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn() || songmid.isBlank() || songmid.startsWith("local_")) {
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.dislikeSongByMid(songmid)
            if (ok) {
                val refreshed = cloudProtocol.fetchDislikeList(DislikeCategory.SONGS)
                _dislikeOverview.value = _dislikeOverview.value.copy(songs = refreshed)
            }
            onResult(ok)
        }
    }

    /** 清空全部不喜欢歌曲（两段式 Token 确认协议）。 */
    fun clearAllDislikedSongs(onResult: (Boolean) -> Unit = {}) {
        if (!jsonParser.isLoggedIn()) {
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.clearAllDislikedSongs()
            if (ok) {
                _dislikeOverview.value = _dislikeOverview.value.copy(songs = emptyList())
            }
            onResult(ok)
        }
    }

    /** 歌单曲目云端排序写回（必须传入歌单内完整有序 `(songId, songType)` 列表）。 */
    fun reorderCloudPlaylistTracks(
        dirId: Int,
        tid: Long,
        songPairs: List<Pair<Long, Int>>,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (!jsonParser.isLoggedIn() || dirId <= 0 || songPairs.isEmpty()) {
            onResult(false)
            return
        }
        scope.launch {
            val ok = cloudProtocol.reorderCloudPlaylistTracks(dirId, tid, songPairs)
            onResult(ok)
        }
    }

    /** 退出登录：先通知服务端吊销登录态（失败不阻塞），再清除本地 Cookie 并重置云端状态。 */
    suspend fun logout() {
        runCatching { cloudProtocol.logoutOnServer() }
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
        _isCredentialExpired.value = false
        _soundPower.value = null
        _musicGene.value = null
        _isLoadingInsights.value = false
        _dislikeOverview.value = DislikeOverview()
        _isLoadingDislikes.value = false
        // 退出登录不清队列（用户可能只是临时登出，重新登录还是同一账号即可继续补推），
        // 但要把账号标记清掉，让下次登录重新判定归属并再次触发本地与云端合并。
        lastSyncedUin = ""
        favoritesMergedForUin = ""
    }
}
