package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class QQUserCloudProtocolTest {

    @Test
    fun `parseRecentSongsResponse 正确解析嵌套 data_data_songList 并按 lastTime 倒序去重`() {
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.cookieStateFlow } returns MutableStateFlow("uin=12345; qm_keyst=abc")
        val parser = QQMusicJsonParser(prefs)
        val transport = mockk<HttpTransport>(relaxed = true)
        val protocol = QQUserCloudProtocol(transport, prefs, parser)

        val responseJson = JSONObject(
            """
            {
              "code": 0,
              "req_1": {
                "code": 0,
                "data": {
                  "code": 0,
                  "data": {
                    "songList": [
                      {
                        "lastTime": 1700000100,
                        "track": {
                          "mid": "song_old",
                          "name": "较早播放",
                          "singer": [{"mid": "s1", "name": "歌手A"}],
                          "album": {"mid": "alb1", "name": "专辑A"}
                        }
                      },
                      {
                        "lastTime": 1700000500,
                        "track": {
                          "mid": "song_new",
                          "name": "最新播放",
                          "singer": [{"mid": "s2", "name": "歌手B"}],
                          "album": {"mid": "alb2", "name": "专辑B"}
                        }
                      },
                      {
                        "lastTime": 1700000200,
                        "track": {
                          "mid": "song_old",
                          "name": "重复曲目",
                          "singer": [{"mid": "s1", "name": "歌手A"}],
                          "album": {"mid": "alb1", "name": "专辑A"}
                        }
                      }
                    ]
                  }
                }
              }
            }
            """.trimIndent(),
        )

        val songs = protocol.parseRecentSongsResponse(responseJson, limit = 100)
        assertEquals(2, songs.size)
        assertEquals("song_new", songs[0].id)
        assertEquals("最新播放", songs[0].title)
        assertEquals("song_old", songs[1].id)
        assertEquals("较早播放", songs[1].title)
    }
}
