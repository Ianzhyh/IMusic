package com.ianmusica.android.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 专辑 / 歌手报文解析。
 *
 * 用固定报文覆盖真实接口的字段形态（含同一数据在搜索接口与专辑接口里的不同写法），
 * 这样解析逻辑不需要设备、也不需要 mock 网络就能验证。
 */
class AlbumArtistJsonTest {

    // ------------------------------------------------------------ albumArtUrl

    @Test
    fun `专辑封面 URL 按尺寸拼接`() {
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R300x300M0000025NhlN2yWrP4.jpg",
            AlbumArtistJson.albumArtUrl("0025NhlN2yWrP4", 300)
        )
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R500x500M0000025NhlN2yWrP4.jpg",
            AlbumArtistJson.albumArtUrl("0025NhlN2yWrP4", 500)
        )
    }

    @Test
    fun `空 albummid 返回空 URL 而不是坏链接`() {
        assertEquals("", AlbumArtistJson.albumArtUrl("", 300))
        assertEquals("", AlbumArtistJson.artistArtUrl(""))
    }

    @Test
    fun `歌手头像 URL 带缓存参数`() {
        val url = AlbumArtistJson.artistArtUrl("0025NhlN2yWrP4")
        assertTrue(url.contains("T001R800x800M0000025NhlN2yWrP4"))
        assertTrue(url.startsWith("https://"))
    }

    // -------------------------------------------------------------- parseSong

    @Test
    fun `解析搜索形态的歌曲并带出歌手与专辑 id`() {
        val item = JSONObject(
            """
            {
              "songmid": "0039MnYb0qxYhV",
              "songname": "晴天",
              "albummid": "0025NhlN2yWrP4",
              "interval": 269,
              "singer": [{"id": 4558, "mid": "0025NhlN2yWrP4", "name": "周杰伦"}],
              "file": {"media_mid": "0039MnYb0qxYhV"}
            }
            """.trimIndent()
        )

        val song = AlbumArtistJson.parseSong(item)!!

        assertEquals("0039MnYb0qxYhV", song.id)
        assertEquals("晴天", song.title)
        assertEquals("周杰伦", song.artist)
        assertEquals("0025NhlN2yWrP4", song.albumId)
        assertEquals("0025NhlN2yWrP4", song.artistId)
        assertEquals(269, song.interval)
        assertEquals("0039MnYb0qxYhV", song.mediaMid)
        assertTrue(song.albumUrl.contains("0025NhlN2yWrP4"))
    }

    @Test
    fun `解析专辑详情形态：用 mid 而非 songmid、album 对象而非 albummid`() {
        val item = JSONObject(
            """
            {
              "mid": "001Qu4I30eVFYb",
              "name": "叶惠美",
              "interval": 244,
              "singer": [{"mid": "0025NhlN2yWrP4", "name": "周杰伦"}],
              "album": {"mid": "000MkMni19ClKG", "name": "叶惠美"}
            }
            """.trimIndent()
        )

        val song = AlbumArtistJson.parseSong(item)!!

        assertEquals("001Qu4I30eVFYb", song.id)
        assertEquals("叶惠美", song.title)
        assertEquals("000MkMni19ClKG", song.albumId)
        assertEquals("0025NhlN2yWrP4", song.artistId)
        // 专辑详情形态没有 file.media_mid，应回退到 songmid
        assertEquals("001Qu4I30eVFYb", song.mediaMid)
    }

    @Test
    fun `多重歌手用斜杠连接`() {
        val item = JSONObject(
            """
            {"songmid":"s1","songname":"合唱","singer":[
              {"mid":"m1","name":"甲"},{"mid":"m2","name":"乙"}]}
            """.trimIndent()
        )

        val song = AlbumArtistJson.parseSong(item)!!

        assertEquals("甲 / 乙", song.artist)
        assertEquals("m1", song.artistId)
    }

    @Test
    fun `缺少任何 id 字段时返回 null`() {
        assertNull(AlbumArtistJson.parseSong(JSONObject("""{"songname":"无 id"}""")))
    }

    @Test
    fun `歌手只有 id 没有 mid 时也能取到 artistId`() {
        val item = JSONObject(
            """{"songmid":"s1","songname":"x","singer":[{"id":"9","name":"某歌手"}]}"""
        )
        assertEquals("9", AlbumArtistJson.parseSong(item)!!.artistId)
    }

    // --------------------------------------------------------- parseAlbumSongs

    @Test
    fun `专辑曲目优先取 getSongInfo`() {
        val data = JSONObject(
            """
            {
              "getSongInfo": [{"songmid":"a1","songname":"第一首","singer":[{"mid":"m","name":"A"}]}],
              "list": [{"songmid":"b1","songname":"不该出现"}]
            }
            """.trimIndent()
        )

        val songs = AlbumArtistJson.parseAlbumSongs(data)

        assertEquals(1, songs.size)
        assertEquals("a1", songs[0].id)
    }

    @Test
    fun `没有 getSongInfo 时回退到 list`() {
        val data = JSONObject(
            """{"list":[{"songmid":"b1","songname":"兜底","singer":[{"mid":"m","name":"A"}]}]}"""
        )
        assertEquals("b1", AlbumArtistJson.parseAlbumSongs(data)[0].id)
    }

    @Test
    fun `非法曲目被跳过而不是崩溃`() {
        val data = JSONObject("""{"getSongInfo":[{"songname":"没有 id"},{"songmid":"ok"}]}""")
        val songs = AlbumArtistJson.parseAlbumSongs(data)
        assertEquals(1, songs.size)
        assertEquals("ok", songs[0].id)
    }

    // -------------------------------------------------------- parseAlbumDetail

    @Test
    fun `解析专辑详情元信息与曲目`() {
        val json = JSONObject(
            """
            {
              "code": 0,
              "data": {
                "getAlbumInfo": {"Falbum_name": "叶惠美", "Fpublic_time": "2003-07-31"},
                "getAlbumDesc": {"Falbum_desc": "  周杰伦第四张专辑  "},
                "getCompanyInfo": {"name": "杰威尔音乐"},
                "getSongInfo": [
                  {"songmid":"a1","songname":"以父之名","interval":337,
                   "singer":[{"mid":"0025NhlN2yWrP4","name":"周杰伦"}]}
                ]
              }
            }
            """.trimIndent()
        )

        val detail = AlbumArtistJson.parseAlbumDetail(json, "000MkMni19ClKG")!!

        assertEquals("000MkMni19ClKG", detail.id)
        assertEquals("叶惠美", detail.name)
        assertEquals("2003-07-31", detail.date)
        assertEquals("杰威尔音乐", detail.company)
        assertEquals("周杰伦第四张专辑", detail.desc) // 已 trim
        assertEquals(1, detail.songs.size)
        assertEquals("周杰伦", detail.artist)
        assertEquals("0025NhlN2yWrP4", detail.artistId)
        assertTrue(detail.coverUrl.contains("T002R800x800"))
    }

    @Test
    fun `无 data 或既无曲目又无名称时返回 null`() {
        assertNull(AlbumArtistJson.parseAlbumDetail(JSONObject("""{"code":1}"""), "x"))
        assertNull(AlbumArtistJson.parseAlbumDetail(JSONObject("""{"data":{}}"""), "x"))
    }

    @Test
    fun `只有名称没有曲目时仍返回专辑`() {
        val json = JSONObject("""{"data":{"getAlbumInfo":{"Falbum_name":"空专辑"}}}""")
        val detail = AlbumArtistJson.parseAlbumDetail(json, "mid")!!
        assertEquals("空专辑", detail.name)
        assertTrue(detail.songs.isEmpty())
    }

    // ------------------------------------------------------- parseArtistAlbums

    @Test
    fun `解析歌手专辑列表并带出歌手名`() {
        val json = JSONObject(
            """
            {
              "code": 0,
              "data": {
                "singer_name": "周杰伦",
                "list": [
                  {"albumMID":"000MkMni19ClKG","albumName":"叶惠美","pubTime":"2003-07-31"},
                  {"album_mid":"0025NhlN2yWrP4","album_name":"七里香","public_time":"2004-08-03"}
                ]
              }
            }
            """.trimIndent()
        )

        assertEquals("周杰伦", AlbumArtistJson.parseSingerName(json))
        val albums = AlbumArtistJson.parseArtistAlbums(json)

        assertEquals(2, albums.size)
        assertEquals("000MkMni19ClKG", albums[0].id)
        assertEquals("叶惠美", albums[0].name)
        assertEquals("2003-07-31", albums[0].date)
        // 下划线变体
        assertEquals("0025NhlN2yWrP4", albums[1].id)
        assertEquals("七里香", albums[1].name)
    }

    @Test
    fun `专辑缺少 mid 时被跳过`() {
        val json = JSONObject("""{"data":{"list":[{"albumName":"无 mid"},{"albumMID":"ok"}]}}""")
        val albums = AlbumArtistJson.parseArtistAlbums(json)
        assertEquals(1, albums.size)
        assertEquals("ok", albums[0].id)
    }

    @Test
    fun `无 data 时专辑列表为空`() {
        assertTrue(AlbumArtistJson.parseArtistAlbums(JSONObject("""{"code":1}""")).isEmpty())
    }

    // -------------------------------------------------------- parseArtistDesc

    @Test
    fun `解析歌手简介`() {
        val json = JSONObject("""{"code":0,"data":"  周杰伦，台湾男歌手。  "}""")
        assertEquals("周杰伦，台湾男歌手。", AlbumArtistJson.parseArtistDesc(json))
    }

    @Test
    fun `no supply 与非法类型都视为无简介`() {
        assertEquals("", AlbumArtistJson.parseArtistDesc(JSONObject("""{"data":"no supply"}""")))
        assertEquals("", AlbumArtistJson.parseArtistDesc(JSONObject("""{"data":1}""")))
        assertEquals("", AlbumArtistJson.parseArtistDesc(JSONObject("""{"data":null}""")))
        assertEquals("", AlbumArtistJson.parseArtistDesc(JSONObject("{}")))
    }

    // ------------------------------------------------- parseSearchSongsBySinger

    @Test
    fun `热门搜索只保留该歌手的歌并按 songmid 去重`() {
        val json = JSONObject(
            """
            {
              "data": {"song": {"list": [
                {"songmid":"s1","songname":"我的","singer":[{"mid":"me","name":"我"}]},
                {"songmid":"s2","songname":"别人的","singer":[{"mid":"other","name":"别人"}]},
                {"songmid":"s1","songname":"重复的","singer":[{"mid":"me","name":"我"}]},
                {"songmid":"s3","songname":"合唱","singer":[
                  {"mid":"me","name":"我"},{"mid":"other","name":"别人"}]}
              ]}}
            }
            """.trimIndent()
        )

        val songs = AlbumArtistJson.parseSearchSongsBySinger(json, "me")

        assertEquals(2, songs.size)
        assertEquals("s1", songs[0].id)
        assertEquals("s3", songs[1].id)
    }

    @Test
    fun `搜索结果结构缺失时返回空表`() {
        assertTrue(AlbumArtistJson.parseSearchSongsBySinger(JSONObject("""{"data":{}}"""), "me").isEmpty())
        assertTrue(AlbumArtistJson.parseSearchSongsBySinger(JSONObject("{}"), "me").isEmpty())
    }
}
