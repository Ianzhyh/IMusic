package com.ianmusica.android.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 搜索 DTO → domain 的映射。
 *
 * 腾讯同一字段会随接口/版本返回 camelCase（`singerMID`）或 snake_case（`singer_mid`），
 * 这里把两种写法都钉住，避免以后改报文时静默丢 id/名称。
 */
class SearchDtoMapperTest {

    @Test
    fun `歌手 camelCase 写法`() {
        val dto = QQSearchSinger(
            singerMidUpper = "0025NhlN2yWrP4",
            singerNameUpper = "周杰伦",
            songNumUpper = 500,
            albumNumUpper = 30
        )

        val artist = dto.toDomainModel()

        assertEquals("0025NhlN2yWrP4", artist.id)
        assertEquals("周杰伦", artist.name)
        assertEquals(500, artist.songCount)
        assertEquals(30, artist.albumCount)
        assertTrue(artist.coverUrl.contains("T001R500x500M0000025NhlN2yWrP4"))
    }

    @Test
    fun `歌手 snake_case 写法`() {
        val dto = QQSearchSinger(
            singerMidLower = "001FNaYb4dCkTH",
            singerNameLower = "林俊杰",
            songNumLower = 400,
            albumNumLower = 20
        )

        val artist = dto.toDomainModel()

        assertEquals("001FNaYb4dCkTH", artist.id)
        assertEquals("林俊杰", artist.name)
        assertEquals(400, artist.songCount)
        assertEquals(20, artist.albumCount)
    }

    @Test
    fun `歌手无 mid 时回退到接口给的图`() {
        val dto = QQSearchSinger(singerPic = "https://example.com/pic.jpg")
        assertEquals("https://example.com/pic.jpg", dto.toDomainModel().coverUrl)
    }

    @Test
    fun `专辑 camelCase 写法带出歌手与 id`() {
        val dto = QQSearchAlbum(
            albumMidUpper = "000MkMni19ClKG",
            albumNameUpper = "叶惠美",
            singerNameUpper = "周杰伦",
            singerMidUpper = "0025NhlN2yWrP4",
            publicTimeUpper = "2003-07-31"
        )

        val album = dto.toDomainModel()

        assertEquals("000MkMni19ClKG", album.id)
        assertEquals("叶惠美", album.name)
        assertEquals("周杰伦", album.artist)
        assertEquals("0025NhlN2yWrP4", album.artistId)
        assertEquals("2003-07-31", album.date)
        assertTrue(album.coverUrl.contains("T002R500x500M000000MkMni19ClKG"))
    }

    @Test
    fun `专辑 snake_case 写法`() {
        val dto = QQSearchAlbum(
            albumMidLower = "0025NhlN2yWrP4",
            albumNameLower = "七里香",
            singerNameLower = "周杰伦",
            singerMidLower = "0025NhlN2yWrP4",
            publicTimeLower = "2004-08-03"
        )

        val album = dto.toDomainModel()

        assertEquals("0025NhlN2yWrP4", album.id)
        assertEquals("七里香", album.name)
        assertEquals("2004-08-03", album.date)
    }

    @Test
    fun `单曲映射带出 artistId 与 albumId 供跳转用`() {
        val dto = QQSong(
            songname = "晴天",
            songmid = "0039MnYb0qxYhV",
            singer = listOf(QQSinger(name = "周杰伦", mid = "0025NhlN2yWrP4")),
            albumname = "叶惠美",
            albummid = "000MkMni19ClKG",
            interval = 269
        )

        val song = dto.toDomainModel()

        assertEquals("0039MnYb0qxYhV", song.id)
        assertEquals("0025NhlN2yWrP4", song.artistId)
        assertEquals("000MkMni19ClKG", song.albumId)
        assertEquals(269, song.interval)
    }

    @Test
    fun `无歌手信息时 artistId 为空而不是崩溃`() {
        val dto = QQSong(songname = "纯音乐", songmid = "s1")
        assertEquals("", dto.toDomainModel().artistId)
    }
}
