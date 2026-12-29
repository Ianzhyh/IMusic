package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.backup.BackupPlaylistRecord
import com.ianmusica.android.data.backup.BackupTrackRecord
import com.ianmusica.android.data.backup.LocalBackupSnapshot
import com.ianmusica.android.data.backup.decodeLocalBackupJson
import com.ianmusica.android.data.backup.encodeLocalBackupJson
import com.ianmusica.android.domain.AudioEffectSettings
import com.ianmusica.android.domain.EqPreset
import com.ianmusica.android.domain.HomeLayout
import com.ianmusica.android.domain.HomeModuleId
import com.ianmusica.android.domain.moveVisibleModule
import com.ianmusica.android.domain.toggleVisible
import com.ianmusica.android.playback.computeCrossfadeGain
import com.ianmusica.android.playback.shouldApplyInitialCrossfadeDuck
import com.ianmusica.android.playback.splitArtistNames
import com.ianmusica.android.ui.components.buildStableReorderKeys
import com.ianmusica.android.ui.components.computeReorderSwapLayoutDelta
import com.ianmusica.android.ui.components.moveElement
import io.mockk.mockk
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 覆盖多歌手解析缓存、拖拽排序移位算法、切歌平滑淡入淡出包络、JSON 备份还原与 QQ 音乐私信解析。
 */
class MultiArtistDragBackupMessagesTest {

    private val transport: HttpTransport = mockk(relaxed = true)
    private val appPrefs: AppPreferences = mockk(relaxed = true)
    private val parser = QQMusicJsonParser(appPrefs)

    @Test
    fun parseSongObject_retainsAllCollaboratingArtistsAndCachesAlbum() {
        val raw = JSONObject(
            """
            {
              "mid": "001COLLAB",
              "title": "千里之外",
              "singer": [
                {"mid": "0025NhlN2yWrP4", "name": "周杰伦"},
                {"mid": "001fNHEf1SFEFN", "name": "费玉清"}
              ],
              "album": {"mid": "002eFUFm2AJ7Ds", "name": "依然范特西"}
            }
            """.trimIndent(),
        )

        val song = parser.parseSongObject(raw)
        assertNotNull(song)
        assertEquals(2, song!!.artists.size)
        assertEquals("0025NhlN2yWrP4", song.artists[0].id)
        assertEquals("周杰伦", song.artists[0].name)
        assertEquals("001fNHEf1SFEFN", song.artists[1].id)
        assertEquals("费玉清", song.artists[1].name)

        val cachedArtists = parser.getCachedSongArtists("001COLLAB")
        assertEquals(2, cachedArtists.size)
        assertEquals("002eFUFm2AJ7Ds" to "依然范特西", parser.getCachedSongAlbum("001COLLAB"))
    }

    @Test
    fun splitArtistNames_handlesDelimitersAndDeduplicates() {
        assertEquals(listOf("周杰伦", "费玉清"), splitArtistNames("周杰伦 / 费玉清"))
        assertEquals(listOf("林俊杰", "蔡卓妍"), splitArtistNames("林俊杰、蔡卓妍"))
        assertEquals(listOf("Daft Punk", "Pharrell Williams"), splitArtistNames("Daft Punk feat. Pharrell Williams"))
        assertEquals(listOf("Coldplay"), splitArtistNames("Coldplay"))
        assertTrue(splitArtistNames("   ").isEmpty())
    }

    @Test
    fun moveElement_andMoveVisibleModule_reorderSafely() {
        assertEquals(listOf("B", "C", "A"), listOf("A", "B", "C").moveElement(0, 2))
        assertEquals(listOf("A", "B", "C"), listOf("A", "B", "C").moveElement(-1, 2))
        assertEquals(listOf("A", "B", "C"), listOf("A", "B", "C").moveElement(0, 9))

        val base = HomeLayout().toggleVisible(HomeModuleId.FREQUENT) // 隐藏第 2 个模块
        val beforeVisible = base.visibleModules.map { it.id }
        val moved = base.moveVisibleModule(0, 2)
        val afterVisible = moved.visibleModules.map { it.id }
        assertEquals(beforeVisible[0], afterVisible[2])
        assertEquals(beforeVisible[1], afterVisible[0])
        assertEquals(beforeVisible[2], afterVisible[1])
        assertFalse(moved.configFor(HomeModuleId.FREQUENT)!!.visible)
    }

