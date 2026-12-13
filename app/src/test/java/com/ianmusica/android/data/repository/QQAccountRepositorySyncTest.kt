package com.ianmusica.android.data.repository

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.local.PendingLikeSyncEntity
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.PendingOpType
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.network.QQMusicJsonParser
import com.ianmusica.android.network.QQUserCloudProtocol
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * 账号云同步的**失败路径**语义。
 *
 * 核心承诺：用户的「喜欢」和歌单内容在弱网/未登录/凭据过期时只能延后同步，不能静默丢失；
 * 且绝不能在未绑定云端歌单时对着 dirId=0 发写请求。
 */
class QQAccountRepositorySyncTest {

    private lateinit var appPreferences: AppPreferences
    private lateinit var cloudProtocol: QQUserCloudProtocol
    private lateinit var musicRepository: MusicRepository
    private lateinit var jsonParser: QQMusicJsonParser
    private lateinit var scope: CoroutineScope
    private lateinit var repository: QQAccountRepository

    @Before
    fun setup() {
        appPreferences = mockk(relaxed = true)
        every { appPreferences.cookieStateFlow } returns MutableStateFlow("")
        cloudProtocol = mockk(relaxed = true)
        musicRepository = mockk(relaxed = true)
        jsonParser = mockk(relaxed = true)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        repository = QQAccountRepository(appPreferences, cloudProtocol, musicRepository, jsonParser, scope)
    }

    private fun loggedIn() {
        every { jsonParser.isLoggedIn() } returns true
        every { jsonParser.extractUin() } returns "12345"
    }

    @Test
    fun `未登录时红心变更落盘入队而不是丢弃`() = runTest {
        every { jsonParser.isLoggedIn() } returns false

        repository.pushLikeChangeToCloud("003abc", liked = true)

        coVerify(exactly = 1) { musicRepository.enqueuePendingLikeSync("003abc", true) }
        coVerify(exactly = 0) { cloudProtocol.syncLikeSong(any(), any()) }
    }

    @Test
    fun `已登录且写回成功时出队`() = runTest {
        loggedIn()
        coEvery { cloudProtocol.syncLikeSong("003abc", true) } returns true

        repository.pushLikeChangeToCloud("003abc", liked = true)

        coVerify(exactly = 1) { musicRepository.removePendingLikeSync("003abc") }
        coVerify(exactly = 0) { musicRepository.enqueuePendingLikeSync(any(), any()) }
    }

    @Test
    fun `写回失败时入队等待补推`() = runTest {
        loggedIn()
        coEvery { cloudProtocol.syncLikeSong("003abc", false) } returns false

        repository.pushLikeChangeToCloud("003abc", liked = false)

        coVerify(exactly = 1) { musicRepository.enqueuePendingLikeSync("003abc", false) }
    }

    @Test
    fun `本地曲目既不入队也不打网络`() = runTest {
        loggedIn()

        repository.pushLikeChangeToCloud("local_999", liked = true)

        coVerify(exactly = 0) { musicRepository.enqueuePendingLikeSync(any(), any()) }
        coVerify(exactly = 0) { cloudProtocol.syncLikeSong(any(), any()) }
    }

    @Test
    fun `flush 成功的条目出队`() = runTest {
        loggedIn()
        coEvery { musicRepository.takePendingLikeSync(any(), any()) } returnsMany listOf(
            listOf(PendingLikeSyncEntity("003abc", liked = true, attempts = 0)),
            emptyList(),
        )
        coEvery { cloudProtocol.syncLikeSong("003abc", true) } returns true

        val synced = repository.flushPendingLikeSync()

        assertEquals(1, synced)
        coVerify(exactly = 1) { musicRepository.removePendingLikeSync("003abc") }
    }

    @Test
    fun `flush 全部失败时累加重试并停止空转`() = runTest {
        loggedIn()
        coEvery { musicRepository.takePendingLikeSync(any(), any()) } returns
            listOf(PendingLikeSyncEntity("003abc", liked = true, attempts = 0))
        coEvery { cloudProtocol.syncLikeSong("003abc", true) } returns false

        val synced = repository.flushPendingLikeSync()

        assertEquals(0, synced)
        coVerify(exactly = 1) { musicRepository.bumpPendingLikeSyncAttempt("003abc") }
        // 只取了一批就退出：整批都没成功说明云端仍不可用，继续循环只会刷爆重试次数
        coVerify(exactly = 1) { musicRepository.takePendingLikeSync(any(), any()) }
    }

