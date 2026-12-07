package com.ianmusica.android.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.Song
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
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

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
    modifier: Modifier = Modifier,
) {
    val searchTitle = stringResource(R.string.nav_search)
    val categoriesHint = stringResource(R.string.search_hint)
    val clearText = stringResource(R.string.action_clear)
    val historyTitle = stringResource(R.string.search_history)
    val retryText = stringResource(R.string.action_retry)
    val noResultsText = stringResource(R.string.search_no_results)
    val colors = LocalGlassColors.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val widthSizeClass = rememberWindowWidthSizeClass()
    val useTabletLayout = shouldUseTabletLayout(widthSizeClass)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val categoryColumns = if (screenWidthDp >= 1080) 5 else adaptiveGridColumns(widthSizeClass).coerceIn(2, 4)
    val horizontalPadding = maxOf(IanHomeRowHorizontalPadding, adaptiveHorizontalPaddingDp(widthSizeClass).dp)

    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    var queryField by remember { mutableStateOf(TextFieldValue(uiState.query, TextRange(uiState.query.length))) }

    // 入场 Q 弹水滴弹簧展开动效：从底栏右侧搜索球方向（TransformOrigin(1f, 0.5f)）弹性舒展为悬浮搜索条
    // 延后 180ms 再拉起软键盘，避免 IME 窗口动画与展开弹簧首帧抢占主线程造成卡顿
    val expandProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch {
            expandProgress.animateTo(
                targetValue = 1f,
                animationSpec = SpringPresets.liquidDroplet(),
            )
        }
        if (uiState.query.isBlank()) {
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

    fun closeSearchSmoothly() {
        focusManager.clearFocus()
        keyboard?.hide()
        scope.launch {
            expandProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 560f),
            )
            onBack()
        }
    }

    BackHandler {
        if (uiState.query.isNotBlank()) {
            queryField = TextFieldValue("")
            onQueryChange("")
        } else {
            closeSearchSmoothly()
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

    // 底部悬浮搜索条专用三层光学背板：独立采样搜索页滚动内容，杜绝自采样
    val pageBackdrop = rememberLayerBackdrop()
    val pageCanvas = if (colors.isDark) colors.groupedBackground else Color.White
    val baseBackdrop = rememberCanvasBackdrop { drawRect(pageCanvas) }
    val floatingBarBackdrop = rememberSharedGlassBackdrop(baseBackdrop, pageBackdrop)

    // WindowInsets.ime 仅在布局期 offset 与列表末尾占位中消费，杜绝键盘动画期间整页高频重组
    val imeInsets = WindowInsets.ime
    var floatingBarHeight by remember { mutableStateOf(50.dp) }
    val miniPlayerReserve = if (hasMiniPlayerAbove) IanMiniPlayerHeight + 10.dp else 0.dp
    val listBottomPadding = floatingBarHeight + searchBarRestBottomPadding + miniPlayerReserve + 16.dp

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
                .trackBackdropPosition(pageBackdrop),
        ) {
            IanPinnedListPage(
                title = searchTitle,
                listState = listState,
                bottomPadding = listBottomPadding,
                horizontalContentPadding = 0.dp,
                largeTitleHorizontalPadding = horizontalPadding,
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

                    // ── 2. 热门推荐（真实 QQ 音乐精选歌单横滑画廊）──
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
                } else {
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

        // ── 底部悬浮液态玻璃搜索栏（静止 8dp 清爽不粘连，长按/按压才触发水滴粘连 + 零重组 120fps 上浮）──
        CompositionLocalProvider(
            LocalIosToolbarActionGroup provides null,
            LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
        ) {
            BottomNavigationContact(
                backdrop = floatingBarBackdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = searchBarRestBottomPadding)
                    .offset {
                        val imePx = imeInsets.getBottom(this)
                        val liftPx = if (imePx > 0) {
                            (imePx + 10.dp.roundToPx() - searchBarRestBottomPadding.roundToPx()).coerceAtLeast(0)
                        } else 0
                        IntOffset(0, -liftPx)
                    }
                    .onSizeChanged { floatingBarHeight = with(density) { it.height.toDp() } }
                    .graphicsLayer {
                        val rawProgress = expandProgress.value
                        val progress = rawProgress.coerceIn(0f, 1f)
                        val bounce = rawProgress - progress
                        val scaleXFactor = (0.24f + 0.76f * progress + 0.20f * bounce).coerceIn(0.24f, 1.04f)
                        val scaleYFactor = (0.86f + 0.14f * progress - 0.16f * bounce).coerceIn(0.84f, 1.05f)
                        transformOrigin = TransformOrigin(1f, 0.5f)
                        scaleX = scaleXFactor
                        scaleY = scaleYFactor
                        alpha = (progress * 1.4f).coerceIn(0f, 1f)
                        translationY = (1f - progress) * 18.dp.toPx()
                    },
            ) {
                GlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = Capsule(),
                    style = GlassSurfaceStyle.Navigation,
                    backdrop = floatingBarBackdrop,
                    nativeNavigationFlex = true,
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
                                onValueChange = { next ->
                                    queryField = next
                                    onQueryChange(next.text)
                                },
                                singleLine = true,
                                textStyle = IosTypography.body.copy(color = colors.content),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submitQuery(queryField.text) }),
                                decorationBox = { inner ->
                                    if (queryField.text.isEmpty()) {
                                        Text(
                                            text = categoriesHint,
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
                                    .clickable(role = Role.Button) {
                                        queryField = TextFieldValue("")
                                        onQueryChange("")
                                        runCatching {
                                            focusRequester.requestFocus()
                                            keyboard?.show()
                                        }
                                    },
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

                GlasmioIconButton(
                    onClick = ::closeSearchSmoothly,
                    size = 50.dp,
                    backdrop = floatingBarBackdrop,
                    style = GlassSurfaceStyle.Navigation,
                    nativeNavigationFlex = true,
                ) {
                    SfIcon(
                        symbol = SfSymbol.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        tint = colors.content,
                        size = 18.dp,
                    )
                }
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
                    AsyncImage(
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
                    AsyncImage(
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
