package com.ianmusica.android.data.localcrypto

import android.net.Uri
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class EncryptedTrackMappingTest {
    private fun track(title: String, artist: String, fileName: String = "周杰伦 - 路小雨 [mqms2].mflac2.flac") = EncryptedTrack(
        localId = "abc",
        uri = mockk<Uri>(relaxed = true),
        fileName = fileName,
        title = title,
        artist = artist,
        album = "",
        format = QmcFormat.fromName("a.mflac2.flac")!!,
        footer = FooterKind.STAG,
        mid = "00TestMid",
        songId = "123",
        size = 100,
        modified = 1,
        need = TrackNeed.NEED_KEY,
    )

    @Test fun `song id and local uri point to streaming playback`() {
        val song = track("路小雨", "周杰伦").asSong()
        assertEquals("localcrypto:abc", song.id)
        assertEquals("localcrypto://track/abc", song.localUri)
        assertEquals("路小雨", song.title)
        assertEquals("周杰伦", song.artist)
    }

    @Test fun `blank artist falls back to unknown`() {
        assertEquals("未知歌手", track("路小雨", "").asSong().artist)
        assertEquals("Song", track("", "", "Song.flac").asSong().title)
    }

    @Test fun `filename artist and title split`() {
        assertEquals("周杰伦" to "路小雨", splitArtistAndTitle("周杰伦 - 路小雨"))
        assertEquals("" to "只有歌名", splitArtistAndTitle("只有歌名"))
        assertEquals("" to "- 开头异常", splitArtistAndTitle(" - 开头异常"))
        assertEquals("A" to "B - C", splitArtistAndTitle("A - B - C"))
    }

    @Test fun `mflac2 stag uses Aim0 resource filename like QQ Music Android`() {
        val format = QmcFormat.fromName("周杰伦 - 路小雨 [mqms2].mflac2.flac")!!
        val track = track("路小雨", "周杰伦").copy(format = format)
        val layout = QmcLayout(format, FooterKind.STAG, 5000, mid = "002v26An0ix57i")
        val names = ekeyResourceNames(track, layout)
        assertEquals("AIM0002v26An0ix57i.mflac", names.first())
        assertEquals(listOf("AIM0002v26An0ix57i.mflac", "002v26An0ix57i.mflac"), names)
    }

    @Test fun `mflac4 and mflac0 map to Q0M0 and F0M0`() {
        val f4 = QmcFormat.fromName("a.mflac4.flac")!!
        val t4 = track("A", "B").copy(format = f4)
        assertEquals("Q0M0000MQCwx2idcMX.mflac", ekeyResourceNames(t4, QmcLayout(f4, FooterKind.STAG, 5000, mid = "000MQCwx2idcMX")).first())
        val f0 = QmcFormat.fromName("a.mflac0.flac")!!
        val t0 = track("A", "B").copy(format = f0)
        assertEquals("F0M0002v26An0ix57i.mflac", ekeyResourceNames(t0, QmcLayout(f0, FooterKind.STAG, 5000, mid = "002v26An0ix57i")).first())
    }

    @Test fun `mgg1 maps to O6M0 and musicex embedded filename wins`() {
        val mg = QmcFormat.fromName("a.mgg1")!!
        val tm = track("A", "B").copy(format = mg)
        assertEquals("O6M0002v26An0ix57i.mgg", ekeyResourceNames(tm, QmcLayout(mg, FooterKind.STAG, 5000, mid = "002v26An0ix57i")).first())
        val mf = QmcFormat.fromName("a.mflac")!!
        val tex = track("A", "B").copy(format = mf)
        val layout = QmcLayout(mf, FooterKind.MUSICEX, 5000, mid = "001WZk3f29SpSn", fileName = "O4M0001WZk3f29SpSn.mgg")
        assertEquals("O4M0001WZk3f29SpSn.mgg", ekeyResourceNames(tex, layout).first())
    }
}
