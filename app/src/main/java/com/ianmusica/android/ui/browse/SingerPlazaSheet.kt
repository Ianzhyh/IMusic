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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.SingerPlazaFilter
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanBottomSheet
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.shouldUseTabletLayout
import com.ianmusica.android.ui.listen.AlbumArtistViewModel
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

/**
 * 发现页「歌手广场」液态玻璃抽屉（直连 `music.musichallSinger.SingerList.GetSingerListIndex`）：
 * - 支持地区（内地/港台/欧美/日本/韩国）、性别（男/女/组合）与流派多维实时筛选；
 * - 响应式 3/4/5 列圆形高精头像网格 + 触底自动分页；
 * - 100% 复用 [IanBottomSheet] + `Capsule` + `SpringPresets.liquidPress()`，零 Material3 残留。
 */
@Composable
fun SingerPlazaSheet(
    viewModel: AlbumArtistViewModel,
    onSelectArtist: (ArtistPreview) -> Unit,
    onDismiss: () -> Unit,
) {
    val state by viewModel.singerPlazaState.collectAsStateWithLifecycle()
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false)
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val widthSizeClass = rememberWindowWidthSizeClass()
    val columns = if (shouldUseTabletLayout(widthSizeClass)) 5 else 3

    LaunchedEffect(Unit) {
        viewModel.loadSingerPlaza()
    }

    val areas = remember {
        listOf(
            SingerPlazaFilter.AREA_ALL to R.string.singer_plaza_all,
            SingerPlazaFilter.AREA_MAINLAND to R.string.mv_area_mainland,
            SingerPlazaFilter.AREA_HK_TW to R.string.mv_area_hk_tw,
            SingerPlazaFilter.AREA_WEST to R.string.mv_area_west,
            SingerPlazaFilter.AREA_JAPAN to R.string.mv_area_japan,
            SingerPlazaFilter.AREA_KOREA to R.string.mv_area_korea,
        )
    }
    val sexes = remember {
        listOf(
            SingerPlazaFilter.SEX_ALL to R.string.singer_plaza_all,
            SingerPlazaFilter.SEX_MALE to R.string.singer_plaza_sex_male,
            SingerPlazaFilter.SEX_FEMALE to R.string.singer_plaza_sex_female,
            SingerPlazaFilter.SEX_GROUP to R.string.singer_plaza_sex_group,
        )
    }
    val genres = remember {
        listOf(
            SingerPlazaFilter.GENRE_ALL to R.string.singer_plaza_all,
            SingerPlazaFilter.GENRE_POP to R.string.singer_plaza_genre_pop,
            SingerPlazaFilter.GENRE_RAP to R.string.singer_plaza_genre_rap,
            SingerPlazaFilter.GENRE_CHINESE_STYLE to R.string.singer_plaza_genre_guofeng,
            SingerPlazaFilter.GENRE_ROCK to R.string.singer_plaza_genre_rock,
            SingerPlazaFilter.GENRE_ELECTRONIC to R.string.singer_plaza_genre_electronic,
            SingerPlazaFilter.GENRE_FOLK to R.string.singer_plaza_genre_folk,
            SingerPlazaFilter.GENRE_RNB to R.string.singer_plaza_genre_rnb,
            SingerPlazaFilter.GENRE_JAZZ to R.string.singer_plaza_genre_jazz,
            SingerPlazaFilter.GENRE_CLASSICAL to R.string.singer_plaza_genre_classical,
        )
    }

    val rows = remember(state.items, columns) { state.items.chunked(columns) }
    val shouldLoadMore by remember(rows.size, state.hasMore, state.loadingMore, state.loading) {
        derivedStateOf {
            if (rows.isEmpty() || !state.hasMore || state.loading || state.loadingMore) return@derivedStateOf false
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= rows.size - 2
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) viewModel.loadMoreSingerPlaza()
    }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        skipPartiallyExpanded = false,
        title = stringResource(R.string.singer_plaza_title),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "plaza-filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingerFilterChipRow(
                        options = areas,
                        selected = state.area,
                        onSelect = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.loadSingerPlaza(area = it, sex = state.sex, genre = state.genre, force = true)
                        },
                    )
                    SingerFilterChipRow(
                        options = sexes,
                        selected = state.sex,
                        onSelect = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.loadSingerPlaza(area = state.area, sex = it, genre = state.genre, force = true)
                        },
                    )
                    SingerFilterChipRow(
                        options = genres,
                        selected = state.genre,
                        onSelect = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.loadSingerPlaza(area = state.area, sex = state.sex, genre = it, force = true)
                        },
                    )
                }
            }

            if (state.loading && state.items.isEmpty()) {
                items(4, key = { "plaza_skel_row_$it" }, contentType = { "plaza_skel_row" }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        repeat(columns) {
                            com.ianmusica.android.ui.components.SkeletonAvatarCard(
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            } else if (state.items.isEmpty()) {
                item(key = "plaza-empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SfIcon("music.mic", null, tint = colors.tertiaryContent, size = 38.dp)
                        Text(
                            text = stringResource(R.string.browse_no_results),
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = rows,
                    key = { idx, row -> "plaza_row_${row.first().id}_$idx" },
                    contentType = { _, _ -> "singer_plaza_row" },
                ) { _, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        row.forEach { artist ->
                            SingerPlazaAvatarCard(
                                artist = artist,
                                onClick = {
                                    onDismiss()
                                    onSelectArtist(artist)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

                if (state.loadingMore) {
                    item(key = "plaza-loading-more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            IanProgressIndicator(color = colors.secondaryContent, size = 18.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SingerFilterChipRow(
    options: List<Pair<Int, Int>>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalGlassColors.current
    val shape = remember { Capsule() }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options, key = { "sf_${it.first}_${it.second}" }) { (value, labelRes) ->
            val isSelected = selected == value
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scaleState = animateFloatAsState(
                targetValue = if (pressed) 0.94f else 1f,
                animationSpec = SpringPresets.liquidPress(),
                label = "PlazaChipScale",
            )
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val s = scaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(shape)
                    .background(if (isSelected) colors.accent else colors.segmentedControlBackground)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = { onSelect(value) },
                    )
                    .padding(horizontal = 13.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = IosTypography.footnote,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) Color.White else colors.secondaryContent,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** 圆形歌手头像卡（用于「歌手广场」网格与发现页「热门歌手」横滑条）。 */
@Composable
internal fun SingerPlazaAvatarCard(
    artist: ArtistPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "PlazaArtistScale",
    )
    Column(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                .homeArtworkBorder(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon("person.fill", null, tint = colors.tertiaryContent, size = 24.dp)
            if (artist.coverUrl.isNotBlank()) {
                IanAsyncImage(
                    model = artist.coverUrl,
                    contentDescription = artist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = artist.name,
            style = IosTypography.footnote,
            fontWeight = FontWeight.Medium,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
