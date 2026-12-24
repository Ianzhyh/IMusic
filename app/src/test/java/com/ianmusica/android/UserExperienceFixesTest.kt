package com.ianmusica.android

import androidx.media3.common.PlaybackException
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.domain.TimedSongMid
import com.ianmusica.android.domain.UnifiedPlaylistMerger
import com.ianmusica.android.network.HttpTransport
import com.ianmusica.android.network.QQMusicJsonParser
import com.ianmusica.android.network.QQUserCloudProtocol
import com.ianmusica.android.network.QqMusicLinkResolver
import com.ianmusica.android.playback.PlaybackErrorHandler
import com.ianmusica.android.ui.main.MiniPlayerPagerSyncAction
import com.ianmusica.android.ui.main.resolveMiniPlayerPagerSyncAction
import io.mockk.mockk
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 覆盖本轮 6 项核心体验修复的 JVM 单元测试：
 * 1. 音响力/今日听歌时长/勋章/音乐基因容错解析；
 * 2. 迷你播放器 HorizontalPager 居中偏移归零决策；
 * 3. 登录无缝云端 + 本地去重合并（按最新时间）与退出回退本地；
 * 4. 播放失败/音质不可用自动逐级降级换音质；
 * 5. 搜索历史单条删除纯逻辑。
 */
class UserExperienceFixesTest {

    private fun newProtocol(): QQUserCloudProtocol = QQUserCloudProtocol(
        transport = mockk(relaxed = true),
        appPreferences = mockk(relaxed = true),
        jsonParser = mockk(relaxed = true),
    )

    // ── 1. 音响力 / 今日听歌时长 / 勋章 / 音乐基因解析容错 ──

    @Test
    fun parseSoundPowerResponse_succeedsWhenOnlyTodayListenOrMedalsPresent() {
        val protocol = newProtocol()
        val powerData = JSONObject().apply {
            put("today_lt", 1845)
            put("medalNum", 3)
        }
        val medalData = JSONObject().apply {
            put("MedalCnt", 3)
            put(
                "medal_list",
                JSONArray().put(
                    JSONObject().apply {
                        put("picUrl", "http://y.qq.com/medal/1.png")
                        put("Scheme", "qqmusic://medal/1")
                    },
                ),
            )
        }

        val profile = protocol.parseSoundPowerResponse(powerData, medalData)
        assertNotNull(profile)
        assertEquals(1845, profile!!.todayListenSeconds)
        assertEquals(3, profile.medalCount)
        assertEquals(1, profile.medals.size)
        assertEquals("https://y.qq.com/medal/1.png", profile.medals.first().picUrl)
    }

    @Test
    fun parseSoundPowerResponse_returnsNullWhenBothNodesEmpty() {
        val protocol = newProtocol()
        assertNull(protocol.parseSoundPowerResponse(JSONObject(), JSONObject()))
        assertNull(protocol.parseSoundPowerResponse(null, null))
    }

    @Test
    fun parseMusicGeneResponse_supportsFallbackTopLevelKeys() {
        val protocol = newProtocol()
        val data = JSONObject().apply {
            put("Tags", JSONArray().put("华语流行").put("R&B").put("独立摇滚"))
            put(
                "Report",
                JSONArray().put(
                    JSONObject().apply {
                        put("CardTitle", "深夜常听")
                        put("Summary", "本周深夜听歌 6 次")
                    },
                ),
            )
        }

        val summary = protocol.parseMusicGeneResponse(data)
        assertNotNull(summary)
        assertEquals(listOf("华语流行", "R&B", "独立摇滚"), summary!!.tags)
        assertEquals(listOf("深夜常听" to "本周深夜听歌 6 次"), summary.reportHighlights)
    }

    // ── 2. 迷你播放器 HorizontalPager 偏移归零决策 ──

    @Test
    fun miniPlayerPagerSync_snapsWhenResidualOffsetStuckOnSamePage() {
        val action = resolveMiniPlayerPagerSyncAction(
            targetIndex = 2,
            playlistSize = 10,
            currentPage = 2,
            settledPage = 2,
            currentPageOffsetFraction = -0.34f,
            playlistChanged = false,
        )
        assertEquals(MiniPlayerPagerSyncAction.SNAP, action)
    }