    @Test
    fun dragReorderMath_handlesVariableHeightsAndDuplicateKeys() {
        // 等高带 10px 间距向下/向上交换
        assertEquals(110f, computeReorderSwapLayoutDelta(300, 100, 410, 100, movingDown = true), 0.01f)
        assertEquals(-110f, computeReorderSwapLayoutDelta(410, 100, 300, 100, movingDown = false), 0.01f)
        // 变高条目（current=100, target=160, gap=10）精确位移补偿
        assertEquals(170f, computeReorderSwapLayoutDelta(300, 100, 410, 160, movingDown = true), 0.01f)
        assertEquals(-170f, computeReorderSwapLayoutDelta(270, 100, 100, 160, movingDown = false), 0.01f)

        // 含重复歌曲 ID 的歌单生成唯一且确定性的稳定 key
        val keys = buildStableReorderKeys(listOf("m1", "m2", "m1", "m1"), prefix = "reorder_") { it }
        assertEquals(listOf("reorder_m1#0", "reorder_m2#0", "reorder_m1#1", "reorder_m1#2"), keys)
        assertEquals(4, keys.distinct().size)
    }

    @Test
    fun computeCrossfadeGain_rampsSmoothlyAtEdgesAndIsUnityInMiddle() {
        assertEquals(1f, computeCrossfadeGain(positionMs = 500L, durationMs = 200_000L, fadeSeconds = 0), 0.001f)
        // 曲目太短时不触发淡入淡出
        assertEquals(1f, computeCrossfadeGain(positionMs = 500L, durationMs = 10_000L, fadeSeconds = 5), 0.001f)
        // 曲首渐变
        val startGain = computeCrossfadeGain(positionMs = 0L, durationMs = 180_000L, fadeSeconds = 4)
        val midFadeIn = computeCrossfadeGain(positionMs = 2_000L, durationMs = 180_000L, fadeSeconds = 4)
        val steadyGain = computeCrossfadeGain(positionMs = 60_000L, durationMs = 180_000L, fadeSeconds = 4)
        val midFadeOut = computeCrossfadeGain(positionMs = 178_000L, durationMs = 180_000L, fadeSeconds = 4)
        assertTrue(startGain < midFadeIn)
        assertTrue(midFadeIn < steadyGain)
        assertEquals(1f, steadyGain, 0.001f)
        assertTrue(midFadeOut < 1f && midFadeOut > 0.5f)
    }

    @Test
    fun shouldApplyInitialCrossfadeDuck_skipsColdStartAndRestoredTrackAndTriggersOnRealTransition() {
        // 冷启动第一首歌（previousSongmid 为空）绝不可压低到 -22 dB
        assertFalse(shouldApplyInitialCrossfadeDuck("", "songA", crossfadeSeconds = 4, currentPositionMs = 0L))
        // 同一首歌重建或重连不压低音量
        assertFalse(shouldApplyInitialCrossfadeDuck("songA", "songA", crossfadeSeconds = 4, currentPositionMs = 0L))
        // 关闭交叉淡入淡出时不压低
        assertFalse(shouldApplyInitialCrossfadeDuck("songA", "songB", crossfadeSeconds = 0, currentPositionMs = 0L))
        // 断点续播（超过曲首淡入窗口）不压低
        assertFalse(shouldApplyInitialCrossfadeDuck("songA", "songB", crossfadeSeconds = 4, currentPositionMs = 45_000L))
        // 真实切歌到新曲开头才允许短时淡入
        assertTrue(shouldApplyInitialCrossfadeDuck("songA", "songB", crossfadeSeconds = 4, currentPositionMs = 0L))
        assertTrue(shouldApplyInitialCrossfadeDuck("songA", "songB", crossfadeSeconds = 4, currentPositionMs = 1_500L))
    }

    @Test
    fun localBackupJson_roundTripPreservesPlaylistsAndPreferences() {
        val original = LocalBackupSnapshot(
            exportedAtMs = 1700000000000L,
            playlists = listOf(
                BackupPlaylistRecord(
                    name = "深夜开车",
                    tracks = listOf(
                        BackupTrackRecord("m1", "夜曲", "周杰伦", "https://img/1.jpg", "m1"),
                        BackupTrackRecord("m2", "晴天", "周杰伦", "https://img/2.jpg", "m2"),
                    ),
                ),
            ),
            favorites = listOf(BackupTrackRecord("m1", "夜曲", "周杰伦")),
            themeMode = "dark",
            crossfadeSeconds = 4,
            fullBleedStaticCover = true,
            audioEffects = AudioEffectSettings(enabled = true, preset = EqPreset.VOCAL),
        )

        val encoded = encodeLocalBackupJson(original)
        val decoded = decodeLocalBackupJson(encoded)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.playlists.size)
        assertEquals("深夜开车", decoded.playlists[0].name)
        assertEquals(listOf("m1", "m2"), decoded.playlists[0].tracks.map { it.songmid })
        assertEquals(1, decoded.favorites.size)
        assertEquals("dark", decoded.themeMode)
        assertEquals(4, decoded.crossfadeSeconds)
        assertTrue(decoded.fullBleedStaticCover)
        assertEquals(EqPreset.VOCAL, decoded.audioEffects?.preset)

