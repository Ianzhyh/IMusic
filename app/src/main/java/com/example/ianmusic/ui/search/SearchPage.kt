package com.example.ianmusic.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ianmusic.domain.*
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import com.example.ianmusic.ui.components.LiquidButton
import com.example.ianmusic.ui.components.LiquidIconButton
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import com.example.ianmusic.ui.components.SongListItem
import com.example.ianmusic.utils.TimeUtils.formatInterval

@Composable
fun SearchPage(
    uiState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onSongClick: (Song) -> Unit,
    onClearHistory: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Text(
            text = "搜索",
            style = IanMusicTypography.LargeTitle,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)
        )

        OutlinedTextField(
            value = uiState.query,
            onValueChange = onQueryChange,
            placeholder = { Text("歌手、歌曲、歌单", color = IanMusicTheme.extendedColors.textSecondary) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = IanMusicTheme.extendedColors.textSecondary
                )
            },
            trailingIcon = {
                if (uiState.query.isNotEmpty()) {
                    LiquidIconButton(
                        onClick = { onQueryChange("") },
                        backdrop = LocalGlassBackdrop.current,
                        size = 32.dp
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "清除",
                            tint = IanMusicTheme.extendedColors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = IanMusicTheme.extendedColors.surfaceSecondary,
                unfocusedContainerColor = IanMusicTheme.extendedColors.surfaceSecondary,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedTextColor = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground
            ),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = { onSearch(uiState.query) }
            )
        )

        Spacer(modifier = Modifier.height(24.dp))

        if (uiState.query.isBlank()) {
            // 有搜索历史时显示历史，否则显示分类
                if (uiState.searchHistory.isNotEmpty()) {
                SearchHistorySection(
                    history = uiState.searchHistory,
                    onHistoryClick = { query ->
                        onQueryChange(query)
                        onSearch(query)
                    },
                    onClearHistory = onClearHistory
                )
            }
            BrowseCategories(onCategoryClick = { category ->
                onQueryChange(category)
                onSearch(category)
            })
        } else {
            SearchResults(
                uiState = uiState,
                onSongClick = onSongClick,
                onRetry = { onSearch(uiState.query) }
            )
        }
    }
}

/**
 * 搜索历史区域
 */
@Composable
private fun SearchHistorySection(
    history: List<String>,
    onHistoryClick: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "搜索历史",
                style = IanMusicTypography.Headline,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold
            )
            LiquidButton(
                onClick = onClearHistory,
                backdrop = LocalGlassBackdrop.current
            ) {
                Text("清除", color = IanMusicTheme.extendedColors.textTertiary, style = IanMusicTypography.Caption1)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        // 横向排列的历史标签
                FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 16.dp)
        ) {
            history.forEach { query ->
                SuggestionChip(
                    onClick = { onHistoryClick(query) },
                    label = {
                        Text(
                            text = query,
                            style = IanMusicTypography.Caption1,
                            color = IanMusicTheme.extendedColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = IanMusicTheme.extendedColors.textTertiary
                        )
                    },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = IanMusicTheme.extendedColors.surfaceSecondary,
                        labelColor = IanMusicTheme.extendedColors.textPrimary
                    ),
                    border = null
                )
            }
        }
    }
}

@Composable
private fun BrowseCategories(onCategoryClick: (String) -> Unit) {
    val categories = listOf(
        "华语流行" to Color(0xFFE91E63),
        "空间音乐" to Color(0xFFF44336),
        "经典老歌" to Color(0xFF9C27B0),
        "排行榜" to Color(0xFF4CAF50),
        "欧美流行" to Color(0xFF2196F3),
        "电子舞曲" to Color(0xFFFF9800)
    )

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(
            text = "浏览分类",
            style = IanMusicTypography.Title2,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 100.dp)
        ) {
            items(
                items = categories,
                key = { it.first }
            ) { (title, color) ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(color)
                        .clickable { onCategoryClick(title) }
                        .padding(16.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Text(
                        text = title,
                        style = IanMusicTypography.Subheadline,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResults(
    uiState: SearchUiState,
    onSongClick: (Song) -> Unit,
    onRetry: () -> Unit
) {
    if (uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = IanMusicTheme.extendedColors.accent)
        }
    } else if (uiState.error != null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = uiState.error, color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.height(8.dp))
                LiquidButton(
                    onClick = onRetry,
                    backdrop = LocalGlassBackdrop.current,
                    tint = IanMusicTheme.extendedColors.accent
                ) {
                    Text("重试", color = Color.White)
                }
            }
        }
    } else if (uiState.songs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("未找到相关歌曲，试试其他关键字", color = IanMusicTheme.extendedColors.textSecondary)
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 120.dp)
        ) {
            itemsIndexed(
                items = uiState.songs,
                key = { _, song -> song.id },
                contentType = { _, _ -> "song" }
            ) { index, song ->
                SongListItem(
                    song = song,
                    staggerIndex = index,
                    onClick = { onSongClick(song) }
                )
            }
        }
    }
}

// removed local formatInter

