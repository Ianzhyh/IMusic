package com.ianmusica.android.ui.browse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.Song
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanBottomSheet
import com.ianmusica.android.ui.components.IanHomeCardSpacing
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.SongListItem
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.shouldUseTabletLayout
import com.ianmusica.android.ui.listen.HomeViewModel
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

/**
 * 发现页「新碟与新歌」分地区液态玻璃抽屉：
 * - 顶部分段切换 `新碟上架`（`NewAlbumServer.get_new_album_info`）与 `新歌首发`（`NewSongServer.get_new_song_info`）；
 * - 5 地区实时胶囊筛选：内地 / 港台 / 欧美 / 韩国 / 日本。
 */
@Composable
fun NewReleasesSheet(
    viewModel: HomeViewModel,
    onSelectAlbum: (AlbumPreview) -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val state by viewModel.newReleasesState.collectAsStateWithLifecycle()
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false)
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val widthSizeClass = rememberWindowWidthSizeClass()
    val columns = if (shouldUseTabletLayout(widthSizeClass)) 4 else 2

    LaunchedEffect(Unit) {
        viewModel.loadNewReleases(tab = state.tab, regionIndex = state.regionIndex)
    }

    val regions = remember {
        listOf(
            0 to R.string.mv_area_mainland,
            1 to R.string.mv_area_hk_tw,
            2 to R.string.mv_area_west,
            3 to R.string.mv_area_korea,
            4 to R.string.mv_area_japan,
        )
    }
    val tabLabels = listOf(
        stringResource(R.string.discover_new_albums_tab),
        stringResource(R.string.discover_new_songs_tab),
    )

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        skipPartiallyExpanded = false,
        title = stringResource(R.string.discover_new_releases_title),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "nr-controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlasmioSegmentedControl(
                        items = listOf(
                            0 to tabLabels[0],
                            1 to tabLabels[1],
                        ),
                        selected = state.tab,
                        onSelected = { nextTab ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.loadNewReleases(tab = nextTab, regionIndex = state.regionIndex)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(regions, key = { _, (idx, _) -> "nr_region_$idx" }) { _, (idx, labelRes) ->
                            val selected = state.regionIndex == idx
                            Box(
                                modifier = Modifier
                                    .clip(Capsule())
                                    .background(
                                        if (selected) colors.accent
                                        else colors.segmentedControlBackground,
                                    )
                                    .clickable(role = Role.Tab) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.loadNewReleases(tab = state.tab, regionIndex = idx)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    style = IosTypography.footnote,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) Color.White else colors.content,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            if (state.loading && ((state.tab == 0 && state.albums.isEmpty()) || (state.tab == 1 && state.songs.isEmpty()))) {
                if (state.tab == 0) {
                    items(3, key = { "nr_skel_alb_$it" }, contentType = { "nr_skel_alb" }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        ) {
                            repeat(columns) {
                                com.ianmusica.android.ui.components.SkeletonSquareCard(
                                    cornerRadius = 12.dp,
                                    imageBottomGap = 6.dp,
                                    titleLines = 1,
                                    titleMinHeight = 18.dp,
                                    showSubtitle = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                } else {
                    item(key = "nr_skel_song_hdr", contentType = "nr_skel_hdr") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            com.ianmusica.android.ui.components.SkeletonBox(modifier = Modifier.width(84.dp).height(14.dp))
                            com.ianmusica.android.ui.components.SkeletonBox(modifier = Modifier.width(74.dp).height(28.dp), shape = Capsule())
                        }
                    }
                    items(8, key = { "nr_skel_song_$it" }, contentType = { "nr_skel_song" }) { idx ->
                        com.ianmusica.android.ui.components.SkeletonSongRow(
                            showIndex = true,
                            horizontalPadding = 16.dp,
                            showDivider = idx < 7,
                        )
                    }
                }
            } else if (state.tab == 0) {
                if (state.albums.isEmpty()) {
                    item(key = "nr-albums-empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.browse_no_results),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                            )
                        }
                    }
                } else {
                    val rows = state.albums.chunked(columns)
                    itemsIndexed(
                        items = rows,
                        key = { idx, row -> "nr_alb_row_${state.regionIndex}_${row.first().id}_$idx" },
                    ) { _, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        ) {
                            row.forEach { album ->
                                NewReleaseAlbumCard(
                                    album = album,
                                    onClick = {
                                        onDismiss()
                                        onSelectAlbum(album)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - row.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                if (state.songs.isEmpty()) {
                    item(key = "nr-songs-empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.browse_no_results),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                            )
                        }
                    }
                } else {
                    item(key = "nr-songs-playall") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.playlist_song_count_short_format, state.songs.size),
                                style = IosTypography.footnote,
                                color = colors.secondaryContent,
                            )
                            GlasmioButton(
                                onClick = {
                                    onPlaySongs(state.songs, 0)
                                    onDismiss()
                                },
                                size = GlasmioButtonSize.Small,
                                emphasis = GlassEmphasis.Prominent,
                            ) {
                                SfIcon("play.fill", null, size = 12.dp)
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.browse_play_all))
                            }
                        }
                    }
                    itemsIndexed(
                        items = state.songs,
                        key = { idx, song -> "nr_song_${state.regionIndex}_${song.id}_$idx" },
                    ) { index, song ->
                        SongListItem(
                            song = song,
                            index = index,
                            showDivider = index < state.songs.lastIndex,
                            onClick = {
                                onPlaySongs(state.songs, index)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun NewReleaseAlbumCard(
    album: AlbumPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(12.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "NewReleaseAlbumScale",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                val s = scale.value
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                .homeArtworkBorder(shape),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                symbol = SfSymbol.MusicNote,
                contentDescription = null,
                tint = colors.secondaryContent.copy(alpha = 0.45f),
                size = 28.dp,
            )
            if (album.coverUrl.isNotBlank()) {
                IanAsyncImage(
                    model = album.coverUrl,
                    contentDescription = album.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = album.name,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = buildString {
            if (album.artist.isNotBlank()) append(album.artist)
            if (album.date.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(album.date)
            }
        }
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                style = IosTypography.caption1,
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
