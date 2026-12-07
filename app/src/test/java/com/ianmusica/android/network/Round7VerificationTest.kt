package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.ui.library.LibrarySongSortOrder
import com.ianmusica.android.ui.library.filterAndSortLibrarySongs
import com.ianmusica.android.ui.listen.formatFansCount
import io.mockk.mockk
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Round7VerificationTest {

    private val mockTransport: HttpTransport = mockk(relaxed = true)
    private val mockAppPreferences: AppPreferences = mockk(relaxed = true)
    private val jsonParser = QQMusicJsonParser(mockAppPreferences)
    private val userCloudProtocol = QQUserCloudProtocol(mockTransport, mockAppPreferences, jsonParser)
    private val albumArtistProtocol = AlbumArtistProtocol(mockTransport, jsonParser)

    @Test
    fun `CommentJson extracts SeqNo cursor and respects HasMore flag`() {
        val page1Json = JSONObject().apply {
            put("social", JSONObject().apply {
                put("code", 0)
                put("data", JSONObject().apply {
                    put("CommentList", JSONObject().apply {
                        put("Total", 1024)
                        put("HasMore", 1)
                        put("Comments", JSONArray().apply {
                            put(JSONObject().apply {
                                put("CmId", "c1")
                                put("SeqNo", "seq_100")
                                put("Nick", "用户A")
                                put("Content", "第一条乐评")
                                put("PubTime", 1700000100L)
                                put("PraiseNum", 55)
                            })
                            put(JSONObject().apply {
                                put("CmId", "c2")
                                put("SeqNo", "seq_200")
                                put("Nick", "用户B")
                                put("Content", "第二条乐评")
                                put("PubTime", 1700000200L)
                                put("PraiseNum", 12)
                            })
                        })
                    })
                })
            })
        }

        val page1 = CommentJson.parseMusicuComments(page1Json, "social")
        assertEquals(2, page1.comments.size)
        assertEquals(1024, page1.total)
        assertEquals("seq_200", page1.nextCursor)
        assertTrue(page1.hasMore)

        val lastPageJson = JSONObject().apply {
            put("social", JSONObject().apply {
                put("code", 0)
                put("data", JSONObject().apply {
                    put("CommentList", JSONObject().apply {
                        put("Total", 3)
                        put("HasMore", 0)
                        put("Comments", JSONArray().apply {
                            put(JSONObject().apply {
                                put("CmId", "c3")
                                put("SeqNo", "seq_300")
                                put("Nick", "用户C")
                                put("Content", "尾页乐评")
                                put("PubTime", 1700000300L)
                            })
                        })
                    })
                })
            })
        }
        val lastPage = CommentJson.parseMusicuComments(lastPageJson, "social")
        assertEquals(1, lastPage.comments.size)
        assertEquals("seq_300", lastPage.nextCursor)
        assertFalse(lastPage.hasMore)
    }

    @Test
    fun `QQUserCloudProtocol parseVipMembership maps SVIP, Green Diamond, Pay Pack and non-VIP`() {
        val svipJson = JSONObject().apply {
            put("HugeVip", 1)
            put("HugeYearFlag", 1)
            put("iCurLevel", 7)
        }
        val svip = userCloudProtocol.parseVipMembership(svipJson)
        assertNotNull(svip)
        assertEquals("年费超级会员 Lv.7", svip!!.label)
        assertEquals("https://y.qq.com/mediastyle/lv-icon/v10/svip/2x/nsvip7.png", svip.iconUrl)
        assertTrue(svip.isVip)
        assertTrue(svip.isSvip)
        assertEquals(7, svip.level)

        val greenDeluxeJson = JSONObject().apply {
            put("iVipFlag", 1)
            put("iSuperVip", 1)
            put("iYearFlag", 0)
            put("iCurLevel", 6)
        }
        val greenDeluxe = userCloudProtocol.parseVipMembership(greenDeluxeJson)
        assertNotNull(greenDeluxe)
        assertEquals("绿钻豪华版 Lv.6", greenDeluxe!!.label)
        assertEquals("https://y.qq.com/mediastyle/lv-icon/v10/vip/2x/svip6.png", greenDeluxe.iconUrl)
        assertTrue(greenDeluxe.isSvip)

        val yearPayJson = JSONObject().apply {
            put("ieight", 1)
            put("itwelve", 1)
            put("Ffbyear", 1)
            put("FfbLevel", 4)
        }
        val yearPay = userCloudProtocol.parseVipMembership(yearPayJson)
        assertNotNull(yearPay)
        assertEquals("年费豪华付费包 Lv.4", yearPay!!.label)
        assertEquals("https://y.qq.com/mediastyle/lv-icon/v10/pay/2x/yssui4.png", yearPay.iconUrl)
        assertFalse(yearPay.isSvip)

        assertNull(userCloudProtocol.parseVipMembership(JSONObject().put("iVipFlag", 0)))
        assertNull(userCloudProtocol.parseVipMembership(null))
    }

    @Test
    fun `QQUserCloudProtocol parseListenRankEntries parses ranked songs with listen counts`() {
        val root = JSONObject().apply {
            put("week", JSONObject().apply {
                put("code", 0)
                put("data", JSONObject().apply {
                    put("rank", JSONArray().apply {
                        put(JSONObject().apply {
                            put("listenCnt", 42)
                            put("track", JSONObject().apply {
                                put("mid", "001song")
                                put("title", "晴天")
                                put("singer", JSONArray().put(JSONObject().put("name", "周杰伦").put("mid", "0025NhlN2yWrP4")))
                                put("album", JSONObject().put("mid", "000MkMni19ClKG").put("name", "叶惠美"))
                            })
                        })
                        put(JSONObject().apply {
                            put("listenCnt", 42)
                            put("track", JSONObject().apply {
                                put("mid", "001song")
                                put("title", "晴天")
                                put("singer", JSONArray().put(JSONObject().put("name", "周杰伦")))
                            })
                        })
                        put(JSONObject().apply {
                            put("listenCnt", 15)
                            put("track", JSONObject().apply {
                                put("mid", "002song")
                                put("title", "稻香")
                                put("singer", JSONArray().put(JSONObject().put("name", "周杰伦")))
                            })
                        })
                    })
                })
            })
        }

        val entries = userCloudProtocol.parseListenRankEntries(root, "week")
        assertEquals(2, entries.size)
        assertEquals("001song", entries[0].song.id)
        assertEquals(42, entries[0].listenCount)
        assertEquals("002song", entries[1].song.id)
        assertEquals(15, entries[1].listenCount)
    }

    @Test
    fun `AlbumArtistProtocol parses musicu artist detail and VIP-HR-SQ badges`() {
        val detailRoot = JSONObject().apply {
            put("artist", JSONObject().apply {
                put("code", 0)
                put("data", JSONObject().apply {
                    put("singer_list", JSONArray().put(JSONObject().apply {
                        put("basic_info", JSONObject().put("name", "周杰伦"))
                        put("pic", JSONObject().put("pic", "http://y.gtimg.cn/music/photo_new/jay.jpg"))
                        put("ex_info", JSONObject().apply {
                            put("fans", 51_102_000L)
                            put("foreign_name", "Jay Chou")
                            put("area", "中国台湾")
                            put("birthday", "1979-01-18")
                            put("desc", "华语流行乐男歌手")
                            put("wiki", "<info><![CDATA[著名创作歌手]]></info>")
                        })
                    }))
                })
            })
            put("songsMeta", JSONObject().apply {
                put("data", JSONObject().put("totalNum", 1012))
            })
            put("albums", JSONObject().apply {
                put("data", JSONObject().apply {
                    put("total", 43)
                    put("albumList", JSONArray().put(JSONObject().apply {
                        put("albumMid", "000MkMni19ClKG")
                        put("albumName", "叶惠美")
                        put("publishDate", "2003-07-31")
                        put("totalNum", 11)
                    }))
                })
            })
        }

        val detail = albumArtistProtocol.parseArtistDetailMusicu(detailRoot, "0025NhlN2yWrP4", "Fallback")
        assertNotNull(detail)
        assertEquals("周杰伦", detail!!.name)
        assertEquals("https://y.gtimg.cn/music/photo_new/jay.jpg", detail.coverUrl)
        assertEquals(51_102_000L, detail.fanCount)
        assertEquals(1012, detail.totalSongs)
        assertEquals(43, detail.totalAlbums)
        assertEquals("Jay Chou", detail.foreignName)
        assertEquals("中国台湾", detail.country)
        assertEquals("1979-01-18", detail.birthday)
        assertEquals("著名创作歌手", detail.wikiSummary)
        assertEquals(1, detail.albums.size)
        assertEquals(11, detail.albums.first().songCount)

        val songsRoot = JSONObject().apply {
            put("songs", JSONObject().apply {
                put("data", JSONObject().apply {
                    put("songList", JSONArray().apply {
                        put(JSONObject().put("songInfo", JSONObject().apply {
                            put("mid", "001hr")
                            put("title", "晴天")
                            put("interval", 269)
                            put("singer", JSONArray().put(JSONObject().put("name", "周杰伦")))
                            put("pay", JSONObject().put("pay_play", 1))
                            put("file", JSONObject().put("size_hires", 50_000_000L).put("size_flac", 30_000_000L))
                        }))
                        put(JSONObject().put("songInfo", JSONObject().apply {
                            put("mid", "002sq")
                            put("title", "发如雪")
                            put("interval", 299)
                            put("singer", JSONArray().put(JSONObject().put("name", "周杰伦")))
                            put("pay", JSONObject().put("pay_play", 0))
                            put("file", JSONObject().put("size_hires", 0L).put("size_flac", 28_000_000L))
                        }))
                    })
                })
            })
        }

        val songs = albumArtistProtocol.parseArtistSongsMusicu(songsRoot)
        assertEquals(2, songs.size)
        assertTrue(songs[0].isVip)
        assertEquals("HR", songs[0].qualityBadge)
        assertFalse(songs[1].isVip)
        assertEquals("SQ", songs[1].qualityBadge)
    }

    @Test
    fun `formatFansCount and filterAndSortLibrarySongs behave accurately`() {
        assertNull(formatFansCount(0L))
        assertEquals("8500", formatFansCount(8500L))
        assertEquals("5110.2万", formatFansCount(51_102_000L))
        assertEquals("1.3亿", formatFansCount(125_000_000L))

        val items = listOf(
            PlaylistItem(songmid = "1", title = "晴天", artist = "周杰伦", albumUrl = "", playCount = 5),
            PlaylistItem(songmid = "2", title = "Faded", artist = "Alan Walker", albumUrl = "", playCount = 30),
            PlaylistItem(songmid = "3", title = "大鱼", artist = "周深", albumUrl = "", playCount = 12),
        )
        val filtered = filterAndSortLibrarySongs(items, "周", LibrarySongSortOrder.PLAY_COUNT)
        assertEquals(listOf("3", "1"), filtered.map { it.songmid })
    }
}