    @Test
    fun miniPlayerPagerSync_returnsNoneWhenExactAligned() {
        val action = resolveMiniPlayerPagerSyncAction(
            targetIndex = 2,
            playlistSize = 10,
            currentPage = 2,
            settledPage = 2,
            currentPageOffsetFraction = 0.0001f,
            playlistChanged = false,
        )
        assertEquals(MiniPlayerPagerSyncAction.NONE, action)
    }

    @Test
    fun miniPlayerPagerSync_animatesForAdjacentTrackAndSnapsForJumpOrPlaylistChange() {
        assertEquals(
            MiniPlayerPagerSyncAction.ANIMATE,
            resolveMiniPlayerPagerSyncAction(
                targetIndex = 3,
                playlistSize = 10,
                currentPage = 2,
                settledPage = 2,
                currentPageOffsetFraction = 0f,
                playlistChanged = false,
            ),
        )
        assertEquals(
            MiniPlayerPagerSyncAction.SNAP,
            resolveMiniPlayerPagerSyncAction(
                targetIndex = 7,
                playlistSize = 10,
                currentPage = 2,
                settledPage = 2,
                currentPageOffsetFraction = 0f,
                playlistChanged = false,
            ),
        )
        assertEquals(
            MiniPlayerPagerSyncAction.SNAP,
            resolveMiniPlayerPagerSyncAction(
                targetIndex = 1,
                playlistSize = 8,
                currentPage = 0,
                settledPage = 0,
                currentPageOffsetFraction = 0f,
                playlistChanged = true,
            ),
        )
        assertEquals(
            MiniPlayerPagerSyncAction.NONE,
            resolveMiniPlayerPagerSyncAction(
                targetIndex = 0,
                playlistSize = 0,
                currentPage = 0,
                settledPage = 0,
                currentPageOffsetFraction = 0f,
                playlistChanged = false,
            ),
        )
    }

    // ── 3. 云端无缝优先、去重合并、退出回退本地 ──

    @Test
    fun unifiedPlaylists_loggedInDeduplicatesCloudAndLocalByDirIdDissIdAndName() {
        val local = listOf(
            PlaylistCard(id = 1, name = "开车必听", coverUrl = "", songCount = 5, cloudDirId = 12),
            PlaylistCard(id = 2, name = "  深夜循环 ", coverUrl = "", songCount = 8, cloudDirId = 0),
            PlaylistCard(id = 3, name = "纯本地离线列表", coverUrl = "", songCount = 3, cloudDirId = 0),
        )
        val cloudCreated = listOf(
            CloudPlaylist(dissId = "1001", dirId = 12, title = "开车必听（已改名）", songCount = 12, isOwned = true),
            CloudPlaylist(dissId = "1002", dirId = 15, title = "深夜循环", songCount = 20, isOwned = true),
        )
        val cloudCollected = listOf(
            CloudPlaylist(dissId = "2001", dirId = 0, title = "官方精选", songCount = 30, isOwned = false),
        )

        val loggedIn = UnifiedPlaylistMerger.resolveVisiblePlaylists(
            isLoggedIn = true,
            localPlaylists = local,
            cloudCreated = cloudCreated,
            cloudCollected = cloudCollected,
        )
        assertEquals(2, loggedIn.createdCloud.size)
        assertEquals(1, loggedIn.collectedCloud.size)
        assertEquals(listOf("纯本地离线列表"), loggedIn.unmergedLocal.map { it.name })
        assertEquals(4, loggedIn.totalCount)

        val loggedOut = UnifiedPlaylistMerger.resolveVisiblePlaylists(
            isLoggedIn = false,
            localPlaylists = local,
            cloudCreated = cloudCreated,
            cloudCollected = cloudCollected,
        )
        assertTrue(loggedOut.createdCloud.isEmpty())
        assertTrue(loggedOut.collectedCloud.isEmpty())
        assertEquals(3, loggedOut.unmergedLocal.size)
        assertEquals(3, loggedOut.totalCount)
    }

    @Test
    fun mergeRecentByNewestTimestamp_picksNewestPlayAcrossCloudAndLocal() {
        val cloud = listOf(
            TimedSongMid("song_cloud_new", 3000L),
            TimedSongMid("song_shared", 1000L),
            TimedSongMid("song_cloud_old", 500L),
        )
        val local = listOf(
            TimedSongMid("song_local_newest", 4000L),
            TimedSongMid("song_shared", 2500L),
        )

        val merged = UnifiedPlaylistMerger.mergeRecentByNewestTimestamp(
            cloudEntries = cloud,
            localEntries = local,
            maxCount = 10,
        )
        assertEquals(
            listOf("song_local_newest", "song_cloud_new", "song_shared", "song_cloud_old"),
            merged,
        )
    }

