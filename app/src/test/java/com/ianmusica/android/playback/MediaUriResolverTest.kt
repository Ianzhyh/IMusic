package com.ianmusica.android.playback

import com.ianmusica.android.domain.PlaylistItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本地 / 在线两条播放路径的判定点。
 *
 * 判错的后果是「本地歌被当成在线歌去解析签名地址」或反之，因此这里把各类 URI 都钉住。
 */
class MediaUriResolverTest {

    private fun item(songmid: String, streamUrl: String = "", mediaMid: String? = null) =
        PlaylistItem(
            songmid = songmid,
            title = "t",
            artist = "a",
            albumUrl = "",
            streamUrl = streamUrl,
            mediaMid = mediaMid
        )

    // ------------------------------------------------------------ 本地 URI

    @Test
    fun `content URI 视为本地`() {
        assertTrue(MediaUriResolver.isLocalUri("content://media/external/audio/media/123"))
    }

    @Test
    fun `file URI 与绝对路径视为本地`() {
        assertTrue(MediaUriResolver.isLocalUri("file:///storage/emulated/0/Music/a.mp3"))
        assertTrue(MediaUriResolver.isLocalUri("/storage/emulated/0/Music/a.mp3"))
    }

    @Test
    fun `asset 与 android resource 视为本地`() {
        assertTrue(MediaUriResolver.isLocalUri("asset:///sound.mp3"))
        assertTrue(MediaUriResolver.isLocalUri("android.resource://pkg/raw/song"))
    }

    @Test
    fun `http 与占位 URI 都不是本地`() {
        assertFalse(MediaUriResolver.isLocalUri("https://dl.stream.qqmusic.qq.com/a.m4a?vkey=1"))
        assertFalse(MediaUriResolver.isLocalUri(PlaybackConstants.buildPlaceholderUri("s1")))
        assertFalse(MediaUriResolver.isLocalUri(""))
    }

    // ------------------------------------------------------- 播放 URI 决策

    @Test
    fun `本地条目直接用原 URI`() {
        val local = "content://media/external/audio/media/42"

        assertEquals(local, MediaUriResolver.playbackUriFor(item("s1", streamUrl = local)))
    }

    @Test
    fun `在线条目用占位 URI 而不是已存的签名地址`() {
        val signed = "https://dl.stream.qqmusic.qq.com/C400x.m4a?vkey=EXPIRED"
        val uri = MediaUriResolver.playbackUriFor(item("s1", streamUrl = signed, mediaMid = "mid1"))

        assertEquals(PlaybackConstants.buildPlaceholderUri("s1", "mid1"), uri)
        assertTrue(uri.startsWith(PlaybackConstants.PLACEHOLDER_URI_SCHEME))
    }

    @Test
    fun `streamUrl 为空的在线条目也用占位 URI`() {
        val uri = MediaUriResolver.playbackUriFor(item("s2"))
        assertEquals("ianmusic://songmid/s2", uri)
    }

    @Test
    fun `本地条目会带上 mediaMid 也不影响判定`() {
        val local = "file:///tmp/a.flac"
        val uri = MediaUriResolver.playbackUriFor(item("s3", streamUrl = local, mediaMid = "m"))
        assertEquals(local, uri)
    }
}
