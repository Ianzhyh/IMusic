package com.ianmusica.android.ui.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.LyricStyle
import com.ianmusica.android.playback.AlbumPalette
import com.ianmusica.android.ui.components.JellyLyricsList
import io.github.neoruaa.glasmio.glass.render.Backdrop

/**
 * 歌词区的唯一入口。按 [LyricSettings.style] 在两条渲染链之间切换：
 *
 * - [LyricStyle.KARAOKE] → [KaraokeLyrics]（vendored accompanist-lyrics：逐字擦亮 + 抬升 + 光晕 + 平衡换行）
 * - [LyricStyle.JELLY]   → [JellyLyricsList]（本项目原有：9 行错峰果冻波浪 + 整行填充）
 *
 * 两条链都从**同一个** `positionState` 读取位置，都在**绘制阶段**读，不会每帧重组；
 * 通过 [entryAlphaProvider] 将歌词切入淡入直接合并进 [KaraokeLyrics] 单一 `BlendMode.Plus` 离屏层，
 * 避免外层 `alpha < 1f` 破坏加法混色引发首帧变深闪烁。
 */
@Composable
fun LyricsSurface(
    lyrics: List<LyricLine>,
    isLoading: Boolean,
    positionState: State<Long>,
    settings: LyricSettings,
    onSeekTo: (Long) -> Unit,
    isPlaying: Boolean = true,
    isVisible: Boolean = true,
    bottomPadding: Dp = 40.dp,
    entryAlphaProvider: () -> Float = { 1f },
    onControlsVisibilityChange: ((Boolean) -> Unit)? = null,
    songTitle: String = "",
    songArtist: String = "",
    coverUrl: String = "",
    albumPalette: AlbumPalette? = null,
    barBackdrop: Backdrop? = null,
    onOpenLyricPoster: ((List<LyricPosterLine>) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val positionProvider = { positionState.value }
    when (settings.style) {
        LyricStyle.KARAOKE -> KaraokeLyrics(
            lyrics = lyrics,
            positionMs = positionProvider,
            onSeekTo = onSeekTo,
            settings = settings,
            isLoading = isLoading,
            isPlaying = isPlaying,
            isVisible = isVisible,
            bottomPadding = bottomPadding,
            entryAlphaProvider = entryAlphaProvider,
            onControlsVisibilityChange = onControlsVisibilityChange,
            songTitle = songTitle,
            songArtist = songArtist,
            coverUrl = coverUrl,
            albumPalette = albumPalette,
            barBackdrop = barBackdrop,
            onOpenLyricPoster = onOpenLyricPoster,
            modifier = modifier,
        )

        LyricStyle.JELLY -> JellyLyricsList(
            lyrics = lyrics,
            isLoading = isLoading,
            positionMs = positionProvider,
            onSeekTo = onSeekTo,
            showTranslation = settings.showTranslation,
            showPhonetic = settings.showPhonetic,
            settings = settings,
            bottomPadding = bottomPadding,
            modifier = modifier.graphicsLayer { alpha = entryAlphaProvider().coerceIn(0f, 1f) },
        )
    }
}