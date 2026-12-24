package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.CommentBizType
import com.ianmusica.android.domain.CommentSortType
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 覆盖本轮真实 API 补齐的核心协议解析与业务类型路由：
 * - 分组排行榜（巅峰榜/地区榜/特色榜/全球榜）与地区新碟解析；
 * - 歌手按类型筛选专辑列表解析；
 * - 专辑/歌单评论 `BizType=2/3` 参数构造与数字 ID 直通；
 * - 账号关注/粉丝列表、好友听歌日榜与音响力成长任务解析。
 */
class FeatureParityExpansionTest {

    private val transport: HttpTransport = mockk(relaxed = true)
    private val appPrefs: AppPreferences = mockk(relaxed = true)
    private val parser = QQMusicJsonParser(appPrefs)

    @Test
    fun parseToplistGroups_preservesGroupsSongsAndHttpsCovers() {
        val protocol = PlaylistProtocol(transport, appPrefs, parser)
        val root = JSONObject(
            """
            {
              "req_1": {
                "data": {
                  "group": [
                    {
                      "groupName": "巅峰榜",
                      "toplist": [
                        {
                          "topId": 4,
                          "title": "流行指数榜",
                          "mbFrontPicUrl": "http://y.gtimg.cn/top4.jpg",
                          "listenNum": 123456,
                          "song": [
                            {"title": "晴天", "singerName": "周杰伦"},
                            {"title": "稻香", "singerName": "周杰伦"}
                          ]
                        }
                      ]
                    },
                    {
                      "groupName": "全球榜",
                      "toplist": [
                        {
                          "topId": 108,
                          "title": "美国公告牌榜",
                          "frontPicUrl": "https://y.gtimg.cn/top108.jpg",
                          "listenNum": 98765,
                          "song": []
                        }
                      ]
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        )

        val groups = protocol.parseToplistGroups(root)
        assertEquals(2, groups.size)
        assertEquals("巅峰榜", groups[0].groupName)
        assertEquals(4, groups[0].toplists[0].id)
        assertEquals("https://y.gtimg.cn/top4.jpg", groups[0].toplists[0].coverUrl)
        assertEquals(123456L, groups[0].toplists[0].listenCount)
        assertEquals(2, groups[0].toplists[0].topSongs.size)
        assertEquals("全球榜", groups[1].groupName)
        assertEquals("美国公告牌榜", groups[1].toplists[0].title)
    }

    @Test
    fun parseNewAlbums_extractsMidNameArtistDateAndDeduplicates() {
        val protocol = PlaylistProtocol(transport, appPrefs, parser)
        val root = JSONObject(
            """
            {
              "req_1": {
                "data": {
                  "albums": [
                    {
                      "mid": "001ALBUM",
                      "name": "Midnights",
                      "release_time": "2022-10-21",
                      "singers": [{"name": "Taylor Swift"}]
                    },
                    {
                      "mid": "001ALBUM",
                      "name": "Midnights",
                      "release_time": "2022-10-21",
                      "singers": [{"name": "Taylor Swift"}]
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        )

        val albums = protocol.parseNewAlbums(root)
        assertEquals(1, albums.size)
        assertEquals("001ALBUM", albums[0].id)
        assertEquals("Midnights", albums[0].name)
        assertEquals("Taylor Swift", albums[0].artist)
        assertEquals("2022-10-21", albums[0].date)
    }

    @Test
    fun parseArtistAlbumsMusicu_extractsFilteredAlbumsAndDeduplicates() {
        val protocol = AlbumArtistProtocol(transport, parser)
        val root = JSONObject(
            """
            {
              "albums": {
                "data": {
                  "albumList": [
                    {"albumMid": "002EP1", "albumName": "寻找周杰伦", "publishDate": "2003-11-11", "totalNum": 2},
                    {"albumMid": "002EP1", "albumName": "寻找周杰伦", "publishDate": "2003-11-11", "totalNum": 2},
                    {"albumMid": "002EP2", "albumName": "霍元甲", "publishDate": "2006-01-20", "totalNum": 2}
                  ]
                }
              }
            }
            """.trimIndent(),
        )

        val albums = protocol.parseArtistAlbumsMusicu(root, singermid = "0025NhlN2yWrP4", artistName = "周杰伦")
        assertEquals(2, albums.size)
        assertEquals("002EP1", albums[0].id)
        assertEquals("寻找周杰伦", albums[0].name)
        assertEquals("周杰伦", albums[0].artist)
        assertEquals("002EP2", albums[1].id)
    }

    @Test
    fun commentProtocol_supportsAlbumAndPlaylistBizTypesWithoutSongLookup() = runBlocking {
        val protocol = CommentProtocol(transport, parser)
        assertEquals("8217", protocol.resolveNumericBizId("8217", CommentBizType.ALBUM))
        assertEquals("7538219012", protocol.resolveNumericBizId("7538219012", CommentBizType.PLAYLIST))
        assertNull(protocol.resolveNumericBizId("not_numeric", CommentBizType.ALBUM))

        val albumParam = protocol.buildMusicuCommentParam(
            bizType = CommentBizType.ALBUM,
            numericId = "8217",
            page = 1,
            num = 20,
            sortType = CommentSortType.HOT,
            cursor = "",
        )
        assertEquals(2, albumParam.getInt("BizType"))
        assertEquals("8217", albumParam.getString("BizId"))

        val playlistParam = protocol.buildMusicuCommentParam(
            bizType = CommentBizType.PLAYLIST,
            numericId = "7538219012",
            page = 2,
            num = 20,
            sortType = CommentSortType.LATEST,
            cursor = "seq99",
        )
        assertEquals(3, playlistParam.getInt("BizType"))
        assertEquals("7538219012", playlistParam.getString("BizId"))
        assertEquals(1, playlistParam.getInt("PageNum"))
        assertEquals("seq99", playlistParam.getString("LastCommentSeqNo"))
    }

    @Test
    fun parseRelationUsers_extractsFollowingAndFansList() {
        val protocol = QQUserCloudProtocol(transport, appPrefs, parser)
        val data = JSONObject(
            """
            {
              "Total": 42,
              "HasMore": true,
              "List": [
                {
                  "MID": "u1",
                  "EncUin": "ow6z7e4z",
                  "Name": "乐迷小明",
                  "Desc": "听歌十年",
                  "AvatarUrl": "http://thirdqq.qlogo.cn/g?b=1",
                  "FanNum": 128,
                  "IsFollow": true
                },
                {
                  "MID": "u1",
                  "EncUin": "ow6z7e4z",
                  "Name": "乐迷小明",
                  "Desc": "重复项应去重",
                  "AvatarUrl": "",
                  "FanNum": 128,
                  "IsFollow": true
                }
              ]
            }
            """.trimIndent(),
        )

        val page = protocol.parseRelationUsers(data)
        assertEquals(42, page.total)
        assertTrue(page.hasMore)
        assertEquals(1, page.users.size)
        assertEquals("乐迷小明", page.users[0].name)
        assertEquals("https://thirdqq.qlogo.cn/g?b=1", page.users[0].avatarUrl)
        assertEquals(128, page.users[0].fanCount)
        assertTrue(page.users[0].isFollow)
    }

    @Test
    fun parseFriendListenRank_andSoundPowerTasks_extractExpectedFields() {
        val protocol = QQUserCloudProtocol(transport, appPrefs, parser)
        val rankData = JSONObject(
            """
            {
              "my_rank_no": 2,
              "my_play_time": 4200,
              "my_like_num": 5,
              "has_more": 0,
              "rankno": 1001,
              "ranks": [
                {
                  "uin": "10086",
                  "nick": "好友A",
                  "pic": "http://thirdqq.qlogo.cn/a.jpg",
                  "play_time": 7200,
                  "like_num": 12,
                  "like_status": 1,
                  "no": 1,
                  "spInfo": {"level": 6, "name": "S6"}
                }
              ]
            }
            """.trimIndent(),
        )
        val rank = protocol.parseFriendListenRank(rankData)
        assertEquals(2, rank.myRankNo)
        assertEquals(4200, rank.myPlaySeconds)
        assertEquals(5, rank.myLikeCount)
        assertFalse(rank.hasMore)
        assertEquals(1, rank.entries.size)
        assertEquals("好友A", rank.entries[0].nickname)
        assertEquals("https://thirdqq.qlogo.cn/a.jpg", rank.entries[0].avatarUrl)
        assertEquals("S6", rank.entries[0].levelName)
        assertTrue(rank.entries[0].isLiked)

        val tasksData = JSONObject(
            """
            {
              "retCode": 0,
              "taskModules": [
                {
                  "tasks": [
                    {
                      "taskID": "t1",
                      "taskName": "每日听歌 30 分钟",
                      "taskDesc": "累计有效播放 30 分钟",
                      "rewardDesc": "+20 音响力",
                      "finishNum": 30,
                      "totalNum": 30,
                      "status": 2
                    },
                    {
                      "taskID": "t2",
                      "taskName": "分享一首好歌",
                      "taskDesc": "给好友分享音乐",
                      "rewardDesc": "+10 音响力",
                      "finishNum": 0,
                      "totalNum": 1,
                      "status": 1
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
        )
        val tasks = protocol.parseSoundPowerTasks(tasksData)
        assertEquals(2, tasks.size)
        assertTrue(tasks[0].completed)
        assertEquals("+20 音响力", tasks[0].rewardText)
        assertFalse(tasks[1].completed)
        assertEquals(0, tasks[1].currentCount)
        assertEquals(1, tasks[1].targetCount)
    }
}
