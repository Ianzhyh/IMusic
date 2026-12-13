package com.ianmusica.android.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [DynamicCoverProtocol] 纯解析与安全校验单测（20+ 边界场景）。
 */
class DynamicCoverProtocolTest {

    // ==================== extractAlbumMidFromCoverUrl ====================

    @Test
    fun `extractAlbumMidFromCoverUrl 正确提取 T002 专辑 MID 并忽略单曲图 T062`() {
        assertEquals(
            "001ZaCQY2OxVMg",
            DynamicCoverProtocol.extractAlbumMidFromCoverUrl(
                "https://y.gtimg.cn/music/photo_new/T002R800x800M000001ZaCQY2OxVMg.jpg",
            ),
        )
        assertEquals(
            "001ZaCQY2OxVMg",
            DynamicCoverProtocol.extractAlbumMidFromCoverUrl(
                "https://y.gtimg.cn/music/photo_new/T002M000001ZaCQY2OxVMg_1.jpg",
            ),
        )
        assertEquals(
            "",
            DynamicCoverProtocol.extractAlbumMidFromCoverUrl(
                "https://y.gtimg.cn/music/photo_new/T062R300x300M000001abc.jpg",
            ),
        )
        assertEquals("", DynamicCoverProtocol.extractAlbumMidFromCoverUrl(""))
    }

    // ==================== parseAlbumCoverCandidates ====================

    @Test
    fun `parseAlbumCoverCandidates 按优先级收集去重且过滤非法 VID`() {
        val basicInfo = JSONObject(
            """
            {
              "dynamicCoverVid": "vidDynamic01",
              "headVideoVid": "vidDynamic01",
              "headMediaList": [
                {"vid": ""},
                {"vid": "bad/vid?x=1"},
                {"vid": "vidHead02", "width": 1080, "height": 1080},
                {"vid": "vidHead03", "width": 1080, "height": 1440},
                {"vid": "vidHead04", "width": 1080, "height": 1440},
                {"vid": "vidHead05", "width": 1080, "height": 1440}
              ]
            }
            """.trimIndent(),
        )
        val vids = DynamicCoverProtocol.parseAlbumCoverCandidates(basicInfo)
        assertEquals("最多取 4 个候选", 4, vids.size)
        assertEquals(listOf("vidDynamic01", "vidHead02", "vidHead03", "vidHead04"), vids.map { it.vid })
        assertTrue("1080x1080 应标记为方形", vids[1].square)
        assertTrue("1080x1440 应标记为竖版", !vids[2].square)
    }

    @Test
    fun `parseAlbumCoverCandidates 空对象安全返回空列表`() {
        assertTrue(DynamicCoverProtocol.parseAlbumCoverCandidates(null).isEmpty())
        assertTrue(DynamicCoverProtocol.parseAlbumCoverCandidates(JSONObject("{}")).isEmpty())
    }

    // ==================== parseSongCoverCandidates ====================

    @Test
    fun `parseSongCoverCandidates 提取 vs 25 与 vs 10 并返回 albumMid 兜底`() {
        val vs = (0..26).map { idx ->
            when (idx) {
                10 -> "squareVid10"
                25 -> "portraitVid25"
                else -> ""
            }
        }
        val trackInfo = JSONObject().apply {
            put("vs", org.json.JSONArray(vs))
            put("album", JSONObject().put("mid", "alb009"))
        }
        val (vids, albumMid) = DynamicCoverProtocol.parseSongCoverCandidates(trackInfo)
        assertEquals("alb009", albumMid)
        assertEquals(listOf("portraitVid25", "squareVid10"), vids.map { it.vid })
        assertTrue(!vids[0].square)
        assertTrue(vids[1].square)
    }

    @Test
    fun `parseSongCoverCandidates 数组长度不足 26 不越界`() {
        val trackInfo = JSONObject(
            """{"vs":["a","b","c"],"album":{"mid":"alb001"}}""",
        )
        val (vids, albumMid) = DynamicCoverProtocol.parseSongCoverCandidates(trackInfo)
        assertTrue(vids.isEmpty())
        assertEquals("alb001", albumMid)
    }

