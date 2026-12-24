package com.ianmusica.android.data.localcrypto

import android.net.Uri
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalKeyStoreMatcherTest {
    private fun track(name: String, mid: String = "", sid: String = "") = EncryptedTrack(
        localId = "id1", uri = mockk<Uri>(relaxed = true), fileName = name, title = name, artist = "", album = "",
        format = QmcFormat.fromName(name) ?: QmcFormat("mflac2", "flac", ContainerKind.FLAC, true),
        footer = FooterKind.STAG, mid = mid, songId = sid, size = 57502859L, modified = 1L, need = TrackNeed.NEED_KEY
    )

    @Test fun `STag media ID matches stored file_path`() {
        val key = "A".repeat(704)
        val records = listOf(LocalKeyRecord("/data/.../F0M0002v26An0ix57i.mflac", key))
        assertEquals(key, LocalKeyStoreMatcher.match(track("周杰伦 - 路小雨 [mqms2].mflac2.flac", mid = "002v26An0ix57i"), records))
    }

    @Test fun `double suffix filename stem matches stored path`() {
        val key = "B".repeat(704)
        val records = listOf(LocalKeyRecord("SongName.mflac", key))
        assertEquals(key, LocalKeyStoreMatcher.match(track("songname [mqms2].mflac2.flac"), records))
    }

    @Test fun `too short or non-key values are rejected`() {
        val records = listOf(LocalKeyRecord("F0M0002v26An0ix57i.mflac", "002v26An0ix57i"))
        assertEquals(null, LocalKeyStoreMatcher.match(track("song.mflac2.flac", mid = "002v26An0ix57i"), records))
    }
}
