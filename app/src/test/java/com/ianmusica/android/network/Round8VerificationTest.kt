package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import io.mockk.mockk
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Round8VerificationTest {

    private val mockTransport: HttpTransport = mockk(relaxed = true)
    private val mockPrefs: AppPreferences = mockk(relaxed = true)
    private val jsonParser = QQMusicJsonParser(mockPrefs)
    private val albumArtistProtocol = AlbumArtistProtocol(mockTransport, jsonParser)

    @Test
    fun `QqCoverUrlUtils upgrades low-res gtimg and qpic thumbnails without downgrading`() {
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R800x800M000001abc.jpg",
            QqCoverUrlUtils.upgradeCoverUrl("http://y.gtimg.cn/music/photo_new/T002R300x300M000001abc.jpg", 800),
        )
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T001R800x800M0000025NhlN2yWrP4.jpg",
            QqCoverUrlUtils.upgradeCoverUrl("https://y.gtimg.cn/music/photo_new/T001R150x150M0000025NhlN2yWrP4.jpg", 800),
        )
        // Must not downgrade an existing 800x800 cover when targetSize is 500
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R800x800M000001abc.jpg",
            QqCoverUrlUtils.upgradeCoverUrl("https://y.gtimg.cn/music/photo_new/T002R800x800M000001abc.jpg", 500),
        )
        // Must NEVER rewrite qpic.cn /300 to unverified /600 (which 404s on QQ CDN), only normalize https
        assertEquals(
            "https://p.qpic.cn/music_cover/abc123/300?n=1",
            QqCoverUrlUtils.upgradeCoverUrl("http://p.qpic.cn/music_cover/abc123/300?n=1", 800),
        )
        assertEquals("", QqCoverUrlUtils.upgradeCoverUrl("   ", 800))
    }

    @Test
    fun `AlbumArtistProtocol sanitizes numeric area codes and parses structured XML wiki`() {
        assertEquals("", albumArtistProtocol.sanitizeArtistMetaText("0"))
        assertEquals("", albumArtistProtocol.sanitizeArtistMetaText("123"))
        assertEquals("", albumArtistProtocol.sanitizeArtistMetaText("null"))
        assertEquals("", albumArtistProtocol.sanitizeArtistMetaText("-"))
        assertEquals("中国台湾", albumArtistProtocol.sanitizeArtistMetaText(" 中国台湾 "))

        val xml = """
            <info>
              <desc><![CDATA[华语流行女歌手，代表作无数。]]></desc>
              <basic>
                <item><key>外文名</key><value>Jolin Tsai</value></item>
                <item><key>国籍</key><value>中国</value></item>
                <item><key>出生地</key><value>中国台湾省新北市</value></item>
                <item><key>编号</key><value>0</value></item>
              </basic>
              <other>
                <item><key>从艺历程</key><value><![CDATA[1999年发行首张专辑出道。]]></value></item>
                <item><key>荣誉记录</key><value>多次获得金曲奖最佳国语女歌手。</value></item>
              </other>
            </info>
        """.trimIndent()

        val parsed = albumArtistProtocol.parseStructuredWiki(xml)
        assertEquals("华语流行女歌手，代表作无数。", parsed.summary)
        assertEquals(3, parsed.facts.size)
        assertEquals("外文名", parsed.facts[0].label)
        assertEquals("Jolin Tsai", parsed.facts[0].value)
        assertEquals(2, parsed.sections.size)
        assertEquals("从艺历程", parsed.sections[0].title)
        assertEquals("1999年发行首张专辑出道。", parsed.sections[0].content)
    }

    @Test
    fun `AlbumArtistProtocol strips numeric area 0 and upgrades artist portrait to 800x800`() {
        val root = JSONObject().apply {
            put("artist", JSONObject().apply {
                put("data", JSONObject().apply {
                    put("singer_list", JSONArray().put(JSONObject().apply {
                        put("basic_info", JSONObject().put("name", "蔡依林"))
                        put("pic", JSONObject().put("pic", "http://y.gtimg.cn/music/photo_new/T001R300x300M000000Sp0Bz4JXH0o.jpg"))
                        put("ex_info", JSONObject().apply {
                            put("area", "0")
                            put("foreign_name", "Jolin Cai")
                            put("wiki", "<info><desc>亚洲流行天后</desc><basic><item><key>国籍</key><value>中国</value></item></basic></info>")
                        })
                    }))
                })
            })
        }

        val detail = albumArtistProtocol.parseArtistDetailMusicu(root, "000Sp0Bz4JXH0o", "蔡依林")
        assertNotNull(detail)
        assertEquals("https://y.gtimg.cn/music/photo_new/T001R800x800M000000Sp0Bz4JXH0o.jpg", detail!!.coverUrl)
        assertEquals("中国", detail.country)
        assertFalse(detail.country.all(Char::isDigit))
        assertTrue(detail.wikiFacts.any { it.label == "外文名" && it.value == "Jolin Cai" })
        assertTrue(detail.wikiFacts.any { it.label == "国籍/地区" && it.value == "中国" })
        assertEquals("亚洲流行天后", detail.wikiSummary)
    }
}
