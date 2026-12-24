package com.ianmusica.android.data.repository

import com.ianmusica.android.domain.CloudAlbum
import com.ianmusica.android.domain.CloudArtist
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.QQUserProfile
import com.ianmusica.android.domain.SheetGlassQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudLibraryCacheStoreTest {

    @Test
    fun `round trips full cloud snapshot including profile playlists albums and artists`() {
        val original = CloudLibrarySnapshot(
            profile = QQUserProfile(
                uin = "123456",
                encryptUin = "enc123",
                nickname = "Ian",
                avatarUrl = "https://y.qq.com/avatar.jpg",
                vipLabel = "豪华绿钻",
                vipIconUrl = "https://y.qq.com/vip.png",
                isVip = true,
                isSvip = true,
                vipLevel = 6,
                accountLevel = 12,
                signature = "Listen daily",
                followCount = 42,
                fansCount = 99,
                totalListenedSongs = 1280,
                loginType = 2,
                vipExpireDate = "2027-01-01",
                vipScore = 5000,
                backgroundImageUrl = "https://y.qq.com/bg.jpg",
                maxCloudPlaylists = 100,
                maxCloudSongs = 5000,
            ),
            createdPlaylists = listOf(
                CloudPlaylist(
                    dissId = "1001",
                    dirId = 201,
                    title = "深夜自建",
                    coverUrl = "https://y.qq.com/c1.jpg",
                    songCount = 24,
                    creatorName = "Ian",
                    isOwned = true,
                ),
            ),
            collectedPlaylists = listOf(
                CloudPlaylist(
                    dissId = "2002",
                    dirId = 0,
                    title = "收藏歌单",
                    coverUrl = "https://y.qq.com/c2.jpg",
                    songCount = 58,
                    creatorName = "Curator",
                    isOwned = false,
                ),
            ),
            albums = listOf(
                CloudAlbum(
                    albumMid = "002Neh8l0uciQZ",
                    name = "叶惠美",
                    artist = "周杰伦",
                    coverUrl = "https://y.qq.com/alb.jpg",
                    songCount = 11,
                ),
            ),
            artists = listOf(
                CloudArtist(
                    singerMid = "0025NhlN2yWrP4",
                    name = "周杰伦",
                    avatarUrl = "https://y.qq.com/ar.jpg",
                    fanCount = 1000000L,
                ),
            ),
            savedAtMs = 1797946000000L,
        )

        val encoded = CloudLibraryCacheStore.encodeSnapshot(original)
        val decoded = CloudLibraryCacheStore.decodeSnapshot(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun `sheet glass quality resolves realtime policy accurately`() {
        assertTrue(SheetGlassQuality.AUTO.resolveRealtime(sdkInt = 33, isLowRamDevice = false))
        assertFalse(SheetGlassQuality.AUTO.resolveRealtime(sdkInt = 31, isLowRamDevice = false))
        assertFalse(SheetGlassQuality.AUTO.resolveRealtime(sdkInt = 35, isLowRamDevice = true))
        assertTrue(SheetGlassQuality.REALTIME.resolveRealtime(sdkInt = 31, isLowRamDevice = true))
        assertFalse(SheetGlassQuality.PERFORMANCE.resolveRealtime(sdkInt = 36, isLowRamDevice = false))
        assertEquals(SheetGlassQuality.AUTO, SheetGlassQuality.fromKey("unknown"))
        assertEquals(SheetGlassQuality.REALTIME, SheetGlassQuality.fromKey("realtime"))
        assertEquals(SheetGlassQuality.PERFORMANCE, SheetGlassQuality.fromKey("performance"))
    }
}
