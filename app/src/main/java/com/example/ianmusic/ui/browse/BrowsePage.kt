package com.example.ianmusic.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ianmusic.domain.*


import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import com.example.ianmusic.ui.components.LiquidButton
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import com.example.ianmusic.ui.components.SongListItem
import com.example.ianmusic.ui.components.ToplistCard
import com.example.ianmusic.ui.components.bounceClick
import com.example.ianmusic.utils.TimeUtils.formatInterval

/**
 * 浏览分类页面
 *
 * 包含：搜索入口、分类标签导航、排行榜、精选歌单
 * 点击分类标签会在页面内展示该分类的歌曲搜索结果
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowsePage(
    onSearchClick: () -> Unit,
    onPlaylistClick: (String, String) -> Unit,
    onToplistClick: (Int, String, String) -> Unit,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    playlists: List<PlaylistPreview>,
    toplists: List<ToplistPreview>,
    onCategorySearch: suspend (String) -> List<Song>,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    // 当前选中的分类标签
                var selectedCategory by remember { mutableStateOf<String?>(null) }
    // 分类搜索结果
                var categorySongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoadingCategory by remember { mutableStateOf(false) }

    // 当选中分类变化时，搜索该分类的歌曲
    LaunchedEffect(selectedCategory) {
        val cat = selectedCategory
        if (cat != null) {
            isLoadingCategory = true
            try {
                categorySongs = onCategorySearch(cat)
            } catch (_: Exception) {
                categorySongs = emptyList()
            }
            isLoadingCategory = false
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = bottomPadding)
    ) {
        // 标题
                item(contentType = "header") {
            Text(
                text = "浏览",
                style = IanMusicTypography.LargeTitle,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .statusBarsPadding()
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // 搜索入口
                item(contentType = "search_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .bounceClick { onSearchClick() }
            ) {
                OutlinedTextField(
                    value = "",
                    onValueChange = {},
                    readOnly = true,
                    placeholder = {
                        Text("搜索歌手、歌曲、歌单", color = IanMusicTheme.extendedColors.textTertiary)
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, null, tint = IanMusicTheme.extendedColors.textTertiary)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IanMusicTheme.extendedColors.accent.copy(alpha = 0.5f),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    enabled = false
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        // 分类标签 - 语种
                item(contentType = "category") {
            CategorySection(
                title = "语种",
                tags = listOf("华语", "欧美", "日语", "韩语", "粤语"),
                selectedTag = selectedCategory,
                onTagClick = { tag ->
                    selectedCategory = if (selectedCategory == tag) null else tag
                }
            )
        }

        // 分类标签 - 风格
                item(contentType = "category") {
            CategorySection(
                title = "风格",
                tags = listOf("流行", "摇滚", "民谣", "电子", "说唱", "R&B", "古典", "爵士", "轻音乐", "古风"),
                selectedTag = selectedCategory,
                onTagClick = { tag ->
                    selectedCategory = if (selectedCategory == tag) null else tag
                }
            )
        }

        // 分类标签 - 场景
                item(contentType = "category") {
            CategorySection(
                title = "场景",
                tags = listOf("清晨", "夜晚", "学习", "工作", "驾车", "运动", "旅行", "下午茶"),
                selectedTag = selectedCategory,
                onTagClick = { tag ->
                    selectedCategory = if (selectedCategory == tag) null else tag
                }
            )
        }

        // 分类标签 - 心情
                item(contentType = "category") {
            CategorySection(
                title = "心情",
                tags = listOf("开心", "伤感", "治愈", "放松", "浪漫", "思念", "孤独", "励志"),
                selectedTag = selectedCategory,
                onTagClick = { tag ->
                    selectedCategory = if (selectedCategory == tag) null else tag
                }
            )
        }

        // 分类搜索结果
                if (selectedCategory != null) {
            item(contentType = "section_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "\"$selectedCategory\" 相关歌曲",
                        style = IanMusicTypography.Title3,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    if (categorySongs.isNotEmpty()) {
                        Text(
                            text = "播放全部",
                            style = IanMusicTypography.Caption1,
                            color = IanMusicTheme.extendedColors.accent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.bounceClick { onPlayAll(categorySongs, 0) }.padding(4.dp)
                        )
                    }
                }
            }
            if (isLoadingCategory) {
                item(contentType = "loading") {
                    Box(modifier = Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                        Text("加载中...", style = IanMusicTypography.Subheadline, color = IanMusicTheme.extendedColors.textSecondary)
                    }
                }
            } else if (categorySongs.isEmpty()) {
                item(contentType = "empty") {
                    Box(modifier = Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                        Text("暂无结果", style = IanMusicTypography.Subheadline, color = IanMusicTheme.extendedColors.textTertiary)
                    }
                }
            } else {
                itemsIndexed(
                    items = categorySongs.take(20),
                    key = { idx, song -> song.id.ifEmpty { "cat_$idx" } },
                    contentType = { _, _ -> "song" }
                ) { index, song ->
                    SongListItem(
                        song = song,
                        index = index,
                        staggerIndex = index,
                        onClick = { onSongClick(song) }
                    )
                }
            }
        }

        // 排行榜
                if (toplists.isNotEmpty()) {
            item(contentType = "section_header") {
                Text(
                    text = "排行榜",
                    style = IanMusicTypography.Title2,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
            }
            item(contentType = "toplist_row") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp)
                ) {
                    itemsIndexed(
                        items = toplists.take(8),
                        key = { idx, tl -> "btl_${tl.id}_$idx" }
                    ) { idx, toplist ->
                        ToplistCard(
                            toplist = toplist,
                            staggerIndex = idx,
                            onClick = { onToplistClick(toplist.id, toplist.title, toplist.coverUrl) }
                        )
                    }
                }
            }
        }

        // 精选歌单
                if (playlists.isNotEmpty()) {
            item(contentType = "section_header") {
                Text(
                    text = "精选歌单",
                    style = IanMusicTypography.Title2,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
            }
            // 两列网格展示歌单
                val chunked = playlists.chunked(2)
            itemsIndexed(
                chunked,
                key = { idx, _ -> "playlist_row_$idx" },
                contentType = { _, _ -> "playlist_row" }
            ) { _, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    row.forEach { playlist ->
                        PlaylistGridCard(
                            playlist = playlist,
                            onClick = { onPlaylistClick(playlist.id, playlist.title) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (row.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// ========== 分类标签区 ==========

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorySection(
    title: String,
    tags: List<String>,
    selectedTag: String?,
    onTagClick: (String) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(
            text = title,
            style = IanMusicTypography.Title3,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tags.forEach { tag ->
                CategoryChip(
                    text = tag,
                    isSelected = selectedTag == tag,
                    onClick = { onTagClick(tag) }
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun CategoryChip(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val accent = IanMusicTheme.extendedColors.accent
    LiquidButton(
        onClick = onClick,
        backdrop = LocalGlassBackdrop.current,
        tint = if (isSelected) accent else Color.Unspecified,
        shape = RoundedCornerShape(20.dp)
    ) {
        Text(
            text = text,
            color = if (isSelected) Color.White else accent,
            style = IanMusicTypography.Caption1
        )
    }
}

// ========== 分类歌曲列表页 ==========



// ========== 歌单网格卡片 ==========

@Composable
private fun PlaylistGridCard(
    playlist: PlaylistPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.bounceClick { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .border(0.5.dp, Color.Gray.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
        ) {
            AsyncImage(
                model = playlist.coverUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            if (playlist.playCount > 0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(10.dp),
                        tint = Color.White
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = (if(playlist.playCount >= 10000) "${String.format("%.1f", playlist.playCount / 10000.0f)}万" else playlist.playCount.toString()),
                        style = IanMusicTypography.Caption2.copy(fontSize = 9.sp),
                        color = Color.White
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = playlist.title,
            style = IanMusicTypography.Caption1,
            color = IanMusicTheme.extendedColors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp
        )
    }
}

// removed local formatInter