    // ==================== sanitizeCoverMp4Url ====================

    @Test
    fun `sanitizeCoverMp4Url 仅放行官方 tencentmusic mp4 并强制升级 HTTPS`() {
        assertEquals(
            "https://mv.stream.tencentmusic.com/a/b/demo.mp4?dis_k=1",
            DynamicCoverProtocol.sanitizeCoverMp4Url("http://mv.stream.tencentmusic.com/a/b/demo.mp4?dis_k=1"),
        )
        assertNull("非官方域名必须拒绝", DynamicCoverProtocol.sanitizeCoverMp4Url("https://evil.example/a.mp4"))
        assertNull("伪造后缀域名必须拒绝", DynamicCoverProtocol.sanitizeCoverMp4Url("https://fakestream.tencentmusic.com/a.mp4"))
        assertNull("非 mp4 路径必须拒绝", DynamicCoverProtocol.sanitizeCoverMp4Url("https://mv.stream.tencentmusic.com/a.m3u8"))
        assertNull("含 userinfo 必须拒绝", DynamicCoverProtocol.sanitizeCoverMp4Url("https://u:p@mv.stream.tencentmusic.com/a.mp4"))
        assertNull("非常规端口必须拒绝", DynamicCoverProtocol.sanitizeCoverMp4Url("https://mv.stream.tencentmusic.com:8080/a.mp4"))
    }

    // ==================== parseMvUrls & selectBest ====================

    @Test
    fun `parseMvUrls 过滤 code=2000 空壳_普通 MV(videoType=0)_超长宣传片(超过120s)并按清晰度降序`() {
        val data = JSONObject(
            """
            {
              "vCover": {
                "duration": 4,
                "mp4": [
                  {"code": 2000, "videoType": 8, "filetype": 60, "freeflow_url": ["http://a.stream.tencentmusic.com/4k.mp4"]},
                  {"code": 0, "videoType": 0, "filetype": 40, "duration": 240, "freeflow_url": ["http://a.stream.tencentmusic.com/mv.mp4"]},
                  {"code": 0, "videoType": 8, "filetype": 40, "duration": 180, "freeflow_url": ["http://a.stream.tencentmusic.com/promo.mp4"]},
                  {"code": 0, "videoType": 8, "filetype": 30, "duration": 4, "width": 720, "height": 960, "freeflow_url": ["http://a.stream.tencentmusic.com/720.mp4"]},
                  {"code": 0, "videoType": 8, "filetype": 40, "duration": 4, "width": 1080, "height": 1440, "url": ["http://a.stream.tencentmusic.com/1080.mp4"]}
                ]
              }
            }
            """.trimIndent(),
        )
        val map = DynamicCoverProtocol.parseMvUrls(data, listOf("vCover"))
        val list = map["vCover"]
        assertNotNull(list)
        assertEquals(2, list!!.size)
        assertEquals(40, list[0].filetype)
        assertEquals("https://a.stream.tencentmusic.com/1080.mp4", list[0].url)
        assertEquals(30, list[1].filetype)
    }

    @Test
    fun `selectBest 按竖版优先选出最优高清动态封面`() {
        val candidates = listOf(
            DynamicCoverVid("vSq", square = true, source = "song_vs_10"),
            DynamicCoverVid("vPort", square = false, source = "song_vs_25"),
        )
        val map = mapOf(
            "vSq" to listOf(
                DynamicCoverSource("vSq", "https://a.stream.tencentmusic.com/sq.mp4", 40, 1080, 1080, 3),
            ),
            "vPort" to listOf(
                DynamicCoverSource("vPort", "https://a.stream.tencentmusic.com/port.mp4", 30, 720, 960, 4),
            ),
        )
        val portraitPick = DynamicCoverProtocol.selectBest(map, candidates, preferSquare = false)
        assertEquals("vPort", portraitPick?.vid)

        val squarePick = DynamicCoverProtocol.selectBest(map, candidates, preferSquare = true)
        assertEquals("vSq", squarePick?.vid)
    }
}
