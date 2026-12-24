package com.ianmusica.android.data.repository

import com.ianmusica.android.domain.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charset

class LocalTrackMetadataAndMatcherTest {

    @Test
    fun `stripAudioExtensionsAndNoise strips single, double and encrypted suffixes plus mqms tags`() {
        assertEquals("晴天", LocalTrackMetadataParser.stripAudioExtensionsAndNoise("晴天.mp3"))
        assertEquals("晴天", LocalTrackMetadataParser.stripAudioExtensionsAndNoise("晴天.FLAC"))
        assertEquals(
            "周杰伦 - 路小雨",
            LocalTrackMetadataParser.stripAudioExtensionsAndNoise("周杰伦 - 路小雨 [mqms2].mflac2.flac"),
        )
        assertEquals(
            "陶喆 - 飞机场的10：30",
            LocalTrackMetadataParser.stripAudioExtensionsAndNoise("陶喆 - 飞机场的10：30.kgm.flac"),
        )
        assertEquals(
            "Shape of You",
            LocalTrackMetadataParser.stripAudioExtensionsAndNoise("01. Shape of You [SQ].m4a"),
        )
        assertEquals(
            "夜曲",
            LocalTrackMetadataParser.stripAudioExtensionsAndNoise("02 - 夜曲 (无损).qmcflac"),
        )
        // 保留以数字开头的真实歌名
        assertEquals("1989", LocalTrackMetadataParser.stripAudioExtensionsAndNoise("1989.mp3"))
        assertEquals("7 Years", LocalTrackMetadataParser.stripAudioExtensionsAndNoise("7 Years.flac"))
    }

    @Test
    fun `cleanLocalMetadata splits artist and title when MediaStore artist is unknown`() {
        val parsed = LocalTrackMetadataParser.cleanLocalMetadata(
            rawTitle = "周杰伦 - 晴天.flac",
            rawArtist = "<unknown>",
            displayName = "周杰伦 - 晴天.flac",
        )
        assertEquals("晴天", parsed.title)
        assertEquals("周杰伦", parsed.artist)
    }

    @Test
    fun `cleanLocalMetadata strips redundant artist prefix and preserves hyphenated titles`() {
        val dedup = LocalTrackMetadataParser.cleanLocalMetadata(
            rawTitle = "周杰伦 - 七里香.mp3",
            rawArtist = "周杰伦",
        )
        assertEquals("七里香", dedup.title)
        assertEquals("周杰伦", dedup.artist)

        val hyphenated = LocalTrackMetadataParser.cleanLocalMetadata(
            rawTitle = "Spider-Man.mp3",
            rawArtist = "<unknown>",
        )
        assertEquals("Spider-Man", hyphenated.title)
        assertEquals("", hyphenated.artist)
    }

    @Test
    fun `cleanEncryptedTrackTitle ignores cryptic QQ server filenames and strips double suffixes`() {
        assertTrue(LocalTrackMetadataParser.isCrypticServerFileName("F0M00039MnYb0qxYhV.mflac"))
        assertTrue(LocalTrackMetadataParser.isCrypticServerFileName("4_6030374829385852674.mp3"))
        assertFalse(LocalTrackMetadataParser.isCrypticServerFileName("周杰伦 - 晴天 [mqms2].mflac2.flac"))

        val cleaned = LocalTrackMetadataParser.cleanEncryptedTrackTitle(
            layoutFileName = "F0M00039MnYb0qxYhV.mflac",
            displayFileName = "周杰伦 - 晴天 [mqms2].mflac2.flac",
        )
        assertEquals("晴天", cleaned.title)
        assertEquals("周杰伦", cleaned.artist)
    }

