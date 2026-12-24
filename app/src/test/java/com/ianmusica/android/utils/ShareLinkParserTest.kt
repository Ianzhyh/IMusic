package com.ianmusica.android.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinkParserTest {

    @Test
    fun `parses imusic custom scheme path and query`() {
        assertEquals(
            ShareTarget.Song("0039MnYb0qxYhV"),
            ShareLinkParser.parseSingleUrl("imusic://song/0039MnYb0qxYhV"),
        )
        assertEquals(
            ShareTarget.SongById(97773L),
            ShareLinkParser.parseSingleUrl("imusic://song/97773"),
        )
        assertEquals(
            ShareTarget.SongById(97773L),
            ShareLinkParser.parseSingleUrl("imusic://songid/97773"),
        )
        assertEquals(
            ShareTarget.Playlist("7362049182"),
            ShareLinkParser.parseSingleUrl("imusic://playlist?id=7362049182"),
        )
        assertEquals(
            ShareTarget.Album("002Neh8l0uciQZ"),
            ShareLinkParser.parseSingleUrl("imusic://album/002Neh8l0uciQZ"),
        )
        assertEquals(
            ShareTarget.Artist("0025NhlN2yWrP4"),
            ShareLinkParser.parseSingleUrl("imusic://artist/0025NhlN2yWrP4"),
        )
    }

    @Test
    fun `parses qq music ryqq mobile h5 and numeric songid links`() {
        assertEquals(
            ShareTarget.Song("0039MnYb0qxYhV"),
            ShareLinkParser.parseSingleUrl("https://y.qq.com/n/ryqq/songDetail/0039MnYb0qxYhV"),
        )
        assertEquals(
            ShareTarget.Song("0039MnYb0qxYhV"),
            ShareLinkParser.parseSingleUrl("https://y.qq.com/n/yqq/song/0039MnYb0qxYhV.html"),
        )
        assertEquals(
            ShareTarget.Song("0039MnYb0qxYhV"),
            ShareLinkParser.parseSingleUrl("https://i.y.qq.com/v8/playsong.html?songmid=0039MnYb0qxYhV&source=wechat"),
        )
        assertEquals(
            ShareTarget.SongById(97773L),
            ShareLinkParser.parseSingleUrl("https://i.y.qq.com/v8/playsong.html?ADTAG=ryqq.songDetail&songid=97773&songtype=0"),
        )
        assertEquals(
            ShareTarget.Playlist("8273619450"),
            ShareLinkParser.parseSingleUrl("https://y.qq.com/n/ryqq/playlist/8273619450"),
        )
        assertEquals(
            ShareTarget.Playlist("8273619450"),
            ShareLinkParser.parseSingleUrl("https://i.y.qq.com/n2/m/share/details/taoge.html?id=8273619450"),
        )
        assertEquals(
            ShareTarget.Playlist("8273619450"),
            ShareLinkParser.parseSingleUrl("https://y.qq.com/n/m/detail/taoge/index.html?id=8273619450"),
        )
        assertEquals(
            ShareTarget.Album("002Neh8l0uciQZ"),
            ShareLinkParser.parseSingleUrl("https://y.qq.com/w/album.html?albummid=002Neh8l0uciQZ"),
        )
        assertEquals(
            ShareTarget.Artist("0025NhlN2yWrP4"),
            ShareLinkParser.parseSingleUrl("https://y.qq.com/n/ryqq/singer/0025NhlN2yWrP4"),
        )
    }

    @Test
    fun `prioritizes imusic deep link in dual-protocol share text and detects short links`() {
        val dualText = """
            我正在 IMusic 听《晴天》- 周杰伦
            网页试听：https://c6.y.qq.com/base/fcgi-bin/u?__=abc123XYZ
            IMusic 直达：imusic://song/0039MnYb0qxYhV
            （复制整段打开 IMusic 即可一键收听）
        """.trimIndent()
        assertEquals(ShareTarget.Song("0039MnYb0qxYhV"), ShareLinkParser.extractTarget(dualText))

        val shortTarget = ShareLinkParser.extractTarget(
            "分享周杰伦的单曲《晴天》https://c6.y.qq.com/base/fcgi-bin/u?__=abc123XYZ，快来听！",
        )
        assertTrue(shortTarget is ShareTarget.ShortUrl)
        assertEquals(
            "https://c6.y.qq.com/base/fcgi-bin/u?__=abc123XYZ",
            (shortTarget as ShareTarget.ShortUrl).url,
        )
    }

    @Test
    fun `extracts target from html redirect fallback and suppresses self-shared text`() {
        val htmlWithUrl = """<script>location.href="https:\/\/i.y.qq.com\/v8\/playsong.html?songid=97773&amp;songtype=0";</script>"""
        assertEquals(ShareTarget.SongById(97773L), ShareLinkParser.extractTargetFromHtml(htmlWithUrl))

        val htmlWithJson = """window.__INITIAL_DATA__ = {"songmid":"0039MnYb0qxYhV"};"""
        assertEquals(ShareTarget.Song("0039MnYb0qxYhV"), ShareLinkParser.extractTargetFromHtml(htmlWithJson))

        val shared = "IMusic share https://y.qq.com/n/ryqq/songDetail/0039MnYb0qxYhV"
        ShareLinkClipboardGuard.markSelfShared(shared)
        assertTrue(ShareLinkClipboardGuard.isSelfShared("  $shared  "))
        assertFalse(ShareLinkClipboardGuard.isSelfShared("other text"))
    }

    @Test
    fun `rejects non qq urls and invalid ids`() {
        assertNull(ShareLinkParser.extractTarget("https://example.com/songDetail/0039MnYb0qxYhV"))
        assertNull(ShareLinkParser.parseSingleUrl("imusic://song/bad"))
        assertNull(ShareLinkParser.parseSingleUrl("https://y.qq.com/n/ryqq/playlist/notdigits"))
        assertNull(ShareLinkParser.extractTarget("普通搜索关键词"))
    }
}
