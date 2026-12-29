package com.ianmusica.android.ui.settings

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.CloudRelationPage
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.DislikeOverview
import com.ianmusica.android.domain.FriendListenRankSnapshot
import com.ianmusica.android.domain.ListenRankEntry
import com.ianmusica.android.domain.PrivateMessageItem
import com.ianmusica.android.domain.PrivateMessageSessionSummary
import com.ianmusica.android.domain.QQUserProfile
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.SoundPowerProfile
import com.ianmusica.android.domain.SoundPowerTaskItem
import com.ianmusica.android.domain.UserMusicGeneSummary
import com.ianmusica.android.ui.components.FullscreenMediaViewerDialog
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.IosPushAnimatedContent
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.SkeletonBox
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
import io.github.neoruaa.glasmio.core.swipeBackExcluded
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AccountSubPage {
    OVERVIEW,
    LISTEN_RANK,
    DISLIKES,
    SOCIAL,
    FRIEND_RANK,
    MESSAGES,
}

private val VipPillTextStyle = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.SemiBold,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

/**
 * Apple Music / iOS 26 编辑风账号主页：
 * - 极简居中 Apple ID 身份卡片（96dp 可点击放大头像 + 轻柔云端背景羽化 + 昵称/克制会员标 + 单行元数据 + 三列发丝线指标条）；
 * - 听歌画像双格 Bento（今日收听 | 音响力等级与绘制期弹簧进度条）+ 勋章展台 + 克制中性音乐基因卡；
 * - 常听排行 Top 5（单色克制排版 + 本周/本月切换 + 完整排行二级页）；
 * - 我的歌单横向大封面左对齐吸附画廊（彻底释放纵向呼吸感）；
 * - 独立「资料与偏好」分组 + 静默同步页脚 + 独立退出登录确认。
 */
