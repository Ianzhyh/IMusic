package com.ianmusica.android.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.R
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.DislikeEntry
import com.ianmusica.android.domain.DislikeOverview
import com.ianmusica.android.domain.SoundPowerProfile
import com.ianmusica.android.domain.UserMusicGeneSummary
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.LiquidDropletPresence
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.songListDividerColor
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import java.text.NumberFormat

/** 今日听歌时长格式化分类（纯函数解耦，便于 JVM 单元测试覆盖边界值）。 */
internal sealed interface ListenDurationFormat {
    data class Seconds(val seconds: Int) : ListenDurationFormat
    data class Minutes(val minutes: Int) : ListenDurationFormat
    data class Hours(val hours: Int) : ListenDurationFormat
    data class HoursMinutes(val hours: Int, val minutes: Int) : ListenDurationFormat
}

internal fun classifyTodayListenDuration(seconds: Int): ListenDurationFormat {
    val safe = seconds.coerceAtLeast(0)
    return when {
        safe < 60 -> ListenDurationFormat.Seconds(safe)
        safe < 3600 -> ListenDurationFormat.Minutes(safe / 60)
        else -> {
            val hours = safe / 3600
            val minutes = (safe % 3600) / 60
            if (minutes == 0) ListenDurationFormat.Hours(hours)
            else ListenDurationFormat.HoursMinutes(hours, minutes)
        }
    }
}

internal fun computeSoundPowerProgress(
    currentLevelValue: Int,
    nextLevelValue: Int,
    reachMaxLevel: Boolean,
): Float {
    if (reachMaxLevel) return 1f
    if (nextLevelValue <= 0) return 0f
    return (currentLevelValue.toFloat() / nextLevelValue.toFloat()).coerceIn(0f, 1f)
}

internal fun computeSoundPowerRemaining(
    currentLevelValue: Int,
    nextLevelValue: Int,
    reachMaxLevel: Boolean,
): Int {
    if (reachMaxLevel || nextLevelValue <= 0) return 0
    return (nextLevelValue - currentLevelValue).coerceAtLeast(0)
}

internal fun canSaveAlbumToCloud(numericAlbumId: Long, hasToggleCallback: Boolean): Boolean =
    numericAlbumId > 0L && hasToggleCallback

private val PillCompactTextStyle = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.SemiBold,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

/**
 * 凭证失效内联提示卡（纯 iOS 26 分组卡片样式，替代突兀原生 Banner）。
 */
