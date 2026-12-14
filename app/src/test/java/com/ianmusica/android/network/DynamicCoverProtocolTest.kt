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
        assertEquals(DynamicCoverAspect.SQUARE_1_1, squarePick?.resolvedAspect())
        assertEquals(DynamicCoverAspect.PORTRAIT_3_4, portraitPick?.resolvedAspect())
    }

    // ==================== Apple Music 公开动态封面兜底解析 ====================

    @Test
    fun `sanitizeAppleMvodUrl 与 sanitizeAppleAlbumPageUrl 严格放行官方 HTTPS 域`() {
        val goodM3u8 = "https://mvod.itunes.apple.com/itunes-assets/HLSMusic112/v4/aa/bb/cc/P517_default.m3u8"
        assertEquals(goodM3u8, DynamicCoverProtocol.sanitizeAppleMvodUrl(goodM3u8))
        assertNull(DynamicCoverProtocol.sanitizeAppleMvodUrl("http://mvod.itunes.apple.com/a.m3u8"))
        assertNull(DynamicCoverProtocol.sanitizeAppleMvodUrl("https://evil.apple.com/a.m3u8"))
        assertNull(DynamicCoverProtocol.sanitizeAppleMvodUrl("https://mvod.itunes.apple.com/a.mp4"))

        val goodPage = "https://music.apple.com/hk/album/midnights/1649434004?uo=4"
        assertEquals(goodPage, DynamicCoverProtocol.sanitizeAppleAlbumPageUrl(goodPage))
        assertNull(DynamicCoverProtocol.sanitizeAppleAlbumPageUrl("https://music.apple.com/hk/artist/taylor/159260351"))
        assertNull(DynamicCoverProtocol.sanitizeAppleAlbumPageUrl("https://evil.example/album/123"))
    }

    @Test
    fun `parseAppleMusicEditorialVideos 准确区分 3比4 竖版与 1比1 方形 m3u8`() {
        val html = """
            {"squareVideoArtwork":{"video":"https://mvod.itunes.apple.com/itunes-assets/HLSMusic112/v4/11/square.m3u8"},
             "tallVideoArtwork":{"video":"https://mvod.itunes.apple.com/itunes-assets/HLSMusic122/v4/22/tall.m3u8"}}
        """.trimIndent()
        val parsed = DynamicCoverProtocol.parseAppleMusicEditorialVideos(html)
        assertEquals(
            "https://mvod.itunes.apple.com/itunes-assets/HLSMusic112/v4/11/square.m3u8",
            parsed.squareUrl,
        )
        assertEquals(
            "https://mvod.itunes.apple.com/itunes-assets/HLSMusic122/v4/22/tall.m3u8",
            parsed.tallUrl,
        )
    }

    @Test
    fun `pickBestItunesAlbumUrl 兼容简繁匹配并拒绝跨歌手误配`() {
        val searchJson = JSONObject(
            """
            {
              "results": [
                {
                  "artistName": "Other Artist",
                  "collectionName": "最偉大的作品",
                  "collectionViewUrl": "https://music.apple.com/hk/album/fake/999"
                },
                {
                  "artistName": "周杰倫",
                  "collectionName": "最偉大的作品",
                  "collectionViewUrl": "https://music.apple.com/hk/album/greatest-works/1631067617"
                }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(
            "https://music.apple.com/hk/album/greatest-works/1631067617",
            DynamicCoverProtocol.pickBestItunesAlbumUrl(
                searchJson = searchJson,
                albumName = "最伟大的作品",
                songTitle = "最伟大的作品",
                artist = "周杰伦",
            ),
        )
        assertNull(
            "无关歌手不得命中",
            DynamicCoverProtocol.pickBestItunesAlbumUrl(
                searchJson = searchJson,
                albumName = "完全不同的专辑",
                songTitle = "无关歌曲",
                artist = "未知歌手",
            ),
        )
    }

    @Test
    fun `parseSongCoverMetadata 从 track_info 补齐 albumName songTitle artist`() {
        val trackInfo = JSONObject(
            """
            {
              "name": "最伟大的作品",
              "album": {"mid": "alb123", "name": "最伟大的作品"},
              "singer": [{"name": "周杰伦"}],
              "vs": []
            }
            """.trimIndent(),
        )
        val lookup = DynamicCoverProtocol.parseSongCoverMetadata(trackInfo)
        assertEquals("alb123", lookup.albumMid)
        assertEquals("最伟大的作品", lookup.albumName)
        assertEquals("最伟大的作品", lookup.songTitle)
        assertEquals("周杰伦", lookup.artist)
    }

    @Test
    fun `pickTopItunesAlbumUrls 繁简归一化与复合艺名命中且完整专辑优先于 Single`() {
        val searchJson = JSONObject(
            """
            {
              "results": [
                {
                  "artistName": "鄧紫棋",
                  "collectionName": "启示录 - Single",
                  "collectionViewUrl": "https://music.apple.com/hk/album/revelation-single/111"
                },
                {
                  "artistName": "鄧紫棋",
                  "collectionName": "启示录",
                  "collectionViewUrl": "https://music.apple.com/hk/album/revelation/1641502284"
                },
                {
                  "artistName": "張學友",
                  "collectionName": "驚嘆號",
                  "collectionViewUrl": "https://music.apple.com/hk/album/exclamation/222"
                }
              ]
            }
            """.trimIndent(),
        )
        val gemUrls = DynamicCoverProtocol.pickTopItunesAlbumUrls(
            searchJson = searchJson,
            albumName = "启示录",
            songTitle = "GLORIA",
            artist = "G.E.M. 邓紫棋",
            maxResults = 2,
        )
        assertEquals(2, gemUrls.size)
        assertEquals("https://music.apple.com/hk/album/revelation/1641502284", gemUrls[0])

        val jackyUrl = DynamicCoverProtocol.pickBestItunesAlbumUrl(
            searchJson = searchJson,
            albumName = "惊叹号",
            songTitle = "惊叹号",
            artist = "张学友",
        )
        assertEquals("https://music.apple.com/hk/album/exclamation/222", jackyUrl)
    }

    @Test
    fun `parseAppleMusicEditorialVideos 在超长 previewFrame 上下文下仍精准识别 tallVideoArtwork`() {
        val longPreview = "x".repeat(900)
        val html = """
            {"tallVideoArtwork":{"dictionary":{"motionDetailTall":{"previewFrame":{"url":"$longPreview"},
             "video":"https://mvod.itunes.apple.com/itunes-assets/HLSMusic116/v4/aa/tall_far.m3u8"}}}}
        """.trimIndent()
        val parsed = DynamicCoverProtocol.parseAppleMusicEditorialVideos(html)
        assertEquals(
            "https://mvod.itunes.apple.com/itunes-assets/HLSMusic116/v4/aa/tall_far.m3u8",
            parsed.tallUrl,
        )
    }

    @Test
    fun `pickTopItunesAlbumUrls 单曲同名专辑反查时优先命中母专辑而非 Remix 或 Acoustic Single`() {
        val songSearchJson = JSONObject(
            """
            {
              "results": [
                {
                  "artistName": "Ed Sheeran",
                  "collectionName": "Shape of You (Acoustic) - Single",
                  "trackName": "Shape of You (Acoustic)",
                  "collectionViewUrl": "https://music.apple.com/us/album/shape-of-you-acoustic/1202046656?i=1202046879"
                },
                {
                  "artistName": "Ed Sheeran",
                  "collectionName": "÷ (Deluxe)",
                  "trackName": "Shape of You",
                  "collectionViewUrl": "https://music.apple.com/us/album/shape-of-you/1193701079?i=1193701392"
                }
              ]
            }
            """.trimIndent(),
        )
        val urls = DynamicCoverProtocol.pickTopItunesAlbumUrls(
            searchJson = songSearchJson,
            albumName = "Shape of You",
            songTitle = "Shape of You",
            artist = "Ed Sheeran",
            maxResults = 2,
        )
        assertEquals(
            "https://music.apple.com/us/album/shape-of-you/1193701079?i=1193701392",
            urls.firstOrNull(),
        )
    }

    @Test
    fun `cleanQueryArtist 去除括号中文译名且仅保留主歌手`() {
        assertEquals("Ed Sheeran", DynamicCoverProtocol.cleanQueryArtist("Ed Sheeran (艾德·希兰)"))
        assertEquals("Coldplay", DynamicCoverProtocol.cleanQueryArtist("Coldplay（酷玩乐队） / BTS"))
        assertEquals("G.E.M. 邓紫棋", DynamicCoverProtocol.cleanQueryArtist("G.E.M. 邓紫棋 / 周杰伦"))
    }

    @Test
    fun `parseAppleMusicCnSearchUrls 从国区网页内嵌 JSON 精准召回母专辑并过滤衍生版与翻唱歌手`() {
        val html = """
            <html><body>
            <script type="application/json" id="serialized-server-data">
            [
              {
                "data": {
                  "sections": [
                    {
                      "items": [
                        {
                          "title": "Shape of You (Acoustic) - Single",
                          "subtitleLinks": [{"title": "专辑 · Ed Sheeran"}],
                          "contentDescriptor": {"kind": "album", "url": "https://music.apple.com/cn/album/shape-of-you-acoustic-single/1202046656"}
                        },
                        {
                          "title": "Shape of You",
                          "subtitleLinks": [{"title": "歌曲 · Vitamin String Quartet"}],
                          "contentDescriptor": {"kind": "song", "url": "https://music.apple.com/cn/album/shape-of-you/999999?i=999998"}
                        },
                        {
                          "title": "Shape of You",
                          "subtitleLinks": [{"title": "歌曲 · Ed Sheeran"}],
                          "contentDescriptor": {"kind": "song", "url": "https://music.apple.com/cn/album/shape-of-you/1193701079?i=1193701392"}
                        },
                        {
                          "title": "÷ (Deluxe)",
                          "subtitleLinks": [{"title": "专辑 · Ed Sheeran"}],
                          "contentDescriptor": {"kind": "album", "url": "https://music.apple.com/cn/album/deluxe/1193701079"}
                        },
                        {
                          "title": "Shape of You (Live)",
                          "subtitleLinks": [{"title": "歌曲 · Ed Sheeran"}],
                          "contentDescriptor": {"kind": "song", "url": "https://music.apple.com/cn/album/shape-of-you-live/1784250923?i=1784251799"}
                        }
                      ]
                    }
                  ]
                }
              }
            ]
            </script>
            </body></html>
        """.trimIndent()
        val urls = DynamicCoverProtocol.parseAppleMusicCnSearchUrls(
            html = html,
            albumName = "Shape of You",
            songTitle = "Shape of You",
            artist = "Ed Sheeran (艾德·希兰)",
            maxResults = 3,
        )
        assertTrue("应过滤翻唱歌手", urls.none { it.contains("999999") })
        assertEquals(
            "母专辑 1193701079 应居首位并自动去掉 ?i= 参数",
            "https://music.apple.com/cn/album/shape-of-you/1193701079",
            urls.firstOrNull(),
        )
        assertEquals("同一专辑 ID 不应重复出现", 1, urls.count { it.contains("1193701079") })
    }

    @Test
    fun `parseAppleMusicCnSearchUrls 同时保留 Viva La Vida 多版专辑供按序探测动图`() {
        val html = """
            <script type="application/json" id="serialized-server-data">
            {"items":[
              {"title":"Viva la Vida","subtitleLinks":[{"title":"歌曲 · Coldplay"}],
               "contentDescriptor":{"kind":"song","url":"https://music.apple.com/cn/album/viva-la-vida/1122778377?i=1122778616"}},
              {"title":"Viva La Vida or Death and All His Friends","subtitleLinks":[{"title":"专辑 · Coldplay"}],
               "contentDescriptor":{"kind":"album","url":"https://music.apple.com/cn/album/viva-la-vida-or-death-and-all-his-friends/1122773394"}},
              {"title":"Viva la Vida","subtitleLinks":[{"title":"歌曲 · Vitamin String Quartet"}],
               "contentDescriptor":{"kind":"song","url":"https://music.apple.com/cn/album/viva-la-vida/292602821?i=292602829"}}
            ]}
            </script>
        """.trimIndent()
        val urls = DynamicCoverProtocol.parseAppleMusicCnSearchUrls(
            html = html,
            albumName = "Viva la Vida",
            songTitle = "Viva La Vida",
            artist = "Coldplay",
            maxResults = 3,
        )
        assertEquals(2, urls.size)
        assertTrue(urls.any { it.contains("1122773394") })
        assertTrue(urls.any { it.contains("1122778377") })
        assertTrue(urls.none { it.contains("292602821") })
    }
}