    @Test
    fun `未登录时 flush 不去碰队列`() = runTest {
        every { jsonParser.isLoggedIn() } returns false

        assertEquals(0, repository.flushPendingLikeSync())
        coVerify(exactly = 0) { musicRepository.takePendingLikeSync(any(), any()) }
    }

    @Test
    fun `换账号后同时丢弃上一账号遗留的红心与通用写回队列`() = runTest {
        loggedIn()
        coEvery { musicRepository.takePendingLikeSync(any(), any()) } returns emptyList()
        coEvery { musicRepository.takePendingCloudOps(any(), any()) } returns emptyList()
        repository.flushPendingLikeSync() // 记录 uin=12345

        every { jsonParser.extractUin() } returns "67890"
        repository.flushPendingLikeSync()
        repository.flushPendingCloudOps()

        coVerify(exactly = 1) { musicRepository.clearPendingLikeSync() }
        coVerify(exactly = 1) { musicRepository.clearPendingCloudOps() }
    }

    @Test
    fun `歌单收藏与不喜欢写回失败时自动进入通用离线队列`() = runTest {
        loggedIn()
        coEvery { cloudProtocol.favPlaylistCloud("diss_1", true) } returns false
        coEvery { cloudProtocol.setDislike(DislikeCategory.SONGS, listOf(99L), true) } returns false
        coEvery { cloudProtocol.syncPlaylistTracks(3001, listOf("003abc"), true) } returns false

        repository.toggleCollectOnlinePlaylist("diss_1", save = true)
        repository.setDislike(DislikeCategory.SONGS, 99L, dislike = true)
        repository.addSongToCloudPlaylist(
            dirId = 3001,
            item = PlaylistItem(songmid = "003abc", title = "T", artist = "A", albumUrl = ""),
        )

        coVerify(exactly = 1) { musicRepository.enqueuePendingCloudOp(PendingOpType.PLAYLIST_FAV, "diss_1", true) }
        coVerify(exactly = 1) {
            musicRepository.enqueuePendingCloudOp(PendingOpType.DISLIKE, "99", true, DislikeCategory.SONGS.name)
        }
        coVerify(exactly = 1) { musicRepository.enqueuePendingCloudOp(PendingOpType.PLAYLIST_ADD, "3001:003abc", true) }
    }

    @Test
    fun `未绑定云端歌单时不发歌单写请求`() = runTest {
        loggedIn()
        coEvery { musicRepository.getPlaylistEntity(7L) } returns
            com.ianmusica.android.data.local.PlaylistEntity(id = 7L, name = "我的歌单", cloudDirId = 0)

        repository.pushPlaylistTracksToCloud(7L, listOf("003abc"), add = true)

        coVerify(exactly = 0) { cloudProtocol.syncPlaylistTracks(any(), any(), any()) }
    }

    @Test
    fun `已绑定云端歌单时增删歌写回对应 dirId`() = runTest {
        loggedIn()
        coEvery { musicRepository.getPlaylistEntity(7L) } returns
            com.ianmusica.android.data.local.PlaylistEntity(
                id = 7L,
                name = "我的歌单",
                cloudDirId = 3001,
                cloudDissId = "9988",
            )
        coEvery { cloudProtocol.syncPlaylistTracks(3001, listOf("003abc"), true) } returns true

        repository.pushPlaylistTracksToCloud(7L, listOf("003abc"), add = true)

        coVerify(exactly = 1) { cloudProtocol.syncPlaylistTracks(3001, listOf("003abc"), true) }
    }

    @Test
    fun `新建歌单后立刻绑定云端 dirId`() = runTest {
        loggedIn()
        coEvery { cloudProtocol.createCloudPlaylist("新歌单") } returns ("5566" to 4002)
        coEvery { cloudProtocol.fetchCloudCreatedPlaylists() } returns
            listOf(CloudPlaylist(dissId = "5566", dirId = 4002, title = "新歌单"))

        repository.createCloudPlaylistAndBind(9L, "新歌单")

        coVerify(exactly = 1) { musicRepository.bindPlaylistToCloud(9L, 4002, "5566") }
    }
}
