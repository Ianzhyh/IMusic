package com.ianmusica.android.ui.components

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.toPlaylistItem
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenu
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenuItem

/**
 * 全局歌曲操作宿主（由 `MainScreen` 通过 [LocalSongActions] 注入），
 * 让任意页面（首页 / 发现 / 搜索 / 资料库 / 歌单 / 专辑 / 歌手）的歌曲行 `...` 菜单
 * 都拥有统一的「添加到歌单 / 分享头部网格 + 下一首播放、加入队列、下载、前往专辑、前往艺人、相似电台、收藏」级联液态玻璃菜单。
 */
@Stable
class SongActionsHost(
    val onPlayNext: (PlaylistItem) -> Unit,
    val onAddToQueue: (PlaylistItem) -> Unit,
    val onAddToPlaylist: (Song) -> Unit,
    val onDownload: (Song) -> Unit,
    val onOpenArtist: ((artistId: String, artistName: String) -> Unit)? = null,
    /** 智能多歌手跳转：单歌手直达主页，多歌手弹出歌手选择浮层。 */
    val onOpenSongArtists: ((Song) -> Unit)? = null,
    val onOpenAlbum: ((albumId: String, albumName: String, coverUrl: String) -> Unit)? = null,
    val onPlaySimilar: ((Song) -> Unit)? = null,
    val onToggleFavorite: ((Song) -> Unit)? = null,
    val onDislikeSong: ((Song) -> Unit)? = null,
    /**
     * 打开曲谱查看器。
     *
     * 为 null 表示当前歌曲没有可用曲谱（或宿主未接入曲谱能力），菜单项自动隐藏。
     * 判定由宿主侧预先完成（`SheetMusicRepository.checkAvailability`），
     * 避免在菜单展开时再发一次网络请求。
     */
    val onOpenSheetMusic: ((Song) -> Unit)? = null,
    private val favoriteSongmidsState: State<Set<String>> = mutableStateOf(emptySet()),
) {
    /** 延后按需读取红心集合，确保切换红心不改变 [SongActionsHost] 实例引用，避免全列表所有歌曲行级联重组。 */
    val favoriteSongmids: Set<String> get() = favoriteSongmidsState.value
}

val LocalSongActions = compositionLocalOf<SongActionsHost?> { null }

/**
 * iOS 26 级联液态玻璃歌曲上下文菜单按钮（[GlasmioCascadingMenu]）：
 * 顶部 2 格快捷网格（添加到歌单 | 分享）+ 下方带副标题动作清单（下一首 / 队列 / 下载 / 专辑 / 艺人 / 相似电台 / 收藏 / 移除）。
 */
