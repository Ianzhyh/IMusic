package com.ianmusica.android.playback

import androidx.compose.runtime.Immutable
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.PlaylistItem

enum class RepeatMode { OFF, ALL, ONE }

@Immutable
data class PlaybackUiState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentTitle: String = "",
    val currentArtist: String = "",
    val currentArtistId: String = "",
    val currentAlbumId: String = "",
    val currentAlbumName: String = "",
    val currentAlbumUrl: String = "",
    val currentSongmid: String = "",
    val durationMs: Long = 0,
    val playlist: List<PlaylistItem> = emptyList(),
    val currentIndex: Int = 0,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleMode: Boolean = false,
    val playbackError: String? = null,
    val lyrics: List<LyricLine> = emptyList(),
    val lyricsLoading: Boolean = false,
    /** 当前歌曲可用的多风格翻译列表（诗意 / 粤语 / 方言等），空表示上游未提供。 */
    val availableTranslationStyles: List<com.ianmusica.android.domain.MultiStyleTranslation> = emptyList(),
    /** 当前选中的翻译风格 ID；null 表示使用默认官方翻译。 */
    val selectedTranslationStyleId: String? = null,
    val isFavorite: Boolean = false,
    val audioQualityLabel: String = "",
    /** 自动电台是否正在后台匹配下一批相似歌曲（用于队列底部轻提示）。 */
    val isRadioPrefetching: Boolean = false,
)
