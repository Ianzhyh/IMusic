package com.ianmusica.android.ui.listen

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.Song
import com.ianmusica.android.ui.components.PlaylistDetailTemplate
import com.ianmusica.android.ui.main.DynamicCoverVideoLayer
import com.ianmusica.android.ui.settings.canSaveAlbumToCloud

/**
 * 专辑详情页：复用 [PlaylistDetailTemplate] 的封面取色背景与 MeiloX 英雄布局。
 */
@Composable
fun AlbumDetailPage(
    albummid: String,
    albumName: String,
    viewModel: AlbumArtistViewModel,
    onBack: () -> Unit,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
    onAddAllToPlaylist: (List<Song>) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    /** 点击曲目行内的歌手名 → 跳转歌手页。 */
    onOpenArtist: (String, String) -> Unit = { _, _ -> },
    /** 智能多歌手跳转回调（优先于 [onOpenArtist]，合作曲弹出多歌手选择浮层）。 */
    onOpenSongArtists: ((Song) -> Unit)? = null,
    /** 当前专辑是否已被收藏至 QQ 音乐云端。 */
    isSaved: Boolean = false,
    /** 云端收藏 / 取消收藏专辑回调（参数为数字 albumId 与目标收藏状态）。 */
    onToggleSaveAlbum: ((Long, Boolean) -> Unit)? = null,
    /** 初始封面 URL（由列表卡片带入，加载阶段立即渲染真实封面与背景取色）。 */
    initialCoverUrl: String = "",
    /** 联动外观「全幅沉浸封面」设置。 */
    fullBleedImmersive: Boolean = false,
    /** 打开专辑评论（参数为数字 albumId 字符串与专辑标题）。 */
    onOpenComments: ((String, String) -> Unit)? = null,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(albummid) { viewModel.loadAlbum(albummid) }
    val state by viewModel.albumState.collectAsStateWithLifecycle()
    val albumDynamicCover by viewModel.albumDynamicCover.collectAsStateWithLifecycle()
    var albumDynamicCoverFailed by remember(albummid, albumDynamicCover?.uri) { mutableStateOf(false) }

    val retryFailedText = stringResource(R.string.album_load_failed)
    val albumLabel = stringResource(R.string.album_label)

    val successDetail = (state as? AlbumUiState.Success)?.detail
    val isLoading = state is AlbumUiState.Loading
    val errorMessage = (state as? AlbumUiState.Error)?.message?.ifEmpty { retryFailedText }
    val resolvedTitle = successDetail?.name?.ifEmpty { albumName } ?: albumName
    val resolvedSubtitle = if (successDetail != null) {
        buildString {
            append(successDetail.artist.ifEmpty { albumLabel })
            if (successDetail.date.isNotEmpty()) append(" · ").append(successDetail.date)
            if (successDetail.company.isNotEmpty()) append(" · ").append(successDetail.company)
        }
    } else {
        albumLabel
    }
    val resolvedCoverUrl = successDetail?.coverUrl?.takeIf { it.isNotBlank() }
        ?: initialCoverUrl.takeIf { it.isNotBlank() }
    val resolvedSongs = successDetail?.songs ?: emptyList()
    val toggleSaveCallback = if (
        successDetail != null &&
        canSaveAlbumToCloud(successDetail.numericAlbumId, onToggleSaveAlbum != null)
    ) {
        { onToggleSaveAlbum?.invoke(successDetail.numericAlbumId, !isSaved) ?: Unit }
    } else null

    PlaylistDetailTemplate(
        title = resolvedTitle,
        subtitle = resolvedSubtitle,
        coverUrl = resolvedCoverUrl,
        songs = resolvedSongs,
        isLoading = isLoading,
        errorMessage = errorMessage,
        onRetry = if (errorMessage != null) ({ viewModel.loadAlbum(albummid) }) else null,
        onBack = onBack,
        onPlayAll = { if (resolvedSongs.isNotEmpty()) onPlayAll(resolvedSongs, 0) },
        onShuffleAll = { if (resolvedSongs.isNotEmpty()) onShuffleAll(resolvedSongs.shuffled()) },
        onAddAllToPlaylist = { if (resolvedSongs.isNotEmpty()) onAddAllToPlaylist(resolvedSongs) },
        isSaved = isSaved,
        onToggleSavePlaylist = toggleSaveCallback,
        onSongClick = onSongClick,
        onAddToPlaylist = onAddToPlaylist,
        shareUrl = com.ianmusica.android.utils.ShareLinkParser.buildAlbumShareUrl(albummid),
        deepLinkUrl = com.ianmusica.android.utils.ShareLinkParser.buildAlbumDeepLink(albummid),
        onArtistClick = if (successDetail != null) {
            { song ->
                if (onOpenSongArtists != null) {
                    onOpenSongArtists(song)
                } else {
                    val artistId = song.artistId.ifEmpty { successDetail.artistId }
                    if (artistId.isNotEmpty()) {
                        onOpenArtist(artistId, song.artist.ifEmpty { successDetail.artist })
                    }
                }
            }
        } else null,
        coverOverlay = if (successDetail != null && albumDynamicCover != null && !albumDynamicCoverFailed) {
            {
                DynamicCoverVideoLayer(
                    cover = albumDynamicCover,
                    isPlaying = true,
                    isVisible = true,
                    onPlaybackFailed = { albumDynamicCoverFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else null,
        fullBleedImmersive = fullBleedImmersive,
        onOpenComments = if (onOpenComments != null && (successDetail?.numericAlbumId ?: 0L) > 0L) {
            { onOpenComments(successDetail!!.numericAlbumId.toString(), resolvedTitle) }
        } else null,
        contentPadding = PaddingValues(bottom = bottomPadding),
        modifier = modifier,
    )
}