        assertNull(decodeLocalBackupJson("not-json"))
        assertNull(decodeLocalBackupJson("""{"version": 999}"""))
    }

    @Test
    fun parsePrivateMessages_extractsSessionsAndThreadItems() {
        val protocol = QQUserCloudProtocol(transport, appPrefs, parser)
        val sessionsData = JSONObject(
            """
            {
              "sessions": [
                {
                  "session_id": "s_100",
                  "new_msg_cnt": 3,
                  "sort_time": 1734000000,
                  "user": {
                    "uin": "8888",
                    "encrypt_uin": "enc888",
                    "nick": "周杰伦官方号",
                    "avatar": "http://thirdqq.qlogo.cn/u.jpg",
                    "identity": 2
                  },
                  "new_msg": {
                    "meta_data": {"title": "新单曲上线", "content": "点击抢先试听"}
                  }
                }
              ]
            }
            """.trimIndent(),
        )
        val sessions = protocol.parsePrivateMessageSessions(sessionsData)
        assertEquals(1, sessions.size)
        assertEquals("s_100", sessions[0].sessionId)
        assertEquals("周杰伦官方号", sessions[0].nickname)
        assertEquals("https://thirdqq.qlogo.cn/u.jpg", sessions[0].avatarUrl)
        assertEquals("点击抢先试听", sessions[0].previewText)
        assertEquals(3, sessions[0].unreadCount)
        assertTrue(sessions[0].isMusician)

        val messagesData = JSONObject(
            """
            {
              "messages": [
                {
                  "id": "msg_1",
                  "time": 1734000100,
                  "msg_type": 1,
                  "from_user": {"uin": "8888", "nick": "周杰伦官方号", "avatar": "http://a/1.jpg"},
                  "meta_data": {"title": "新歌速递", "content": "欢迎收听新歌！"}
                },
                {
                  "id": "msg_2",
                  "time": 1734000200,
                  "msg_type": 0,
                  "show_type": 0,
                  "from_user": {"uin": "12345", "nick": "我", "avatar": ""},
                  "meta_data": {"content": "太好听了"}
                },
                {
                  "id": "msg_sys",
                  "time": 1734000250,
                  "msg_type": 18,
                  "show_type": 1,
                  "from_user": {"uin": "12345", "nick": "我", "avatar": ""},
                  "meta_data": {"title": "对方也关注了你", "content": "对方也关注了你"}
                }
              ]
            }
            """.trimIndent(),
        )
        val messages = protocol.parsePrivateMessages(messagesData, selfUin = "12345")
        assertEquals(3, messages.size)
        assertFalse(messages[0].isSelf)
        assertEquals("新歌速递", messages[0].title)
        assertTrue(messages[1].isSelf)
        assertEquals(0, messages[1].msgType)
        assertEquals(0, messages[1].showType)
        assertEquals("太好听了", messages[1].content)
        assertEquals(18, messages[2].msgType)
        assertEquals(1, messages[2].showType)

        val sendOk = protocol.parseSendPrivateMessageResult(
            data = JSONObject(
                """
                {
                  "reason": 0,
                  "end_msg_seq": 99,
                  "messages": [
                    {
                      "id": "msg_99",
                      "time": 1734000300,
                      "sequence": 99,
                      "msg_type": 0,
                      "from_user": {"uin": "12345", "nick": "我"},
                      "meta_data": {"content": "你好！"}
                    }
                  ]
                }
                """.trimIndent(),
            ),
            code = 0,
            selfUin = "12345",
            fallbackContent = "你好！",
        )
        assertTrue(sendOk.success)
        assertEquals("msg_99", sendOk.sentMessage?.id)
        assertEquals("你好！", sendOk.sentMessage?.content)
        assertEquals(99L, sendOk.sentMessage?.sequence)
        assertTrue(sendOk.sentMessage?.isSelf == true)

        val sendBlocked = protocol.parseSendPrivateMessageResult(
            data = JSONObject("""{"reason": 1001, "tips": "对方暂未开启私信接收"}"""),
            code = 0,
            selfUin = "12345",
            fallbackContent = "hi",
        )
        assertFalse(sendBlocked.success)
        assertEquals("对方暂未开启私信接收", sendBlocked.tip)
    }
}
