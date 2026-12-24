package com.ianmusica.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.liquidPressFeedback
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import kotlin.math.abs

/**
 * 资料库「自建歌单」视觉画廊网格（在 MeiloX 资料库结构上进一步提升审美）：
 * - 双列/自适应列方形连续圆角卡片 + 柔和环境投影 + 0.5dp 发丝边框；
 * - 无封面歌单自动赋予 Apple Music 风格低饱和高级感渐变艺术封皮，避免灰块；
 * - 卡片右上角提供轻盈半透明 `...` 液态玻璃菜单（删除歌单等），顶部提供精简双胶囊快捷入口。
 */
internal fun LazyListScope.customPlaylistsItems(
    playlists: List<PlaylistCard>,
    query: String,
    columns: Int = 2,
    onCreateClick: () -> Unit,
    onImportClick: () -> Unit,
    onPlaylistClick: (PlaylistCard) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
) {
    val filtered = if (query.isBlank()) playlists else {
        val q = query.lowercase()
        playlists.filter { it.name.lowercase().contains(q) }
    }

    if (playlists.isEmpty()) {
        item(key = "custom-empty-hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val colors = LocalGlassColors.current
                SfIcon(
                    symbol = SfSymbol.MusicNoteList,
                    contentDescription = null,
                    tint = colors.tertiaryContent,
                    size = 42.dp,
                )
                Text(
                    text = stringResource(R.string.lib_custom_playlists),
                    style = IosTypography.headline,
                    color = colors.content,
                )
                Text(
                    text = stringResource(R.string.playlist_empty_hint),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                val emptyCanvas = if (colors.isDark) colors.groupedBackground else Color.White
                val emptyBackdrop = rememberCanvasBackdrop { drawRect(emptyCanvas) }
                CompositionLocalProvider(
                    LocalIosToolbarActionGroup provides null,
                    LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
                ) {
                    BottomNavigationContact(
                        backdrop = emptyBackdrop,
                        fillMaxWidth = false,
                        modifier = Modifier.height(44.dp),
                    ) {
                        GlassSurface(
                            onClick = onCreateClick,
                            emphasis = GlassEmphasis.Regular,
                            style = GlassSurfaceStyle.Navigation,
                            shape = Capsule(),
                            navigationSurfaceColor = colors.accent.copy(alpha = 0.22f),
                            backdrop = emptyBackdrop,
                            nativeNavigationFlex = true,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SfIcon("plus", null, tint = colors.accent, size = 14.dp)
                                Text(
                                    text = stringResource(R.string.lib_new_playlist),
                                    style = IosTypography.subheadline,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.accent,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))
                        GlassSurface(
                            onClick = onImportClick,
                            emphasis = GlassEmphasis.Regular,
                            style = GlassSurfaceStyle.Navigation,
                            shape = Capsule(),
                            backdrop = emptyBackdrop,
                            nativeNavigationFlex = true,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SfIcon("square.and.arrow.down", null, tint = colors.content, size = 14.dp)
                                Text(
                                    text = stringResource(R.string.lib_import_qq_playlist),
                                    style = IosTypography.subheadline,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.content,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // 精简双胶囊快捷操作条（原生真折射 BottomNavigationContact，静止 8dp 净距）
    item(key = "custom-quick-pills") {
        val colors = LocalGlassColors.current
        val pageCanvas = if (colors.isDark) colors.groupedBackground else Color.White
        val actionBackdrop = rememberCanvasBackdrop { drawRect(pageCanvas) }
        CompositionLocalProvider(
            LocalIosToolbarActionGroup provides null,
            LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
        ) {
            BottomNavigationContact(
                backdrop = actionBackdrop,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 4.dp)
                    .height(44.dp),
            ) {
                GlassSurface(
                    onClick = onCreateClick,
                    emphasis = GlassEmphasis.Regular,
                    style = GlassSurfaceStyle.Navigation,
                    shape = Capsule(),
                    navigationSurfaceColor = colors.accent.copy(alpha = 0.22f),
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
                        SfIcon("plus", null, tint = colors.accent, size = 14.dp)
                        Text(
                            text = stringResource(R.string.lib_new_playlist),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                        )
                    }
                }
                Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))
                GlassSurface(
                    onClick = onImportClick,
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
                        SfIcon("square.and.arrow.down", null, tint = colors.content, size = 14.dp)
                        Text(
                            text = stringResource(R.string.lib_import_qq_playlist),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }

    if (filtered.isEmpty()) {
        item(key = "custom-no-match") {
            EmptyState(message = stringResource(R.string.lib_no_matching_songs))
        }
        return
    }

    val safeCols = columns.coerceAtLeast(2)
    val chunked = filtered.chunked(safeCols)
    itemsIndexed(
        items = chunked,
        key = { idx, row -> "custom_grid_row_${row.first().id}_$idx" },
    ) { _, row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            row.forEach { playlist ->
                CustomPlaylistGalleryCard(
                    item = playlist,
                    onClick = { onPlaylistClick(playlist) },
                    onDelete = { onDeletePlaylist(playlist.id) },
                    modifier = Modifier.weight(1f),
                )
            }
            if (row.size < safeCols) {
                repeat(safeCols - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private val PlaceholderGradients = listOf(
    listOf(Color(0xFFFF6B81), Color(0xFFD6336C)),
    listOf(Color(0xFF5C7CFA), Color(0xFF3B5BDB)),
    listOf(Color(0xFF20C997), Color(0xFF0CA678)),
    listOf(Color(0xFF9775FA), Color(0xFF6741D9)),
    listOf(Color(0xFFFF922B), Color(0xFFE8590C)),
    listOf(Color(0xFF339AF0), Color(0xFF1971C2)),
)

@Composable
private fun CustomPlaylistGalleryCard(
    item: PlaylistCard,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val blurBackdrop = LocalBlurBackdrop.current
    val shape = remember { ContinuousRoundedRectangle(14.dp) }
    var menuExpanded by remember(item.id) { mutableStateOf(false) }

    val displayName = when (item.name) {
        "Recent" -> stringResource(R.string.lib_recent)
        "Favorite" -> stringResource(R.string.lib_my_favorites)
        else -> item.name
    }
    val gradientColors = remember(item.id) {
        PlaceholderGradients[abs(item.id.toInt()) % PlaceholderGradients.size]
    }
    val subtitleText = stringResource(R.string.lib_custom_playlists)
    val removeLabel = stringResource(R.string.selection_remove)
    val moreDesc = stringResource(R.string.track_more_actions)

    val cardInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .liquidPressFeedback(cardInteraction, pressedScale = 0.962f, pressedAlpha = 0.92f)
            .clickable(
                interactionSource = cardInteraction,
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
                        radius = 12.dp,
                        color = Color.Black.copy(alpha = if (colors.isDark) 0.34f else 0.12f),
                        offset = DpOffset(0.dp, 4.dp),
                    ),
                )
                .clip(shape)
                .background(Brush.linearGradient(gradientColors))
                .homeArtworkBorder(shape),
            contentAlignment = Alignment.Center,
        ) {
            if (item.coverUrl.isEmpty()) {
                SfIcon(
                    symbol = SfSymbol.MusicNoteList,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.86f),
                    size = 40.dp,
                )
            } else {
                IanAsyncImage(
                    model = item.coverUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }

            // 右上角轻盈毛玻璃风格圆点菜单
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
            ) {
                GlasmioMenu(
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it },
                    itemCount = 1,
                    backdrop = blurBackdrop,
                    anchor = { onOpen ->
                        val menuBtnInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .liquidPressFeedback(menuBtnInteraction, pressedScale = 0.86f, pressedAlpha = 0.8f)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.42f))
                                .clickable(
                                    interactionSource = menuBtnInteraction,
                                    indication = null,
                                    role = Role.Button,
                                    onClickLabel = moreDesc,
                                    onClick = onOpen,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            SfIcon(
                                symbol = SfSymbol.Ellipsis,
                                contentDescription = moreDesc,
                                tint = Color.White,
                                size = 14.dp,
                            )
                        }
                    },
                ) { childBackdrop, close ->
                    GlasmioMenuItem(
                        title = removeLabel,
                        systemName = "trash",
                        destructive = true,
                        backdrop = childBackdrop,
                        onClick = {
                            close()
                            onDelete()
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = displayName,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitleText,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = colors.secondaryContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
