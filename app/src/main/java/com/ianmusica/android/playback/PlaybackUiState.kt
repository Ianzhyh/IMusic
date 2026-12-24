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
    /** 曲库时长，仅作短试听兜底；旧恢复快照缺省为 0，不触发时长校验。 */
    val expectedDurationMs: Long = 0L,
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
    /** 当前歌曲的 AI 歌词词典词条（英语/日语/韩语/粤语等高频词句释义），空表示无词典。 */
    val aiDictEntries: List<com.ianmusica.android.domain.AiDictEntry> = emptyList(),
    /** 当前歌曲真实评论数角标（如 `"40w+"` / `"999+"`），由 `CommentCountSrv.GetCmCount` 轻量获取。 */
    val commentCountText: String = "",
    /** 在线曲目为自身 songmid；本地曲目若已自动匹配 QQ 音乐，则为对应的在线 songmid。 */
    val effectiveOnlineSongmid: String = "",
    val isFavorite: Boolean = false,
    val audioQualityLabel: String = "",
    /** 自动电台是否正在后台匹配下一批相似歌曲（用于队列底部轻提示）。 */
    val isRadioPrefetching: Boolean = false,
    /** 最近一段因不可播放而自动跳过的曲目标题；其它成功切歌与手动切歌清空。 */
    val skippableNotice: String = "",
    /** 播放倍速（0.5× ~ 2.0×，音高不变）。 */
    val playbackSpeed: Float = 1.0f,
    /** A-B 区间复读起点（毫秒），null 表示未设置。 */
    val abLoopStartMs: Long? = null,
    /** A-B 区间复读终点（毫秒），非空且大于起点时自动循环复读。 */
    val abLoopEndMs: Long? = null,
)
