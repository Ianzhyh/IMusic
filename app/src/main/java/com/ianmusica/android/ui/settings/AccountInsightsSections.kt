package com.ianmusica.android.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.R
import com.ianmusica.android.domain.CloudRelationPage
import com.ianmusica.android.domain.CloudRelationUser
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.DislikeEntry
import com.ianmusica.android.domain.DislikeOverview
import com.ianmusica.android.domain.FriendListenRankEntry
import com.ianmusica.android.domain.FriendListenRankSnapshot
import com.ianmusica.android.domain.PrivateMessageItem
import com.ianmusica.android.domain.PrivateMessageSessionSummary
import com.ianmusica.android.domain.SoundPowerProfile
import com.ianmusica.android.domain.SoundPowerTaskItem
import com.ianmusica.android.domain.UserMusicGeneSummary
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IosPushAnimatedContent
import com.ianmusica.android.ui.components.LiquidDropletPresence
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.SkeletonChatBubbles
import com.ianmusica.android.ui.components.SkeletonGroupedListCard
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.TabletReadableMaxWidthDp
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.rememberShimmerProgress
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.songListDividerColor
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.LocalGlassContentColor
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarInsets
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioCascadingMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioMessageBubble
import io.github.neoruaa.glasmio.ui.GlasmioMessageContextMenu
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.MessageBubbleDefaults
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
 * Apple Music Replay / iOS 26 风格「听歌画像」Bento 双格卡 + 勋章展台：
 * - 左格「今日收听」大号清晰数字 + 累计听歌副文；
 * - 右格「音响力」等级大标 + 5dp 绘制期弹簧进度胶囊（零组合期重组）；
 * - 独立极简「听歌勋章」横向左对齐吸附展台（有勋章时优雅呈现）。
 */
