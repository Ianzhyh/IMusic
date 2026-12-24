package com.ianmusica.android.ui.library

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.SelectionBar
import com.ianmusica.android.ui.components.SelectionBarButton
import com.ianmusica.android.ui.components.SelectionState
import com.ianmusica.android.ui.components.songListDividerColor
import java.text.Collator
import java.util.Locale

/** 曲库歌曲列表排序方式（默认 / 按歌名 / 按歌手 / 按播放量）。 */
internal enum class LibrarySongSortOrder {
    DEFAULT,
    TITLE,
    ARTIST,
    PLAY_COUNT,
}

/** 按指定排序方式对曲目进行排序（中英文混排走简体中文拼音 Collator，播放量按降序并保持同分稳定）。 */
internal fun sortLibrarySongs(
    songs: List<PlaylistItem>,
    order: LibrarySongSortOrder,
): List<PlaylistItem> {
    if (order == LibrarySongSortOrder.DEFAULT || songs.size <= 1) return songs
    if (order == LibrarySongSortOrder.PLAY_COUNT) {
        return songs.sortedByDescending { it.playCount }
    }
    val collator = Collator.getInstance(Locale.CHINA).apply {
        strength = Collator.PRIMARY
    }
    // O(N) 预计算 CollationKey，替代排序器内部 O(N log N) 次中文拼音 locale 解析
    return when (order) {
        LibrarySongSortOrder.TITLE -> songs
            .map { song ->
                Triple(song, collator.getCollationKey(song.title), collator.getCollationKey(song.artist))
            }
            .sortedWith { a, b ->
                val cmp = a.second.compareTo(b.second)
                if (cmp != 0) cmp else a.third.compareTo(b.third)
            }
            .map { it.first }
        LibrarySongSortOrder.ARTIST -> songs
            .map { song ->
                Triple(song, collator.getCollationKey(song.artist), collator.getCollationKey(song.title))
            }
            .sortedWith { a, b ->
                val cmp = a.second.compareTo(b.second)
                if (cmp != 0) cmp else a.third.compareTo(b.third)
            }
            .map { it.first }
        else -> songs
    }
}

/** 统一过滤并排序曲库歌曲，便于在 Composable 中 remember 缓存，避免滚动与多选时重复排序千级列表。 */
internal fun filterAndSortLibrarySongs(
    songs: List<PlaylistItem>,
    query: String,
    order: LibrarySongSortOrder,
): List<PlaylistItem> {
    if (songs.isEmpty()) return emptyList()
    val matched = if (query.isBlank()) songs else {
        val q = query.lowercase()
        songs.filter { it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) }
    }
    return sortLibrarySongs(matched, order)
}

internal fun LazyListScope.favoriteSongsItems(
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
        item(key = "fav-empty", contentType = "empty") {
            EmptyState(message = stringResource(R.string.lib_no_favorites))
        }
        return
    }

    if (filteredSongs.isNotEmpty() && !selection.active) {
        item(key = "fav-actions", contentType = "actions") {
            LibraryPlayActionRow(
                onPlayAll = { onPlayAll(filteredSongs, 0) },
                onShuffleAll = { onPlayAll(filteredSongs.shuffled(), 0) },
                onEnterSelection = { selection.enter() },
            )
        }
    }

    if (selection.active) {
        item(key = "fav-selection", contentType = "selection_bar") {
            val uniqueCount = androidx.compose.runtime.remember(allIds) { allIds.distinct().size }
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
                    text = stringResource(R.string.selection_remove_favorite),
                    icon = null,
                    sfSymbol = "heart.slash",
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
        item(key = "fav-no-match", contentType = "empty") {
            EmptyState(message = stringResource(R.string.lib_no_matching_songs))
        }
    } else {
        item(key = "fav-top-divider", contentType = "divider") {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = IanHomeRowHorizontalPadding),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
        itemsIndexed(
            items = filteredSongs,
            key = { idx, item -> "fav_${sortOrder.name}_${item.songmid}_$idx" },
            contentType = { _, _ -> "library_song" },
        ) { index, song ->
            val removeFavLabel = stringResource(R.string.selection_remove_favorite)
            LibrarySongItem(
                item = song,
                onClick = { onPlayAll(filteredSongs, index) },
                selectionMode = selection.active,
                selected = selection.isSelected(song.songmid),
                onToggleSelection = { selection.toggle(song.songmid) },
                onRemoveClick = { onRemoveSelected(listOf(song.songmid)) },
                removeLabel = removeFavLabel,
                showDivider = index < filteredSongs.lastIndex,
            )
        }
    }
}