@Composable
fun SongMoreMenuButton(
    song: Song,
    modifier: Modifier = Modifier,
    tint: Color = LocalGlassColors.current.secondaryContent,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 18.dp,
    onPlayNow: (() -> Unit)? = null,
    onAddToPlaylistClick: (() -> Unit)? = null,
    onArtistClick: (() -> Unit)? = null,
    onRemoveClick: (() -> Unit)? = null,
    removeLabel: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    var anchorBounds by remember { mutableStateOf<Rect?>(null) }
    val coordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val moreDesc = stringResource(R.string.track_more_actions)

    fun openMenu() {
        val b = coordsRef[0]?.takeIf { it.isAttached }?.boundsInWindow()
        if (b != null && !b.isEmpty) anchorBounds = b
        expanded = true
    }

    // 仅在 layout placement 记录坐标引用（零逐帧 onGloballyPositioned / 零空闲协程与菜单引擎开销），
    // 点击展开时由 GlasmioCascadingMenu 按 anchorBounds 原生执行液态变形弹出
    Box(
        modifier = modifier
            .size(buttonSize)
            .onPlaced { coords ->
                coordsRef[0] = coords
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClickLabel = moreDesc,
                onClick = ::openMenu,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            symbol = SfSymbol.Ellipsis,
            contentDescription = moreDesc,
            tint = tint,
            size = iconSize,
        )
    }

    if (expanded) {
        val host = LocalSongActions.current
        val context = LocalContext.current
        val backdrop = LocalBlurBackdrop.current

        val resolvedAddToPlaylist = onAddToPlaylistClick ?: host?.let { { it.onAddToPlaylist(song) } }
        val resolvedArtistClick = onArtistClick ?: when {
            host?.onOpenSongArtists != null && (song.artists.isNotEmpty() || song.artist.isNotBlank() || song.artistId.isNotBlank()) ->
                ({ host.onOpenSongArtists.invoke(song) })
            song.artistId.isNotBlank() && host?.onOpenArtist != null ->
                ({ host.onOpenArtist.invoke(song.artistId, song.artist) })
            else -> null
        }
        val resolvedAlbumClick = if (song.albumId.isNotBlank() && host?.onOpenAlbum != null) {
            { host.onOpenAlbum.invoke(song.albumId, song.albumName.ifBlank { song.title }, song.albumUrl) }
        } else null
        val isOnline = song.id.isNotBlank() && !com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(song.id)
        val canDownload = host != null && isOnline
        val canPlaySimilar = host?.onPlaySimilar != null && isOnline
        val canShare = isOnline
        val canToggleFav = host?.onToggleFavorite != null && song.id.isNotBlank()
        val isFavorited = host?.favoriteSongmids?.contains(song.id) == true

        val playNowText = stringResource(R.string.track_play_now)
        val playNextText = stringResource(R.string.track_play_next)
        val addToQueueText = stringResource(R.string.track_add_to_queue)
        val addToPlaylistText = stringResource(R.string.player_add_to_playlist)
        val similarRadioText = stringResource(R.string.track_similar_radio)
        val downloadText = stringResource(R.string.player_download)
        val viewAlbumText = stringResource(R.string.track_view_album)
        val viewArtistText = stringResource(R.string.track_view_artist)
        val favoriteText = stringResource(if (isFavorited) R.string.track_unfavorite else R.string.track_favorite)
        val sheetMusicText = stringResource(R.string.track_view_sheet_music)
        val dislikeText = stringResource(R.string.track_dislike)
        val shareText = stringResource(R.string.action_share)
        val removeText = removeLabel ?: stringResource(R.string.selection_remove)

        fun shareSong() {
            val webUrl = com.ianmusica.android.utils.ShareLinkParser.buildSongShareUrl(song.id)
            val deepLink = com.ianmusica.android.utils.ShareLinkParser.buildSongDeepLink(song.id)
            val text = context.getString(
                R.string.share_song_dual_template,
                song.title,
                song.artist,
                webUrl,
                deepLink,
            )
            com.ianmusica.android.utils.ShareLinkClipboardGuard.markSelfShared(text)
            val intent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, text)
                type = "text/plain"
            }
            runCatching {
                context.startActivity(
                    Intent.createChooser(
                        intent,
                        context.getString(R.string.share_song_chooser_title),
                    ),
                )
            }
        }

        val headerActions = buildList {
            resolvedAddToPlaylist?.let { add ->
                add(
                    GlasmioCascadingMenuItem(
                        title = addToPlaylistText,
                        systemName = "plus.circle",
                        onClick = add,
                    ),
                )
            }
            if (canShare) {
                add(
                    GlasmioCascadingMenuItem(
                        title = shareText,
                        systemName = "square.and.arrow.up",
                        onClick = ::shareSong,
                    ),
                )
            }
        }

        val items = buildList {
            onPlayNow?.let { play ->
                add(
                    GlasmioCascadingMenuItem(
                        title = playNowText,
                        systemName = "play.fill",
                        onClick = play,
                    ),
                )
            }
            host?.let { h ->
                add(
                    GlasmioCascadingMenuItem(
                        title = playNextText,
                        systemName = "text.line.first.and.arrowtriangle.forward",
                        onClick = { h.onPlayNext(song.toPlaylistItem()) },
                    ),
                )
                add(
                    GlasmioCascadingMenuItem(
                        title = addToQueueText,
                        systemName = "text.badge.plus",
                        onClick = { h.onAddToQueue(song.toPlaylistItem()) },
                    ),
                )
            }
            if (canDownload) {
                add(
                    GlasmioCascadingMenuItem(
                        title = downloadText,
                        systemName = "arrow.down.circle",
                        onClick = { host.onDownload(song) },
                    ),
                )
            }
            var addedNavigationSection = false
            resolvedAlbumClick?.let { openAlbum ->
                addedNavigationSection = true
                add(
                    GlasmioCascadingMenuItem(
                        title = viewAlbumText,
                        subtitle = song.albumName.takeIf { it.isNotBlank() },
                        systemName = "square.stack",
                        separatorBefore = isNotEmpty(),
                        onClick = openAlbum,
                    ),
                )
            }
            resolvedArtistClick?.let { openArtist ->
                add(
                    GlasmioCascadingMenuItem(
                        title = viewArtistText,
                        subtitle = song.artist.takeIf { it.isNotBlank() },
                        systemName = "person.crop.circle",
                        separatorBefore = !addedNavigationSection && isNotEmpty(),
                        onClick = openArtist,
                    ),
                )
                addedNavigationSection = true
            }
            val playSimilar = host?.onPlaySimilar
            if (canPlaySimilar && playSimilar != null) {
                add(
                    GlasmioCascadingMenuItem(
                        title = similarRadioText,
                        systemName = "dot.radiowaves.left.and.right",
                        separatorBefore = !addedNavigationSection && isNotEmpty(),
                        onClick = { playSimilar(song) },
                    ),
                )
            }
            host?.onOpenSheetMusic?.let { openSheet ->
                if (isOnline) {
                    add(
                        GlasmioCascadingMenuItem(
                            title = sheetMusicText,
                            systemName = "music.note.list",
                            separatorBefore = !addedNavigationSection && isNotEmpty(),
                            onClick = { openSheet(song) },
                        ),
                    )
                    addedNavigationSection = true
                }
            }
            val toggleFav = host?.onToggleFavorite
            if (canToggleFav && toggleFav != null) {
                add(
                    GlasmioCascadingMenuItem(
                        title = favoriteText,
                        systemName = if (isFavorited) "heart.fill" else "heart",
                        separatorBefore = isNotEmpty(),
                        onClick = { toggleFav(song) },
                    ),
                )
            }
            val dislikeSong = host?.onDislikeSong
            if (dislikeSong != null && isOnline) {
                add(
                    GlasmioCascadingMenuItem(
                        title = dislikeText,
                        systemName = "hand.thumbsdown",
                        separatorBefore = !(canToggleFav && toggleFav != null) && isNotEmpty(),
                        onClick = { dislikeSong(song) },
                    ),
                )
            }
            onRemoveClick?.let { remove ->
                add(
                    GlasmioCascadingMenuItem(
                        title = removeText,
                        systemName = "trash",
                        destructive = true,
                        separatorBefore = isNotEmpty(),
                        onClick = remove,
                    ),
                )
            }
        }

        if (items.isNotEmpty() || headerActions.isNotEmpty()) {
            GlasmioCascadingMenu(
                anchorBounds = anchorBounds,
                items = items,
                headerActions = headerActions,
                title = song.title.ifBlank { moreDesc },
                expandedDescription = moreDesc,
                collapsedDescription = moreDesc,
                backdrop = backdrop,
                useAccentIcons = true,
                onDismiss = { expanded = false },
            )
        } else {
            androidx.compose.runtime.LaunchedEffect(Unit) { expanded = false }
        }
    }
}

/** 面向 [PlaylistItem] 的便捷重载。 */
@Composable
fun SongMoreMenuButton(
    item: PlaylistItem,
    modifier: Modifier = Modifier,
    tint: Color = LocalGlassColors.current.secondaryContent,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 18.dp,
    onPlayNow: (() -> Unit)? = null,
    onAddToPlaylistClick: (() -> Unit)? = null,
    onRemoveClick: (() -> Unit)? = null,
    removeLabel: String? = null,
) {
    val song = remember(item.songmid, item.title, item.artist, item.albumUrl, item.mediaMid, item.artistId, item.albumId, item.albumName) {
        Song(
            id = item.songmid,
            title = item.title,
            artist = item.artist,
            albumUrl = item.albumUrl,
            mediaMid = item.mediaMid.orEmpty(),
            artistId = item.artistId,
            albumId = item.albumId,
            albumName = item.albumName,
        )
    }
    SongMoreMenuButton(
        song = song,
        modifier = modifier,
        tint = tint,
        buttonSize = buttonSize,
        iconSize = iconSize,
        onPlayNow = onPlayNow,
        onAddToPlaylistClick = onAddToPlaylistClick,
        onRemoveClick = onRemoveClick,
        removeLabel = removeLabel,
    )
}
