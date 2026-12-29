package com.ianmusica.android.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanSmallArtworkLoadingSize
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.SelectionBar
import com.ianmusica.android.ui.components.SelectionBarButton
import com.ianmusica.android.ui.components.SelectionCheckbox
import com.ianmusica.android.ui.components.SelectionState
import com.ianmusica.android.ui.components.SongMoreMenuButton
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.songListDividerColor
import com.ianmusica.android.utils.TimeUtils.formatPlayCount
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton

internal fun LazyListScope.recentSongsItems(
    filteredSongs: List<PlaylistItem>,
    allIds: List<String>,
    hasAnySongs: Boolean,
    sortOrder: LibrarySongSortOrder = LibrarySongSortOrder.DEFAULT,
    onSongClick: (PlaylistItem) -> Unit,
    onPlayAll: (List<PlaylistItem>, Int) -> Unit,
    selection: SelectionState,
    onRemoveSelected: (List<String>) -> Unit,
) {
    if (!hasAnySongs) {
        item(key = "recent-empty", contentType = "empty") {
            EmptyState(message = stringResource(R.string.lib_no_recent_songs))
        }
        return
    }

    if (filteredSongs.isNotEmpty() && !selection.active) {
        item(key = "recent-actions", contentType = "actions") {
            LibraryPlayActionRow(
                onPlayAll = { onPlayAll(filteredSongs, 0) },
                onShuffleAll = { onPlayAll(filteredSongs.shuffled(), 0) },
                onEnterSelection = { selection.enter() },
            )
        }
    }

    if (selection.active) {
        item(key = "recent-selection", contentType = "selection_bar") {
            val uniqueCount = remember(allIds) { allIds.distinct().size }
            SelectionBar(
                count = selection.count,
                total = filteredSongs.size,
                allSelected = uniqueCount > 0 && selection.count == uniqueCount,
                onToggleSelectAll = {
                    if (selection.count == uniqueCount) selection.clearSelection()
                    else selection.selectAll(allIds)
                },
                onExit = { selection.exit() },
                modifier = Modifier.padding(horizontal = IanHomeRowHorizontalPadding, vertical = 4.dp),
            ) {
                SelectionBarButton(
                    text = stringResource(R.string.selection_remove),
                    icon = null,
                    sfSymbol = "trash",
                    danger = true,
                    enabled = selection.count > 0,
                    onClick = {
                        onRemoveSelected(selection.selectedIds.toList())
                        selection.exit()
                    },
                )
            }
        }
    }

    if (filteredSongs.isEmpty()) {
        item(key = "recent-no-match", contentType = "empty") {
            EmptyState(message = stringResource(R.string.lib_no_matching_songs))
        }
    } else {
        item(key = "recent-top-divider", contentType = "divider") {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = IanHomeRowHorizontalPadding),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
        itemsIndexed(
            items = filteredSongs,
            key = { idx, item -> "recent_${sortOrder.name}_${item.songmid}_$idx" },
            contentType = { _, _ -> "library_song" },
        ) { index, song ->
            LibrarySongItem(
                item = song,
                onClick = { onPlayAll(filteredSongs, index) },
                selectionMode = selection.active,
                selected = selection.isSelected(song.songmid),
                onToggleSelection = { selection.toggle(song.songmid) },
                onRemoveClick = { onRemoveSelected(listOf(song.songmid)) },
                showDivider = index < filteredSongs.lastIndex,
            )
        }
    }
}

/**
 * Apple Music / MeiloX+ 双胶囊快速操作行：播放全部 + 随机播放 + 批量管理。
 */
