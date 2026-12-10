package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.DislikeCategory
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QQUserAccountExtensionTest {

    private fun createProtocol(): QQUserCloudProtocol {
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.cookieStateFlow } returns MutableStateFlow("uin=12345; qm_keyst=abc")
        val parser = QQMusicJsonParser(prefs)
        val transport = mockk<HttpTransport>(relaxed = true)
        return QQUserCloudProtocol(transport, prefs, parser)
    }

    @Test
    fun parseVipExtras_extractsExpireDateScoreAndCloudQuota() {
        val protocol = createProtocol()
        val svipJson = JSONObject(
            """
            {
              "identity": {
                "HugeVipEnd": "2027-08-15",
                "twelveEnd": "2026-12-31"
              },
              "userinfo": {
                "score": 8420
              },
              "maxDirNum": 200,
              "maxSongNum": 10000
            }
            """.trimIndent(),
        )
        val extras = protocol.parseVipExtras(svipJson)
        assertEquals("2027-08-15", extras.expireDate)
        assertEquals(8420, extras.score)
        assertEquals(200, extras.maxCloudPlaylists)
        assertEquals(10000, extras.maxCloudSongs)

        val fallbackEpochJson = JSONObject(
            """
            {
              "identity": {
                "HugeVipEnd": "0000-00-00"
              },
              "userinfo": {
                "expire": 1735689600
              },
              "max_dir_num": 50,
              "max_song_num": 5000
            }
            """.trimIndent(),
        )
        val fallbackExtras = protocol.parseVipExtras(fallbackEpochJson)
        assertEquals("2025-01-01", fallbackExtras.expireDate)
        assertEquals(50, fallbackExtras.maxCloudPlaylists)
        assertEquals(5000, fallbackExtras.maxCloudSongs)

        assertEquals(QQUserCloudProtocol.VipExtras(), protocol.parseVipExtras(null))
    }

    @Test
    fun parseHomepageBackgroundUrl_upgradesHttpOnlyAndPreservesPath() {
        val protocol = createProtocol()
        val homepageData = JSONObject(
            """
            {
              "Info": {
                "BaseInfo": {
                  "BackgroundImage": "http://p.qpic.cn/music_cover/abc123/300?n=1"
                }
              }
            }
            """.trimIndent(),
        )
        assertEquals(
            "https://p.qpic.cn/music_cover/abc123/300?n=1",
            protocol.parseHomepageBackgroundUrl(homepageData),
        )
        assertEquals("", protocol.parseHomepageBackgroundUrl(null))
    }

    @Test
    fun isCredentialExpiredCode_detectsExpiredStatusCodes() {
        val protocol = createProtocol()
        assertTrue(protocol.isCredentialExpiredCode(1000))
        assertTrue(protocol.isCredentialExpiredCode(104401))
        assertTrue(protocol.isCredentialExpiredCode(104400))
        assertFalse(protocol.isCredentialExpiredCode(0))
        assertFalse(protocol.isCredentialExpiredCode(500))
    }

    @Test
    fun parseAlbumFavWriteSuccess_andAlbumDetailNumericId() {
        val protocol = createProtocol()
        val okData = JSONObject("""{"result": 0, "v_failedAlbumId": []}""")
        assertTrue(protocol.parseAlbumFavWriteSuccess(okData, 98765L))

        val failedData = JSONObject("""{"result": 0, "v_failedAlbumId": [98765]}""")
        assertFalse(protocol.parseAlbumFavWriteSuccess(failedData, 98765L))
        assertFalse(protocol.parseAlbumFavWriteSuccess(JSONObject("""{"result": 1}"""), 98765L))
        assertFalse(protocol.parseAlbumFavWriteSuccess(null, 98765L))

        val albumJson = JSONObject(
            """
            {
              "data": {
                "getAlbumInfo": {
                  "Falbum_name": "范特西",
                  "Falbum_id": 8220,
                  "Fpublic_time": "2001-09-14"
                },
                "getSongInfo": []
              }
            }
            """.trimIndent(),
        )
        val detail = AlbumArtistJson.parseAlbumDetail(albumJson, "000I5jJB3blWeN")
        assertNotNull(detail)
        assertEquals(8220L, detail!!.numericAlbumId)
    }

    @Test
    fun parseSoundPowerResponse_parsesLevelBoostTodayListenAndMedals() {
        val protocol = createProtocol()
        val powerData = JSONObject(
            """
            {
              "powerInfo": {
                "level": 9,
                "name": "音响力 Lv.9",
                "icon": "http://y.gtimg.cn/soundpower/lv9.png",
                "value": 18240,
                "currentValue": 4200,
                "nextValue": 6000,
                "reachMaxLevel": 0,
                "isHugeVip": true
              },
              "todayLT": 2580,
              "medalNum": 3
            }
            """.trimIndent(),
        )
        val medalData = JSONObject(
            """
            {
              "MedalCnt": 4,
              "MedalList": [
                {"PicURL": "http://y.gtimg.cn/m1.png", "Scheme": "qqmusic://m1"},
                {"PicURL": "https://y.gtimg.cn/m2.png", "Scheme": ""}
              ]
            }
            """.trimIndent(),
        )
        val profile = protocol.parseSoundPowerResponse(powerData, medalData)
        assertNotNull(profile)
        assertEquals(9, profile!!.level)
        assertEquals("音响力 Lv.9", profile.levelName)
        assertEquals("https://y.gtimg.cn/soundpower/lv9.png", profile.levelIconUrl)
        assertEquals(18240, profile.totalValue)
        assertEquals(4200, profile.currentLevelValue)
        assertEquals(6000, profile.nextLevelValue)
        assertFalse(profile.reachMaxLevel)
        assertTrue(profile.isHugeVipBoost)
        assertEquals(2580, profile.todayListenSeconds)
        assertEquals(4, profile.medalCount)
        assertEquals(2, profile.medals.size)
        assertEquals("https://y.gtimg.cn/m1.png", profile.medals[0].picUrl)

        assertNull(protocol.parseSoundPowerResponse(JSONObject(), null))
    }

    @Test
    fun parseMusicGeneResponse_extractsDeduplicatedTagsAndHighlights() {
        val protocol = createProtocol()
        val geneJson = JSONObject(
            """
            {
              "UserInfoCard": {
                "Preferences": {
                  "Styles": ["流行", "R&B", "流行", "民谣"],
                  "IconUrl": "https://example.com/ignore.png",
                  "SubTags": [{"Name": "华语经典"}, {"Name": "电子"}]
                }
              },
              "ListeningReport": {
                "Report": [
                  {"Title": "最爱曲风", "Desc": "华语流行"},
                  {"Title": "常听时段", "Desc": "深夜 23:00"}
                ]
              }
            }
            """.trimIndent(),
        )
        val summary = protocol.parseMusicGeneResponse(geneJson)
        assertNotNull(summary)
        assertTrue(summary!!.tags.containsAll(listOf("流行", "R&B", "民谣", "华语经典", "电子")))
        assertEquals(5, summary.tags.size)
        assertEquals(listOf("最爱曲风" to "华语流行", "常听时段" to "深夜 23:00"), summary.reportHighlights)

        assertNull(protocol.parseMusicGeneResponse(JSONObject()))
    }

    @Test
    fun parseDislikeListAndWriteResponses_andSonglistWriteType() {
        val protocol = createProtocol()
        assertEquals(0, protocol.toSonglistWriteType(0))
        assertEquals(0, protocol.toSonglistWriteType(1))
        assertEquals(5, protocol.toSonglistWriteType(5))
        assertEquals(111, protocol.toSonglistWriteType(111))
        assertEquals(112, protocol.toSonglistWriteType(112))
        assertEquals(113, protocol.toSonglistWriteType(113))
        assertEquals(1, protocol.toSonglistWriteType(99))

        val dislikeData = JSONObject(
            """
            {
              "Retcode": 0,
              "Songs": [
                {"ID": "456789", "Name": "某首歌", "Img": "http://y.gtimg.cn/s.jpg", "IdType": 1, "Time": 1700000000},
                {"ID": "0", "Name": "无效项"}
              ]
            }
            """.trimIndent(),
        )
        val songs = protocol.parseDislikeListResponse(dislikeData, DislikeCategory.SONGS)
        assertEquals(1, songs.size)
        assertEquals(456789L, songs[0].id)
        assertEquals("某首歌", songs[0].title)
        assertEquals("https://y.gtimg.cn/s.jpg", songs[0].coverUrl)
        assertEquals(DislikeCategory.SONGS, songs[0].category)

        assertTrue(protocol.parseFeedbackBlackWriteSuccess(JSONObject("""{"Retcode": 0}""")))
        assertFalse(protocol.parseFeedbackBlackWriteSuccess(JSONObject("""{"Retcode": -1}""")))
        assertTrue(protocol.parseSeqSonglistSuccess(JSONObject("""{"retCode": 0}""")))
        assertFalse(protocol.parseSeqSonglistSuccess(JSONObject("""{"retCode": 1001}""")))
    }
}
