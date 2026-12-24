package com.ianmusica.android.ui.library

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.data.repository.QQAccountRepository
import com.ianmusica.android.domain.CloudAlbum
import com.ianmusica.android.domain.CloudArtist
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.CloudRelationPage
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.DislikeOverview
import com.ianmusica.android.domain.FriendListenRankSnapshot
import com.ianmusica.android.domain.ListenRankEntry
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.PrivateMessageItem
import com.ianmusica.android.domain.PrivateMessageSessionSummary
import com.ianmusica.android.domain.QQUserProfile
import com.ianmusica.android.domain.SoundPowerProfile
import com.ianmusica.android.domain.SoundPowerTaskItem
import com.ianmusica.android.domain.UserMusicGeneSummary
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val playlistProtocol: PlaylistRepository,
    private val appPreferences: AppPreferences,
    private val accountRepository: QQAccountRepository,
) : ViewModel() {

    private val _recentSongsFlow = MutableStateFlow<List<PlaylistItem>>(emptyList())
    val recentSongsFlow: StateFlow<List<PlaylistItem>> = _recentSongsFlow.asStateFlow()

    private val _favoriteSongsFlow = MutableStateFlow<List<PlaylistItem>>(emptyList())
    val favoriteSongsFlow: StateFlow<List<PlaylistItem>> = _favoriteSongsFlow.asStateFlow()

    private val _customPlaylists = MutableStateFlow<List<PlaylistCard>>(emptyList())
    val customPlaylists: StateFlow<List<PlaylistCard>> = _customPlaylists.asStateFlow()

    // ── QQ 音乐云端账号与同步数据 ──
    val userProfile: StateFlow<QQUserProfile?> = accountRepository.profile
    val cloudCreatedPlaylists: StateFlow<List<CloudPlaylist>> = accountRepository.cloudCreatedPlaylists
    val cloudCollectedPlaylists: StateFlow<List<CloudPlaylist>> = accountRepository.cloudCollectedPlaylists
    val cloudAlbums: StateFlow<List<CloudAlbum>> = accountRepository.cloudAlbums
    val cloudArtists: StateFlow<List<CloudArtist>> = accountRepository.cloudArtists
    val weekListenRank: StateFlow<List<ListenRankEntry>> = accountRepository.weekListenRank
    val monthListenRank: StateFlow<List<ListenRankEntry>> = accountRepository.monthListenRank
    val isSyncingCloud: StateFlow<Boolean> = accountRepository.isSyncing
    val lastSyncTimeMs: StateFlow<Long> = accountRepository.lastSyncTimeMs
    val isCredentialExpired: StateFlow<Boolean> = accountRepository.isCredentialExpired
    val soundPower: StateFlow<SoundPowerProfile?> = accountRepository.soundPower
    val musicGene: StateFlow<UserMusicGeneSummary?> = accountRepository.musicGene
    val isLoadingInsights: StateFlow<Boolean> = accountRepository.isLoadingInsights
    val dislikeOverview: StateFlow<DislikeOverview> = accountRepository.dislikeOverview
    val isLoadingDislikes: StateFlow<Boolean> = accountRepository.isLoadingDislikes
    val followUsers: StateFlow<CloudRelationPage> = accountRepository.followUsers
    val fansUsers: StateFlow<CloudRelationPage> = accountRepository.fansUsers
    val isLoadingSocial: StateFlow<Boolean> = accountRepository.isLoadingSocial
    val friendListenRank: StateFlow<FriendListenRankSnapshot> = accountRepository.friendListenRank
    val soundPowerTasks: StateFlow<List<SoundPowerTaskItem>> = accountRepository.soundPowerTasks
    val isLoadingFriendRank: StateFlow<Boolean> = accountRepository.isLoadingFriendRank
    val privateSessions: StateFlow<List<PrivateMessageSessionSummary>> = accountRepository.privateSessions
    val activeSessionMessages: StateFlow<List<PrivateMessageItem>> = accountRepository.activeSessionMessages
    val isLoadingMessages: StateFlow<Boolean> = accountRepository.isLoadingMessages
    val isSendingMessage: StateFlow<Boolean> = accountRepository.isSendingMessage
    val isDislikeFeatureReady: Boolean
        get() = QQAccountRepository.DISLIKE_BACKEND_READY

    /** 尚未成功写回云端的红心变更条数（离线点击 / 弱网失败时非 0，登录后自动清零）。 */
    private val _pendingLikeSyncCount = MutableStateFlow(0)
    val pendingLikeSyncCount: StateFlow<Int> = _pendingLikeSyncCount.asStateFlow()

    private fun refreshPendingLikeSyncCount() {
        viewModelScope.launch {
            _pendingLikeSyncCount.value = runCatching { musicRepository.pendingLikeSyncCount() }.getOrDefault(0)
        }
    }

    init {
        viewModelScope.launch {
            musicRepository.favoriteSongsFlow.collect { _favoriteSongsFlow.value = it }
        }
        viewModelScope.launch {
            musicRepository.recentSongsFlow.collect { _recentSongsFlow.value = it }
        }
        viewModelScope.launch {
            musicRepository.customPlaylistsWithCoverFlow.collect { _customPlaylists.value = it }
        }
        // 待同步红心数量：进入曲库与每次云端同步后刷新，让用户看得到「还有几条没上云」
        refreshPendingLikeSyncCount()
        viewModelScope.launch {
            accountRepository.lastSyncTimeMs.collect { refreshPendingLikeSyncCount() }
        }
    }

    /** 手动触发云端资料与收藏/歌单/专辑/歌手全量同步。 */
    fun syncCloudNow() {
        viewModelScope.launch {
            val ok = accountRepository.syncAllFromCloud(attemptRefresh = true)
            refreshPendingLikeSyncCount()
            AppToastManager.show(if (ok) "已同步 QQ 音乐云端曲库" else "请先登录 QQ 音乐账号")
        }
    }

    /** 退出当前 QQ 音乐账号。 */
    fun logoutAccount() {
        viewModelScope.launch {
            accountRepository.logout()
            AppToastManager.show("已退出 QQ 音乐账号")
        }
    }

    /** 删除自建歌单。 */
    fun deleteCloudPlaylist(dirId: Int) {
        accountRepository.deleteCloudPlaylist(dirId) { ok ->
            AppToastManager.show(if (ok) "歌单已删除" else "删除失败，请稍后重试")
        }
    }

    /** 直接向自建歌单添加单曲（登录态直写账号歌单并同步本地缓存）。 */
    fun addSongToCloudPlaylist(playlist: CloudPlaylist, item: PlaylistItem) {
        // dirId 缺失（旧接口字段名对不上 / 服务端未下发）时不能静默 return ——
        // 用户会以为「点了没反应」。明确提示，让问题可见。
        if (playlist.dirId <= 0) {
            AppToastManager.show("「${playlist.title}」缺少云端目录 ID，无法添加")
            return
        }
        accountRepository.addSongToCloudPlaylist(playlist.dirId, item) { ok ->
            AppToastManager.show(
                if (ok) "已添加到「${playlist.title}」" else "添加失败，请稍后重试",
            )
        }
    }

    /** 关注 / 取消关注云端歌手。 */
    fun toggleFollowArtist(singerMid: String, follow: Boolean, onDone: (Boolean) -> Unit = {}) {
        accountRepository.toggleFollowArtist(singerMid, follow) { ok ->
            if (ok) {
                AppToastManager.show(if (follow) "已关注该歌手" else "已取消关注")
            } else {
                AppToastManager.show("操作失败，请先登录 QQ 音乐")
            }
            onDone(ok)
        }
    }

    /** 收藏 / 取消收藏在线歌单到 QQ 音乐云端。 */
    fun toggleCollectOnlinePlaylist(dissId: String, save: Boolean) {
        accountRepository.toggleCollectOnlinePlaylist(dissId, save) { ok ->
            if (ok) {
                AppToastManager.show(if (save) "已同步收藏到 QQ 音乐" else "已取消云端收藏")
            }
        }
    }

    /** 收藏 / 取消收藏专辑到 QQ 音乐云端。 */
    fun toggleCollectAlbum(albumId: Long, save: Boolean) {
        accountRepository.toggleCollectAlbum(albumId, save) { ok ->
            if (ok) {
                AppToastManager.show(if (save) "已同步收藏专辑到 QQ 音乐" else "已取消云端收藏专辑")
            } else {
                AppToastManager.show("专辑云端收藏暂未就绪或请先登录")
            }
        }
    }

    /** 轻量探活当前登录凭证状态。 */
    fun checkCredentialStatus() {
        accountRepository.checkCredentialStatus()
    }

    /** 刷新账号主页洞察（音响力等级、勋章、音乐基因）。 */
    fun refreshAccountInsights() {
        accountRepository.refreshAccountInsights()
    }

    /** 刷新不喜欢 / 推荐屏蔽列表。 */
    fun refreshDislikeList(category: DislikeCategory? = null) {
        accountRepository.refreshDislikeList(category)
    }

    /** 刷新关注的人与粉丝列表。 */
    fun refreshSocialRelations() {
        accountRepository.refreshSocialRelations()
    }

    /** 刷新好友听歌日榜与音响力成长任务。 */
    fun refreshFriendRankAndTasks() {
        accountRepository.refreshFriendRankAndTasks()
    }

    /** 为好友听歌榜好友点赞 / 取消点赞。 */
    fun toggleLikeFriendRank(uin: String) {
        accountRepository.toggleLikeFriendRank(uin) { ok ->
            if (!ok) AppToastManager.show("点赞失败，请稍后重试")
        }
    }

    /** 刷新 QQ 音乐私信与音乐人消息会话列表。 */
    fun refreshPrivateSessions() {
        accountRepository.refreshPrivateSessions()
    }

    /** 加载单个私信会话的消息记录。 */
    fun loadPrivateMessages(sessionId: String, userId: String) {
        accountRepository.loadPrivateMessages(sessionId, userId)
    }

    /** 在私信会话中发送文本消息，并在发送失败/受限时把服务端提示反馈给用户。 */
    fun sendPrivateMessage(
        session: PrivateMessageSessionSummary,
        content: String,
        onComplete: (Boolean) -> Unit = {},
    ) {
        accountRepository.sendPrivateMessage(session, content) { result ->
            if (!result.success) {
                AppToastManager.show(
                    result.tip.ifBlank { "发送失败，对方可能暂不支持接收私信" },
                )
            } else if (result.tip.isNotBlank()) {
                AppToastManager.show(result.tip)
            }
            onComplete(result.success)
        }
    }

    /** 一键将全部私信设为已读。 */
    fun markAllPrivateMessagesRead() {
        accountRepository.markAllPrivateMessagesRead { ok ->
            AppToastManager.show(if (ok) "已全部标为已读" else "操作失败，请稍后重试")
        }
    }

    /** 从不喜欢列表中移除条目（恢复推荐）。 */
    fun removeDislikeItem(category: DislikeCategory, id: Long) {
        accountRepository.setDislike(category, id, dislike = false) { ok ->
            AppToastManager.show(if (ok) "已移出不喜欢列表" else "操作失败，请稍后重试")
        }
    }

    /** 标记单曲为不喜欢 / 减少推荐。 */
    fun dislikeSong(songmid: String) {
        accountRepository.dislikeSongByMid(songmid) { ok ->
            AppToastManager.show(if (ok) "已减少同类推荐" else "操作失败，请先登录 QQ 音乐")
        }
    }

    /** 清空全部不喜欢歌曲。 */
    fun clearAllDislikedSongs() {
        accountRepository.clearAllDislikedSongs { ok ->
            AppToastManager.show(if (ok) "已清空不喜欢歌曲" else "清空失败，请稍后重试")
        }
    }

    fun createCustomPlaylist(name: String) {
        viewModelScope.launch {
            val localId = musicRepository.createCustomPlaylist(name)
            if (accountRepository.isLoggedIn && localId > 0L) {
                // 建好立刻在账号下建同名歌单并绑定 dirId：否则之后加的歌无法同步
                accountRepository.createCloudPlaylistAndBind(localId, name) { ok ->
                    if (ok) AppToastManager.show("已新建歌单「$name」")
                }
            }
        }
    }

    fun createPlaylistWithSong(name: String, song: PlaylistItem) {
        viewModelScope.launch {
            val playlistId = musicRepository.createCustomPlaylist(name)
            if (playlistId > 0) {
                musicRepository.addSongToPlaylist(playlistId, song)
                if (accountRepository.isLoggedIn) {
                    accountRepository.createCloudPlaylistAndBind(playlistId, name) { ok ->
                        if (ok) accountRepository.pushPlaylistTracksToCloud(
                            localPlaylistId = playlistId,
                            songmids = listOf(song.songmid),
                            add = true,
                        )
                    }
                }
                AppToastManager.show("已新建「$name」并添加")
            } else {
                AppToastManager.show("新建歌单失败")
            }
        }
    }

    fun importSongsToNewPlaylist(name: String, songs: List<PlaylistItem>) {
        viewModelScope.launch {
            val playlistId = musicRepository.createCustomPlaylist(name)
            if (playlistId > 0) {
                musicRepository.addSongsToPlaylist(playlistId, songs)
                if (accountRepository.isLoggedIn) {
                    val onlineIds = songs.map { it.songmid }.filter { !com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(it) }
                    accountRepository.createCloudPlaylistAndBind(playlistId, name) { ok ->
                        if (ok) accountRepository.pushPlaylistTracksToCloud(playlistId, onlineIds, add = true)
                    }
                }
            }
        }
    }

    fun getSongsInPlaylistFlow(playlistId: Long): Flow<List<PlaylistItem>> {
        return musicRepository.getSongsInPlaylistFlow(playlistId)
    }

    fun importQQPlaylist(url: String, onResult: (String?, Int) -> Unit) {
        viewModelScope.launch {
            try {
                val result = playlistProtocol.getPlaylistSongs(url) ?: run {
                    onResult(null, 0)
                    return@launch
                }
                val name = result.first
                val songs = result.second
                if (songs.isEmpty()) {
                    onResult(null, 0)
                    return@launch
                }
                val playlistId = musicRepository.createCustomPlaylist(name).takeIf { it > 0 } ?: run {
                    onResult(null, 0)
                    return@launch
                }
                val items = songs.map { it.toPlaylistItem() }
                musicRepository.addSongsToPlaylist(playlistId, items)
                onResult(name, items.size)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("LibraryViewModel", "获取歌单失败", e)
                onResult(null, 0)
            }
        }
    }

    fun deleteCustomPlaylist(id: Long) {
        viewModelScope.launch {
            musicRepository.deleteCustomPlaylist(id)
        }
    }

    fun addSongToPlaylist(playlistId: Long, item: PlaylistItem) {
        viewModelScope.launch {
            musicRepository.addSongToPlaylist(playlistId, item)
            accountRepository.pushPlaylistTracksToCloud(playlistId, listOf(item.songmid), add = true)
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songmid: String) {
        viewModelScope.launch {
            musicRepository.removeSongFromPlaylist(playlistId, songmid)
            accountRepository.pushPlaylistTracksToCloud(playlistId, listOf(songmid), add = false)
        }
    }

    fun removeSongsFromPlaylist(playlistId: Long, songmids: List<String>) {
        if (songmids.isEmpty()) return
        viewModelScope.launch {
            val n = musicRepository.removeSongsFromPlaylist(playlistId, songmids)
            accountRepository.pushPlaylistTracksToCloud(playlistId, songmids, add = false)
            AppToastManager.show("已移除 $n 首")
        }
    }

    /** 写回本人云端自建歌单曲目顺序（`SeqSonglist`）。 */
    fun reorderCloudPlaylist(
        dirId: Int,
        tid: Long,
        songs: List<com.ianmusica.android.domain.Song>,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (dirId <= 0 || songs.isEmpty()) {
            onResult(false)
            return
        }
        accountRepository.reorderCloudPlaylistByMids(
            dirId = dirId,
            tid = tid,
            songmids = songs.map { it.id },
            onResult = { ok ->
                AppToastManager.show(if (ok) "歌单排序已同步到云端" else "保存排序失败，请稍后重试")
                onResult(ok)
            },
        )
    }

    /** 保存本地自建歌单拖拽排序（若已绑定云端歌单，同步写回 QQ 音乐云端）。 */
    fun reorderLocalPlaylist(playlistId: Long, songs: List<com.ianmusica.android.domain.Song>) {
        if (playlistId <= 0L || songs.isEmpty()) return
        viewModelScope.launch {
            val mids = songs.map { it.id }
            musicRepository.reorderPlaylistSongs(playlistId, mids)
            val entity = musicRepository.getPlaylistEntity(playlistId)
            val cloudDirId = entity?.cloudDirId ?: 0
            val cloudTid = entity?.cloudDissId?.toLongOrNull() ?: 0L
            if (accountRepository.isLoggedIn && cloudDirId > 0) {
                accountRepository.reorderCloudPlaylistByMids(cloudDirId, cloudTid, mids) { ok ->
                    AppToastManager.show(if (ok) "歌单排序已保存并同步" else "本地排序已保存")
                }
            } else {
                AppToastManager.show("歌单排序已保存")
            }
        }
    }

    /** 批量取消收藏并同步写回 QQ 音乐云端「我喜欢」（未登录/失败自动入队待补推）。 */
    fun removeFavorites(songmids: List<String>) {
        if (songmids.isEmpty()) return
        viewModelScope.launch {
            val n = musicRepository.removeFavorites(songmids)
            val onlineIds = songmids.filter { it.isNotBlank() && !com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(it) }
            if (onlineIds.isEmpty()) {
                AppToastManager.show("已取消收藏 $n 首")
                return@launch
            }
            accountRepository.pushLikeChangesToCloud(onlineIds, liked = false) { ok ->
                AppToastManager.show(
                    when {
                        ok -> "已取消收藏 $n 首并同步云端"
                        accountRepository.isLoggedIn -> "已本地取消收藏 $n 首，云端稍后自动重试"
                        else -> "已本地取消收藏 $n 首，登录后自动同步云端"
                    },
                )
            }
        }
    }

    fun removeRecentSongs(songmids: List<String>) {
        if (songmids.isEmpty()) return
        viewModelScope.launch {
            val n = musicRepository.removeRecentSongs(songmids)
            AppToastManager.show("已移除 $n 首")
        }
    }
}
