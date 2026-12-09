package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分页契约回归测试。
 *
 * 背景：这一轮把「客户端硬上限」改成「按服务端总数拉到空页」，同时修掉三个隐式截断：
 * 1. `requestNum = minOf(pageSize, maxTotal - begin)` 在总数恰为上限整数倍时会变成 0，
 *    多打一次废请求（死循环风险）；
 * 2. 歌手专辑写死 `ALBUM_PAGE_MAX = 10` 静默截断在 300 张；
 * 3. 最近播放 `looksPaged = pageEntries.size in 50 until requestCnt` 判断**反了**——
 *    服务端返回满页（还有更多数据）时恰好为 false 而 break，等于只拉首页。
 *
 * 这里钉住「不截断」与「不重复」两条底线。
 */
class PaginationContractTest {

    private fun recentPage(mids: List<String>, lastTime: Long): JSONObject {
        val songs = mids.joinToString(",") { mid ->
            """
            {
              "lastTime": $lastTime,
              "track": {
                "mid": "$mid",
                "name": "曲目$mid",
                "singer": [{"mid": "s1", "name": "歌手A"}],
                "album": {"mid": "alb1", "name": "专辑A"}
              }
            }
            """.trimIndent()
        }
        return JSONObject(
            """
            {"code":0,"req_1":{"code":0,"data":{"code":0,"data":{"songList":[$songs]}}}}
            """.trimIndent(),
        )
    }

    @Test
    fun `最近播放服务端返回满页时继续翻页而不是停在首页`() = runTest {
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.cookieStateFlow } returns MutableStateFlow("uin=12345; qm_keyst=abc")
        val parser = QQMusicJsonParser(prefs)
        val transport = mockk<HttpTransport>(relaxed = true)
        val protocol = QQUserCloudProtocol(transport, prefs, parser)

        // 三页：每页 2 条，lastTime 递减（模拟游标推进）
        val pages = listOf(
            recentPage(listOf("a1", "a2"), lastTime = 3000L),
            recentPage(listOf("b1", "b2"), lastTime = 2000L),
            recentPage(listOf("c1", "c2"), lastTime = 1000L),
        )
        var calls = 0
        coEvery { transport.postSignedMusicu(any()) } answers {
            calls++
            pages.getOrElse(calls - 1) {
                JSONObject("""{"code":0,"req_1":{"data":{"data":{"songList":[]}}}}""")
            }
        }

        val (songs, _) = protocol.fetchCloudRecentSongsWithCounts(limit = 100)

        // 旧实现：第二页起 looksPaged=false 直接 break，只能拿到 2 首
        assertEquals("应翻完三页共 6 首", 6, songs.size)
        assertTrue("不应停在首页", songs.map { it.id }.containsAll(listOf("a1", "b1", "c1")))
    }

    @Test
    fun `最近播放服务端重放同一页时靠游标不变自然终止`() = runTest {
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.cookieStateFlow } returns MutableStateFlow("uin=12345; qm_keyst=abc")
        val parser = QQMusicJsonParser(prefs)
        val transport = mockk<HttpTransport>(relaxed = true)
        val protocol = QQUserCloudProtocol(transport, prefs, parser)

        // 永远回同一页（服务端忽略 lastTime）：游标不会递减，循环必须自己停下来
        val samePage = recentPage(listOf("x1", "x2"), lastTime = 5000L)
        var calls = 0
        coEvery { transport.postSignedMusicu(any()) } answers {
            calls++
            samePage
        }

        val (songs, _) = protocol.fetchCloudRecentSongsWithCounts(limit = 5000)

        // 只有 2 首唯一曲目，且请求次数有界（不能死循环）
        assertEquals(2, songs.size)
        assertTrue("请求次数必须有界，实际=$calls", calls <= 5)
    }

    @Test
    fun `最近播放重复曲目只保留一条`() = runTest {
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.cookieStateFlow } returns MutableStateFlow("uin=12345; qm_keyst=abc")
        val parser = QQMusicJsonParser(prefs)
        val transport = mockk<HttpTransport>(relaxed = true)
        val protocol = QQUserCloudProtocol(transport, prefs, parser)

        // 两页含重复 mid
        val p1 = recentPage(listOf("dup", "other"), lastTime = 3000L)
        val p2 = recentPage(listOf("dup", "third"), lastTime = 2000L)
        var calls = 0
        coEvery { transport.postSignedMusicu(any()) } answers {
            calls++
            when (calls) {
                1 -> p1
                2 -> p2
                else -> JSONObject("""{"code":0,"req_1":{"data":{"data":{"songList":[]}}}}""")
            }
        }

        val (songs, _) = protocol.fetchCloudRecentSongsWithCounts(limit = 100)

        assertEquals("dup 只应出现一次", 3, songs.size)
        assertEquals(1, songs.count { it.id == "dup" })
    }
}
