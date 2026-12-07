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
import com.ianmusica.android.domain.ListenRankEntry
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.QQUserProfile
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

    /** 云端删除自建歌单。 */
    fun deleteCloudPlaylist(dirId: Int) {
        accountRepository.deleteCloudPlaylist(dirId) { ok ->
            AppToastManager.show(if (ok) "已从云端删除歌单" else "云端删除失败")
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

    fun createCustomPlaylist(name: String) {
        viewModelScope.launch {
            val localId = musicRepository.createCustomPlaylist(name)
            if (accountRepository.isLoggedIn && localId > 0L) {
                // 建好立刻在云端建同名歌单并绑定 dirId：否则之后往本地歌单加的歌永远上不了云
                accountRepository.createCloudPlaylistAndBind(localId, name) { ok ->
                    if (ok) AppToastManager.show("「$name」已同步到 QQ 音乐云端")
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
                    val onlineIds = songs.map { it.songmid }.filter { !it.startsWith("local_") }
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
                val playlistId = musicRepository.createCustomPlaylist(name).takeIf { it > 0 } ?: return@launch
                val items = songs.map { it.toPlaylistItem() }
                musicRepository.addSongsToPlaylist(playlistId, items)
                onResult(name, items.size)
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

    /** 批量取消收藏并同步写回 QQ 音乐云端「我喜欢」（未登录/失败自动入队待补推）。 */
    fun removeFavorites(songmids: List<String>) {
        if (songmids.isEmpty()) return
        viewModelScope.launch {
            val n = musicRepository.removeFavorites(songmids)
            val onlineIds = songmids.filter { it.isNotBlank() && !it.startsWith("local_") }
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
