package com.ianmusica.android.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.Song
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeCardSpacing
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanMiniPlayerHeight
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.LiquidDropletPresence
import com.ianmusica.android.ui.components.SongListItem
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.adaptiveGridColumns
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.shouldUseTabletLayout
import com.ianmusica.android.ui.components.songListDividerColor
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.swipeBackExcluded
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarInsets
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private data class SearchExploreCategory(
    val label: String,
    val symbol: SfSymbol,
    val startColor: Color,
    val endColor: Color,
)

private val ExploreCategories = listOf(
    SearchExploreCategory("华语", SfSymbol.MusicNote, Color(0xFF158CBA), Color(0xFF45D6C6)),
    SearchExploreCategory("欧美", SfSymbol.Safari, Color(0xFF1776D2), Color(0xFF55B4FF)),
    SearchExploreCategory("日语", SfSymbol.Sparkles, Color(0xFFE4568E), Color(0xFFFFA4C5)),
    SearchExploreCategory("韩语", SfSymbol.Sparkles, Color(0xFF7E55D9), Color(0xFFC185FF)),
    SearchExploreCategory("粤语", SfSymbol.Waveform, Color(0xFF008B8B), Color(0xFF43D6B2)),
    SearchExploreCategory("流行", SfSymbol.StarFilled, Color(0xFFFF7B39), Color(0xFFFFC34D)),
    SearchExploreCategory("摇滚", SfSymbol.MusicNoteList, Color(0xFFB92B27), Color(0xFFEB5757)),
    SearchExploreCategory("民谣", SfSymbol.MusicNote, Color(0xFF458C4B), Color(0xFF9CCB5B)),
    SearchExploreCategory("电子", SfSymbol.Waveform, Color(0xFF3155C6), Color(0xFF4AC4FF)),
    SearchExploreCategory("说唱", SfSymbol.Microphone, Color(0xFF46318A), Color(0xFF8F68DC)),
    SearchExploreCategory("古典", SfSymbol.MusicNoteList, Color(0xFF8B633B), Color(0xFFD5A86A)),
    SearchExploreCategory("放松", SfSymbol.Waveform, Color(0xFF348F50), Color(0xFF56B4D3)),
)

/**
 * 搜索页（底部悬浮液态玻璃自然展开形态）：
 * - 点击底部导航栏搜索球进入本页后，底部悬浮液态玻璃搜索胶囊从右侧搜索球方向自然展开并随键盘平滑上浮；
 * - 取消固定顶栏放大镜按钮，空态展示「热门推荐（真实 QQ 歌单）」「历史搜索」与「浏览类别」；
 * - 滑动内容时自动收起键盘，搜索胶囊优雅回落至底栏安全区上方并实时折射背后滚动内容。
 */
