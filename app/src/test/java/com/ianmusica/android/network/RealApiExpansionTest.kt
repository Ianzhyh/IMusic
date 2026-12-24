package com.ianmusica.android.network

import io.mockk.mockk
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 新增真实 QQ 音乐 API 解析器纯 JVM 单测：
 * - `MvService.MvInfoProServer.GetSingerMvList`（歌手 MV 分栏）
 * - `music.musichallSinger.SingerList.GetSingerListIndex`（发现页歌手广场）
 * - `music.globalComment.SongTsComment.GetSongTsCmList`（精彩时刻评论）
 * - `music.globalComment.CommentCountSrv.GetCmCount`（评论数角标）
 * - `music.musicasset.MVFavRead.getMyFavMV_v2`（云端收藏 MV）
 */
class RealApiExpansionTest {

    private val albumArtistProtocol = AlbumArtistProtocol(
        transport = mockk(relaxed = true),
        jsonParser = QQMusicJsonParser(mockk(relaxed = true)),
    )
    private val mvProtocol = MvProtocol(
        musicuClient = mockk(relaxed = true),
        jsonParser = QQMusicJsonParser(mockk(relaxed = true)),
    )

    @Test
    fun `parseArtistMvsMusicu parses live GetSingerMvList payload and formats publish date`() {
        val raw = JSONObject(
            """
            {
              "mv": {
                "code": 0,
                "data": {
                  "total": 10427,
                  "list": [
                    {
                      "vid": "w0026q7f01a",
                      "title": "晴天",
                      "duration": 317,
                      "playcnt": 120703630,
                      "pubdate": 1059408000,
                      "picurl": "http://y.gtimg.cn/music/photo_new/T015R640x360M10300061J2t0b0PPW.jpg"
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        )
        val page = albumArtistProtocol.parseArtistMvsMusicu(raw, artistName = "周杰伦", start = 0, count = 20)
        assertEquals(10427, page.total)
        assertTrue(page.hasMore)
        assertEquals(1, page.items.size)
        val mv = page.items.first()
        assertEquals("w0026q7f01a", mv.vid)
        assertEquals("晴天", mv.title)
        assertEquals("周杰伦", mv.artist)
        assertEquals(317, mv.durationSeconds)
        assertEquals(120703630L, mv.playCount)
        assertTrue(mv.coverUrl.startsWith("https://"))
        assertTrue(mv.publishDate.startsWith("2003-"))
    }

    @Test
    fun `parseSingerPlazaMusicu parses live GetSingerListIndex payload and upgrades cover`() {
        val raw = JSONObject(
            """
            {
              "singers": {
                "code": 0,
                "data": {
                  "total": 6808,
                  "singerlist": [
                    {
                      "singer_mid": "0025NhlN2yWrP4",
                      "singer_name": "周杰伦",
                      "singer_pic": "http://y.gtimg.cn/music/photo_new/T001R300x300M0000025NhlN2yWrP4.webp"
                    },
                    {
                      "singer_mid": "001BLpXF2DyJe2",
                      "singer_name": "林俊杰",
                      "singer_pic": ""
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        )
        val page = albumArtistProtocol.parseSingerPlazaMusicu(raw, sin = 0, limit = 40)
        assertEquals(6808, page.total)
        assertTrue(page.hasMore)
        assertEquals(2, page.items.size)
        assertEquals("0025NhlN2yWrP4", page.items[0].id)
        assertEquals("周杰伦", page.items[0].name)
        assertTrue(page.items[0].coverUrl.startsWith("https://"))
        assertTrue(page.items[1].coverUrl.contains("001BLpXF2DyJe2"))
    }

    @Test
    fun `parseMomentComments joins MapCmExt nick, avatar, praiseNum and normalizes timestamp`() {
        val raw = JSONObject(
            """
            {
              "moment": {
                "code": 0,
                "data": {
                  "HasMore": 1,
                  "NextPos": "cursor_next_1",
                  "CmList": [
                    {
                      "CmId": "cm_1",
                      "Content": "前奏一响起青春就回来了",
                      "PubTime": 1595503012,
                      "PraiseNum": 0,
                      "ReplyCnt": 113,
                      "SongTsElems": [{"S": 0, "E": 4, "Ts": 84000}]
                    },
                    {
                      "CmId": "cm_2",
                      "Content": "副歌太好听",
                      "PubTime": 1595503050,
                      "PraiseNum": 12,
                      "ReplyCnt": 2,
                      "SongTsElems": [{"S": 0, "E": 3, "Ts": 125}]
                    }
                  ],
                  "MapCmExt": {
                    "cm_1": {
                      "Nick": "乐迷一号",
                      "Avatar": "http://thirdqq.qlogo.cn/avatar1",
                      "PraiseNum": 635,
                      "IsPraised": 1
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        )
        val page = CommentJson.parseMomentComments(raw, "moment")
        assertTrue(page.hasMore)
        assertEquals("cursor_next_1", page.nextCursor)
        assertEquals(2, page.comments.size)

        val first = page.comments[0]
        assertEquals("乐迷一号", first.nickname)
        assertEquals("https://thirdqq.qlogo.cn/avatar1", first.avatarUrl)
        assertEquals(635, first.likedCount)
        assertTrue(first.isLiked)
        assertEquals(84, first.momentSeconds)

        val second = page.comments[1]
        assertEquals(125, second.momentSeconds)
        assertFalse(second.isLiked)
    }

    @Test
    fun `parseCommentCount extracts count_view and falls back to formatted count`() {
        val withView = JSONObject(
            """{"cmCount":{"code":0,"data":{"response":{"count":411842,"count_view":"40w+"}}}}""",
        )
        assertEquals("40w+", CommentJson.parseCommentCount(withView, "cmCount"))

        val withoutView = JSONObject(
            """{"cmCount":{"code":0,"data":{"response":{"count":12500,"count_view":""}}}}""",
        )
        assertEquals("1.3w", CommentJson.parseCommentCount(withoutView, "cmCount"))

        assertEquals("", CommentJson.parseCommentCount(JSONObject(), "cmCount"))
    }

    @Test
    fun `parseFavMvList parses getMyFavMV_v2 mvlist items with https cover and favorite flag`() {
        val data = JSONObject(
            """
            {
              "mvlist": [
                {
                  "vid": "v00123abc",
                  "title": "以父之名",
                  "singerName": "周杰伦",
                  "picUrl": "http://y.gtimg.cn/music/photo_new/T015R640x360M000v00123abc.jpg",
                  "playcount": 987654,
                  "publish_date": 1059408000,
                  "duration": 342
                }
              ]
            }
            """.trimIndent(),
        )
        val list = mvProtocol.parseFavMvList(data)
        assertEquals(1, list.size)
        val mv = list.first()
        assertEquals("v00123abc", mv.vid)
        assertEquals("以父之名", mv.title)
        assertEquals("周杰伦", mv.artist)
        assertEquals(987654L, mv.playCount)
        assertEquals(342, mv.durationSeconds)
        assertTrue(mv.isFavorite)
        assertTrue(mv.coverUrl.startsWith("https://"))
    }
}