@Composable
internal fun AccountCredentialExpiredCard(
    onRelogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val iconShape = remember { ContinuousRoundedRectangle(10.dp) }
    GlasmioGroupedList(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(iconShape)
                    .background(colors.destructive.copy(alpha = if (colors.isDark) 0.18f else 0.11f)),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "exclamationmark.triangle.fill",
                    contentDescription = null,
                    tint = colors.destructive,
                    size = 18.dp,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.account_credential_expired_title),
                    style = IosTypography.headline,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.account_credential_expired_desc),
                    style = IosTypography.footnote,
                    color = colors.secondaryContent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlasmioButton(
                onClick = onRelogin,
                emphasis = GlassEmphasis.Prominent,
                size = GlasmioButtonSize.Small,
            ) {
                Text(
                    text = stringResource(R.string.account_relogin_action),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * 音响力等级 + 今日听歌时长 + 升级液态进度条 + 听歌勋章墙。
 * 严格零组合期动画值读取：进度条弹簧动画仅在 `drawBehind` 阶段读取 `.value`。
 */
@Composable
internal fun AccountSoundPowerCard(
    soundPower: SoundPowerProfile,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val badgeShape = remember { ContinuousRoundedRectangle(12.dp) }
    val targetProgress = remember(
        soundPower.currentLevelValue,
        soundPower.nextLevelValue,
        soundPower.reachMaxLevel,
    ) {
        computeSoundPowerProgress(
            currentLevelValue = soundPower.currentLevelValue,
            nextLevelValue = soundPower.nextLevelValue,
            reachMaxLevel = soundPower.reachMaxLevel,
        )
    }
    val remainingValue = remember(
        soundPower.currentLevelValue,
        soundPower.nextLevelValue,
        soundPower.reachMaxLevel,
    ) {
        computeSoundPowerRemaining(
            currentLevelValue = soundPower.currentLevelValue,
            nextLevelValue = soundPower.nextLevelValue,
            reachMaxLevel = soundPower.reachMaxLevel,
        )
    }
    val animatedProgressState = animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = SpringPresets.liquidSheet(),
        label = "SoundPowerProgress",
    )
    val formattedTotal = remember(soundPower.totalValue) {
        NumberFormat.getIntegerInstance().format(soundPower.totalValue)
    }
    val formattedRemaining = remember(remainingValue) {
        NumberFormat.getIntegerInstance().format(remainingValue)
    }
    val todayDurationText = formatTodayListenTimeText(soundPower.todayListenSeconds)
    val trackColor = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.20f else 0.14f)
    val fillStartColor = colors.accent.copy(alpha = 0.78f)
    val fillEndColor = colors.accent
    val resolvedMedalCount = maxOf(soundPower.medalCount, soundPower.medals.size)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.account_sound_power_section),
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            modifier = Modifier.padding(top = 4.dp, start = 4.dp),
        )
        GlasmioGroupedList {
            Column(modifier = Modifier.fillMaxWidth()) {
                // ── 音响力等级 + 今日听歌时长 + 进度胶囊条 ──
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(badgeShape)
                                .background(colors.accent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                                .homeArtworkBorder(badgeShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (soundPower.levelIconUrl.isNotBlank()) {
                                IanAsyncImage(
                                    model = soundPower.levelIconUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp),
                                )
                            } else {
                                SfIcon(
                                    systemName = "waveform",
                                    contentDescription = null,
                                    tint = colors.accent,
                                    size = 20.dp,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = soundPower.levelName.ifBlank { "S${soundPower.level}" },
                                    style = IosTypography.headline,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.content,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (soundPower.isHugeVipBoost) {
                                    Row(
                                        modifier = Modifier
                                            .clip(Capsule())
                                            .background(colors.accent.copy(alpha = if (colors.isDark) 0.18f else 0.10f))
                                            .border(0.75.dp, colors.accent.copy(alpha = 0.24f), Capsule())
                                            .padding(horizontal = 7.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        SfIcon(
                                            systemName = "bolt.fill",
                                            contentDescription = null,
                                            tint = colors.accent,
                                            size = 10.dp,
                                        )
                                        Text(
                                            text = stringResource(R.string.account_sound_power_boost),
                                            style = PillCompactTextStyle,
                                            color = colors.accent,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.account_sound_power_value, formattedTotal),
                                style = IosTypography.footnote,
                                color = colors.secondaryContent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            // 今日听歌时长胶囊：放在等级名 / 总分下方（Column 内），
                            // 不能与外层 Row 平级 —— 那样会和图标、等级名挤在同一行被推出屏幕。
                            // 始终显示：0 秒也给出文案（旧实现在 0 时整块隐藏，看起来像功能坏了）。
                            Row(
                                modifier = Modifier
                                    .clip(Capsule())
                                    .background(colors.accent.copy(alpha = if (colors.isDark) 0.16f else 0.09f))
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                SfIcon(
                                    systemName = "clock",
                                    contentDescription = null,
                                    tint = colors.accent,
                                    size = 11.dp,
                                )
                                Text(
                                    text = todayDurationText,
                                    style = PillCompactTextStyle,
                                    color = colors.accent,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    // 液态进度胶囊条（绘制期读取进度，零重组）
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(Capsule())
                                .drawBehind {
                                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                                    drawRoundRect(
                                        color = trackColor,
                                        cornerRadius = radius,
                                    )
                                    val progress = animatedProgressState.value.coerceIn(0f, 1f)
                                    if (progress > 0.005f) {
                                        val fillWidth = (size.width * progress).coerceAtLeast(size.height)
                                        drawRoundRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(fillStartColor, fillEndColor),
                                                endX = fillWidth,
                                            ),
                                            size = Size(fillWidth, size.height),
                                            cornerRadius = radius,
                                        )
                                    }
                                },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (soundPower.reachMaxLevel) {
                                    stringResource(R.string.account_sound_power_max_level)
                                } else {
                                    stringResource(R.string.account_sound_power_next_progress, formattedRemaining)
                                },
                                style = IosTypography.caption1,
                                color = colors.secondaryContent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!soundPower.reachMaxLevel && soundPower.nextLevelValue > 0) {
                                Text(
                                    text = "${soundPower.currentLevelValue} / ${soundPower.nextLevelValue}",
                                    style = IosTypography.caption1,
                                    color = colors.tertiaryContent,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // ── 听歌勋章墙 ──
                if (resolvedMedalCount > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 0.5.dp,
                        color = songListDividerColor(),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SfIcon(
                                systemName = "medal.fill",
                                contentDescription = null,
                                tint = colors.accent,
                                size = 15.dp,
                            )
                            Text(
                                text = stringResource(R.string.account_medals_title),
                                style = IosTypography.subheadline,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.content,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.account_medals_count, resolvedMedalCount),
                                style = IosTypography.footnote,
                                color = colors.secondaryContent,
                                maxLines = 1,
                            )
                        }

                        if (soundPower.medals.isNotEmpty()) {
                            val displayMedals = remember(soundPower.medals) { soundPower.medals.take(12) }
                            val medalTileShape = remember { ContinuousRoundedRectangle(12.dp) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                displayMedals.forEach { medal ->
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(medalTileShape)
                                            .background(
                                                colors.secondaryContent.copy(
                                                    alpha = if (colors.isDark) 0.14f else 0.07f,
                                                ),
                                            )
                                            .homeArtworkBorder(medalTileShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        IanAsyncImage(
                                            model = medal.picUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // 说明数据口径：时长由 QQ 音乐账号同步，第三方客户端的上报可能有延迟
        GlasmioGroupedTableFooter(stringResource(R.string.account_today_listen_footer_hint))
    }
}

/**
 * 个人音乐基因与听歌报告摘要卡（柔和胶囊流式标签 + 对称分组报告行）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountMusicGeneCard(
    musicGene: UserMusicGeneSummary,
    modifier: Modifier = Modifier,
) {
    val tags = remember(musicGene.tags) { musicGene.tags.filter { it.isNotBlank() }.distinct().take(8) }
    val highlights = remember(musicGene.reportHighlights) {
        musicGene.reportHighlights.filter { it.first.isNotBlank() && it.second.isNotBlank() }.take(4)
    }
    if (tags.isEmpty() && highlights.isEmpty()) return

    val colors = LocalGlassColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.account_music_gene_section),
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            modifier = Modifier.padding(top = 4.dp, start = 4.dp),
        )
        GlasmioGroupedList {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (tags.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SfIcon(
                                systemName = "sparkles",
                                contentDescription = null,
                                tint = colors.accent,
                                size = 14.dp,
                            )
                            Text(
                                text = stringResource(R.string.account_music_gene_tags_title),
                                style = IosTypography.footnote,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.secondaryContent,
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            tags.forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(Capsule())
                                        .background(colors.accent.copy(alpha = if (colors.isDark) 0.16f else 0.08f))
                                        .border(0.75.dp, colors.accent.copy(alpha = 0.22f), Capsule())
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = tag,
                                        style = IosTypography.footnote.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                        color = colors.accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (highlights.isNotEmpty()) {
                    if (tags.isNotEmpty()) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            thickness = 0.5.dp,
                            color = songListDividerColor(),
                        )
                    }
                    highlights.forEachIndexed { index, (label, value) ->
                        GlasmioListRow(
                            title = label,
                            showTopSeparator = index > 0,
                            showDisclosure = false,
                            trailing = {
                                Text(
                                    text = value,
                                    style = IosTypography.subheadline,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.secondaryContent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 不喜欢 / 推荐屏蔽管理二级页（歌曲 / 歌手 / 风格三分栏 + 单条移除 + 一键清空歌曲确认弹窗）。
 */
@Composable
internal fun DislikeManagementSubPage(
    overview: DislikeOverview,
    isLoading: Boolean,
    onRefresh: (DislikeCategory) -> Unit,
    onRemoveItem: (DislikeCategory, Long) -> Unit,
    onClearAllSongs: () -> Unit,
    onBack: () -> Unit,
    bottomPadding: Dp,
) {
    val colors = LocalGlassColors.current
    val listState = rememberLazyListState()
    var selectedCategoryOrdinal by rememberSaveable { mutableStateOf(DislikeCategory.SONGS.ordinal) }
    val selectedCategory = DislikeCategory.entries.getOrElse(selectedCategoryOrdinal) { DislikeCategory.SONGS }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(selectedCategory) {
        if (overview.itemsFor(selectedCategory).isEmpty()) {
            onRefresh(selectedCategory)
        }
    }

    val activeItems = overview.itemsFor(selectedCategory)
    val horizontalPadding = maxOf(
        IanHomeRowHorizontalPadding,
        adaptiveHorizontalPaddingDp(rememberWindowWidthSizeClass()).dp,
    )

    IanPinnedListPage(
        title = stringResource(R.string.account_dislike_title),
        listState = listState,
        bottomPadding = bottomPadding,
        horizontalContentPadding = horizontalPadding,
        onNavigateBack = onBack,
        navigateBackContentDescription = stringResource(R.string.action_back),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        isRefreshing = isLoading,
        onRefresh = { onRefresh(selectedCategory) },
        modifier = Modifier.iosSwipeBack(enabled = true, onBack = onBack),
        actions = {
            LiquidDropletPresence(
                visible = selectedCategory == DislikeCategory.SONGS && activeItems.isNotEmpty(),
                expandFromEnd = true,
            ) {
                GlasmioButton(
                    onClick = { showClearConfirm = true },
                    size = GlasmioButtonSize.Small,
                ) {
                    SfIcon(
                        systemName = "trash",
                        contentDescription = null,
                        tint = colors.destructive,
                        size = 12.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.account_dislike_clear_all),
                        color = colors.destructive,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        },
    ) {
        item(key = "dislike-category-seg") {
            GlasmioSegmentedControl(
                items = listOf(
                    DislikeCategory.SONGS.ordinal to stringResource(R.string.account_dislike_tab_songs),
                    DislikeCategory.ARTISTS.ordinal to stringResource(R.string.account_dislike_tab_artists),
                    DislikeCategory.STYLES.ordinal to stringResource(R.string.account_dislike_tab_styles),
                ),
                selected = selectedCategoryOrdinal,
                onSelected = { selectedCategoryOrdinal = it },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item(key = "dislike-content-body") {
            AnimatedContent(
                targetState = selectedCategory,
                transitionSpec = {
                    (fadeIn(tween(150)) togetherWith fadeOut(tween(100)))
                        .using(SizeTransform(clip = false))
                },
                label = "DislikeCategorySwitch",
            ) { category ->
                val items = overview.itemsFor(category)
                if (items.isEmpty()) {
                    DislikeEmptyState(category = category)
                } else {
                    Column {
                        GlasmioGroupedList {
                            items.forEachIndexed { index, entry ->
                                DislikeItemRow(
                                    entry = entry,
                                    showTopSeparator = index > 0,
                                    onRemove = { onRemoveItem(entry.category, entry.id) },
                                )
                            }
                        }
                        GlasmioGroupedTableFooter(stringResource(R.string.account_dislike_footer_hint))
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        GlasmioAlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = stringResource(R.string.account_dislike_clear_confirm_title),
            message = stringResource(R.string.account_dislike_clear_confirm_msg),
            visible = true,
            buttons = listOf(
                GlasmioAlertButtonSpec(
                    label = stringResource(R.string.action_cancel),
                    onClick = { showClearConfirm = false },
                    role = GlasmioAlertButtonRole.Cancel,
                ),
                GlasmioAlertButtonSpec(
                    label = stringResource(R.string.account_dislike_clear_all),
                    onClick = {
                        showClearConfirm = false
                        onClearAllSongs()
                    },
                    role = GlasmioAlertButtonRole.Destructive,
                ),
            ),
        )
    }
}

@Composable
private fun DislikeItemRow(
    entry: DislikeEntry,
    showTopSeparator: Boolean,
    onRemove: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val artworkShape = remember(entry.category) {
        if (entry.category == DislikeCategory.ARTISTS) CircleShape
        else ContinuousRoundedRectangle(10.dp)
    }
    val placeholderIcon = when (entry.category) {
        DislikeCategory.SONGS -> "music.note"
        DislikeCategory.ARTISTS -> "person.2"
        DislikeCategory.STYLES -> "tag.fill"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopSeparator) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(artworkShape)
                    .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.09f))
                    .homeArtworkBorder(artworkShape),
                contentAlignment = Alignment.Center,
            ) {
                if (entry.coverUrl.isNotBlank()) {
                    IanAsyncImage(
                        model = entry.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    SfIcon(
                        systemName = placeholderIcon,
                        contentDescription = null,
                        tint = colors.secondaryContent,
                        size = 18.dp,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.title,
                    style = IosTypography.body,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        text = entry.subtitle,
                        style = IosTypography.caption1,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            GlasmioButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRemove()
                },
                size = GlasmioButtonSize.Small,
            ) {
                Text(
                    text = stringResource(R.string.account_dislike_remove),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** 纯正 iOS 26 无圆底 ContentUnavailableView 空态。 */
@Composable
private fun DislikeEmptyState(category: DislikeCategory) {
    val colors = LocalGlassColors.current
    val (icon, titleRes, hintRes) = when (category) {
        DislikeCategory.SONGS -> Triple(
            "hand.thumbsdown",
            R.string.account_dislike_empty_songs_title,
            R.string.account_dislike_empty_songs_hint,
        )
        DislikeCategory.ARTISTS -> Triple(
            "eye.slash",
            R.string.account_dislike_empty_artists_title,
            R.string.account_dislike_empty_artists_hint,
        )
        DislikeCategory.STYLES -> Triple(
            "tag",
            R.string.account_dislike_empty_styles_title,
            R.string.account_dislike_empty_styles_hint,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 64.dp, bottom = 32.dp, start = 36.dp, end = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SfIcon(
            systemName = icon,
            contentDescription = null,
            tint = colors.tertiaryContent,
            size = 46.dp,
        )
        Text(
            text = stringResource(titleRes),
            style = IosTypography.title3,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(hintRes),
            style = IosTypography.subheadline,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 今日听歌时长文案。
 *
 * **0 也必须返回文案**：旧实现在 0 时返回 null、调用方直接整块隐藏，用户看到的是
 * 「今日听歌时长没显示」，以为功能坏了。服务端 `todayLT` 只统计 QQ 音乐自己客户端的播放，
 * 第三方客户端不上报时恒为 0 —— 这是数据口径问题，不是功能缺失。
 *
 * 对齐 MeiloX 的做法（`listening_stats_info_message_generic`：「听歌时长由当前音乐账号同步」）。
 */
@Composable
private fun formatTodayListenTimeText(todayListenSeconds: Int): String = when (
    val format = classifyTodayListenDuration(todayListenSeconds)
) {
    is ListenDurationFormat.Seconds ->
        stringResource(R.string.account_today_listen_seconds, format.seconds)
    is ListenDurationFormat.Minutes ->
        stringResource(R.string.account_today_listen_minutes, format.minutes)
    is ListenDurationFormat.Hours ->
        stringResource(R.string.account_today_listen_hours, format.hours)
    is ListenDurationFormat.HoursMinutes ->
        stringResource(R.string.account_today_listen_hours_minutes, format.hours, format.minutes)
}