@Composable
internal fun AccountSoundPowerCard(
    soundPower: SoundPowerProfile,
    totalListenedSongs: Int = 0,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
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
    val formattedTotalSongs = remember(totalListenedSongs) {
        if (totalListenedSongs > 0) NumberFormat.getIntegerInstance().format(totalListenedSongs) else null
    }
    val todayHeroValue = formatTodayListenHeroValue(soundPower.todayListenSeconds)
    val trackColor = colors.content.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
    val fillStartColor = colors.accent.copy(alpha = 0.82f)
    val fillEndColor = colors.accent
    val resolvedMedalCount = maxOf(soundPower.medalCount, soundPower.medals.size)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.account_sound_power_section),
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            modifier = Modifier.padding(top = 6.dp, start = 4.dp),
        )

        // ── 双格等高 Bento 概览（今日收听 | 音响力等级）──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 左格：今日收听
            GlasmioGroupedList(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.account_bento_today_listen),
                            style = IosTypography.footnote,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.secondaryContent,
                            maxLines = 1,
                        )
                        SfIcon(
                            systemName = "headphones",
                            contentDescription = null,
                            tint = colors.accent,
                            size = 15.dp,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = todayHeroValue,
                        style = IosTypography.title2,
                        fontWeight = FontWeight.Bold,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (formattedTotalSongs != null) {
                            stringResource(R.string.account_total_listened_songs, formattedTotalSongs)
                        } else {
                            stringResource(R.string.account_bento_cloud_synced)
                        },
                        style = IosTypography.caption1,
                        color = colors.tertiaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 右格：音响力等级 + 液态进度条
            GlasmioGroupedList(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.account_bento_sound_power),
                                style = IosTypography.footnote,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.secondaryContent,
                                maxLines = 1,
                            )
                            if (soundPower.isHugeVipBoost) {
                                SfIcon(
                                    systemName = "bolt.fill",
                                    contentDescription = stringResource(R.string.account_sound_power_boost),
                                    tint = colors.accent,
                                    size = 11.dp,
                                )
                            }
                        }
                        if (soundPower.levelIconUrl.isNotBlank()) {
                            IanAsyncImage(
                                model = soundPower.levelIconUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(20.dp),
                            )
                        } else {
                            SfIcon(
                                systemName = "waveform",
                                contentDescription = null,
                                tint = colors.accent,
                                size = 15.dp,
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = soundPower.levelName.ifBlank { "S${soundPower.level}" },
                                style = IosTypography.title2,
                                fontWeight = FontWeight.Bold,
                                color = colors.content,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (soundPower.totalValue > 0) {
                                Text(
                                    text = formattedTotal,
                                    style = IosTypography.caption1,
                                    color = colors.tertiaryContent,
                                    maxLines = 1,
                                    modifier = Modifier.padding(bottom = 3.dp),
                                )
                            }
                        }

                        // 极细 5dp 液态进度胶囊（绘制期读取进度，零重组）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(Capsule())
                                .drawBehind {
                                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                                    drawRoundRect(color = trackColor, cornerRadius = radius)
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

                        Text(
                            text = if (soundPower.reachMaxLevel) {
                                stringResource(R.string.account_sound_power_max_level)
                            } else {
                                stringResource(R.string.account_sound_power_next_progress, formattedRemaining)
                            },
                            style = IosTypography.caption1,
                            color = colors.tertiaryContent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // ── 听歌勋章陈列带（干净单卡 + 左对齐吸附画廊）──
        if (resolvedMedalCount > 0) {
            GlasmioGroupedList {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.account_medals_title),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.content,
                        )
                        Text(
                            text = stringResource(R.string.account_medals_count, resolvedMedalCount),
                            style = IosTypography.footnote,
                            color = colors.secondaryContent,
                            maxLines = 1,
                        )
                    }

                    if (soundPower.medals.isNotEmpty()) {
                        val displayMedals = remember(soundPower.medals) { soundPower.medals.take(16) }
                        val medalTileShape = remember { ContinuousRoundedRectangle(14.dp) }
                        val medalListState = rememberLazyListState()
                        LazyRow(
                            state = medalListState,
                            flingBehavior = rememberSnapFlingBehavior(medalListState, SnapPosition.Start),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            itemsIndexed(displayMedals, key = { index, medal -> "${medal.picUrl}_$index" }) { _, medal ->
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(medalTileShape)
                                        .background(
                                            colors.content.copy(
                                                alpha = if (colors.isDark) 0.06f else 0.04f,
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
                                            .padding(6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 个人音乐基因与听歌报告摘要卡：
 * 克制中性灰白质感胶囊（仅首个核心基因轻点主题强调色，摒弃廉价满屏亮边标签云）+ 对称分组报告行。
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
            modifier = Modifier.padding(top = 6.dp, start = 4.dp),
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
                        Text(
                            text = stringResource(R.string.account_music_gene_tags_title),
                            style = IosTypography.footnote,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.secondaryContent,
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            tags.forEachIndexed { idx, tag ->
                                val isPrimaryTag = idx == 0
                                Box(
                                    modifier = Modifier
                                        .clip(Capsule())
                                        .background(
                                            if (isPrimaryTag) {
                                                colors.accent.copy(alpha = if (colors.isDark) 0.20f else 0.12f)
                                            } else {
                                                colors.content.copy(alpha = if (colors.isDark) 0.08f else 0.055f)
                                            },
                                        )
                                        .padding(horizontal = 13.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = tag,
                                        style = IosTypography.footnote.copy(
                                            fontWeight = if (isPrimaryTag) FontWeight.SemiBold else FontWeight.Medium,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                        color = if (isPrimaryTag) colors.accent else colors.content,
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
                                    fontWeight = FontWeight.Medium,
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

    val fetchedCategories = remember { mutableStateMapOf<DislikeCategory, Boolean>() }
    LaunchedEffect(selectedCategory) {
        if (fetchedCategories[selectedCategory] != true) {
            fetchedCategories[selectedCategory] = true
            if (overview.itemsFor(selectedCategory).isEmpty()) {
                onRefresh(selectedCategory)
            }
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
                if (isLoading && items.isEmpty()) {
                    val shimmerProgress = rememberShimmerProgress()
                    CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                        SkeletonGroupedListCard(
                            rowCount = 5,
                            leadingSize = 40.dp,
                            leadingCircle = category == DislikeCategory.ARTISTS,
                            leadingCornerRadius = 8.dp,
                            showTrailingPill = true,
                        )
                    }
                } else if (items.isEmpty()) {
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

/** Bento 大号数字格式：干净直观，不含冗长前缀（前缀由卡片眉标「今日收听」承载）。 */
@Composable
private fun formatTodayListenHeroValue(todayListenSeconds: Int): String = when (
    val format = classifyTodayListenDuration(todayListenSeconds)
) {
    is ListenDurationFormat.Seconds -> if (format.seconds == 0) {
        stringResource(R.string.account_today_listen_zero_short)
    } else {
        stringResource(R.string.account_today_listen_seconds_short, format.seconds)
    }
    is ListenDurationFormat.Minutes ->
        stringResource(R.string.account_today_listen_minutes_short, format.minutes)
    is ListenDurationFormat.Hours ->
        stringResource(R.string.account_today_listen_hours_short, format.hours)
    is ListenDurationFormat.HoursMinutes ->
        stringResource(R.string.account_today_listen_hours_minutes_short, format.hours, format.minutes)
}

/**
 * 账号二级页：关注的人 & 我的粉丝（`music.concern.RelationList.GetFollowUserList` / `GetFansList`）。
 */
@Composable
internal fun AccountSocialSubPage(
    followUsers: CloudRelationPage,
    fansUsers: CloudRelationPage,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    bottomPadding: Dp = 0.dp,
) {
    val colors = LocalGlassColors.current
    val listState = rememberLazyListState()
    val horizontalPadding = maxOf(
        IanHomeRowHorizontalPadding,
        adaptiveHorizontalPaddingDp(rememberWindowWidthSizeClass()).dp,
    )
    var tab by rememberSaveable { mutableStateOf(0) } // 0 = 关注的人, 1 = 我的粉丝

    LaunchedEffect(Unit) {
        if (followUsers.users.isEmpty() && fansUsers.users.isEmpty()) {
            onRefresh()
        }
    }

    val activePage = if (tab == 0) followUsers else fansUsers
    val users = activePage.users

    IanPinnedListPage(
        title = stringResource(R.string.account_social_title),
        listState = listState,
        bottomPadding = bottomPadding,
        horizontalContentPadding = horizontalPadding,
        onNavigateBack = onBack,
        navigateBackContentDescription = stringResource(R.string.action_back),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        isRefreshing = isLoading,
        onRefresh = onRefresh,
        modifier = Modifier.iosSwipeBack(enabled = true, onBack = onBack),
    ) {
        item(key = "social-segment") {
            GlasmioSegmentedControl(
                items = listOf(
                    0 to stringResource(R.string.account_social_following_tab, followUsers.total),
                    1 to stringResource(R.string.account_social_fans_tab, fansUsers.total),
                ),
                selected = tab,
                onSelected = { tab = it },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (isLoading && users.isEmpty()) {
            item(key = "social-loading", contentType = "social_skeleton") {
                val shimmerProgress = rememberShimmerProgress()
                CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                    SkeletonGroupedListCard(
                        rowCount = 6,
                        leadingSize = 44.dp,
                        leadingCircle = true,
                    )
                }
            }
        } else if (users.isEmpty()) {
            item(key = "social-empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 64.dp, bottom = 32.dp, start = 36.dp, end = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SfIcon(
                        systemName = "person.2",
                        contentDescription = null,
                        tint = colors.tertiaryContent,
                        size = 44.dp,
                    )
                    Text(
                        text = stringResource(
                            if (tab == 0) R.string.account_social_empty_following
                            else R.string.account_social_empty_fans,
                        ),
                        style = IosTypography.subheadline,
                        color = colors.secondaryContent,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            item(key = "social-list") {
                GlasmioGroupedList {
                    users.forEachIndexed { index, user ->
                        SocialRelationRow(
                            user = user,
                            showTopSeparator = index > 0,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SocialRelationRow(
    user: CloudRelationUser,
    showTopSeparator: Boolean,
) {
    val colors = LocalGlassColors.current
    val formattedFans = remember(user.fanCount) {
        if (user.fanCount > 0) NumberFormat.getIntegerInstance().format(user.fanCount) else null
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopSeparator) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 70.dp, end = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.content.copy(alpha = if (colors.isDark) 0.14f else 0.08f))
                    .homeArtworkBorder(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (user.avatarUrl.isNotBlank()) {
                    IanAsyncImage(
                        model = user.avatarUrl,
                        contentDescription = user.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    SfIcon(
                        systemName = "person.fill",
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
                    text = user.name,
                    style = IosTypography.body,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = user.desc.ifBlank {
                    formattedFans?.let { stringResource(R.string.artist_fans_count, it) }.orEmpty()
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = IosTypography.caption1,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (user.isFollow) {
                Box(
                    modifier = Modifier
                        .clip(Capsule())
                        .background(colors.content.copy(alpha = if (colors.isDark) 0.12f else 0.07f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.artist_followed),
                        style = IosTypography.caption1,
                        fontWeight = FontWeight.Medium,
                        color = colors.secondaryContent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * 账号二级页：好友听歌日榜（含点赞互动）+ 音响力成长任务（`FriendRankSvr.GetRank`/`Like` + `ActTaskNewSvr.GetTaskModules`）。
 */
@Composable
internal fun AccountFriendRankSubPage(
    snapshot: FriendListenRankSnapshot,
    tasks: List<SoundPowerTaskItem>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onToggleLike: (String) -> Unit,
    onBack: () -> Unit,
    bottomPadding: Dp = 0.dp,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val horizontalPadding = maxOf(
        IanHomeRowHorizontalPadding,
        adaptiveHorizontalPaddingDp(rememberWindowWidthSizeClass()).dp,
    )

    LaunchedEffect(Unit) {
        if (snapshot.entries.isEmpty() && tasks.isEmpty()) {
            onRefresh()
        }
    }

    IanPinnedListPage(
        title = stringResource(R.string.account_friend_rank_title),
        listState = listState,
        bottomPadding = bottomPadding,
        horizontalContentPadding = horizontalPadding,
        onNavigateBack = onBack,
        navigateBackContentDescription = stringResource(R.string.action_back),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        isRefreshing = isLoading,
        onRefresh = onRefresh,
        modifier = Modifier.iosSwipeBack(enabled = true, onBack = onBack),
    ) {
        if (snapshot.myRankNo > 0 || snapshot.myPlaySeconds > 0) {
            item(key = "friend-rank-my-summary") {
                val myDuration = formatTodayListenHeroValue(snapshot.myPlaySeconds)
                GlasmioGroupedList {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (snapshot.myRankNo > 0) {
                                    stringResource(R.string.account_friend_my_rank, snapshot.myRankNo)
                                } else {
                                    stringResource(R.string.account_bento_today_listen)
                                },
                                style = IosTypography.headline,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.content,
                            )
                            Text(
                                text = stringResource(R.string.account_friend_my_listen_likes, myDuration, snapshot.myLikeCount),
                                style = IosTypography.footnote,
                                color = colors.secondaryContent,
                            )
                        }
                        SfIcon(
                            systemName = "trophy.fill",
                            contentDescription = null,
                            tint = colors.accent,
                            size = 20.dp,
                        )
                    }
                }
            }
        }

        if (isLoading && snapshot.entries.isEmpty() && tasks.isEmpty()) {
            item(key = "friend-rank-loading", contentType = "friend_rank_skeleton") {
                val shimmerProgress = rememberShimmerProgress()
                CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                    SkeletonGroupedListCard(
                        rowCount = 6,
                        leadingSize = 42.dp,
                        leadingCircle = true,
                        showRankSlot = true,
                        showTrailingPill = true,
                    )
                }
            }
        } else {
            item(key = "friend-rank-list-section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.account_friend_rank_section_title),
                        style = IosTypography.title3,
                        fontWeight = FontWeight.Bold,
                        color = colors.content,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    if (snapshot.entries.isEmpty()) {
                        GlasmioGroupedList {
                            Text(
                                text = stringResource(R.string.account_friend_rank_empty),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                            )
                        }
                    } else {
                        GlasmioGroupedList {
                            snapshot.entries.forEachIndexed { index, entry ->
                                FriendListenRankRow(
                                    entry = entry,
                                    showTopSeparator = index > 0,
                                    onToggleLike = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleLike(entry.uin)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (tasks.isNotEmpty()) {
                item(key = "sound-power-tasks-section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.account_sound_power_tasks_title),
                            style = IosTypography.title3,
                            fontWeight = FontWeight.Bold,
                            color = colors.content,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        GlasmioGroupedList {
                            tasks.forEachIndexed { index, task ->
                                SoundPowerTaskRow(
                                    task = task,
                                    showTopSeparator = index > 0,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendListenRankRow(
    entry: FriendListenRankEntry,
    showTopSeparator: Boolean,
    onToggleLike: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val durationLabel = formatTodayListenHeroValue(entry.playSeconds)
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopSeparator) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 74.dp, end = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "${entry.rankNo}",
                style = IosTypography.headline,
                fontWeight = if (entry.rankNo <= 3) FontWeight.Bold else FontWeight.Medium,
                color = if (entry.rankNo <= 3) colors.accent else colors.secondaryContent,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp),
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.content.copy(alpha = if (colors.isDark) 0.14f else 0.08f))
                    .homeArtworkBorder(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (entry.avatarUrl.isNotBlank()) {
                    IanAsyncImage(
                        model = entry.avatarUrl,
                        contentDescription = entry.nickname,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    SfIcon("person.fill", null, tint = colors.secondaryContent, size = 16.dp)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.nickname,
                        style = IosTypography.body,
                        fontWeight = FontWeight.Medium,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (entry.levelName.isNotBlank()) {
                        Text(
                            text = entry.levelName,
                            style = IosTypography.caption2,
                            color = colors.accent,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = durationLabel,
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                    maxLines = 1,
                )
            }
            Row(
                modifier = Modifier
                    .clip(Capsule())
                    .clickable(enabled = entry.uin.isNotBlank(), onClick = onToggleLike)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SfIcon(
                    systemName = if (entry.isLiked) "heart.fill" else "heart",
                    contentDescription = null,
                    tint = if (entry.isLiked) colors.accent else colors.secondaryContent,
                    size = 15.dp,
                )
                if (entry.likeCount > 0) {
                    Text(
                        text = entry.likeCount.toString(),
                        style = IosTypography.caption1,
                        color = if (entry.isLiked) colors.accent else colors.secondaryContent,
                    )
                }
            }
        }
    }
}

@Composable
private fun SoundPowerTaskRow(
    task: SoundPowerTaskItem,
    showTopSeparator: Boolean,
) {
    val colors = LocalGlassColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopSeparator) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = task.title,
                    style = IosTypography.body,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildString {
                    if (task.subtitle.isNotBlank()) append(task.subtitle)
                    if (task.rewardText.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(task.rewardText)
                    }
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = IosTypography.caption1,
                        color = colors.secondaryContent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val badgeText = when {
                task.completed -> stringResource(R.string.account_task_completed)
                task.targetCount > 0 -> "${task.currentCount}/${task.targetCount}"
                else -> stringResource(R.string.account_task_in_progress)
            }
            Box(
                modifier = Modifier
                    .clip(Capsule())
                    .background(
                        if (task.completed) colors.accent.copy(alpha = 0.14f)
                        else colors.content.copy(alpha = if (colors.isDark) 0.12f else 0.07f),
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = badgeText,
                    style = IosTypography.caption1,
                    fontWeight = FontWeight.Medium,
                    color = if (task.completed) colors.accent else colors.secondaryContent,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 账号二级页：QQ 音乐私信与音乐人消息（会话列表 ↔ 单会话消息记录 + Glasmio 原生气泡与液态玻璃输入栏）。
 */
@Composable
internal fun AccountPrivateMessagesSubPage(
    sessions: List<PrivateMessageSessionSummary>,
    activeMessages: List<PrivateMessageItem>,
    isLoading: Boolean,
    isSending: Boolean = false,
    onRefreshSessions: () -> Unit,
    onOpenSession: (PrivateMessageSessionSummary) -> Unit,
    onSendMessage: (PrivateMessageSessionSummary, String, (Boolean) -> Unit) -> Unit = { _, _, cb -> cb(false) },
    onMarkAllRead: () -> Unit,
    onBack: () -> Unit,
    bottomPadding: Dp = 0.dp,
    onChatOpenChange: (Boolean) -> Unit = {},
) {
    val colors = LocalGlassColors.current
    val horizontalPadding = maxOf(
        IanHomeRowHorizontalPadding,
        adaptiveHorizontalPaddingDp(rememberWindowWidthSizeClass()).dp,
    )
    var selectedSessionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedSessionFallback by remember { mutableStateOf<PrivateMessageSessionSummary?>(null) }
    val selectedSession = remember(selectedSessionKey, sessions, selectedSessionFallback) {
        val key = selectedSessionKey ?: return@remember null
        sessions.firstOrNull { "${it.sessionId}|${it.userId}" == key } ?: selectedSessionFallback
    }

    LaunchedEffect(Unit) {
        if (sessions.isEmpty()) onRefreshSessions()
    }

    // 进入聊天会话时通知宿主隐藏底部 Mini 播放器；离开页面时必须还原
    val chatOpen = selectedSession != null
    LaunchedEffect(chatOpen) { onChatOpenChange(chatOpen) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onChatOpenChange(false) }
    }

    // 系统返回键 / 侧滑返回手势在会话内优先回到「私信会话列表」，而不是直接跳出到账号首页
    BackHandler(enabled = selectedSession != null) {
        selectedSessionKey = null
        selectedSessionFallback = null
    }

    // 关键：IosPushAnimatedContent 的 targetState 必须绑定稳定的会话 key（String?），
    // 绝不能绑定会随发送消息更新 previewText/timestampSec 的 PrivateMessageSessionSummary 实例，
    // 否则每次发消息都会触发一次莫名其妙的退场切屏动画！
    IosPushAnimatedContent(
        targetState = selectedSessionKey,
        isForward = { initial, target -> initial == null && target != null },
        label = "PrivateMessageThreadTransition",
    ) { activeKey ->
        val active = remember(activeKey, sessions, selectedSessionFallback) {
            val key = activeKey ?: return@remember null
            sessions.firstOrNull { "${it.sessionId}|${it.userId}" == key } ?: selectedSessionFallback
        }
        if (active != null) {
            val threadListState = rememberLazyListState()
            val context = LocalContext.current
            // 独立兄弟层光学背板：严禁在页面内容子树内直接采样祖先 LocalBlurBackdrop（否则构成 RenderNode 环致 RenderThread 栈溢出）
            val threadBackdrop = rememberLayerBackdrop()
            val threadCanvas = if (colors.isDark) colors.groupedBackground else Color.White
            val threadBaseBackdrop = rememberCanvasBackdrop { drawRect(threadCanvas) }
            val composerBackdrop = rememberSharedGlassBackdrop(threadBaseBackdrop, threadBackdrop)
            var expandedMessageKey by remember(active.sessionId) { mutableStateOf<String?>(null) }
            var draftText by rememberSaveable(active.sessionId) { mutableStateOf("") }
            val copyLabel = stringResource(R.string.account_message_copy)
            val copiedToast = stringResource(R.string.account_message_copied_toast)
            val canSend = draftText.isNotBlank() && !isSending
            val closeThread: () -> Unit = {
                selectedSessionKey = null
                selectedSessionFallback = null
            }
            val submitMessage: () -> Unit = {
                val text = draftText.trim()
                if (text.isNotEmpty() && !isSending) {
                    onSendMessage(active, text) { ok ->
                        if (ok) draftText = ""
                    }
                }
            }

            // 加载、发送新消息或呼出键盘时自动平滑滚到最新一条（IME 仅在 snapshotFlow 观察，零组合期重组）
            val latestMessages by rememberUpdatedState(activeMessages)
            val imeInsets = WindowInsets.ime
            val localDensity = androidx.compose.ui.platform.LocalDensity.current
            LaunchedEffect(activeMessages.size, activeMessages.lastOrNull()?.id) {
                if (activeMessages.isNotEmpty()) {
                    val lastIdx = activeMessages.lastIndex
                    val lastVisible = threadListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                    val nearBottom = lastVisible < 0 || lastIdx - lastVisible <= 3
                    if (nearBottom) {
                        threadListState.animateScrollToItem(lastIdx)
                    }
                }
            }
            LaunchedEffect(imeInsets, localDensity) {
                var wasOpen = false
                snapshotFlow { imeInsets.getBottom(localDensity) > 0 }.collect { open ->
                    if (open && !wasOpen && latestMessages.isNotEmpty()) {
                        threadListState.animateScrollToItem(latestMessages.lastIndex)
                    }
                    wasOpen = open
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(threadCanvas),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                        .layerBackdrop(threadBackdrop, reuseContent = true)
                        .trackBackdropPosition(threadBackdrop),
                ) {
                    IanPinnedListPage(
                        title = active.nickname,
                        showsLargeTitle = false,
                        collapsedTitle = active.nickname,
                        listState = threadListState,
                        // GlasmioPinnedPage 内部自带 +24dp 底部留白，此处 48dp -> 72dp 恰好避开 60dp 底部输入栏
                        bottomPadding = 48.dp,
                        horizontalContentPadding = horizontalPadding,
                        onNavigateBack = closeThread,
                        navigateBackContentDescription = stringResource(R.string.action_back),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        backgroundColor = threadCanvas,
                        isRefreshing = isLoading,
                        onRefresh = { onOpenSession(active) },
                        modifier = Modifier.iosSwipeBack(enabled = true, onBack = closeThread),
                    ) {
                    if (isLoading && activeMessages.isEmpty()) {
                        item(key = "pm-thread-loading", contentType = "pm_thread_skeleton") {
                            val shimmerProgress = rememberShimmerProgress()
                            CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    SkeletonChatBubbles(
                                        modifier = Modifier
                                            .widthIn(max = TabletReadableMaxWidthDp.dp)
                                            .fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    } else if (activeMessages.isEmpty()) {
                        item(key = "pm-thread-empty") {
                            Text(
                                text = stringResource(R.string.account_messages_empty),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 24.dp),
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = activeMessages,
                            key = { idx, msg -> "pm_${msg.id}_$idx" },
                        ) { index, msg ->
                            val rowKey = "pm_${msg.id}_$index"
                            val isSystemNotice = msg.showType == 1 || msg.msgType == 18
                            val prevMsg = activeMessages.getOrNull(index - 1)
                            val nextMsg = activeMessages.getOrNull(index + 1)
                            val prevIsSystem = prevMsg != null && (prevMsg.showType == 1 || prevMsg.msgType == 18)
                            val nextIsSystem = nextMsg != null && (nextMsg.showType == 1 || nextMsg.msgType == 18)
                            // 同发送方连续消息仅最后一条保留 iOS 27 ChatKit 圆尾，中间紧凑排列（系统提示不参与气泡分组）
                            val showTail = !isSystemNotice && (nextMsg == null || nextIsSystem || nextMsg.isSelf != msg.isSelf)
                            val senderChanged = !isSystemNotice && prevMsg != null && !prevIsSystem && prevMsg.isSelf != msg.isSelf
                            val showTimeHeader = msg.timestampSec > 0L && (
                                prevMsg == null ||
                                    prevMsg.timestampSec <= 0L ||
                                    kotlin.math.abs(msg.timestampSec - prevMsg.timestampSec) >= 300L
                            )
                            val copyableText = remember(msg.title, msg.content) {
                                listOf(msg.title.trim(), msg.content.trim())
                                    .filter { it.isNotEmpty() }
                                    .joinToString("\n")
                            }
                            if (isSystemNotice) {
                                val noticeText = msg.content.ifBlank { msg.title }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (showTimeHeader && index > 0) 12.dp else 6.dp, bottom = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (showTimeHeader) {
                                        Text(
                                            text = formatPrivateMessageTime(msg.timestampSec),
                                            style = IosTypography.caption2,
                                            color = colors.tertiaryContent,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 2.dp),
                                        )
                                    }
                                    if (noticeText.isNotBlank()) {
                                        Text(
                                            text = noticeText,
                                            style = IosTypography.caption2,
                                            color = colors.tertiaryContent,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .clip(ContinuousRoundedRectangle(12.dp))
                                                .background(colors.content.copy(alpha = if (colors.isDark) 0.08f else 0.05f))
                                                .padding(horizontal = 12.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                                return@itemsIndexed
                            }
                            val shape = MessageBubbleDefaults.shape(outgoing = msg.isSelf, showTail = showTail)
                            val actions = remember(copyableText, copyLabel, copiedToast) {
                                listOf(
                                    GlasmioCascadingMenuItem(
                                        title = copyLabel,
                                        systemName = "doc.on.doc",
                                        onClick = {
                                            if (copyableText.isNotEmpty()) {
                                                runCatching {
                                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                                        as? android.content.ClipboardManager
                                                    cm?.setPrimaryClip(
                                                        android.content.ClipData.newPlainText("message", copyableText),
                                                    )
                                                    AppToastManager.show(copiedToast)
                                                }
                                            }
                                        },
                                    ),
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = if (showTimeHeader && index > 0) 12.dp else if (senderChanged) 6.dp else 0.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (showTimeHeader) {
                                    Text(
                                        text = formatPrivateMessageTime(msg.timestampSec),
                                        style = IosTypography.caption2,
                                        color = colors.tertiaryContent,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                    )
                                }
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .widthIn(max = TabletReadableMaxWidthDp.dp)
                                        .fillMaxWidth(),
                                    contentAlignment = if (msg.isSelf) Alignment.CenterEnd else Alignment.CenterStart,
                                ) {
                                    val bubbleMaxWidth = minOf(maxWidth * 0.80f, 520.dp)
                                    GlasmioMessageContextMenu(
                                        outgoing = msg.isSelf,
                                        expanded = expandedMessageKey == rowKey,
                                        onExpandedChange = { expanded ->
                                            if (expanded) expandedMessageKey = rowKey
                                            else if (expandedMessageKey == rowKey) expandedMessageKey = null
                                        },
                                        actions = actions,
                                        shape = shape,
                                        anchor = {
                                            GlasmioMessageBubble(
                                                outgoing = msg.isSelf,
                                                modifier = Modifier.widthIn(max = bubbleMaxWidth),
                                                showTail = showTail,
                                            ) {
                                                val bubbleTextColor = LocalGlassContentColor.current
                                                    ?: if (msg.isSelf) Color.White else colors.content
                                                if (msg.title.isNotBlank() && msg.title.trim() != msg.content.trim()) {
                                                    Text(
                                                        text = msg.title,
                                                        style = IosTypography.subheadline,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = bubbleTextColor,
                                                    )
                                                    if (msg.content.isNotBlank()) {
                                                        Spacer(Modifier.height(3.dp))
                                                    }
                                                }
                                                if (msg.content.isNotBlank()) {
                                                    Text(
                                                        text = msg.content,
                                                        style = IosTypography.body,
                                                        color = bubbleTextColor,
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                                }
                            }
                        }
                    }
                }
                }

                // 底部 iOS 26 液态玻璃私信输入栏（布局期同步扣除分栏侧边栏与键盘/手势条，宽屏居中对齐可读列宽）
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(LocalGlasmioSidebarInsets.current)
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                        .padding(horizontal = horizontalPadding, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = TabletReadableMaxWidthDp.dp)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                    GlassSurface(
                        backdrop = composerBackdrop,
                        shape = Capsule(),
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (draftText.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.account_message_input_placeholder),
                                    style = IosTypography.body,
                                    color = colors.tertiaryContent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = draftText,
                                onValueChange = { if (it.length <= 500) draftText = it },
                                textStyle = IosTypography.body.copy(color = colors.content),
                                cursorBrush = SolidColor(colors.accent),
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { submitMessage() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    GlassSurface(
                        onClick = if (canSend) submitMessage else null,
                        backdrop = composerBackdrop,
                        shape = CircleShape,
                        emphasis = if (canSend) GlassEmphasis.Prominent else GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        navigationSurfaceColor = if (canSend) colors.accent else null,
                        enabled = canSend || isSending,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (isSending) {
                                com.ianmusica.android.ui.components.IanProgressIndicator(
                                    color = if (canSend) Color.White else colors.secondaryContent,
                                    size = 18.dp,
                                )
                            } else {
                                SfIcon(
                                    systemName = "arrow.up",
                                    contentDescription = stringResource(R.string.account_message_send),
                                    tint = if (canSend) Color.White else colors.tertiaryContent,
                                    size = 17.dp,
                                    weight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            val hasUnread = remember(sessions) { sessions.any { it.unreadCount > 0 } }
            IanPinnedListPage(
                title = stringResource(R.string.account_messages_title),
                listState = listState,
                bottomPadding = bottomPadding,
                horizontalContentPadding = horizontalPadding,
                onNavigateBack = onBack,
                navigateBackContentDescription = stringResource(R.string.action_back),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                isRefreshing = isLoading,
                onRefresh = onRefreshSessions,
                modifier = Modifier.iosSwipeBack(enabled = true, onBack = onBack),
                actions = {
                    if (hasUnread) {
                        GlasmioButton(
                            onClick = onMarkAllRead,
                            size = GlasmioButtonSize.Small,
                        ) {
                            Text(
                                text = stringResource(R.string.account_messages_mark_all_read),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                },
            ) {
                if (isLoading && sessions.isEmpty()) {
                    item(key = "pm-sessions-loading", contentType = "pm_sessions_skeleton") {
                        val shimmerProgress = rememberShimmerProgress()
                        CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                            SkeletonGroupedListCard(
                                rowCount = 6,
                                leadingSize = 48.dp,
                                leadingCircle = true,
                            )
                        }
                    }
                } else if (sessions.isEmpty()) {
                    item(key = "pm-sessions-empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 64.dp, bottom = 32.dp, start = 36.dp, end = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SfIcon(
                                systemName = "envelope",
                                contentDescription = null,
                                tint = colors.tertiaryContent,
                                size = 44.dp,
                            )
                            Text(
                                text = stringResource(R.string.account_messages_empty),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    item(key = "pm-sessions-list") {
                        GlasmioGroupedList {
                            sessions.forEachIndexed { index, session ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (index > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            thickness = 0.5.dp,
                                            color = songListDividerColor(),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedSessionFallback = session
                                                selectedSessionKey = "${session.sessionId}|${session.userId}"
                                                onOpenSession(session)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(colors.content.copy(alpha = if (colors.isDark) 0.14f else 0.08f))
                                                .homeArtworkBorder(CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (session.avatarUrl.isNotBlank()) {
                                                IanAsyncImage(
                                                    model = session.avatarUrl,
                                                    contentDescription = session.nickname,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop,
                                                )
                                            } else {
                                                SfIcon("person.fill", null, tint = colors.secondaryContent, size = 18.dp)
                                            }
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = session.nickname,
                                                    style = IosTypography.body,
                                                    fontWeight = FontWeight.Medium,
                                                    color = colors.content,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (session.isMusician) {
                                                    SfIcon("music.mic", null, tint = colors.accent, size = 12.dp)
                                                }
                                            }
                                            if (session.previewText.isNotBlank()) {
                                                Text(
                                                    text = session.previewText,
                                                    style = IosTypography.caption1,
                                                    color = colors.secondaryContent,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            if (session.timestampSec > 0L) {
                                                Text(
                                                    text = formatPrivateMessageTime(session.timestampSec),
                                                    style = IosTypography.caption2,
                                                    color = colors.tertiaryContent,
                                                )
                                            }
                                            if (session.unreadCount > 0) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(Capsule())
                                                        .background(colors.accent)
                                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                                ) {
                                                    Text(
                                                        text = if (session.unreadCount > 99) "99+" else session.unreadCount.toString(),
                                                        style = IosTypography.caption2,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatPrivateMessageTime(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return ""
    val relative = com.ianmusica.android.utils.TimeUtils.formatRelativeTime(epochSeconds)
    val isChinese = java.util.Locale.getDefault().language == java.util.Locale.CHINESE.language
    return when (relative) {
        com.ianmusica.android.utils.TimeUtils.RelativeTime.JustNow ->
            stringResource(R.string.comments_time_just_now)
        is com.ianmusica.android.utils.TimeUtils.RelativeTime.Minutes ->
            stringResource(R.string.comments_time_minutes, relative.value)
        is com.ianmusica.android.utils.TimeUtils.RelativeTime.Hours ->
            stringResource(R.string.comments_time_hours, relative.value)
        is com.ianmusica.android.utils.TimeUtils.RelativeTime.Days ->
            stringResource(R.string.comments_time_days, relative.value)
        is com.ianmusica.android.utils.TimeUtils.RelativeTime.SameYearDate -> {
            val monthText = if (isChinese) relative.month.toString() else com.ianmusica.android.utils.TimeUtils.shortEnglishMonth(relative.month)
            stringResource(R.string.comments_time_same_year_date, monthText, relative.day)
        }
        is com.ianmusica.android.utils.TimeUtils.RelativeTime.FullDate -> {
            val monthText = if (isChinese) relative.month.toString() else com.ianmusica.android.utils.TimeUtils.shortEnglishMonth(relative.month)
            stringResource(R.string.comments_time_full_date, monthText, relative.day, relative.year)
        }
    }
}
