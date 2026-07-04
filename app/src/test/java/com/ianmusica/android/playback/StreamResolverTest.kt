package com.ianmusica.android.playback

import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamResolverTest {
    private val streamUrlCacheRepository = mockk<StreamUrlCacheRepository>()
    private val resolver = StreamResolver(streamUrlCacheRepository)

    @Test
    fun `resolve returns url from repository`() = runTest {
        coEvery { streamUrlCacheRepository.getStreamUrl("song1", any()) } returns "https://example.com/song1.mp3"
        val result = resolver.resolve("song1")
        assertEquals("https://example.com/song1.mp3", result)
    }

    @Test
    fun `resolve returns null when repository returns null`() = runTest {
        coEvery { streamUrlCacheRepository.getStreamUrl("unknown", any()) } returns null
        val result = resolver.resolve("unknown")
        assertNull(result)
    }

    @Test
    fun `isPlaceholderUri detects placeholder scheme`() {
        assertTrue(resolver.isPlaceholderUri("ianmusic://songmid/abc123"))
        assertTrue(!resolver.isPlaceholderUri("https://example.com/song.mp3"))
    }

    @Test
    fun `extractSongmid extracts id from placeholder uri`() {
        assertEquals("abc123", resolver.extractSongmid("ianmusic://songmid/abc123"))
        assertEquals("abc123", resolver.extractSongmid("ianmusic://songmid/abc123?quality=high"))
    }
}