@Composable
fun SearchPage(
    uiState: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onSongClick: (Song) -> Unit,
    recommendedPlaylists: List<PlaylistPreview> = emptyList(),
    onPlaylistClick: (String, String, String) -> Unit = { _, _, _ -> },
    onClearHistory: () -> Unit = {},
    onBack: () -> Unit = {},
    onSearchTypeChange: (SearchType) -> Unit = {},
    onArtistClick: (ArtistPreview) -> Unit = {},
    onAlbumClick: (AlbumPreview) -> Unit = {},
    /** 键盘收起时悬浮搜索栏的底边距（对齐底栏安全区）。 */
    searchBarRestBottomPadding: Dp = 20.dp,
    /** 当前是否正在展示位于悬浮搜索栏正上方的 MiniPlayer。 */
    hasMiniPlayerAbove: Boolean = false,
    /** MiniPlayer 实际高度（手机 44dp / 平板 LandscapeMiniPlayer 58dp），用于列表尾部预留。 */
    miniPlayerHeight: Dp = IanMiniPlayerHeight,
    modifier: Modifier = Modifier,
) {
    val searchTitle = stringResource(R.string.nav_search)
    val categoriesHint = stringResource(R.string.search_hint)
    val clearText = stringResource(R.string.action_clear)
    val historyTitle = stringResource(R.string.search_history)
    val hotTitle = stringResource(R.string.search_hot_words)
    val retryText = stringResource(R.string.action_retry)
    val noResultsText = stringResource(R.string.search_no_results)
    val colors = LocalGlassColors.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val widthSizeClass = rememberWindowWidthSizeClass()
    val useTabletLayout = shouldUseTabletLayout(widthSizeClass)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val categoryColumns = if (screenWidthDp >= 1080) 5 else adaptiveGridColumns(widthSizeClass).coerceIn(2, 4)
    val horizontalPadding = maxOf(IanHomeRowHorizontalPadding, adaptiveHorizontalPaddingDp(widthSizeClass).dp)

    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    var queryField by remember { mutableStateOf(TextFieldValue(uiState.query, TextRange(uiState.query.length))) }

    // 平板顶部搜索栏自动聚焦（手机端由 MainScreen overlay 的 PhoneFloatingSearchBarOverlay 统一驱动与底栏形变）
    LaunchedEffect(useTabletLayout) {
        if (useTabletLayout && uiState.query.isBlank()) {
            delay(180L)
            runCatching {
                focusRequester.requestFocus()
                keyboard?.show()
            }
        }
    }

    LaunchedEffect(uiState.query) {
        if (queryField.text != uiState.query) {
            queryField = TextFieldValue(uiState.query, TextRange(uiState.query.length))
        }
    }

    // 滑动列表时自动收起键盘，释放视野
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .filter { it }
            .collect {
                focusManager.clearFocus()
                keyboard?.hide()
            }
    }

    fun closeTabletSearch() {
        focusManager.clearFocus()
        keyboard?.hide()
        onBack()
    }

    BackHandler(enabled = useTabletLayout) {
        if (uiState.query.isNotBlank()) {
            queryField = TextFieldValue("")
            onQueryChange("")
        } else {
            closeTabletSearch()
        }
    }

    fun submitQuery(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        queryField = TextFieldValue(trimmed, TextRange(trimmed.length))
        focusManager.clearFocus()
        keyboard?.hide()
        onQueryChange(trimmed)
        onSearch(trimmed)
    }

    // 平板顶部固定搜索栏专用光学背板（手机端悬浮搜索条挂载在 MainScreen overlay 层直接采样 bottomControlsBackdrop，
    // 手机端跳过内部二次 LayerBackdrop 录制，省去整屏离屏拷贝开销）
    val pageBackdrop = rememberLayerBackdrop()
    val pageCanvas = if (colors.isDark) colors.groupedBackground else Color.White
    val baseBackdrop = rememberCanvasBackdrop { drawRect(pageCanvas) }
    val floatingBarBackdrop = rememberSharedGlassBackdrop(baseBackdrop, pageBackdrop)

    val miniPlayerReserve = if (hasMiniPlayerAbove) miniPlayerHeight + 10.dp else 0.dp
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 平板顶部自上而下：状态栏 → TabBar（6dp + 44dp）→ 搜索胶囊（50dp）→ 列表；
    // 手机：没有顶栏按钮，大标题直接贴着状态栏下方，不再吃 GlasmioPinnedPage 预留的 62dp 工具条。
    val tabletTabBarReserve = 6.dp + GlasmioTabBarDefaults.Height
    val tabletSearchBarTopGap = 10.dp
    val tabletSearchBarHeight = PhoneSearchBarExpandedHeight
    val tabletSearchBarTop = statusBarTop + tabletTabBarReserve + tabletSearchBarTopGap
    val listTopPadding = if (useTabletLayout) {
        tabletSearchBarTop + tabletSearchBarHeight + 12.dp
    } else {
        statusBarTop + 20.dp
    }
    // 平板：搜索输入框固定在页面顶部，不再使用底部悬浮条，列表尾部也不再预留悬浮条高度
    val listBottomPadding = if (useTabletLayout) {
        searchBarRestBottomPadding + miniPlayerReserve + 16.dp
    } else {
        PhoneSearchBarExpandedHeight + searchBarRestBottomPadding + miniPlayerReserve + 16.dp
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (useTabletLayout) {
                        Modifier
                            .layerBackdrop(pageBackdrop)
                            .trackBackdropPosition(pageBackdrop)
                    } else {
                        Modifier
                    },
                ),
        ) {
            IanPinnedListPage(
                title = searchTitle,
                // 平板顶部已被固定搜索胶囊占据，不再重复渲染大标题/折叠标题
                showsLargeTitle = !useTabletLayout,
                forceLargeTitle = !useTabletLayout,
                collapsedTitle = if (useTabletLayout) "" else searchTitle,
                listState = listState,
                bottomPadding = listBottomPadding,
                horizontalContentPadding = 0.dp,
                largeTitleHorizontalPadding = horizontalPadding,
                contentTopPadding = listTopPadding,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                backgroundColor = pageCanvas,
                registerBottomBarViewport = false,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (uiState.query.isBlank()) {
                    // ── 1. 历史搜索（置顶展示，进入搜索页即可一眼触达）──
                    if (uiState.searchHistory.isNotEmpty()) {
                        item(key = "history-header", contentType = "section_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = historyTitle,
                                    style = IosTypography.title2,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.content,
                                    modifier = Modifier.weight(1f),
                                )
                                GlasmioButton(
                                    onClick = onClearHistory,
                                    size = GlasmioButtonSize.Small,
                                ) {
                                    Text(clearText, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        item(key = "history-group", contentType = "history_group") {
                            GlasmioGroupedList(
                                modifier = Modifier.padding(horizontal = horizontalPadding),
                            ) {
                                uiState.searchHistory.take(5).forEachIndexed { index, q ->
                                    GlasmioListRow(
                                        title = q,
                                        systemName = "clock",
                                        showTopSeparator = index > 0,
                                        onClick = { submitQuery(q) },
                                    )
                                }
                            }
                        }
                    }

                    // ── 2. 热搜（QQ 音乐热搜接口，点一下直接搜）──
                    if (uiState.hotWords.isNotEmpty()) {
                        item(key = "hot-header", contentType = "section_header") {
                            Text(
                                text = hotTitle,
                                style = IosTypography.title2,
                                fontWeight = FontWeight.Bold,
                                color = colors.content,
                                modifier = Modifier.padding(horizontal = horizontalPadding),
                            )
                        }
                        item(key = "hot-group", contentType = "hot_group") {
                            GlasmioGroupedList(
                                modifier = Modifier.padding(horizontal = horizontalPadding),
                            ) {
                                uiState.hotWords.take(8).forEachIndexed { index, word ->
                                    GlasmioListRow(
                                        title = word,
                                        showTopSeparator = index > 0,
                                        leading = {
                                            Text(
                                                text = "${index + 1}",
                                                style = IosTypography.subheadline,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (index < 3) colors.accent else colors.secondaryContent,
                                            )
                                        },
                                        onClick = { submitQuery(word) },
                                    )
                                }
                            }
                        }
                    }

                    // ── 3. 热门推荐（真实 QQ 音乐精选歌单横滑画廊）──
                    if (recommendedPlaylists.isNotEmpty()) {
                        item(key = "popular-title", contentType = "section_header") {
                            Text(
                                text = stringResource(R.string.search_popular_recommendations),
                                style = IosTypography.title2,
                                fontWeight = FontWeight.Bold,
                                color = colors.content,
                                modifier = Modifier.padding(horizontal = horizontalPadding),
                            )
                        }
                        item(key = "popular-playlists", contentType = "popular_row") {
                            val rowState = rememberLazyListState()
                            LazyRow(
                                state = rowState,
                                flingBehavior = rememberSnapFlingBehavior(
                                    lazyListState = rowState,
                                    snapPosition = SnapPosition.Start,
                                ),
                                contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                                horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .glasmioHorizontalEdgeToEdge()
                                    .swipeBackExcluded(),
                            ) {
                                items(
                                    items = recommendedPlaylists.take(if (useTabletLayout) 14 else 10),
                                    key = { "sp_${it.id}" },
                                ) { pl ->
                                    SearchPopularPlaylistCard(
                                        playlist = pl,
                                        width = if (useTabletLayout) 172.dp else 156.dp,
                                        onClick = { onPlaylistClick(pl.id, pl.title, pl.coverUrl) },
                                    )
                                }
                            }
                        }
                    }

                    // ── 3. 浏览类别 ──
                    item(key = "explore-title", contentType = "section_header") {
                        Text(
                            text = stringResource(R.string.search_browse_categories),
                            style = IosTypography.title2,
                            fontWeight = FontWeight.Bold,
                            color = colors.content,
                            modifier = Modifier.padding(horizontal = horizontalPadding),
                        )
                    }

                    val rows = ExploreCategories.chunked(categoryColumns)
                    itemsIndexed(
                        items = rows,
                        key = { idx, _ -> "explore_row_$idx" },
                        contentType = { _, _ -> "explore_row" },
                    ) { _, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        ) {
                            row.forEach { category ->
                                ExploreCategoryCard(
                                    category = category,
                                    onClick = { submitQuery(category.label) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.size < categoryColumns) {
                                repeat(categoryColumns - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else if (!uiState.submitted) {
                    // ── 输入联想：仍在输入、未提交搜索时只展示联想词，点一下直接搜 ──
                    // 此时不渲染「单曲/歌手/专辑」分段控件，也不渲染任何结果/空态
                    if (uiState.suggestions.isEmpty()) {
                        item(key = "search-suggest-empty", contentType = "empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .padding(horizontal = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.search_suggest_hint),
                                    style = IosTypography.subheadline,
                                    color = colors.secondaryContent,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    item(key = "search-suggestions", contentType = "suggestion_group") {
                        GlasmioGroupedList(
                            modifier = Modifier.padding(horizontal = horizontalPadding),
                        ) {
                            uiState.suggestions.forEachIndexed { index, suggestion ->
                                GlasmioListRow(
                                    title = suggestion,
                                    systemName = "magnifyingglass",
                                    showTopSeparator = index > 0,
                                    onClick = { submitQuery(suggestion) },
                                )
                            }
                        }
                    }
                } else {
                    // ── 已提交搜索：分段控件 + 结果 ──
                    item(key = "search-types", contentType = "search_seg") {
                        GlasmioSegmentedControl(
                            items = listOf(
                                SearchType.SONG to stringResource(R.string.search_tab_songs),
                                SearchType.ARTIST to stringResource(R.string.artist_label),
                                SearchType.ALBUM to stringResource(R.string.album_label),
                            ),
                            selected = uiState.searchType,
                            onSelected = onSearchTypeChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding),
                        )
                    }

                    when {
                        uiState.isLoading -> {
                            item(key = "search-loading", contentType = "loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    IanProgressIndicator(color = colors.accent)
                                }
                            }
                        }

                        uiState.error != null -> {
                            item(key = "search-error", contentType = "error") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 32.dp, vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = uiState.error,
                                        style = IosTypography.subheadline,
                                        color = colors.destructive,
                                        textAlign = TextAlign.Center,
                                    )
                                    GlasmioButton(
                                        onClick = { onSearch(uiState.query) },
                                        emphasis = GlassEmphasis.Prominent,
                                    ) {
                                        Text(retryText)
                                    }
                                }
                            }
                        }

                        uiState.isCurrentTypeEmpty() -> {
                            item(key = "search-empty", contentType = "empty") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                        .padding(horizontal = 32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = noResultsText,
                                        style = IosTypography.subheadline,
                                        color = colors.secondaryContent,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }

                        else -> when (uiState.searchType) {
                            SearchType.SONG -> {
                                itemsIndexed(
                                    items = uiState.songs,
                                    key = { index, song -> "song_${song.id}_$index" },
                                    contentType = { _, _ -> "song" },
                                ) { index, song ->
                                    SongListItem(
                                        song = song,
                                        showDivider = index < uiState.songs.lastIndex,
                                        onClick = { onSongClick(song) },
                                    )
                                }
                            }

                            SearchType.ARTIST -> {
                                itemsIndexed(
                                    items = uiState.artists,
                                    key = { index, artist -> "artist_${artist.id}_$index" },
                                    contentType = { _, _ -> "artist" },
                                ) { index, artist ->
                                    ArtistResultRow(
                                        artist = artist,
                                        showDivider = index < uiState.artists.lastIndex,
                                        onClick = { onArtistClick(artist) },
                                    )
                                }
                            }

                            SearchType.ALBUM -> {
                                itemsIndexed(
                                    items = uiState.albums,
                                    key = { index, album -> "album_${album.id}_$index" },
                                    contentType = { _, _ -> "album" },
                                ) { index, album ->
                                    AlbumResultRow(
                                        album = album,
                                        showDivider = index < uiState.albums.lastIndex,
                                        onClick = { onAlbumClick(album) },
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "search-ime-spacer") {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
                }
            }
        }

        // ── 平板顶部固定搜索栏（手机端悬浮搜索栏由 MainScreen overlay 层的 PhoneFloatingSearchBarOverlay 承载，与底栏同步形变）──
        if (useTabletLayout) {
            TabletSearchBar(
                queryField = queryField,
                onQueryChange = { next ->
                    queryField = next
                    onQueryChange(next.text)
                },
                onSubmit = { submitQuery(queryField.text) },
                onClear = {
                    queryField = TextFieldValue("")
                    onQueryChange("")
                    runCatching {
                        focusRequester.requestFocus()
                        keyboard?.show()
                    }
                },
                onClose = ::closeTabletSearch,
                placeholder = categoriesHint,
                clearText = clearText,
                closeText = stringResource(R.string.action_cancel),
                focusRequester = focusRequester,
                horizontalPadding = horizontalPadding,
                backdrop = floatingBarBackdrop,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(LocalGlasmioSidebarInsets.current)
                    .padding(top = tabletSearchBarTop),
            )
        }
    }
}

/**
 * 平板布局顶部固定搜索栏：手机端「展开态搜索胶囊 + 右侧独立圆球」的顶部版本。
 *
 * 与手机底部悬浮胶囊共用同一份输入状态（[TextFieldValue]）、焦点请求器与提交逻辑，
 * 右侧圆球是关闭/返回（对齐手机端 ✕），而不是再放一个放大镜。
 */
@Composable
private fun TabletSearchBar(
    queryField: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    placeholder: String,
    clearText: String,
    closeText: String,
    focusRequester: FocusRequester,
    horizontalPadding: Dp,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    CompositionLocalProvider(
        LocalIosToolbarActionGroup provides null,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
    ) {
        BottomNavigationContact(
            backdrop = backdrop,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
        ) {
            GlassSurface(
                emphasis = GlassEmphasis.Regular,
                style = GlassSurfaceStyle.Navigation,
                shape = Capsule(),
                backdrop = backdrop,
                nativeNavigationFlex = true,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SfIcon(
                        symbol = SfSymbol.Search,
                        contentDescription = null,
                        tint = colors.secondaryContent,
                        size = 18.dp,
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        BasicTextField(
                            value = queryField,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = IosTypography.body.copy(color = colors.content),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                            decorationBox = { inner ->
                                if (queryField.text.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = IosTypography.body,
                                        color = colors.secondaryContent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                        )
                    }
                    LiquidDropletPresence(
                        visible = queryField.text.isNotEmpty(),
                        expandFromEnd = true,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onClear),
                            contentAlignment = Alignment.Center,
                        ) {
                            SfIcon(
                                systemName = "xmark.circle.fill",
                                contentDescription = clearText,
                                tint = colors.tertiaryContent,
                                size = 18.dp,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

            // 右侧独立圆球：关闭/返回（与手机端「搜索胶囊 ↔ ✕ 球」同构）
            GlasmioIconButton(
                onClick = onClose,
                size = 50.dp,
                backdrop = backdrop,
                style = GlassSurfaceStyle.Navigation,
                nativeNavigationFlex = true,
            ) {
                SfIcon(
                    symbol = SfSymbol.Close,
                    contentDescription = closeText,
                    tint = colors.content,
                    size = 18.dp,
                )
            }
        }
    }
}

@Composable
private fun SearchPopularPlaylistCard(
    playlist: PlaylistPreview,
    width: Dp = 156.dp,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(14.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "SearchPlaylistPress",
    )
    Column(
        modifier = Modifier
            .width(width)
            .graphicsLayer {
                val s = pressScaleState.value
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
                .dropShadow(
                    shape = shape,
                    shadow = Shadow(
                        radius = 10.dp,
                        color = Color.Black.copy(alpha = if (colors.isDark) 0.28f else 0.10f),
                        offset = DpOffset(0.dp, 4.dp),
                    ),
                )
                .clip(shape)
                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                .homeArtworkBorder(shape),
            contentAlignment = Alignment.Center,
        ) {
            if (playlist.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = playlist.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                SfIcon(SfSymbol.MusicNoteList, null, tint = colors.tertiaryContent, size = 34.dp)
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = playlist.title,
            style = IosTypography.footnote,
            fontWeight = FontWeight.Medium,
            color = colors.content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun SearchUiState.isCurrentTypeEmpty(): Boolean = when (searchType) {
    SearchType.SONG -> songs.isEmpty()
    SearchType.ARTIST -> artists.isEmpty()
    SearchType.ALBUM -> albums.isEmpty()
}

@Composable
private fun ExploreCategoryCard(
    category: SearchExploreCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = remember { ContinuousRoundedRectangle(14.dp) }
    val brush = remember(category.startColor, category.endColor) {
        Brush.linearGradient(listOf(category.startColor, category.endColor))
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "ExploreCategoryPress",
    )
    Box(
        modifier = modifier
            .aspectRatio(1.72f)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .background(brush)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(14.dp),
    ) {
        SfIcon(
            symbol = category.symbol,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.22f),
            size = 56.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 12.dp, y = 12.dp)
                .rotate(-16f),
        )
        Text(
            text = category.label,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart),
        )
    }
}

@Composable
private fun ArtistResultRow(
    artist: ArtistPreview,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                    .homeArtworkBorder(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(SfSymbol.PersonFilled, null, tint = colors.secondaryContent.copy(alpha = 0.45f), size = 22.dp)
                if (artist.coverUrl.isNotBlank()) {
                    IanAsyncImage(
                        model = artist.coverUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist.songCount > 0) {
                    Text(
                        text = stringResource(R.string.search_result_artist_songs, artist.songCount),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.secondaryContent,
                        maxLines = 1,
                    )
                }
            }
            SfIcon(
                systemName = "chevron.forward",
                contentDescription = null,
                tint = colors.tertiaryContent,
                size = 14.dp,
            )
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 78.dp, end = IanHomeRowHorizontalPadding),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

@Composable
private fun AlbumResultRow(
    album: AlbumPreview,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(8.dp) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .homeArtworkBorder(shape),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(SfSymbol.MusicNote, null, tint = colors.secondaryContent.copy(alpha = 0.45f), size = 20.dp)
                if (album.coverUrl.isNotBlank()) {
                    IanAsyncImage(
                        model = album.coverUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.name,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = listOfNotNull(
                    album.artist.takeIf { it.isNotEmpty() },
                    album.date.takeIf { it.isNotEmpty() },
                ).joinToString(" · ")
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            SfIcon(
                systemName = "chevron.forward",
                contentDescription = null,
                tint = colors.tertiaryContent,
                size = 14.dp,
            )
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 78.dp, end = IanHomeRowHorizontalPadding),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}