    // ── 4. 自动音质降级阶梯与错误判定 ──

    @Test
    fun nextLowerQuality_stepsStrictlyDownFromMasterToLowAndStops() {
        // 从 MASTER 一路降级到最低档 LOW。
        // 只跳过**确实解不出声**的档位：.mp4（DTS:X / 杜比全景声）与 .nac（私有编码）。
        // 多声道空间音频（全景声 5.1/7.1）是可直接解码的 ogg/flac，保留在链上。
        val chain = buildList {
            var q: AudioQuality? = AudioQuality.MASTER
            while (q != null) {
                add(q)
                q = AudioQuality.nextLowerQuality(q)
            }
        }
        assertEquals(
            listOf(
                AudioQuality.MASTER,
                AudioQuality.ATMOS_71,
                AudioQuality.ATMOS,
                AudioQuality.HIRES,
                AudioQuality.OGG_640,
                AudioQuality.LOSSLESS,
                AudioQuality.VERY_HIGH,
                AudioQuality.HIGH,
                AudioQuality.STANDARD,
                AudioQuality.LOW,
            ),
            chain,
        )
        assertNull(AudioQuality.nextLowerQuality(AudioQuality.LOW))
        // 降级链中不得出现加密档或不可播放档
        assertTrue(chain.none { it.encrypted })
        assertTrue("降级链不应包含 .mp4 / .nac 等不可播放档", chain.all { it.playable })
    }

    @Test
    fun errorHandler_identifiesQualityFallbackEligibleErrors() {
        val handler = PlaybackErrorHandler()
        assertTrue(handler.shouldAttemptQualityFallback(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertTrue(handler.shouldAttemptQualityFallback(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertTrue(handler.shouldAttemptQualityFallback(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertTrue(handler.shouldAttemptQualityFallback(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(handler.shouldAttemptQualityFallback(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertTrue(handler.shouldAttemptQualityFallback(PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
        assertFalse(handler.shouldAttemptQualityFallback(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(handler.shouldAttemptQualityFallback(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
    }

    @Test
    fun vkeysWaterfall_highTiersCascadeDownToStandard() {
        val resolver = QqMusicLinkResolver()
        assertEquals(listOf(14, 11, 10, 8, 6, 4), resolver.vkeysQualityWaterfall(AudioQuality.MASTER))
        assertEquals(listOf(13, 11, 10, 8, 6, 4), resolver.vkeysQualityWaterfall(AudioQuality.ATMOS))
        assertEquals(listOf(11, 10, 8, 6, 4), resolver.vkeysQualityWaterfall(AudioQuality.HIRES))
        assertEquals(listOf(10, 8, 6, 4), resolver.vkeysQualityWaterfall(AudioQuality.LOSSLESS))
        assertEquals(listOf(8, 6, 4), resolver.vkeysQualityWaterfall(AudioQuality.VERY_HIGH))
        assertEquals(listOf(6, 8, 4), resolver.vkeysQualityWaterfall(AudioQuality.HIGH))
        assertEquals(listOf(4, 6, 8), resolver.vkeysQualityWaterfall(AudioQuality.STANDARD))
        assertEquals(listOf(4, 8), resolver.vkeysQualityWaterfall(AudioQuality.LOW))
        // 加密档第三方无法解密，直接走无损链条
        assertEquals(listOf(10, 8, 6, 4), resolver.vkeysQualityWaterfall(AudioQuality.VINYL))
    }

    // ── 5. 搜索历史单条删除 ──

    @Test
    fun removeSearchHistoryEntry_removesOnlyTargetAndPreservesOrder() {
        val initial = listOf("周杰伦", "陶喆", "林俊杰", "方大同")
        assertEquals(
            listOf("周杰伦", "林俊杰", "方大同"),
            AppPreferences.removeSearchHistoryEntry(initial, "陶喆"),
        )
        assertEquals(
            initial,
            AppPreferences.removeSearchHistoryEntry(initial, "不存在"),
        )
        assertEquals(
            emptyList<String>(),
            AppPreferences.removeSearchHistoryEntry(listOf("唯一项"), "唯一项"),
        )
    }
}