@Composable
internal fun LibraryPlayActionRow(
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onEnterSelection: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val pageCanvas = if (colors.isDark) colors.groupedBackground else androidx.compose.ui.graphics.Color.White
    val actionBackdrop = rememberCanvasBackdrop { drawRect(pageCanvas) }
    CompositionLocalProvider(
        LocalIosToolbarActionGroup provides null,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
    ) {
        BottomNavigationContact(
            backdrop = actionBackdrop,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 4.dp)
                .height(44.dp),
        ) {
            GlassSurface(
                onClick = onPlayAll,
                emphasis = GlassEmphasis.Prominent,
                style = GlassSurfaceStyle.Navigation,
                shape = Capsule(),
                navigationSurfaceColor = colors.accent,
                backdrop = actionBackdrop,
                nativeNavigationFlex = true,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SfIcon("play.fill", null, tint = androidx.compose.ui.graphics.Color.White, size = 14.dp)
                    Text(
                        text = stringResource(R.string.browse_play_all),
                        style = IosTypography.subheadline,
                        fontWeight = FontWeight.SemiBold,
                        color = androidx.compose.ui.graphics.Color.White,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

            GlassSurface(
                onClick = onShuffleAll,
                emphasis = GlassEmphasis.Regular,
                style = GlassSurfaceStyle.Navigation,
                shape = Capsule(),
                backdrop = actionBackdrop,
                nativeNavigationFlex = true,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SfIcon("shuffle", null, tint = colors.content, size = 14.dp)
                    Text(
                        text = stringResource(R.string.action_shuffle),
                        style = IosTypography.subheadline,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.content,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            if (onEnterSelection != null) {
                Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))
                GlassSurface(
                    onClick = onEnterSelection,
                    emphasis = GlassEmphasis.Regular,
                    style = GlassSurfaceStyle.Navigation,
                    shape = Capsule(),
                    backdrop = actionBackdrop,
                    nativeNavigationFlex = true,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SfIcon(
                            systemName = "checklist",
                            contentDescription = stringResource(R.string.selection_enter),
                            tint = colors.content,
                            size = 18.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelectionEnterButton(visible: Boolean, onClick: () -> Unit) {
    if (!visible) return
    SelectionBarButton(
        text = stringResource(R.string.selection_enter),
        icon = null,
        sfSymbol = "checklist",
        onClick = onClick,
    )
}

@Composable
internal fun LibrarySongItem(
    item: PlaylistItem,
    onClick: () -> Unit,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelection: () -> Unit = {},
    onRemoveClick: (() -> Unit)? = null,
    removeLabel: String? = null,
    showDivider: Boolean = true,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(6.dp) }
    val playCountText = formatPlayCount(item.playCount)

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clickable(role = Role.Button) {
                    if (selectionMode) onToggleSelection() else onClick()
                }
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = selectionMode,
                enter = fadeIn(tween(180)) + expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 400f)),
                exit = fadeOut(tween(140)) + shrinkHorizontally(spring(dampingRatio = 0.8f, stiffness = 400f)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectionCheckbox(selected = selected, onClick = onToggleSelection)
                    Spacer(Modifier.width(12.dp))
                }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(shape)
                    .background(colors.content.copy(alpha = if (colors.isDark) 0.08f else 0.05f))
                    .homeArtworkBorder(shape),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    symbol = SfSymbol.MusicNote,
                    contentDescription = null,
                    tint = colors.secondaryContent.copy(alpha = 0.45f),
                    size = 20.dp,
                )
                if (item.albumUrl.isNotBlank()) {
                    IanAsyncImage(
                        loadingSize = IanSmallArtworkLoadingSize,
                        model = item.albumUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Normal,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.artist,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (playCountText != null) {
                        Spacer(Modifier.width(6.dp))
                        SfIcon(
                            systemName = "headphones",
                            contentDescription = null,
                            tint = colors.tertiaryContent,
                            size = 11.dp,
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = playCountText,
                            fontSize = 11.sp,
                            color = colors.tertiaryContent,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (!selectionMode) {
                Spacer(Modifier.width(4.dp))
                SongMoreMenuButton(
                    item = item,
                    onPlayNow = onClick,
                    onRemoveClick = onRemoveClick,
                    removeLabel = removeLabel,
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = IanHomeRowHorizontalPadding + 48.dp + 12.dp + if (selectionMode) 34.dp else 0.dp,
                    end = IanHomeRowHorizontalPadding,
                ),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

@Composable
internal fun EmptyState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = IosTypography.subheadline,
            color = LocalGlassColors.current.secondaryContent,
            textAlign = TextAlign.Center,
        )
    }
}