@Composable
fun AccountProfilePage(
    userProfile: QQUserProfile?,
    isSyncing: Boolean,
    lastSyncTimeMs: Long,
    favoriteCount: Int,
    recentCount: Int = 0,
    createdPlaylistCount: Int,
    collectedPlaylistCount: Int,
    collectedAlbumCount: Int,
    followedArtistCount: Int,
    cloudPlaylists: List<CloudPlaylist> = emptyList(),
    weekListenRank: List<ListenRankEntry> = emptyList(),
    monthListenRank: List<ListenRankEntry> = emptyList(),
    isCredentialExpired: Boolean = false,
    soundPower: SoundPowerProfile? = null,
    musicGene: UserMusicGeneSummary? = null,
    isLoadingInsights: Boolean = false,
    dislikeOverview: DislikeOverview = DislikeOverview(),
    isLoadingDislikes: Boolean = false,
    followUsers: CloudRelationPage = CloudRelationPage(),
    fansUsers: CloudRelationPage = CloudRelationPage(),
    isLoadingSocial: Boolean = false,
    friendListenRank: FriendListenRankSnapshot = FriendListenRankSnapshot(),
    soundPowerTasks: List<SoundPowerTaskItem> = emptyList(),
    isLoadingFriendRank: Boolean = false,
    privateSessions: List<PrivateMessageSessionSummary> = emptyList(),
    activeSessionMessages: List<PrivateMessageItem> = emptyList(),
    isLoadingMessages: Boolean = false,
    isSendingMessage: Boolean = false,
    onCookieIntercepted: (String) -> Unit,
    onSyncNow: () -> Unit,
    onLogout: () -> Unit,
    onOpenLibrary: () -> Unit,
    onCheckCredential: () -> Unit = {},
    onRefreshInsights: () -> Unit = {},
    onRefreshDislikes: (DislikeCategory) -> Unit = {},
    onRemoveDislikeItem: (DislikeCategory, Long) -> Unit = { _, _ -> },
    onClearAllDislikedSongs: () -> Unit = {},
    onRefreshSocial: () -> Unit = {},
    onRefreshFriendRank: () -> Unit = {},
    onToggleLikeFriendRank: (String) -> Unit = {},
    onRefreshMessages: () -> Unit = {},
    onOpenMessageSession: (PrivateMessageSessionSummary) -> Unit = {},
    onSendMessage: (PrivateMessageSessionSummary, String, (Boolean) -> Unit) -> Unit = { _, _, cb -> cb(false) },
    onMarkAllMessagesRead: () -> Unit = {},
    onPlaySongs: (List<Song>, Int) -> Unit = { _, _ -> },
    onOpenOnlinePlaylist: (String, String, String) -> Unit = { _, _, _ -> },
    onNavigateToSettings: () -> Unit = {},
    onChatOpenChange: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    var showLoginScreen by rememberSaveable { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var showAvatarPreview by remember { mutableStateOf(false) }
    var activeSubPageOrdinal by rememberSaveable { mutableIntStateOf(AccountSubPage.OVERVIEW.ordinal) }
    val activeSubPage = AccountSubPage.entries.getOrElse(activeSubPageOrdinal) { AccountSubPage.OVERVIEW }
    var rankPeriod by rememberSaveable { mutableIntStateOf(0) } // 0 = 本周, 1 = 本月

    LaunchedEffect(userProfile?.uin, userProfile?.encryptUin) {
        if (userProfile != null) {
            onCheckCredential()
            onRefreshInsights()
        }
    }

    if (showLoginScreen) {
        QQLoginScreen(
            onCookieIntercepted = { cookie ->
                onCookieIntercepted(cookie)
                showLoginScreen = false
            },
            onClose = { showLoginScreen = false },
        )
        return
    }

    BackHandler(enabled = activeSubPage != AccountSubPage.OVERVIEW) {
        activeSubPageOrdinal = AccountSubPage.OVERVIEW.ordinal
    }

    val syncTimeFormatted = remember(lastSyncTimeMs) {
        if (lastSyncTimeMs <= 0L) null
        else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(lastSyncTimeMs))
    }
    val totalPlaylistCount = createdPlaylistCount + collectedPlaylistCount
    val activeRankEntries = if (rankPeriod == 0) {
        weekListenRank.ifEmpty { monthListenRank }
    } else {
        monthListenRank.ifEmpty { weekListenRank }
    }
    val handleSyncAndRefresh = {
        onSyncNow()
        onRefreshInsights()
    }

    IosPushAnimatedContent(
        targetState = activeSubPage,
        isForward = { initial, target ->
            initial == AccountSubPage.OVERVIEW && target != AccountSubPage.OVERVIEW
        },
        label = "AccountSubPageTransition",
        modifier = modifier,
    ) { subPage ->
        when (subPage) {
            AccountSubPage.LISTEN_RANK -> {
                ListeningRankSubPage(
                    period = rankPeriod,
                    onPeriodChange = { rankPeriod = it },
                    weekRank = weekListenRank,
                    monthRank = monthListenRank,
                    isSyncing = isSyncing,
                    onRefresh = onSyncNow,
                    onPlaySongs = onPlaySongs,
                    onBack = { activeSubPageOrdinal = AccountSubPage.OVERVIEW.ordinal },
                    bottomPadding = bottomPadding,
                )
            }

            AccountSubPage.DISLIKES -> {
                DislikeManagementSubPage(
                    overview = dislikeOverview,
                    isLoading = isLoadingDislikes,
                    onRefresh = onRefreshDislikes,
                    onRemoveItem = onRemoveDislikeItem,
                    onClearAllSongs = onClearAllDislikedSongs,
                    onBack = { activeSubPageOrdinal = AccountSubPage.OVERVIEW.ordinal },
                    bottomPadding = bottomPadding,
                )
            }

            AccountSubPage.SOCIAL -> {
                AccountSocialSubPage(
                    followUsers = followUsers,
                    fansUsers = fansUsers,
                    isLoading = isLoadingSocial,
                    onRefresh = onRefreshSocial,
                    onBack = { activeSubPageOrdinal = AccountSubPage.OVERVIEW.ordinal },
                    bottomPadding = bottomPadding,
                )
            }

            AccountSubPage.FRIEND_RANK -> {
                AccountFriendRankSubPage(
                    snapshot = friendListenRank,
                    tasks = soundPowerTasks,
                    isLoading = isLoadingFriendRank,
                    onRefresh = onRefreshFriendRank,
                    onToggleLike = onToggleLikeFriendRank,
                    onBack = { activeSubPageOrdinal = AccountSubPage.OVERVIEW.ordinal },
                    bottomPadding = bottomPadding,
                )
            }

            AccountSubPage.MESSAGES -> {
                AccountPrivateMessagesSubPage(
                    sessions = privateSessions,
                    activeMessages = activeSessionMessages,
                    isLoading = isLoadingMessages,
                    isSending = isSendingMessage,
                    onRefreshSessions = onRefreshMessages,
                    onOpenSession = onOpenMessageSession,
                    onSendMessage = onSendMessage,
                    onMarkAllRead = onMarkAllMessagesRead,
                    onBack = { activeSubPageOrdinal = AccountSubPage.OVERVIEW.ordinal },
                    bottomPadding = bottomPadding,
                    onChatOpenChange = onChatOpenChange,
                )
            }

            AccountSubPage.OVERVIEW -> {
                val listState = rememberLazyListState()
                val horizontalPadding = maxOf(
                    IanHomeRowHorizontalPadding,
                    adaptiveHorizontalPaddingDp(rememberWindowWidthSizeClass()).dp,
                )
                val rankCount = maxOf(weekListenRank.size, monthListenRank.size)

                IanPinnedListPage(
                    title = stringResource(R.string.account_profile_title),
                    listState = listState,
                    bottomPadding = bottomPadding,
                    horizontalContentPadding = 0.dp,
                    largeTitleHorizontalPadding = horizontalPadding,
                    onNavigateBack = onBack,
                    navigateBackContentDescription = stringResource(R.string.action_back),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    isRefreshing = isSyncing,
                    onRefresh = if (userProfile != null) handleSyncAndRefresh else null,
                    modifier = Modifier.iosSwipeBack(enabled = true, onBack = onBack),
                    actions = {
                        if (userProfile != null) {
                            GlasmioIconButton(
                                onClick = handleSyncAndRefresh,
                                enabled = !isSyncing,
                                nativeNavigationFlex = true,
                            ) {
                                if (isSyncing) {
                                    IanProgressIndicator(color = colors.content, size = 16.dp)
                                } else {
                                    SfIcon(
                                        systemName = "arrow.clockwise",
                                        contentDescription = stringResource(R.string.account_sync_now),
                                        tint = colors.content,
                                        size = 18.dp,
                                    )
                                }
                            }
                        }
                        GlasmioIconButton(
                            onClick = onNavigateToSettings,
                            nativeNavigationFlex = true,
                        ) {
                            SfIcon(
                                systemName = "gearshape",
                                contentDescription = stringResource(R.string.account_open_settings),
                                tint = colors.content,
                                size = 18.dp,
                            )
                        }
                    },
                ) {
                    // ── 0. 凭证失效内联提示（仅在失效时出现）──
                    if (userProfile != null && isCredentialExpired) {
                        item(key = "account-credential-expired") {
                            AccountReadableBlock(horizontalPadding) {
                                AccountCredentialExpiredCard(
                                    onRelogin = { showLoginScreen = true },
                                )
                            }
                        }
                    }

                    // ── 1. 纯净 Apple ID 身份名片（仅承载身份 + 核心三列数字，告别臃肿大杂烩）──
                    item(key = "account-hero") {
                        AccountReadableBlock(horizontalPadding) {
                            AccountEditorialHeroCard(
                                userProfile = userProfile,
                                isSyncing = isSyncing,
                                favoriteCount = favoriteCount,
                                recentCount = recentCount,
                                totalPlaylistCount = totalPlaylistCount,
                                onAvatarClick = {
                                    if (!userProfile?.avatarUrl.isNullOrBlank()) {
                                        showAvatarPreview = true
                                    }
                                },
                                onOpenLogin = { showLoginScreen = true },
                                onOpenLibrary = onOpenLibrary,
                            )
                        }
                    }

                    // ── 2. 听歌画像双格 Bento + 听歌勋章展台 ──
                    if (userProfile != null && soundPower != null) {
                        item(key = "account-sound-power") {
                            AccountReadableBlock(horizontalPadding) {
                                AccountSoundPowerCard(
                                    soundPower = soundPower,
                                    totalListenedSongs = userProfile.totalListenedSongs,
                                )
                            }
                        }
                    }

                    // ── 2b. 个人音乐基因与听歌报告摘要 ──
                    if (
                        userProfile != null &&
                        musicGene != null &&
                        (musicGene.tags.isNotEmpty() || musicGene.reportHighlights.isNotEmpty())
                    ) {
                        item(key = "account-music-gene") {
                            AccountReadableBlock(horizontalPadding) {
                                AccountMusicGeneCard(musicGene = musicGene)
                            }
                        }
                    }

                    // ── 2c. 洞察首次加载 1:1 Bento + 基因骨架 ──
                    if (userProfile != null && soundPower == null && musicGene == null && isLoadingInsights) {
                        item(key = "account-insights-loading", contentType = "insights_skeleton") {
                            val shimmerProgress = rememberShimmerProgress()
                            val bentoShape = remember { ContinuousRoundedRectangle(18.dp) }
                            AccountReadableBlock(horizontalPadding) {
                                CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            SkeletonBox(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(104.dp),
                                                shape = bentoShape,
                                            )
                                            SkeletonBox(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(104.dp),
                                                shape = bentoShape,
                                            )
                                        }
                                        SkeletonBox(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(84.dp),
                                            shape = bentoShape,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ── 3. 常听排行精选 Top 5（单色克制编辑风）──
                    if (userProfile != null && (weekListenRank.isNotEmpty() || monthListenRank.isNotEmpty())) {
                        item(key = "account-rank-section") {
                            AccountReadableBlock(horizontalPadding) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                AccountSectionHeader(
                                    title = stringResource(R.string.account_listen_rank_title),
                                    actionLabel = stringResource(R.string.account_listen_rank_see_all),
                                    onActionClick = { activeSubPageOrdinal = AccountSubPage.LISTEN_RANK.ordinal },
                                )
                                GlasmioSegmentedControl(
                                    items = listOf(
                                        0 to stringResource(R.string.account_listen_rank_week),
                                        1 to stringResource(R.string.account_listen_rank_month),
                                    ),
                                    selected = rankPeriod,
                                    onSelected = { rankPeriod = it },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                val preview = activeRankEntries.take(5)
                                val rankSongs = remember(activeRankEntries) { activeRankEntries.map { it.song } }
                                GlasmioGroupedList {
                                    preview.forEachIndexed { index, entry ->
                                        ListenRankRow(
                                            rank = index + 1,
                                            entry = entry,
                                            showTopSeparator = index > 0,
                                            onClick = { onPlaySongs(rankSongs, index) },
                                        )
                                    }
                                }
                                }
                            }
                        }
                    }

                    // ── 4. 我的歌单：Apple Music 横向大封面左对齐吸附画廊 ──
                    if (cloudPlaylists.isNotEmpty()) {
                        item(key = "account-playlists-carousel") {
                            val previewPlaylists = remember(cloudPlaylists) { cloudPlaylists.take(20) }
                            val carouselState = rememberLazyListState()
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(Modifier.padding(horizontal = horizontalPadding)) {
                                    AccountSectionHeader(
                                        title = stringResource(R.string.account_playlists_section_title),
                                        actionLabel = stringResource(R.string.account_playlists_count_more, cloudPlaylists.size),
                                        onActionClick = onOpenLibrary,
                                    )
                                }
                                LazyRow(
                                    state = carouselState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .glasmioHorizontalEdgeToEdge()
                                        .swipeBackExcluded(),
                                    flingBehavior = rememberSnapFlingBehavior(carouselState, SnapPosition.Start),
                                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    items(previewPlaylists, key = { "${it.dissId}_${it.dirId}" }) { playlist ->
                                        AccountPlaylistGalleryCard(
                                            playlist = playlist,
                                            onClick = {
                                                onOpenOnlinePlaylist(playlist.dissId, playlist.title, playlist.coverUrl)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ── 5. 资料与偏好（拆离 Hero 的清爽独立分组 + 静默元数据页脚）──
                    item(key = "account-library-and-prefs") {
                        AccountReadableBlock(horizontalPadding) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                            Text(
                                text = stringResource(R.string.account_section_collection_prefs),
                                style = IosTypography.title2,
                                fontWeight = FontWeight.Bold,
                                color = colors.content,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                            GlasmioGroupedList {
                                GlasmioListRow(
                                    title = stringResource(R.string.lib_category_albums),
                                    systemName = "square.stack",
                                    showTopSeparator = false,
                                    onClick = onOpenLibrary,
                                    trailing = {
                                        Text(
                                            text = collectedAlbumCount.toString(),
                                            style = IosTypography.subheadline,
                                            color = colors.secondaryContent,
                                        )
                                    },
                                )
                                GlasmioListRow(
                                    title = stringResource(R.string.lib_category_artists),
                                    systemName = "music.mic",
                                    onClick = onOpenLibrary,
                                    trailing = {
                                        Text(
                                            text = followedArtistCount.toString(),
                                            style = IosTypography.subheadline,
                                            color = colors.secondaryContent,
                                        )
                                    },
                                )
                                if (userProfile != null) {
                                    GlasmioListRow(
                                        title = stringResource(R.string.account_listen_rank_title),
                                        systemName = "chart.bar.xaxis",
                                        onClick = { activeSubPageOrdinal = AccountSubPage.LISTEN_RANK.ordinal },
                                        trailing = {
                                            Text(
                                                text = if (rankCount > 0) stringResource(R.string.lib_song_count, rankCount)
                                                else stringResource(R.string.account_listen_rank_week),
                                                style = IosTypography.subheadline,
                                                color = colors.secondaryContent,
                                            )
                                        },
                                    )
                                    GlasmioListRow(
                                        title = stringResource(R.string.account_friend_rank_title),
                                        systemName = "trophy",
                                        onClick = { activeSubPageOrdinal = AccountSubPage.FRIEND_RANK.ordinal },
                                        trailing = if (friendListenRank.myRankNo > 0) {
                                            {
                                                Text(
                                                    text = "#${friendListenRank.myRankNo}",
                                                    style = IosTypography.subheadline,
                                                    color = colors.secondaryContent,
                                                )
                                            }
                                        } else null,
                                    )
                                    GlasmioListRow(
                                        title = stringResource(R.string.account_social_title),
                                        systemName = "person.2",
                                        onClick = { activeSubPageOrdinal = AccountSubPage.SOCIAL.ordinal },
                                        trailing = if (userProfile.followCount > 0 || userProfile.fansCount > 0) {
                                            {
                                                Text(
                                                    text = "${userProfile.followCount} / ${userProfile.fansCount}",
                                                    style = IosTypography.subheadline,
                                                    color = colors.secondaryContent,
                                                )
                                            }
                                        } else null,
                                    )
                                    val unreadMsgCount = remember(privateSessions) {
                                        privateSessions.sumOf { it.unreadCount }
                                    }
                                    GlasmioListRow(
                                        title = stringResource(R.string.account_messages_title),
                                        systemName = "envelope",
                                        onClick = { activeSubPageOrdinal = AccountSubPage.MESSAGES.ordinal },
                                        trailing = if (unreadMsgCount > 0) {
                                            {
                                                Text(
                                                    text = unreadMsgCount.toString(),
                                                    style = IosTypography.subheadline,
                                                    color = colors.accent,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        } else null,
                                    )
                                    GlasmioListRow(
                                        title = stringResource(R.string.account_dislike_entry_title),
                                        systemName = "hand.thumbsdown",
                                        onClick = { activeSubPageOrdinal = AccountSubPage.DISLIKES.ordinal },
                                        trailing = if (dislikeOverview.totalCount > 0) {
                                            {
                                                Text(
                                                    text = dislikeOverview.totalCount.toString(),
                                                    style = IosTypography.subheadline,
                                                    color = colors.secondaryContent,
                                                )
                                            }
                                        } else null,
                                    )
                                    GlasmioListRow(
                                        title = stringResource(R.string.account_switch),
                                        systemName = "arrow.triangle.2.circlepath",
                                        onClick = { showLoginScreen = true },
                                    )
                                }
                            }

                            val footerText = buildAccountFooterText(
                                userProfile = userProfile,
                                syncTimeFormatted = syncTimeFormatted,
                            )
                            GlasmioGroupedTableFooter(footerText)
                            }
                        }
                    }

                    // ── 6. 退出登录 ──
                    if (userProfile != null) {
                        item(key = "account-logout") {
                            AccountReadableBlock(horizontalPadding) {
                                GlasmioGroupedList {
                                    GlasmioListRow(
                                        title = stringResource(R.string.account_logout),
                                        systemName = "rectangle.portrait.and.arrow.right",
                                        titleColor = colors.destructive,
                                        showTopSeparator = false,
                                        showDisclosure = false,
                                        onClick = { showLogoutConfirm = true },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAvatarPreview && !userProfile?.avatarUrl.isNullOrBlank()) {
        FullscreenMediaViewerDialog(
            imageUrl = userProfile!!.avatarUrl,
            title = userProfile.nickname.ifBlank { stringResource(R.string.account_profile_title) },
            onDismiss = { showAvatarPreview = false },
        )
    }

    if (showLogoutConfirm) {
        GlasmioAlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = stringResource(R.string.account_logout_confirm_title),
            message = stringResource(R.string.account_logout_confirm_msg),
            visible = true,
            buttons = listOf(
                GlasmioAlertButtonSpec(
                    label = stringResource(R.string.action_cancel),
                    onClick = { showLogoutConfirm = false },
                    role = GlasmioAlertButtonRole.Cancel,
                ),
                GlasmioAlertButtonSpec(
                    label = stringResource(R.string.account_logout),
                    onClick = {
                        showLogoutConfirm = false
                        onLogout()
                    },
                    role = GlasmioAlertButtonRole.Destructive,
                ),
            ),
        )
    }
}

@Composable
private fun AccountReadableBlock(
    horizontalPadding: Dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = TabletReadableMaxWidthDp.dp)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
}

@Composable
private fun buildAccountFooterText(
    userProfile: QQUserProfile?,
    syncTimeFormatted: String?,
): String {
    if (userProfile == null) return stringResource(R.string.account_sync_footer_hint)
    val parts = buildList {
        if (syncTimeFormatted != null) {
            add(stringResource(R.string.account_last_sync_at, syncTimeFormatted))
        }
        if (userProfile.maxCloudPlaylists > 0 && userProfile.maxCloudSongs > 0) {
            add(
                stringResource(
                    R.string.account_cloud_quota_footer,
                    userProfile.maxCloudPlaylists,
                    userProfile.maxCloudSongs,
                ),
            )
        }
    }
    return if (parts.isEmpty()) stringResource(R.string.account_sync_footer_hint)
    else parts.joinToString(" · ")
}

@Composable
private fun AccountSectionHeader(
    title: String,
    actionLabel: String,
    onActionClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Row(
            modifier = Modifier
                .clip(Capsule())
                .clickable(role = Role.Button, onClick = onActionClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = actionLabel,
                style = IosTypography.subheadline,
                fontWeight = FontWeight.Medium,
                color = colors.accent,
                maxLines = 1,
                softWrap = false,
            )
            SfIcon(
                systemName = "chevron.right",
                contentDescription = null,
                tint = colors.accent.copy(alpha = 0.80f),
                size = 11.dp,
                weight = FontWeight.SemiBold,
            )
        }
    }
}

/** Apple Music 风格横向歌单画廊卡片（120fps 绘制期弹性缩放 + 14dp 连续曲率描边封面）。 */
@Composable
private fun AccountPlaylistGalleryCard(
    playlist: CloudPlaylist,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(14.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.962f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "AccountPlaylistCardScale",
    )
    val subtitle = buildString {
        if (playlist.songCount > 0) {
            append(stringResource(R.string.lib_song_count, playlist.songCount))
        }
        val origin = if (playlist.isOwned) {
            stringResource(R.string.lib_playlists_created)
        } else {
            playlist.creatorName.ifBlank { stringResource(R.string.lib_playlists_collected) }
        }
        if (origin.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append(origin)
        }
    }

    Column(
        modifier = Modifier
            .width(138.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(138.dp)
                .clip(coverShape)
                .background(colors.content.copy(alpha = if (colors.isDark) 0.08f else 0.05f))
                .homeArtworkBorder(coverShape),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "music.note.list",
                contentDescription = null,
                tint = colors.tertiaryContent,
                size = 30.dp,
            )
            if (playlist.coverUrl.isNotBlank()) {
                IanAsyncImage(
                    model = playlist.coverUrl,
                    contentDescription = playlist.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = playlist.title,
                style = IosTypography.subheadline,
                fontWeight = FontWeight.SemiBold,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 完整听歌排行二级页（本周 / 本月切换 + 全部榜单曲目 + 播放全部）。 */
@Composable
private fun ListeningRankSubPage(
    period: Int,
    onPeriodChange: (Int) -> Unit,
    weekRank: List<ListenRankEntry>,
    monthRank: List<ListenRankEntry>,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onBack: () -> Unit,
    bottomPadding: Dp,
) {
    val colors = LocalGlassColors.current
    val listState = rememberLazyListState()
    val entries = if (period == 0) weekRank else monthRank
    val songs = remember(entries) { entries.map { it.song } }

    IanPinnedListPage(
        title = stringResource(R.string.account_listen_rank_title),
        listState = listState,
        bottomPadding = bottomPadding,
        horizontalContentPadding = IanHomeRowHorizontalPadding,
        onNavigateBack = onBack,
        navigateBackContentDescription = stringResource(R.string.action_back),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        isRefreshing = isSyncing,
        onRefresh = onRefresh,
        modifier = Modifier.iosSwipeBack(enabled = true, onBack = onBack),
        actions = {
            if (songs.isNotEmpty()) {
                GlasmioButton(
                    onClick = { onPlaySongs(songs, 0) },
                    emphasis = GlassEmphasis.Prominent,
                    size = GlasmioButtonSize.Small,
                ) {
                    SfIcon("play.fill", null, size = 11.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.browse_play_all),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        },
    ) {
        item(key = "rank-period-seg") {
            GlasmioSegmentedControl(
                items = listOf(
                    0 to stringResource(R.string.account_listen_rank_week),
                    1 to stringResource(R.string.account_listen_rank_month),
                ),
                selected = period,
                onSelected = onPeriodChange,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (isSyncing && entries.isEmpty()) {
            item(key = "rank-loading", contentType = "rank_skeleton") {
                val shimmerProgress = rememberShimmerProgress()
                CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                    SkeletonGroupedListCard(
                        rowCount = 6,
                        leadingSize = 44.dp,
                        leadingCircle = false,
                        leadingCornerRadius = 8.dp,
                        showRankSlot = true,
                    )
                }
            }
        } else if (entries.isEmpty()) {
            item(key = "rank-empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 64.dp, bottom = 32.dp, start = 36.dp, end = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SfIcon(
                        systemName = "chart.bar.xaxis",
                        contentDescription = null,
                        tint = colors.tertiaryContent,
                        size = 44.dp,
                    )
                    Text(
                        text = stringResource(R.string.account_listen_rank_empty),
                        style = IosTypography.subheadline,
                        color = colors.secondaryContent,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            item(key = "rank-grouped-list") {
                GlasmioGroupedList {
                    entries.forEachIndexed { idx, entry ->
                        ListenRankRow(
                            rank = idx + 1,
                            entry = entry,
                            showTopSeparator = idx > 0,
                            onClick = { onPlaySongs(songs, idx) },
                        )
                    }
                }
            }
        }
    }
}

/** 克制高雅的常听排行行（告别每行重复亮色胶囊与廉价土金色序号）。 */
@Composable
private fun ListenRankRow(
    rank: Int,
    entry: ListenRankEntry,
    showTopSeparator: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(10.dp) }
    val rankColor = when {
        rank == 1 -> colors.accent
        rank <= 3 -> colors.content
        else -> colors.tertiaryContent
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
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = rank.toString(),
                style = IosTypography.subheadline,
                fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium,
                color = rankColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp),
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(coverShape)
                    .background(colors.content.copy(alpha = if (colors.isDark) 0.08f else 0.05f))
                    .homeArtworkBorder(coverShape),
                contentAlignment = Alignment.Center,
            ) {
                if (entry.song.albumUrl.isNotBlank()) {
                    AsyncImage(
                        model = entry.song.albumUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    SfIcon("music.note", null, tint = colors.tertiaryContent, size = 18.dp)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.song.title,
                    style = IosTypography.body,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.song.artist,
                    style = IosTypography.footnote,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.listenCount > 0) {
                Text(
                    text = stringResource(R.string.account_listen_count_times, entry.listenCount),
                    style = IosTypography.footnote,
                    fontWeight = FontWeight.Medium,
                    color = colors.tertiaryContent,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 纯净 Apple ID 风格身份主卡：
 * 只呈现用户身份（头像 + 昵称/会员标 + 单行元数据 + 签名）与 3 列核心数据条，
 * 零原始 QQ ID、零重复按钮、零廉价堆叠。
 */
@Composable
private fun AccountEditorialHeroCard(
    userProfile: QQUserProfile?,
    isSyncing: Boolean,
    favoriteCount: Int,
    recentCount: Int,
    totalPlaylistCount: Int,
    onAvatarClick: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val haloColor = colors.accent
    val backgroundCoverUrl = userProfile?.backgroundImageUrl?.takeIf { it.isNotBlank() }

    GlasmioGroupedList {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // 柔和顶部氛围光带，底部 100% 无缝融入卡片底色
                if (backgroundCoverUrl != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(152.dp),
                    ) {
                        IanAsyncImage(
                            model = backgroundCoverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = if (colors.isDark) 0.22f else 0.14f
                                },
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Transparent,
                                            0.50f to colors.elevatedBackground.copy(alpha = 0.55f),
                                            1.0f to colors.elevatedBackground,
                                        ),
                                    ),
                                ),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        haloColor.copy(alpha = if (colors.isDark) 0.11f else 0.06f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 28.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 96dp 精致居中头像（点击可全屏预览）
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(colors.content.copy(alpha = if (colors.isDark) 0.08f else 0.05f))
                            .homeArtworkBorder(CircleShape)
                            .clickable(
                                enabled = !userProfile?.avatarUrl.isNullOrBlank(),
                                role = Role.Image,
                                onClick = onAvatarClick,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val avatarUrl = userProfile?.avatarUrl
                        if (!avatarUrl.isNullOrBlank()) {
                            IanAsyncImage(
                                model = avatarUrl,
                                contentDescription = userProfile.nickname,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            SfIcon(
                                systemName = "person.crop.circle.fill",
                                contentDescription = null,
                                tint = colors.tertiaryContent,
                                size = 50.dp,
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    if (userProfile != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = userProfile.nickname.ifBlank { stringResource(R.string.account_profile_title) },
                                style = IosTypography.title2,
                                fontWeight = FontWeight.Bold,
                                color = colors.content,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            AccountVipBadge(userProfile)
                        }

                        // 精简优雅的单一身份副行（等级 / 累计听歌 / 关注粉丝）
                        val metaLine = buildAccountMetaSummary(userProfile)
                        if (metaLine.isNotEmpty()) {
                            Text(
                                text = metaLine,
                                style = IosTypography.footnote,
                                color = colors.secondaryContent,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (userProfile.signature.isNotBlank()) {
                            Text(
                                text = userProfile.signature,
                                style = IosTypography.footnote,
                                color = colors.tertiaryContent,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }

                        if (userProfile.vipExpireDate.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.account_vip_expire_date, userProfile.vipExpireDate),
                                style = IosTypography.caption1,
                                color = colors.tertiaryContent,
                                maxLines = 1,
                            )
                        } else if (isSyncing) {
                            Text(
                                text = stringResource(R.string.account_syncing),
                                style = IosTypography.caption1,
                                color = colors.accent,
                                maxLines = 1,
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.account_not_logged_in),
                            style = IosTypography.title2,
                            fontWeight = FontWeight.Bold,
                            color = colors.content,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.account_login_benefit_desc),
                            style = IosTypography.footnote,
                            color = colors.secondaryContent,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        GlasmioButton(
                            onClick = onOpenLogin,
                            emphasis = GlassEmphasis.Prominent,
                            size = GlasmioButtonSize.Medium,
                            modifier = Modifier.fillMaxWidth(0.76f),
                        ) {
                            Text(
                                text = stringResource(R.string.account_login_primary_cta),
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )

            // 三列发丝线数据条（我喜欢 · 最近播放 · 歌单）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountMetricTile(
                    value = favoriteCount,
                    label = stringResource(R.string.account_metric_favorites),
                    onClick = onOpenLibrary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .width(0.5.dp)
                        .height(26.dp)
                        .background(songListDividerColor()),
                )
                AccountMetricTile(
                    value = recentCount,
                    label = stringResource(R.string.account_metric_recent),
                    onClick = onOpenLibrary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .width(0.5.dp)
                        .height(26.dp)
                        .background(songListDividerColor()),
                )
                AccountMetricTile(
                    value = totalPlaylistCount,
                    label = stringResource(R.string.account_metric_playlists),
                    onClick = onOpenLibrary,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun buildAccountMetaSummary(profile: QQUserProfile): String {
    val parts = buildList {
        if (profile.accountLevel > 0) add("Lv.${profile.accountLevel}")
        if (profile.totalListenedSongs > 0) {
            add(
                stringResource(
                    R.string.account_total_listened_songs,
                    NumberFormat.getIntegerInstance().format(profile.totalListenedSongs),
                ),
            )
        }
        if (profile.followCount > 0 || profile.fansCount > 0) {
            add(
                stringResource(
                    R.string.account_social_summary,
                    profile.followCount,
                    profile.fansCount,
                ),
            )
        }
    }
    return parts.joinToString(" · ")
}

/** 克制无边框微光会员标（高质感极简，摒弃俗气亮边与粗糙渐变）。 */
@Composable
private fun AccountVipBadge(profile: QQUserProfile) {
    if (profile.vipLabel.isBlank()) return
    val colors = LocalGlassColors.current
    val tint = if (profile.isVip) colors.accent else colors.secondaryContent
    Row(
        modifier = Modifier
            .clip(Capsule())
            .background(tint.copy(alpha = if (colors.isDark) 0.18f else 0.11f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (profile.isVip) {
            SfIcon(
                systemName = "crown.fill",
                contentDescription = null,
                tint = tint,
                size = 10.dp,
            )
        }
        Text(
            text = profile.vipLabel,
            style = VipPillTextStyle,
            color = tint,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun AccountMetricTile(
    value: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "MetricTileScale",
    )
    val pressAlphaState = animateFloatAsState(
        targetValue = if (pressed) 0.06f else 0f,
        animationSpec = androidx.compose.animation.core.tween(140),
        label = "MetricTileBgAlpha",
    )
    val shape = remember { ContinuousRoundedRectangle(14.dp) }
    val formattedValue = remember(value) {
        NumberFormat.getIntegerInstance().format(value)
    }

    Column(
        modifier = modifier
            .heightIn(min = 66.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .drawBehind {
                val a = pressAlphaState.value
                if (a > 0.001f) drawRect(colors.content.copy(alpha = a))
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = formattedValue,
            style = IosTypography.title3,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = IosTypography.caption1,
            color = colors.secondaryContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