    @Test
    fun `LocalTrackMatcher prefers original studio track over live, remix and cover variants`() {
        val studio = Song(
            id = "0039MnYb0qxYhV",
            title = "晴天",
            artist = "周杰伦",
            albumUrl = "https://y.gtimg.cn/music/photo_new/T002R300x300M000000MkMni19ClKG.jpg",
            albumId = "000MkMni19ClKG",
            interval = 269,
        )
        val live = Song(
            id = "liveMid001",
            title = "晴天 (Live)",
            artist = "周杰伦",
            albumUrl = "https://y.gtimg.cn/x.jpg",
            albumId = "albLive",
            interval = 310,
        )
        val dj = Song(
            id = "djMid002",
            title = "晴天 (DJ版)",
            artist = "某DJ",
            albumUrl = "https://y.gtimg.cn/y.jpg",
            albumId = "albDj",
            interval = 268,
        )

        val picked = LocalTrackMatcher.pickBestCandidate(
            queryTitle = "晴天",
            queryArtist = "周杰伦",
            durationSec = 270,
            candidates = listOf(dj, live, studio),
        )
        assertEquals("0039MnYb0qxYhV", picked?.id)
    }

    @Test
    fun `LocalTrackMatcher rejects unrelated songs below acceptance threshold`() {
        val unrelated = Song(
            id = "wrongMid",
            title = "Completely Different Track",
            artist = "Other Singer",
            albumUrl = "",
            interval = 120,
        )
        val picked = LocalTrackMatcher.pickBestCandidate(
            queryTitle = "晴天",
            queryArtist = "周杰伦",
            durationSec = 269,
            candidates = listOf(unrelated),
        )
        assertNull(picked)
    }

    @Test
    fun `LocalTrackEnrichmentCodec round-trips entries and rejects wrong schema version`() {
        val original = mapOf(
            "local:42" to LocalTrackEnrichment(
                localId = "local:42",
                matchedSongmid = "0039MnYb0qxYhV",
                matchedSongId = 97773L,
                title = "晴天",
                artist = "周杰伦",
                artistId = "0025NhlN2yWrP4",
                albumId = "000MkMni19ClKG",
                albumName = "叶惠美",
                coverUrl = "https://y.gtimg.cn/music/photo_new/T002R500x500M000000MkMni19ClKG.jpg",
                coverUrlLarge = "https://y.gtimg.cn/music/photo_new/T002R800x800M000000MkMni19ClKG.jpg",
                durationSec = 269,
                matchedAtMs = 1_700_000_000_000L,
                lastAttemptMs = 1_700_000_000_000L,
            ),
        )
        val encoded = LocalTrackEnrichmentCodec.encode(original)
        val decoded = LocalTrackEnrichmentCodec.decode(encoded)
        assertEquals(original, decoded)
        assertTrue(LocalTrackEnrichmentCodec.decode("""{"version":99,"entries":[]}""").isEmpty())
    }

    @Test
    fun `LocalSidecarLyricsReader detects UTF-8 BOM, GB18030 and reads sibling lrc file`() {
        val sample = "[00:01.00]故事的小黄花\n[00:05.00]从出生那年就飘着"
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + sample.toByteArray(Charsets.UTF_8)
        assertEquals(sample, LocalSidecarLyricsReader.readTextWithCharsetDetection(utf8Bom))

        val gbBytes = sample.toByteArray(Charset.forName("GB18030"))
        assertEquals(sample, LocalSidecarLyricsReader.readTextWithCharsetDetection(gbBytes))

        val tempDir = File(System.getProperty("java.io.tmpdir"), "ianmusica_lrc_test_${System.nanoTime()}")
        try {
            assertTrue(tempDir.mkdirs())
            val audio = File(tempDir, "周杰伦 - 晴天.flac").apply { writeText("fake") }
            File(tempDir, "周杰伦 - 晴天.lrc").writeText(sample, Charsets.UTF_8)
            val loaded = LocalSidecarLyricsReader.readSidecarLrc(audio.absolutePath)
            assertNotNull(loaded)
            assertTrue(loaded!!.contains("故事的小黄花"))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
