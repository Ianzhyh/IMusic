package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.R
import com.ianmusica.android.domain.PlaylistItem
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

/**
 * 待播清单弹窗（基于 [GlasmioBottomSheet] 原生 topBar + [LocalGlasmioSheetContentPadding]）：
 * - 顶部抓柄与标题栏由 Glasmio 独立承载并随滚动渐进毛玻璃模糊，不再挤压裁切首曲；
 * - 列表撑满抽屉完整高度并自动避让底部手势条，彻底修复底部截断问题。
 */
@Composable
fun QueueBottomSheet(
    queue: List<PlaylistItem>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onPlayNext: (Int) -> Unit,
    onRemove: (Int) -> Unit = {},
    onMove: (Int, Int) -> Unit = { _, _ -> },
    onClear: () -> Unit = {},
    radioMode: Boolean = true,
    isRadioLoading: Boolean = false,
    onToggleRadioMode: () -> Unit = {},
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = false)
    val listState = rememberLazyListState()
    val scrollEdge = rememberGlasmioHeaderScrollEdgeState(listState)
    var editMode by rememberSaveable { mutableStateOf(false) }
    val colors = LocalGlassColors.current
    val titleText = stringResource(R.string.player_queue_title)

    LaunchedEffect(currentIndex, queue.size) {
        if (!editMode && currentIndex in 1 until queue.size) {
            listState.scrollToItem(currentIndex)
        }
    }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        skipPartiallyExpanded = false,
        title = titleText,
        topBarBlurProgress = scrollEdge.value,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = titleText,
                    style = IosTypography.title3,
                    fontWeight = FontWeight.Bold,
                    color = colors.content,
                    modifier = Modifier.weight(1f),
                )
                if (queue.isNotEmpty()) {
                    QueueAutoRadioTogglePill(
                        enabled = radioMode,
                        onClick = onToggleRadioMode,
                    )
                    Spacer(Modifier.width(6.dp))
                    QueueHeaderAction(
                        text = stringResource(
                            if (editMode) R.string.player_queue_edit_done
                            else R.string.player_queue_edit,
                        ),
                        active = editMode,
                        onClick = { editMode = !editMode },
                    )
                    Spacer(Modifier.width(4.dp))
                    QueueHeaderAction(
                        text = stringResource(R.string.player_queue_clear),
                        active = false,
                        destructive = true,
                        onClick = {
                            onClear()
                            editMode = false
                        },
                    )
                }
            }
        },
    ) {
        val sheetPadding = LocalGlasmioSheetContentPadding.current
        if (queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(sheetPadding)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.player_queue_empty),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            val stableQueueKeys = remember(queue) {
                val seen = HashMap<String, Int>(queue.size)
                queue.map { item ->
                    val base = item.songmid.ifBlank { "${item.title}_${item.artist}" }
                    val count = seen.getOrDefault(base, 0)
                    seen[base] = count + 1
                    "${base}#$count"
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = sheetPadding.calculateTopPadding() + 4.dp,
                    bottom = sheetPadding.calculateBottomPadding() + 24.dp,
                ),
            ) {
                itemsIndexed(
                    items = queue,
                    key = { idx, _ -> stableQueueKeys[idx] },
                    contentType = { _, _ -> "queue_row" },
                ) { index, item ->
                    QueueRow(
                        modifier = Modifier.animateItem(
                            placementSpec = SpringPresets.liquidSheet(),
                        ),
                        item = item,
                        isPlaying = index == currentIndex,
                        isFirst = index == 0,
                        isLast = index == queue.lastIndex,
                        editMode = editMode,
                        showDivider = index < queue.lastIndex,
                        onClick = {
                            onPlayNext(index)
                            onDismiss()
                        },
                        onMoveUp = { onMove(index, index - 1) },
                        onMoveDown = { onMove(index, index + 1) },
                        onRemove = { onRemove(index) },
                    )
                }
                item(key = "AutoRadioFooter", contentType = "auto_radio_footer") {
                    QueueAutoRadioFooter(
                        enabled = radioMode,
                        isLoading = isRadioLoading,
                        onToggle = onToggleRadioMode,
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueAutoRadioTogglePill(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val pillShape = remember { Capsule() }
    val bgState = animateColorAsState(
        targetValue = if (enabled) colors.accent else colors.secondaryContent.copy(alpha = 0.14f),
        animationSpec = tween(220),
        label = "QueueRadioPillBg",
    )
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(pillShape)
            .drawBehind { drawRect(bgState.value) }
            .clickable(role = Role.Switch) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = "infinity",
            contentDescription = stringResource(R.string.player_radio_mode),
            tint = if (enabled) Color.White else colors.secondaryContent,
            size = 15.dp,
            weight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun QueueAutoRadioFooter(
    enabled: Boolean,
    isLoading: Boolean,
    onToggle: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val cardShape = remember { ContinuousRoundedRectangle(14.dp) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .clip(cardShape)
            .background(
                if (enabled) colors.accent.copy(alpha = 0.08f)
                else colors.secondaryContent.copy(alpha = 0.06f),
            )
            .clickable(role = Role.Switch, onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    if (enabled) colors.accent.copy(alpha = 0.16f)
                    else colors.secondaryContent.copy(alpha = 0.12f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                IanProgressIndicator(color = colors.accent, size = 16.dp)
            } else {
                SfIcon(
                    systemName = "infinity",
                    contentDescription = null,
                    tint = if (enabled) colors.accent else colors.secondaryContent,
                    size = 15.dp,
                    weight = FontWeight.SemiBold,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(
                    when {
                        isLoading -> R.string.player_queue_radio_loading
                        enabled -> R.string.player_queue_radio_footer_on
                        else -> R.string.player_queue_radio_footer_off
                    },
                ),
                style = IosTypography.subheadline,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) colors.content else colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    if (enabled) R.string.player_queue_radio_footer_desc_on
                    else R.string.player_queue_radio_footer_desc_off,
                ),
                style = IosTypography.caption1,
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QueueHeaderAction(
    text: String,
    active: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val tint = when {
        active -> colors.accent
        destructive -> colors.destructive
        else -> colors.secondaryContent
    }
    Text(
        text = text,
        style = IosTypography.subheadline,
        color = tint,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier
            .clip(ContinuousRoundedRectangle(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun QueueRow(
    item: PlaylistItem,
    isPlaying: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    editMode: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(6.dp) }
    val bgColorState = animateColorAsState(
        targetValue = if (isPlaying) colors.accent.copy(alpha = 0.10f) else Color.Transparent,
        animationSpec = tween(220),
        label = "QueueRowBg",
    )
    val titleColor = if (isPlaying) colors.accent else colors.content

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val c = bgColorState.value
                    if (c.alpha > 0.001f) drawRect(c)
                }
                .clickable(enabled = !editMode, role = Role.Button, onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(coverShape)
                    .background(colors.secondaryContent.copy(alpha = 0.12f))
                    .homeArtworkBorder(coverShape),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    symbol = SfSymbol.MusicNote,
                    contentDescription = null,
                    tint = colors.secondaryContent.copy(alpha = 0.45f),
                    size = 18.dp,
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
                    color = titleColor,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.artist,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            AnimatedVisibility(
                visible = editMode,
                enter = fadeIn(tween(180)) + expandHorizontally(),
                exit = fadeOut(tween(140)) + shrinkHorizontally(),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.width(6.dp))
                    QueueEditIconButton(
                        systemName = "chevron.up",
                        contentDescription = stringResource(R.string.player_queue_move_up),
                        enabled = !isFirst,
                        tint = colors.secondaryContent,
                        onClick = onMoveUp,
                    )
                    QueueEditIconButton(
                        systemName = "chevron.down",
                        contentDescription = stringResource(R.string.player_queue_move_down),
                        enabled = !isLast,
                        tint = colors.secondaryContent,
                        onClick = onMoveDown,
                    )
                    QueueEditIconButton(
                        systemName = "xmark.circle.fill",
                        contentDescription = stringResource(R.string.player_queue_remove),
                        enabled = true,
                        tint = colors.destructive,
                        onClick = onRemove,
                    )
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 20.dp + 48.dp + 12.dp, end = 20.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

@Composable
private fun QueueEditIconButton(
    systemName: String,
    contentDescription: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.28f),
            size = 16.dp,
            weight = FontWeight.SemiBold,
        )
    }
}
