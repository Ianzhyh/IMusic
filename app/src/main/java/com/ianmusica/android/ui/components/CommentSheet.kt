package com.ianmusica.android.ui.components

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ianmusica.android.R
import com.ianmusica.android.domain.Comment
import com.ianmusica.android.domain.CommentBizType
import com.ianmusica.android.domain.CommentSortType
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.ui.main.CommentReplyTarget
import com.ianmusica.android.ui.main.CommentUiState
import com.ianmusica.android.ui.main.CommentViewModel
import com.ianmusica.android.utils.TimeUtils
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.drawBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur
import io.github.neoruaa.glasmio.glass.render.effects.lens
import io.github.neoruaa.glasmio.glass.render.effects.vibrancy
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.LocalGlasmioRealtimeSheetGlass
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** QQ 音乐行内表情标记，例如 `[em]e400822[/em]`。 */
private val QqInlineEmojiRegex = Regex("""\[em](e\d+)\[/em]""")

/** 精彩时刻评论点击时间胶囊跳转播放进度的局部回调。 */
private val LocalSeekToMomentAction = staticCompositionLocalOf<((Long) -> Unit)?> { null }

/**
 * 歌曲评论统一入口（手机与平板双形态自适应）：
 * - **手机（width < 600dp）**：[IanBottomSheet]（锁高避让状态栏 + 精确窗口几何 IME 抬升 + 紧凑横屏关闭按钮）；
 * - **平板非播放页入口（width >= 600dp）**：居中 `580.dp` 液态玻璃浮层（原生 `drawBackdrop` + `SpringPresets.liquidSheet`
 *   + `.imePadding()` 零错位贴合键盘 + 顶栏关闭按钮）；
 * - 平板全屏播放页内嵌右侧分栏请直接使用 [TabletPlayerCommentsPanel]。
 */
@Composable
fun CommentSheet(
    songmid: String,
    songTitle: String,
    viewModel: CommentViewModel,
    onDismiss: () -> Unit,
    bizType: CommentBizType = CommentBizType.SONG,
    currentUserNickname: String = "",
    currentUserAvatarUrl: String = "",
    onLoginClick: (() -> Unit)? = null,
    onSeekToMoment: ((Long) -> Unit)? = null,
) {
    val configuration = LocalConfiguration.current
    val widthSizeClass = rememberWindowWidthSizeClass()
    val useTabletModal = shouldUseTabletLayout(widthSizeClass) && !rememberIsCompactLandscape()
    val allowMoments = bizType == CommentBizType.SONG

    LaunchedEffect(songmid, bizType) { viewModel.load(songmid, bizType = bizType) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sortType by viewModel.sortType.collectAsStateWithLifecycle()
    val listState = key(songmid, sortType) { rememberLazyListState() }
    var draftComment by rememberSaveable(songmid) { mutableStateOf("") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var replyTarget by remember(songmid) { mutableStateOf<CommentReplyTarget?>(null) }
    var replyFocusTrigger by remember(songmid) { mutableIntStateOf(0) }
    var viewerMedia by remember(songmid) { mutableStateOf<Pair<String, String>?>(null) }

    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val composerFocusRequester = remember { FocusRequester() }

    LaunchedEffect(replyFocusTrigger) {
        if (replyFocusTrigger > 0) {
            withFrameNanos { }
            runCatching {
                composerFocusRequester.requestFocus()
                keyboard?.show()
            }
        }
    }

    fun sendDraft() {
        val text = draftComment.trim()
        if (text.isEmpty()) return
        val target = replyTarget
        if (target == null) {
            viewModel.postComment(
                songmid = songmid,
                content = text,
                authorNickname = currentUserNickname,
                authorAvatarUrl = currentUserAvatarUrl,
            ) {
                draftComment = ""
                focusManager.clearFocus()
                keyboard?.hide()
            }
        } else {
            viewModel.replyToComment(
                songmid = songmid,
                target = target,
                content = text,
                authorNickname = currentUserNickname,
                authorAvatarUrl = currentUserAvatarUrl,
            ) {
                draftComment = ""
                replyTarget = null
                focusManager.clearFocus()
                keyboard?.hide()
            }
        }
    }

    CompositionLocalProvider(LocalSeekToMomentAction provides onSeekToMoment) {
    if (useTabletModal) {
        TabletCommentModalDialog(
            songmid = songmid,
            songTitle = songTitle,
            state = state,
            sortType = sortType,
            listState = listState,
            isLoggedIn = viewModel.isLoggedIn,
            draftComment = draftComment,
            onDraftChange = { draftComment = it.take(300) },
            sortMenuExpanded = sortMenuExpanded,
            onSortMenuExpandedChange = { sortMenuExpanded = it },
            replyTarget = replyTarget,
            onReplyTargetChange = { target ->
                replyTarget = target
                if (target != null) replyFocusTrigger++
            },
            composerFocusRequester = composerFocusRequester,
            allowMoments = allowMoments,
            onSortSelect = { viewModel.setSortType(songmid, it) },
            onRetry = { viewModel.load(songmid, sortType, bizType = bizType) },
            onLoadMore = { viewModel.loadMore(songmid) },
            onToggleLike = { comment, parentId -> viewModel.toggleLike(songmid, comment, parentId) },
            onToggleReplies = { viewModel.toggleReplies(songmid, it) },
            onLoadMoreReplies = { viewModel.loadMoreReplies(songmid, it) },
            onDeleteComment = { comment, parentId -> viewModel.deleteComment(songmid, comment, parentId) },
            onImageClick = { url, title -> viewerMedia = url to title.ifBlank { songTitle } },
            onSend = ::sendDraft,
            onLoginClick = onLoginClick,
            onDismiss = onDismiss,
        )
    } else {
        PhoneCommentBottomSheet(
            songmid = songmid,
            songTitle = songTitle,
            state = state,
            sortType = sortType,
            listState = listState,
            isLoggedIn = viewModel.isLoggedIn,
            compactHeight = configuration.screenHeightDp < 480,
            draftComment = draftComment,
            onDraftChange = { draftComment = it.take(300) },
            sortMenuExpanded = sortMenuExpanded,
            onSortMenuExpandedChange = { sortMenuExpanded = it },
            replyTarget = replyTarget,
            onReplyTargetChange = { target ->
                replyTarget = target
                if (target != null) replyFocusTrigger++
            },
            composerFocusRequester = composerFocusRequester,
            allowMoments = allowMoments,
            onSortSelect = { viewModel.setSortType(songmid, it) },
            onRetry = { viewModel.load(songmid, sortType, bizType = bizType) },
            onLoadMore = { viewModel.loadMore(songmid) },
            onToggleLike = { comment, parentId -> viewModel.toggleLike(songmid, comment, parentId) },
            onToggleReplies = { viewModel.toggleReplies(songmid, it) },
            onLoadMoreReplies = { viewModel.loadMoreReplies(songmid, it) },
            onDeleteComment = { comment, parentId -> viewModel.deleteComment(songmid, comment, parentId) },
            onImageClick = { url, title -> viewerMedia = url to title.ifBlank { songTitle } },
            onSend = ::sendDraft,
            onLoginClick = onLoginClick,
            onDismiss = onDismiss,
        )
    }
    }

    val verifyUrl = (state as? CommentUiState.Success)?.pendingVerifyUrl
    if (!verifyUrl.isNullOrBlank()) {
        CommentVerifyWebViewDialog(
            url = verifyUrl,
            onCompleted = { viewModel.onVerifyDismissed(retryAfterVerify = true) },
            onDismiss = { viewModel.onVerifyDismissed(retryAfterVerify = false) },
        )
    }

    val activeViewer = viewerMedia
    if (activeViewer != null && activeViewer.first.isNotBlank()) {
        FullscreenMediaViewerDialog(
            imageUrl = activeViewer.first,
            title = activeViewer.second,
            onDismiss = { viewerMedia = null },
        )
    }
}

/**
 * 平板全屏播放页内嵌右侧评论面板（与 `LYRICS` / `QUEUE` 同级，直接叠在播放器深色流体背景上，无黑幕遮挡）。
 */
@Composable
fun TabletPlayerCommentsPanel(
    songmid: String,
    songTitle: String,
    viewModel: CommentViewModel,
    onClosePanel: () -> Unit,
    currentUserNickname: String = "",
    currentUserAvatarUrl: String = "",
    onLoginClick: (() -> Unit)? = null,
    onSeekToMoment: ((Long) -> Unit)? = null,
    bottomPadding: Dp = 8.dp,
    compactHeader: Boolean = false,
    showCloseButton: Boolean = true,
    headerBackdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(songmid) { viewModel.load(songmid) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sortType by viewModel.sortType.collectAsStateWithLifecycle()
    val listState = key(songmid, sortType) { rememberLazyListState() }
    val baseColors = LocalGlassColors.current
    val darkPlayerColors = remember(baseColors.accent) {
        defaultGlassColors(isDark = true, accent = baseColors.accent)
    }

    var draftComment by rememberSaveable(songmid) { mutableStateOf("") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var replyTarget by remember(songmid) { mutableStateOf<CommentReplyTarget?>(null) }
    var replyFocusTrigger by remember(songmid) { mutableIntStateOf(0) }
    var viewerMedia by remember(songmid) { mutableStateOf<Pair<String, String>?>(null) }

    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val composerFocusRequester = remember { FocusRequester() }

    LaunchedEffect(replyFocusTrigger) {
        if (replyFocusTrigger > 0) {
            withFrameNanos { }
            runCatching {
                composerFocusRequester.requestFocus()
                keyboard?.show()
            }
        }
    }

    fun sendDraft() {
        val text = draftComment.trim()
        if (text.isEmpty()) return
        val target = replyTarget
        if (target == null) {
            viewModel.postComment(
                songmid = songmid,
                content = text,
                authorNickname = currentUserNickname,
                authorAvatarUrl = currentUserAvatarUrl,
            ) {
                draftComment = ""
                focusManager.clearFocus()
                keyboard?.hide()
            }
        } else {
            viewModel.replyToComment(
                songmid = songmid,
                target = target,
                content = text,
                authorNickname = currentUserNickname,
                authorAvatarUrl = currentUserAvatarUrl,
            ) {
                draftComment = ""
                replyTarget = null
                focusManager.clearFocus()
                keyboard?.hide()
            }
        }
    }

    // 面板局部背板（深色底 + 列表内容复用层，不自采样）供面板内菜单与玻璃输入栏使用
    val listBackdrop = rememberLayerBackdrop()
    val panelBaseColor = Color(0xFF141417)
    val panelBaseBackdrop = rememberCanvasBackdrop { drawRect(panelBaseColor) }
    val panelBackdrop = rememberSharedGlassBackdrop(panelBaseBackdrop, listBackdrop)
    val resolvedHeaderBackdrop = headerBackdrop ?: panelBaseBackdrop

    CompositionLocalProvider(
        LocalGlassColors provides darkPlayerColors,
        LocalBlurBackdrop provides panelBackdrop,
        LocalGlassBackdrop provides panelBackdrop,
        LocalSeekToMomentAction provides onSeekToMoment,
    ) {
        Column(
            modifier = modifier
                .padding(vertical = if (compactHeader) 2.dp else 8.dp)
                .imePadding(),
        ) {
            // 与 TabletPlayerQueuePanel 像素对齐的右侧面板顶栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = if (compactHeader) 4.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.comments_title),
                        style = if (compactHeader) IosTypography.title3 else IosTypography.title2,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    val subtitle = when (val s = state) {
                        is CommentUiState.Success ->
                            if (s.total > 0) stringResource(R.string.comments_count_format, s.total)
                            else songTitle
                        else -> songTitle
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = IosTypography.caption1,
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                CommentSortMenuButton(
                    sortType = sortType,
                    expanded = sortMenuExpanded,
                    onExpandedChange = { sortMenuExpanded = it },
                    menuBackdrop = panelBackdrop,
                    anchorBackdrop = resolvedHeaderBackdrop,
                    onSelect = { viewModel.setSortType(songmid, it) },
                )

                if (showCloseButton) {
                    CompositionLocalProvider(LocalIosToolbarActionGroup provides null) {
                        GlasmioIconButton(
                            onClick = onClosePanel,
                            backdrop = resolvedHeaderBackdrop,
                            style = GlassSurfaceStyle.Navigation,
                            size = 34.dp,
                            nativeNavigationFlex = true,
                        ) {
                            SfIcon(
                                systemName = "xmark",
                                contentDescription = stringResource(R.string.tablet_player_close_panel),
                                tint = Color.White,
                                size = 13.dp,
                                weight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            CommentBodySection(
                songmid = songmid,
                songTitle = songTitle,
                state = state,
                listState = listState,
                isLoggedIn = viewModel.isLoggedIn,
                sheetPadding = PaddingValues(0.dp),
                restBottomPadding = bottomPadding,
                useManualImeOffset = false,
                listBackdrop = listBackdrop,
                sheetBackdrop = panelBackdrop,
                draftComment = draftComment,
                onDraftChange = { draftComment = it.take(300) },
                replyTarget = replyTarget,
                onReplyTargetChange = { target ->
                    replyTarget = target
                    if (target != null) replyFocusTrigger++
                },
                composerFocusRequester = composerFocusRequester,
                onRetry = { viewModel.load(songmid, sortType) },
                onLoadMore = { viewModel.loadMore(songmid) },
                onToggleLike = { comment, parentId -> viewModel.toggleLike(songmid, comment, parentId) },
                onToggleReplies = { viewModel.toggleReplies(songmid, it) },
                onLoadMoreReplies = { viewModel.loadMoreReplies(songmid, it) },
                onDeleteComment = { comment, parentId -> viewModel.deleteComment(songmid, comment, parentId) },
                onImageClick = { url, title -> viewerMedia = url to title.ifBlank { songTitle } },
                onSend = ::sendDraft,
                onLoginClick = onLoginClick,
                modifier = Modifier.weight(1f),
            )
        }
    }

    val verifyUrl = (state as? CommentUiState.Success)?.pendingVerifyUrl
    if (!verifyUrl.isNullOrBlank()) {
        CommentVerifyWebViewDialog(
            url = verifyUrl,
            onCompleted = { viewModel.onVerifyDismissed(retryAfterVerify = true) },
            onDismiss = { viewModel.onVerifyDismissed(retryAfterVerify = false) },
        )
    }

    val activeViewer = viewerMedia
    if (activeViewer != null && activeViewer.first.isNotBlank()) {
        FullscreenMediaViewerDialog(
            imageUrl = activeViewer.first,
            title = activeViewer.second,
            onDismiss = { viewerMedia = null },
        )
    }
}

/**
 * 平板非播放页入口：居中 `580.dp` 液态玻璃浮层（解决 600–839dp 撑满与 >=840dp 过宽 936dp 以及 Floating IME 悬空问题）。
 */
@Composable
private fun TabletCommentModalDialog(
    songmid: String,
    songTitle: String,
    state: CommentUiState,
    sortType: CommentSortType,
    listState: LazyListState,
    isLoggedIn: Boolean,
    draftComment: String,
    onDraftChange: (String) -> Unit,
    sortMenuExpanded: Boolean,
    onSortMenuExpandedChange: (Boolean) -> Unit,
    replyTarget: CommentReplyTarget?,
    onReplyTargetChange: (CommentReplyTarget?) -> Unit,
    composerFocusRequester: FocusRequester,
    allowMoments: Boolean = true,
    onSortSelect: (CommentSortType) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleLike: (comment: Comment, parentCommentId: String?) -> Unit,
    onToggleReplies: (Comment) -> Unit,
    onLoadMoreReplies: (Comment) -> Unit,
    onDeleteComment: (comment: Comment, parentCommentId: String?) -> Unit,
    onImageClick: (url: String, title: String) -> Unit,
    onSend: () -> Unit,
    onLoginClick: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val presenterBackdrop = LocalIanSheetPresenterBackdrop.current ?: LocalBlurBackdrop.current
    val colors = LocalGlassColors.current
    val modalShape = remember { ContinuousRoundedRectangle(32.dp) }
    val enterProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enterProgress.animateTo(1f, SpringPresets.liquidSheet())
    }

    val listBackdrop = rememberLayerBackdrop()
    val sheetCanvasColor = colors.groupedBackground.copy(alpha = 1f)
    val baseBackdrop = rememberCanvasBackdrop { drawRect(sheetCanvasColor) }
    val sheetBackdrop = rememberSharedGlassBackdrop(baseBackdrop, listBackdrop)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (colors.isDark) 0.48f else 0.22f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            val modalMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
            Column(
                modifier = Modifier
                    .widthIn(max = TabletModalSheetMaxWidthDp.dp)
                    .fillMaxWidth()
                    .heightIn(max = modalMaxHeight)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val p = enterProgress.value
                        val scale = 0.94f + 0.06f * p
                        scaleX = scale
                        scaleY = scale
                        alpha = p.coerceIn(0f, 1f)
                    }
                    .clip(modalShape)
                    .drawBackdrop(
                        backdrop = presenterBackdrop,
                        shape = { modalShape },
                        effects = {
                            vibrancy()
                            blur(24.dp.toPx())
                            lens(24.dp.toPx(), 24.dp.toPx())
                        },
                        onDrawSurface = {
                            drawRect(colors.groupedBackground.copy(alpha = if (colors.isDark) 0.90f else 0.93f))
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                // 顶部栏：标题/数量 + 排序菜单 + 原生关闭圆钮
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.comments_title),
                            style = IosTypography.title3,
                            fontWeight = FontWeight.Bold,
                            color = colors.content,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = when (state) {
                                is CommentUiState.Success ->
                                    if (state.total > 0) stringResource(R.string.comments_count_format, state.total)
                                    else songTitle
                                else -> songTitle
                            },
                            style = IosTypography.caption1,
                            color = colors.secondaryContent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    CommentSortMenuButton(
                        sortType = sortType,
                        expanded = sortMenuExpanded,
                        onExpandedChange = onSortMenuExpandedChange,
                        menuBackdrop = sheetBackdrop,
                        anchorBackdrop = baseBackdrop,
                        allowMoments = allowMoments,
                        onSelect = onSortSelect,
                    )

                    CommentCloseCircleButton(
                        onClick = onDismiss,
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.separator,
                )

                CommentBodySection(
                    songmid = songmid,
                    songTitle = songTitle,
                    state = state,
                    listState = listState,
                    isLoggedIn = isLoggedIn,
                    sheetPadding = PaddingValues(0.dp),
                    restBottomPadding = 14.dp,
                    useManualImeOffset = false,
                    listBackdrop = listBackdrop,
                    sheetBackdrop = sheetBackdrop,
                    draftComment = draftComment,
                    onDraftChange = onDraftChange,
                    replyTarget = replyTarget,
                    onReplyTargetChange = onReplyTargetChange,
                    composerFocusRequester = composerFocusRequester,
                    onRetry = onRetry,
                    onLoadMore = onLoadMore,
                    onToggleLike = onToggleLike,
                    onToggleReplies = onToggleReplies,
                    onLoadMoreReplies = onLoadMoreReplies,
                    onDeleteComment = onDeleteComment,
                    onImageClick = onImageClick,
                    onSend = onSend,
                    onLoginClick = onLoginClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PhoneCommentBottomSheet(
    songmid: String,
    songTitle: String,
    state: CommentUiState,
    sortType: CommentSortType,
    listState: LazyListState,
    isLoggedIn: Boolean,
    compactHeight: Boolean,
    draftComment: String,
    onDraftChange: (String) -> Unit,
    sortMenuExpanded: Boolean,
    onSortMenuExpandedChange: (Boolean) -> Unit,
    replyTarget: CommentReplyTarget?,
    onReplyTargetChange: (CommentReplyTarget?) -> Unit,
    composerFocusRequester: FocusRequester,
    allowMoments: Boolean = true,
    onSortSelect: (CommentSortType) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleLike: (comment: Comment, parentCommentId: String?) -> Unit,
    onToggleReplies: (Comment) -> Unit,
    onLoadMoreReplies: (Comment) -> Unit,
    onDeleteComment: (comment: Comment, parentCommentId: String?) -> Unit,
    onImageClick: (url: String, title: String) -> Unit,
    onSend: () -> Unit,
    onLoginClick: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val scrollEdge = rememberGlasmioHeaderScrollEdgeState(listState)
    val colors = LocalGlassColors.current
    val commentsTitle = stringResource(R.string.comments_title)

    // 单层 reuseContent = true 列表背板（与输入条为兄弟节点，零双倍绘制且零自采样）
    val listBackdrop = rememberLayerBackdrop()
    val sheetCanvasColor = colors.groupedBackground.copy(alpha = 1f)
    val baseBackdrop = rememberCanvasBackdrop { drawRect(sheetCanvasColor) }
    val sheetBackdrop = rememberSharedGlassBackdrop(baseBackdrop, listBackdrop)

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets.statusBars },
        title = commentsTitle,
        topBarBlurProgress = scrollEdge.value,
        topBar = {
            val menuBackdrop = LocalBlurBackdrop.current
            val anchorBackdrop = LocalGlassBackdrop.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = commentsTitle,
                        style = IosTypography.title3,
                        fontWeight = FontWeight.Bold,
                        color = colors.content,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when (state) {
                            is CommentUiState.Success ->
                                if (state.total > 0) stringResource(R.string.comments_count_format, state.total)
                                else songTitle
                            else -> songTitle
                        },
                        style = IosTypography.caption1,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                CommentSortMenuButton(
                    sortType = sortType,
                    expanded = sortMenuExpanded,
                    onExpandedChange = onSortMenuExpandedChange,
                    menuBackdrop = menuBackdrop,
                    anchorBackdrop = anchorBackdrop,
                    allowMoments = allowMoments,
                    onSelect = onSortSelect,
                )

                // 紧凑高度（横屏/分屏全屏抽屉禁用了下滑与点击遮罩退出）必须提供可见关闭按钮
                if (compactHeight) {
                    CommentCloseCircleButton(onClick = onDismiss)
                }
            }
        },
    ) {
        val sheetPadding = LocalGlasmioSheetContentPadding.current
        val restBottomPadding = sheetPadding.calculateBottomPadding() + 10.dp

        CommentBodySection(
            songmid = songmid,
            songTitle = songTitle,
            state = state,
            listState = listState,
            isLoggedIn = isLoggedIn,
            sheetPadding = sheetPadding,
            restBottomPadding = restBottomPadding,
            useManualImeOffset = true,
            listBackdrop = listBackdrop,
            sheetBackdrop = sheetBackdrop,
            draftComment = draftComment,
            onDraftChange = onDraftChange,
            replyTarget = replyTarget,
            onReplyTargetChange = onReplyTargetChange,
            composerFocusRequester = composerFocusRequester,
            onRetry = onRetry,
            onLoadMore = onLoadMore,
            onToggleLike = onToggleLike,
            onToggleReplies = onToggleReplies,
            onLoadMoreReplies = onLoadMoreReplies,
            onDeleteComment = onDeleteComment,
            onImageClick = onImageClick,
            onSend = onSend,
            onLoginClick = onLoginClick,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun CommentSortMenuButton(
    sortType: CommentSortType,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    menuBackdrop: Backdrop,
    anchorBackdrop: Backdrop,
    allowMoments: Boolean = true,
    onSelect: (CommentSortType) -> Unit,
) {
    val colors = LocalGlassColors.current
    val options = remember(allowMoments) {
        if (allowMoments) CommentSortType.entries
        else CommentSortType.entries.filter { it != CommentSortType.MOMENTS }
    }
    GlasmioMenu(
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        itemCount = options.size,
        backdrop = menuBackdrop,
        anchor = { onOpen ->
            GlasmioButton(
                onClick = onOpen,
                size = GlasmioButtonSize.Small,
                backdrop = anchorBackdrop,
            ) {
                Text(
                    text = commentSortLabel(sortType),
                    style = IosTypography.footnote,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent,
                )
                Spacer(Modifier.width(4.dp))
                SfIcon(
                    systemName = "chevron.up.chevron.down",
                    contentDescription = stringResource(R.string.comment_sort_label),
                    tint = colors.accent,
                    size = 11.dp,
                )
            }
        },
    ) { childBackdrop, close ->
        options.forEach { option ->
            GlasmioMenuItem(
                title = commentSortLabel(option),
                systemName = if (sortType == option) "checkmark" else null,
                backdrop = childBackdrop,
                onClick = {
                    close()
                    onSelect(option)
                },
            )
        }
    }
}

@Composable
private fun CommentCloseCircleButton(
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = "xmark",
            contentDescription = stringResource(R.string.comments_close),
            tint = colors.content,
            size = 12.dp,
            weight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun CommentBodySection(
    songmid: String,
    songTitle: String,
    state: CommentUiState,
    listState: LazyListState,
    isLoggedIn: Boolean,
    sheetPadding: PaddingValues,
    restBottomPadding: Dp,
    useManualImeOffset: Boolean,
    listBackdrop: io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop,
    sheetBackdrop: Backdrop,
    draftComment: String,
    onDraftChange: (String) -> Unit,
    replyTarget: CommentReplyTarget?,
    onReplyTargetChange: (CommentReplyTarget?) -> Unit,
    composerFocusRequester: FocusRequester,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleLike: (comment: Comment, parentCommentId: String?) -> Unit,
    onToggleReplies: (Comment) -> Unit,
    onLoadMoreReplies: (Comment) -> Unit,
    onDeleteComment: (comment: Comment, parentCommentId: String?) -> Unit,
    onImageClick: (url: String, title: String) -> Unit,
    onSend: () -> Unit,
    onLoginClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val density = LocalDensity.current
    val view = LocalView.current
    val successState = state as? CommentUiState.Success
    val isPosting = successState?.isPosting == true || successState?.replyingTo != null

    val imeInsets = WindowInsets.ime
    var composerAreaHeight by remember { mutableStateOf(56.dp) }
    val listBottomInset = composerAreaHeight + restBottomPadding + 14.dp
    // 非 State 容器记录当前内容区在窗口中的底边与高度，零重组修正 Floating/Bottom 键盘抬升距离
    val bodyGeometryPx = remember { IntArray(2) } // [0]=bottomInWindowPx, [1]=heightPx

    val statePhase = when (state) {
        is CommentUiState.Loading -> 0
        is CommentUiState.Error -> 1
        is CommentUiState.Success -> if (state.comments.isEmpty()) 2 else 3
    }

    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            val bounds = coords.boundsInWindow()
            bodyGeometryPx[0] = bounds.bottom.roundToInt()
            bodyGeometryPx[1] = coords.size.height
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(listBackdrop, reuseContent = true)
                .trackBackdropPosition(listBackdrop),
        ) {
            AnimatedContent(
                targetState = statePhase,
                transitionSpec = {
                    fadeIn(tween(220)).togetherWith(fadeOut(tween(150)))
                },
                label = "CommentStateCrossfade",
            ) { phase ->
                when (phase) {
                    0 -> {
                        val shimmerProgress = rememberShimmerProgress()
                        CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    top = sheetPadding.calculateTopPadding() + 6.dp,
                                    bottom = listBottomInset,
                                ),
                                userScrollEnabled = false,
                            ) {
                                items(count = 6, key = { "comment_skel_$it" }, contentType = { "comment_skel" }) { idx ->
                                    SkeletonCommentRow(
                                        showDivider = idx < 5,
                                        bodyLines = if (idx % 3 == 0) 3 else 2,
                                    )
                                }
                            }
                        }
                    }

                    1 -> CenterBox(sheetPadding, listBottomInset) {
                        CommentContentUnavailable(
                            systemName = "exclamationmark.triangle",
                            title = stringResource(R.string.comments_failed),
                            subtitle = (state as? CommentUiState.Error)?.message
                                ?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.comments_need_cookie),
                            actionLabel = stringResource(R.string.comments_retry),
                            onAction = onRetry,
                        )
                    }

                    2 -> CenterBox(sheetPadding, listBottomInset) {
                        CommentContentUnavailable(
                            systemName = "bubble.left.and.bubble.right",
                            title = stringResource(R.string.comments_empty),
                            subtitle = stringResource(R.string.comments_empty_desc),
                        )
                    }

                    else -> {
                        val s = state as? CommentUiState.Success
                        if (s != null) {
                            CommentList(
                                listState = listState,
                                sheetPadding = sheetPadding,
                                bottomPadding = listBottomInset,
                                addImeSpacer = useManualImeOffset,
                                comments = s.comments,
                                loadingMore = s.loadingMore,
                                exhausted = s.exhausted,
                                replies = s.replies,
                                loadingReplies = s.loadingReplies,
                                repliesHasMore = s.repliesHasMore,
                                collapsedReplyIds = s.collapsedReplyIds,
                                replyErrors = s.replyErrors,
                                sheetBackdrop = sheetBackdrop,
                                onLoadMore = onLoadMore,
                                onToggleLike = onToggleLike,
                                onToggleReplies = onToggleReplies,
                                onLoadMoreReplies = onLoadMoreReplies,
                                onReplyTo = onReplyTargetChange,
                                onDeleteComment = onDeleteComment,
                                onImageClick = onImageClick,
                            )
                        }
                    }
                }
            }
        }

        // 底部组合区：上方液态玻璃回复引用条（6dp 间距弹性冒出）+ 下方悬浮输入条
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = restBottomPadding)
                .then(
                    if (useManualImeOffset) {
                        Modifier.offset {
                            val imePx = imeInsets.getBottom(this)
                            val restPx = sheetPadding.calculateBottomPadding().roundToPx()
                            val windowHeightPx = view.rootView.height.coerceAtLeast(1)
                            val bodyBottomPx = bodyGeometryPx[0].takeIf { it > 0 } ?: windowHeightPx
                            val bodyHeightPx = bodyGeometryPx[1].takeIf { it > 0 } ?: windowHeightPx
                            val floatingBottomGapPx = (windowHeightPx - bodyBottomPx).coerceAtLeast(0)
                            val topSafePx = sheetPadding.calculateTopPadding().roundToPx()
                            val maxLiftPx = (bodyHeightPx - topSafePx - composerAreaHeight.roundToPx())
                                .coerceAtLeast(0)
                            val liftPx = (imePx - floatingBottomGapPx - restPx).coerceIn(0, maxLiftPx)
                            IntOffset(0, -liftPx)
                        }
                    } else {
                        Modifier
                    },
                )
                .onSizeChanged { composerAreaHeight = with(density) { it.height.toDp() } },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            var rememberedReplyTarget by remember(songmid) { mutableStateOf<CommentReplyTarget?>(null) }
            if (replyTarget != null) {
                rememberedReplyTarget = replyTarget
            }
            BackHandler(enabled = replyTarget != null) {
                onReplyTargetChange(null)
            }
            AnimatedVisibility(
                visible = replyTarget != null && isLoggedIn,
                enter = expandVertically(
                    animationSpec = SpringPresets.liquidDroplet(),
                    expandFrom = Alignment.Bottom,
                ) + scaleIn(
                    animationSpec = SpringPresets.liquidDroplet(),
                    initialScale = 0.92f,
                    transformOrigin = TransformOrigin(0.5f, 1f),
                ) + fadeIn(tween(180)),
                exit = shrinkVertically(
                    animationSpec = SpringPresets.liquidDroplet(),
                    shrinkTowards = Alignment.Bottom,
                ) + scaleOut(
                    animationSpec = SpringPresets.liquidDroplet(),
                    targetScale = 0.94f,
                    transformOrigin = TransformOrigin(0.5f, 1f),
                ) + fadeOut(tween(140)),
            ) {
                val activeTarget = replyTarget ?: rememberedReplyTarget
                if (activeTarget != null) {
                    ReplyContextGlassBanner(
                        target = activeTarget,
                        backdrop = sheetBackdrop,
                        onCancel = { onReplyTargetChange(null) },
                    )
                }
            }

            if (isLoggedIn) {
                FloatingGlassCommentComposer(
                    value = draftComment,
                    onValueChange = onDraftChange,
                    isPosting = isPosting,
                    backdrop = sheetBackdrop,
                    focusRequester = composerFocusRequester,
                    onSend = onSend,
                    replyToNickname = replyTarget?.targetNickname.orEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                GuestLoginCommentPrompt(
                    backdrop = sheetBackdrop,
                    onClick = {
                        if (onLoginClick != null) {
                            onLoginClick()
                        } else {
                            AppToastManager.show("请先登录 QQ 音乐账号后再发表评论")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 纯正 iOS 26 无圆底 ContentUnavailableView（供评论空态与失败重试复用）。 */
@Composable
private fun CommentContentUnavailable(
    systemName: String,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalGlassColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = null,
            tint = colors.tertiaryContent,
            size = 42.dp,
        )
        Text(
            text = title,
            style = IosTypography.title3,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            textAlign = TextAlign.Center,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = IosTypography.subheadline,
                color = colors.secondaryContent,
                textAlign = TextAlign.Center,
            )
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            GlasmioButton(
                onClick = onAction,
                size = GlasmioButtonSize.Small,
                modifier = Modifier.padding(top = 6.dp),
            ) {
                Text(text = actionLabel, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun GuestLoginCommentPrompt(
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    GlassSurface(
        onClick = onClick,
        shape = Capsule(),
        style = GlassSurfaceStyle.Navigation,
        backdrop = backdrop,
        nativeNavigationFlex = true,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            SfIcon(
                systemName = "person.crop.circle",
                contentDescription = null,
                tint = colors.accent,
                size = 16.dp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.comments_login_to_comment),
                style = IosTypography.subheadline,
                fontWeight = FontWeight.Medium,
                color = colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun commentSortLabel(type: CommentSortType): String = stringResource(
    when (type) {
        CommentSortType.RECOMMEND -> R.string.comment_sort_recommended
        CommentSortType.HOT -> R.string.comment_sort_hot
        CommentSortType.LATEST -> R.string.comment_sort_latest
        CommentSortType.MOMENTS -> R.string.comment_sort_moments
    },
)

/**
 * 紧贴输入栏正上方 6dp 弹性冒出的液态玻璃「回复引用条」：
 * 显示左侧强调色竖线 +「回复 @昵称：原评论单行摘要」+ 右侧 × 取消球。
 */
@Composable
private fun ReplyContextGlassBanner(
    target: CommentReplyTarget,
    backdrop: Backdrop,
    onCancel: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(16.dp) }
    val haptics = LocalHapticFeedback.current
    val anon = stringResource(R.string.comments_anonymous)
    val displayNick = target.targetNickname.ifBlank { anon }
    val preview = target.targetContentPreview.replace('\n', ' ').trim()

    CompositionLocalProvider(
        LocalIosToolbarActionGroup provides null,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = shape,
            style = GlassSurfaceStyle.Navigation,
            backdrop = backdrop,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(26.dp)
                        .clip(Capsule())
                        .background(colors.accent),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.comments_replying_to_label, displayNick),
                        style = IosTypography.caption1,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (preview.isNotEmpty()) {
                        Text(
                            text = preview,
                            style = IosTypography.caption1,
                            color = colors.secondaryContent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.comments_cancel_reply),
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCancel()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        systemName = "xmark.circle.fill",
                        contentDescription = stringResource(R.string.comments_cancel_reply),
                        tint = colors.tertiaryContent,
                        size = 18.dp,
                    )
                }
            }
        }
    }
}

/**
 * 悬浮式液态玻璃评论输入条（原生 Glasmio CASDF [BottomNavigationContact]）：
 * - 静止与输入状态恒定保持 `8.dp` 清爽净距（绝不误粘连，也避免打字期间逐帧重建 SDF 纹理卡顿）；
 * - 长按或按压发送胶囊时，原生 `nativeNavigationFlex` 膨胀靠近触发真实水滴粘连与 Q 弹回弹。
 */
@Composable
private fun FloatingGlassCommentComposer(
    value: String,
    onValueChange: (String) -> Unit,
    isPosting: Boolean,
    backdrop: Backdrop,
    focusRequester: FocusRequester,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    replyToNickname: String = "",
) {
    val colors = LocalGlassColors.current
    val canSend = value.isNotBlank() && !isPosting
    val sendScaleState = animateFloatAsState(
        targetValue = if (canSend) 1.03f else 0.96f,
        animationSpec = SpringPresets.liquidPress(),
        label = "CommentSendScale",
    )

    CompositionLocalProvider(
        LocalIosToolbarActionGroup provides null,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
    ) {
        BottomNavigationContact(
            backdrop = backdrop,
            modifier = modifier,
        ) {
            GlassSurface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                shape = ContinuousRoundedRectangle(24.dp),
                style = GlassSurfaceStyle.Navigation,
                backdrop = backdrop,
                nativeNavigationFlex = true,
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    readOnly = isPosting,
                    minLines = 1,
                    maxLines = 3,
                    textStyle = IosTypography.body.copy(color = colors.content),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                    decorationBox = { inner ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (value.isEmpty()) {
                                    Text(
                                        text = if (replyToNickname.isBlank()) {
                                            stringResource(R.string.comments_input_placeholder)
                                        } else {
                                            stringResource(R.string.comments_reply_placeholder, replyToNickname)
                                        },
                                        style = IosTypography.body,
                                        color = colors.secondaryContent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            }
                            if (value.length >= 240) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${value.length}/300",
                                    style = IosTypography.caption2,
                                    color = if (value.length >= 295) MelodixColors.Favorite else colors.tertiaryContent,
                                    maxLines = 1,
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }

            Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

            GlassSurface(
                onClick = onSend,
                enabled = canSend,
                emphasis = if (canSend) GlassEmphasis.Prominent else GlassEmphasis.Regular,
                style = GlassSurfaceStyle.Navigation,
                shape = Capsule(),
                navigationSurfaceColor = if (canSend) colors.accent else null,
                backdrop = backdrop,
                nativeNavigationFlex = true,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPosting) {
                        IanProgressIndicator(color = Color.White, size = 18.dp)
                    } else {
                        Text(
                            text = stringResource(
                                if (replyToNickname.isBlank()) R.string.comments_send
                                else R.string.comments_reply_send
                            ),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canSend) Color.White else colors.tertiaryContent,
                            modifier = Modifier.graphicsLayer {
                                val s = sendScaleState.value
                                scaleX = s
                                scaleY = s
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterBox(
    sheetPadding: PaddingValues,
    bottomPadding: Dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = sheetPadding.calculateTopPadding(), bottom = bottomPadding)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommentList(
    listState: LazyListState,
    sheetPadding: PaddingValues,
    bottomPadding: Dp,
    addImeSpacer: Boolean,
    comments: List<Comment>,
    loadingMore: Boolean,
    exhausted: Boolean,
    replies: Map<String, List<Comment>> = emptyMap(),
    loadingReplies: Set<String> = emptySet(),
    repliesHasMore: Set<String> = emptySet(),
    collapsedReplyIds: Set<String> = emptySet(),
    replyErrors: Map<String, String> = emptyMap(),
    sheetBackdrop: Backdrop,
    onLoadMore: () -> Unit,
    onToggleLike: (comment: Comment, parentCommentId: String?) -> Unit,
    onToggleReplies: (Comment) -> Unit = {},
    onLoadMoreReplies: (Comment) -> Unit = {},
    onReplyTo: (CommentReplyTarget) -> Unit = {},
    onDeleteComment: (comment: Comment, parentCommentId: String?) -> Unit = { _, _ -> },
    onImageClick: (url: String, title: String) -> Unit = { _, _ -> },
) {
    val colors = LocalGlassColors.current
    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(shouldLoadMore, comments.size, exhausted, loadingMore) {
        if (shouldLoadMore && !exhausted && !loadingMore) onLoadMore()
    }

    // 预扁平化评论+回复为单段 items() 列表，将 MutableIntervalList 2000+ 区间压为 1 个 O(1) 区间
    val flatRows = remember(comments, replies, collapsedReplyIds, repliesHasMore, loadingReplies, replyErrors) {
        buildList<CommentListRow>(comments.size * 3) {
            comments.forEachIndexed { index, comment ->
                val cachedReplies = replies[comment.id]
                val isExpanded = cachedReplies != null && comment.id !in collapsedReplyIds
                val displayReplies = if (isExpanded) cachedReplies!! else comment.previewReplies
                val hasMoreReplies = isExpanded && comment.id in repliesHasMore
                val isLoadingReplies = comment.id in loadingReplies

                add(CommentListRow.Header(key = "cm_${comment.id}_$index", comment = comment))

                if (displayReplies.isNotEmpty()) {
                    val seenKeys = HashSet<String>(displayReplies.size)
                    displayReplies.forEachIndexed { rIdx, reply ->
                        val rawKey = reply.id.ifBlank { "anon_${reply.nickname}_${reply.timeSeconds}_$rIdx" }
                        val uniquePart = if (seenKeys.add(rawKey)) rawKey else "${rawKey}_$rIdx"
                        add(
                            CommentListRow.Reply(
                                key = "rep_${comment.id}_${index}_$uniquePart",
                                reply = reply,
                                parent = comment,
                                isFirst = rIdx == 0,
                                isLast = rIdx == displayReplies.lastIndex && !hasMoreReplies,
                                showTopDivider = rIdx > 0,
                            ),
                        )
                    }
                }

                if (hasMoreReplies) {
                    add(
                        CommentListRow.LoadMoreReplies(
                            key = "rep_more_${comment.id}_$index",
                            comment = comment,
                            isFirst = displayReplies.isEmpty(),
                            isLoadingReplies = isLoadingReplies,
                        ),
                    )
                }

                add(
                    CommentListRow.Footer(
                        key = "cact_${comment.id}_$index",
                        comment = comment,
                        isExpanded = isExpanded,
                        isLoadingReplies = isLoadingReplies,
                        replyError = replyErrors[comment.id],
                        showDivider = index < comments.lastIndex,
                    ),
                )
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = sheetPadding.calculateTopPadding() + 6.dp,
            bottom = bottomPadding,
        ),
    ) {
        items(
            items = flatRows,
            key = { it.key },
            contentType = { it.contentType },
        ) { row ->
            when (row) {
                is CommentListRow.Header -> CommentHeaderItem(
                    comment = row.comment,
                    sheetBackdrop = sheetBackdrop,
                    onToggleLike = { onToggleLike(row.comment, null) },
                    onReplyTo = onReplyTo,
                    onDelete = { onDeleteComment(row.comment, null) },
                    onImageClick = { url -> onImageClick(url, row.comment.nickname) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(180),
                        placementSpec = SpringPresets.liquidDroplet(),
                        fadeOutSpec = tween(140),
                    ),
                )

                is CommentListRow.Reply -> ReplyCardRow(
                    reply = row.reply,
                    parent = row.parent,
                    isFirst = row.isFirst,
                    isLast = row.isLast,
                    showTopDivider = row.showTopDivider,
                    sheetBackdrop = sheetBackdrop,
                    onToggleLike = { onToggleLike(row.reply, row.parent.id) },
                    onReplyTo = onReplyTo,
                    onDelete = { onDeleteComment(row.reply, row.parent.id) },
                    onImageClick = { url -> onImageClick(url, row.reply.nickname) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(200),
                        placementSpec = SpringPresets.liquidDroplet(),
                        fadeOutSpec = tween(150),
                    ),
                )

                is CommentListRow.LoadMoreReplies -> ReplyLoadMoreRow(
                    isFirst = row.isFirst,
                    isLoadingReplies = row.isLoadingReplies,
                    onLoadMoreReplies = { onLoadMoreReplies(row.comment) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(180),
                        placementSpec = SpringPresets.liquidDroplet(),
                        fadeOutSpec = tween(140),
                    ),
                )

                is CommentListRow.Footer -> CommentActionsFooter(
                    comment = row.comment,
                    isExpanded = row.isExpanded,
                    isLoadingReplies = row.isLoadingReplies,
                    replyError = row.replyError,
                    showDivider = row.showDivider,
                    onReplyTo = onReplyTo,
                    onToggleReplies = { onToggleReplies(row.comment) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(180),
                        placementSpec = SpringPresets.liquidDroplet(),
                        fadeOutSpec = tween(140),
                    ),
                )
            }
        }

        if (loadingMore) {
            item(key = "comments-loading-more", contentType = "loading_more") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp)
                        .animateItem(),
                    contentAlignment = Alignment.Center,
                ) {
                    IanProgressIndicator(size = 20.dp, color = colors.secondaryContent)
                }
            }
        }
        if (addImeSpacer) {
            item(key = "comments-ime-spacer", contentType = "ime_spacer") {
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommentHeaderItem(
    comment: Comment,
    sheetBackdrop: Backdrop,
    onToggleLike: () -> Unit,
    onReplyTo: (CommentReplyTarget) -> Unit,
    onDelete: () -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val emojiFallback = stringResource(R.string.comments_emoji_fallback)
    val copiedText = stringResource(R.string.comments_copied)
    val copyLabel = stringResource(R.string.comments_copy)
    val replyLabel = stringResource(R.string.comments_reply)
    val deleteLabel = stringResource(R.string.comments_delete)
    val anon = stringResource(R.string.comments_anonymous)
    val avatarPlaceholderBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
    val canCopy = comment.content.isNotBlank()
    var menuExpanded by remember(comment.id) { mutableStateOf(false) }

    val menuCount = 1 + (if (canCopy) 1 else 0) + (if (comment.isSelf) 1 else 0)
    val pressScaleState = animateFloatAsState(
        targetValue = if (menuExpanded) 0.985f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "CommentLongPressScale",
    )

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val s = pressScaleState.value
                    scaleX = s
                    scaleY = s
                }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        onReplyTo(
                            CommentReplyTarget(
                                parentCommentId = comment.id,
                                targetCommentId = comment.id,
                                targetNickname = comment.nickname,
                                targetContentPreview = comment.content.ifBlank { emojiFallback },
                            ),
                        )
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuExpanded = true
                    },
                )
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp),
        ) {
            CommentAvatar(
                avatarUrl = comment.avatarUrl,
                nickname = comment.nickname,
                size = 36.dp,
                placeholderBg = avatarPlaceholderBg,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = comment.nickname.ifBlank { anon },
                            style = IosTypography.footnote,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.secondaryContent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val metaText = buildString {
                            append(relativeTimeText(comment.timeSeconds))
                            if (comment.location.isNotBlank()) {
                                append(" · ")
                                append(comment.location)
                            }
                        }
                        if (metaText.isNotEmpty()) {
                            Text(
                                text = metaText,
                                style = IosTypography.caption1,
                                color = colors.tertiaryContent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.wrapContentWidth(unbounded = false),
                            )
                        }
                    }
                    CommentLikeButton(
                        isLiked = comment.isLiked,
                        likedCount = comment.likedCount,
                        onToggle = onToggleLike,
                    )
                }

                val seekToMoment = LocalSeekToMomentAction.current
                if (comment.momentSeconds >= 0) {
                    Spacer(Modifier.height(5.dp))
                    val momentLabel = TimeUtils.formatIntervalMs(comment.momentSeconds * 1000L)
                    Row(
                        modifier = Modifier
                            .clip(Capsule())
                            .background(colors.accent.copy(alpha = 0.14f))
                            .clickable(
                                enabled = seekToMoment != null,
                                role = Role.Button,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    seekToMoment?.invoke(comment.momentSeconds * 1000L)
                                    AppToastManager.show("已跳转至 $momentLabel")
                                },
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SfIcon("play.fill", null, tint = colors.accent, size = 9.dp)
                        Text(
                            text = momentLabel,
                            style = IosTypography.caption2,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                CommentRichBody(
                    comment = comment,
                    textStyle = IosTypography.subheadline,
                    textColor = colors.content,
                    onImageClick = onImageClick,
                )
            }
        }

        GlasmioMenu(
            expanded = menuExpanded,
            onExpandedChange = { menuExpanded = it },
            itemCount = menuCount,
            backdrop = sheetBackdrop,
            keepAnchorVisible = true,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 20.dp),
            anchor = { Box(Modifier.size(1.dp)) },
        ) { childBackdrop, close ->
            if (canCopy) {
                GlasmioMenuItem(
                    title = copyLabel,
                    systemName = "doc.on.doc",
                    backdrop = childBackdrop,
                    onClick = {
                        close()
                        clipboard.setText(AnnotatedString(comment.content))
                        AppToastManager.show(copiedText)
                    },
                )
            }
            GlasmioMenuItem(
                title = replyLabel,
                systemName = "arrowshape.turn.up.left",
                backdrop = childBackdrop,
                onClick = {
                    close()
                    onReplyTo(
                        CommentReplyTarget(
                            parentCommentId = comment.id,
                            targetCommentId = comment.id,
                            targetNickname = comment.nickname,
                            targetContentPreview = comment.content.ifBlank { emojiFallback },
                        ),
                    )
                },
            )
            if (comment.isSelf) {
                GlasmioMenuItem(
                    title = deleteLabel,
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
}

@Composable
private fun CommentActionsFooter(
    comment: Comment,
    isExpanded: Boolean,
    isLoadingReplies: Boolean,
    replyError: String?,
    showDivider: Boolean,
    onReplyTo: (CommentReplyTarget) -> Unit,
    onToggleReplies: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val emojiFallback = stringResource(R.string.comments_emoji_fallback)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp + 36.dp + 12.dp, end = 20.dp, top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ReplyAction(
                label = stringResource(R.string.comments_reply),
                onClick = {
                    onReplyTo(
                        CommentReplyTarget(
                            parentCommentId = comment.id,
                            targetCommentId = comment.id,
                            targetNickname = comment.nickname,
                            targetContentPreview = comment.content.ifBlank { emojiFallback },
                        ),
                    )
                },
            )
            if (comment.hasReplies || isExpanded) {
                val label = when {
                    isExpanded -> stringResource(R.string.comments_collapse_replies)
                    isLoadingReplies -> stringResource(R.string.comments_loading_replies)
                    else -> stringResource(R.string.comments_expand_replies, comment.replyCount)
                }
                ReplyAction(
                    label = label,
                    highlighted = true,
                    onClick = { if (!isLoadingReplies) onToggleReplies() },
                )
            }
            AnimatedVisibility(
                visible = replyError != null,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140)),
            ) {
                if (replyError != null) {
                    Text(
                        text = replyError,
                        style = IosTypography.caption1,
                        color = colors.tertiaryContent,
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 20.dp + 36.dp + 12.dp, end = 20.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

@Composable
private fun ReplyLoadMoreRow(
    isFirst: Boolean,
    isLoadingReplies: Boolean,
    onLoadMoreReplies: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val blockBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.11f else 0.055f)
    val shape = remember(isFirst) {
        ContinuousRoundedRectangle(
            topStart = if (isFirst) 14.dp else 0.dp,
            topEnd = if (isFirst) 14.dp else 0.dp,
            bottomStart = 14.dp,
            bottomEnd = 14.dp,
        )
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp + 36.dp + 12.dp, end = 20.dp, bottom = 4.dp)
            .clip(shape)
            .background(blockBg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isLoadingReplies) {
            IanProgressIndicator(size = 14.dp, color = colors.accent)
        }
        ReplyAction(
            label = if (isLoadingReplies) {
                stringResource(R.string.comments_loading_replies)
            } else {
                stringResource(R.string.comments_load_more_replies)
            },
            highlighted = true,
            onClick = { if (!isLoadingReplies) onLoadMoreReplies() },
        )
    }
}

private sealed interface CommentListRow {
    val key: String
    val contentType: String

    data class Header(override val key: String, val comment: Comment) : CommentListRow {
        override val contentType: String get() = "comment_header"
    }

    data class Reply(
        override val key: String,
        val reply: Comment,
        val parent: Comment,
        val isFirst: Boolean,
        val isLast: Boolean,
        val showTopDivider: Boolean,
    ) : CommentListRow {
        override val contentType: String get() = "comment_reply"
    }

    data class LoadMoreReplies(
        override val key: String,
        val comment: Comment,
        val isFirst: Boolean,
        val isLoadingReplies: Boolean,
    ) : CommentListRow {
        override val contentType: String get() = "comment_reply_more"
    }

    data class Footer(
        override val key: String,
        val comment: Comment,
        val isExpanded: Boolean,
        val isLoadingReplies: Boolean,
        val replyError: String?,
        val showDivider: Boolean,
    ) : CommentListRow {
        override val contentType: String get() = "comment_actions"
    }
}

private val AvatarMonogramPalette = listOf(
    Color(0xFF5E7CE2),
    Color(0xFFE06C75),
    Color(0xFF42A58C),
    Color(0xFFD9822B),
    Color(0xFF9C6ADE),
    Color(0xFF3E94D1),
    Color(0xFFC85A8E),
)

@Composable
private fun CommentAvatar(
    avatarUrl: String,
    nickname: String = "",
    size: Dp,
    placeholderBg: Color,
) {
    val colors = LocalGlassColors.current
    val initial = remember(nickname) {
        nickname.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()
    }
    val monogramBg = remember(nickname, colors.isDark) {
        if (nickname.isBlank()) placeholderBg
        else AvatarMonogramPalette[abs(nickname.hashCode()) % AvatarMonogramPalette.size]
            .copy(alpha = if (colors.isDark) 0.72f else 0.82f)
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val avatarSizePx = remember(size, density) { with(density) { size.roundToPx().coerceAtLeast(32) } }
    val avatarRequest = remember(context, avatarUrl, avatarSizePx) {
        if (avatarUrl.isBlank()) null
        else ImageRequest.Builder(context)
            .data(avatarUrl)
            .size(avatarSizePx, avatarSizePx)
            .crossfade(160)
            .build()
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            // 始终用高对比彩底垫在白色首字母下方，避免浅色模式下加载中/失败时白字落灰底不可读
            .background(if (initial.isNotEmpty()) monogramBg else placeholderBg)
            .homeArtworkBorder(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        // 首字母 / 占位图标永远垫底
        if (initial.isNotEmpty()) {
            Text(
                text = initial,
                fontSize = (size.value * 0.44f).sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
            )
        } else {
            SfIcon(
                systemName = "person.fill",
                contentDescription = null,
                tint = colors.secondaryContent.copy(alpha = 0.48f),
                size = (size.value * 0.46f).dp,
            )
        }
        if (avatarRequest != null) {
            AsyncImage(
                model = avatarRequest,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun CommentLikeButton(
    isLiked: Boolean,
    likedCount: Int,
    onToggle: () -> Unit,
    iconSize: Dp = 14.dp,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val heartScale = remember { Animatable(1f) }
    val tint = if (isLiked) MelodixColors.Favorite else colors.tertiaryContent

    Row(
        modifier = Modifier
            .clip(Capsule())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    scope.launch {
                        heartScale.snapTo(0.74f)
                        heartScale.animateTo(1f, spring(dampingRatio = 0.44f, stiffness = 460f))
                    }
                    onToggle()
                },
            )
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SfIcon(
            systemName = if (isLiked) "heart.fill" else "heart",
            contentDescription = stringResource(R.string.comments_like),
            tint = tint,
            size = iconSize,
            modifier = Modifier.graphicsLayer {
                scaleX = heartScale.value
                scaleY = heartScale.value
            },
        )
        if (likedCount > 0) {
            Text(
                text = likedCount.toString(),
                style = IosTypography.caption1,
                color = tint,
            )
        }
    }
}

/**
 * 评论富文本与表情贴图渲染器：
 * - 完整支持 `\n` 多行换行；
 * - 将 QQ 行内 `[em]e400822[/em]` 表情渲染为真实官方行内图标；
 * - 渲染 `EmoPic` 评论大表情贴图与 `Pic` 评论配图。
 */
@Composable
private fun CommentRichBody(
    comment: Comment,
    textStyle: TextStyle,
    textColor: Color,
    replyPrefix: String = "",
    onImageClick: (String) -> Unit = {},
) {
    val colors = LocalGlassColors.current
    val stickerShape = remember { ContinuousRoundedRectangle(12.dp) }
    val normalizedText = remember(comment.content) {
        comment.content
            .replace("\\r\\n", "\n")
            .replace("\\n", "\n")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
    }
    val (annotated, emojiCodes) = remember(normalizedText, replyPrefix) {
        val codes = LinkedHashSet<String>()
        val str = buildAnnotatedString {
            if (replyPrefix.isNotEmpty()) {
                append(replyPrefix)
            }
            var cursor = 0
            for (match in QqInlineEmojiRegex.findAll(normalizedText)) {
                val code = match.groupValues[1]
                append(normalizedText.substring(cursor, match.range.first))
                appendInlineContent(code, "[表情]")
                codes += code
                cursor = match.range.last + 1
            }
            if (cursor < normalizedText.length) {
                append(normalizedText.substring(cursor))
            }
        }
        str to codes
    }
    val context = LocalContext.current
    val inlineContent = remember(emojiCodes, context) {
        emojiCodes.associateWith { code ->
            InlineTextContent(
                Placeholder(
                    width = 1.28.em,
                    height = 1.28.em,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                )
            ) {
                var failed by remember(code) { mutableStateOf(false) }
                val request = remember(code, context) {
                    ImageRequest.Builder(context)
                        .data("https://y.qq.com/mediastyle/global/emoji/img/$code.png")
                        .crossfade(false)
                        .build()
                }
                if (failed) {
                    SfIcon(
                        systemName = "face.smiling",
                        contentDescription = null,
                        tint = LocalGlassColors.current.secondaryContent,
                        size = 15.dp,
                    )
                } else {
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        onError = { failed = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (annotated.isNotEmpty()) {
            Text(
                text = annotated,
                inlineContent = inlineContent,
                style = textStyle,
                color = textColor,
            )
        }
        if (comment.emojiPicUrl.isNotBlank()) {
            AsyncImage(
                model = comment.emojiPicUrl,
                contentDescription = stringResource(R.string.comments_emoji_fallback),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(72.dp)
                    .clip(stickerShape)
                    .clickable(role = Role.Image) { onImageClick(comment.emojiPicUrl) },
            )
        }
        if (comment.imageUrl.isNotBlank() && comment.imageUrl != comment.emojiPicUrl) {
            AsyncImage(
                model = comment.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .widthIn(max = 180.dp)
                    .heightIn(min = 84.dp, max = 148.dp)
                    .clip(stickerShape)
                    .background(colors.secondaryContent.copy(alpha = 0.08f))
                    .homeArtworkBorder(stickerShape)
                    .clickable(role = Role.Image) { onImageClick(comment.imageUrl) },
            )
        }
    }
}

/** 扁平化楼中楼回复行（直接挂在 LazyColumn 中 120fps 零卡顿，支持长按复制/回复/删除与点击查看大图）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReplyCardRow(
    reply: Comment,
    parent: Comment,
    isFirst: Boolean,
    isLast: Boolean,
    showTopDivider: Boolean,
    sheetBackdrop: Backdrop,
    onToggleLike: () -> Unit,
    onReplyTo: (CommentReplyTarget) -> Unit,
    onDelete: () -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val anon = stringResource(R.string.comments_anonymous)
    val emojiFallback = stringResource(R.string.comments_emoji_fallback)
    val copiedText = stringResource(R.string.comments_copied)
    val copyLabel = stringResource(R.string.comments_copy)
    val replyLabel = stringResource(R.string.comments_reply)
    val deleteLabel = stringResource(R.string.comments_delete)
    val displayName = reply.nickname.ifBlank { anon }
    val avatarPlaceholderBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
    val blockBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.11f else 0.055f)
    val rowShape = remember(isFirst, isLast) {
        ContinuousRoundedRectangle(
            topStart = if (isFirst) 14.dp else 0.dp,
            topEnd = if (isFirst) 14.dp else 0.dp,
            bottomStart = if (isLast) 14.dp else 0.dp,
            bottomEnd = if (isLast) 14.dp else 0.dp,
        )
    }
    val canCopy = reply.content.isNotBlank()
    val menuCount = 1 + (if (canCopy) 1 else 0) + (if (reply.isSelf) 1 else 0)
    var menuExpanded by remember(reply.id) { mutableStateOf(false) }
    val pressScaleState = animateFloatAsState(
        targetValue = if (menuExpanded) 0.985f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "ReplyLongPressScale",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = 20.dp + 36.dp + 12.dp,
                end = 20.dp,
                bottom = if (isLast) 4.dp else 0.dp,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val s = pressScaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clip(rowShape)
                .background(blockBg),
        ) {
            if (showTopDivider) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 40.dp, end = 10.dp),
                    thickness = 0.5.dp,
                    color = songListDividerColor(),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            onReplyTo(
                                CommentReplyTarget(
                                    parentCommentId = parent.id,
                                    targetCommentId = reply.id.ifBlank { parent.id },
                                    targetNickname = displayName,
                                    targetContentPreview = reply.content.ifBlank { emojiFallback },
                                ),
                            )
                        },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuExpanded = true
                        },
                    )
                    .padding(
                        start = 10.dp,
                        end = 10.dp,
                        top = if (isFirst) 9.dp else 7.dp,
                        bottom = if (isLast) 9.dp else 7.dp,
                    ),
                verticalAlignment = Alignment.Top,
            ) {
                CommentAvatar(
                    avatarUrl = reply.avatarUrl,
                    nickname = displayName,
                    size = 22.dp,
                    placeholderBg = avatarPlaceholderBg,
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = displayName,
                                style = IosTypography.caption1,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.secondaryContent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (reply.replyToNickname.isNotBlank() && reply.replyToNickname != parent.nickname) {
                                Text(
                                    text = "▸ ${reply.replyToNickname}",
                                    style = IosTypography.caption1,
                                    color = colors.tertiaryContent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            val meta = buildString {
                                if (reply.timeSeconds > 0L) append(relativeTimeText(reply.timeSeconds))
                                if (reply.location.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(reply.location)
                                }
                            }
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta,
                                    style = IosTypography.caption2,
                                    color = colors.tertiaryContent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.wrapContentWidth(unbounded = false),
                                )
                            }
                        }
                        if (reply.id.isNotBlank()) {
                            CommentLikeButton(
                                isLiked = reply.isLiked,
                                likedCount = reply.likedCount,
                                onToggle = onToggleLike,
                                iconSize = 12.dp,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    CommentRichBody(
                        comment = reply,
                        textStyle = IosTypography.footnote,
                        textColor = colors.content,
                        onImageClick = onImageClick,
                    )
                }
            }
        }

        GlasmioMenu(
            expanded = menuExpanded,
            onExpandedChange = { menuExpanded = it },
            itemCount = menuCount,
            backdrop = sheetBackdrop,
            keepAnchorVisible = true,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 10.dp),
            anchor = { Box(Modifier.size(1.dp)) },
        ) { childBackdrop, close ->
            if (canCopy) {
                GlasmioMenuItem(
                    title = copyLabel,
                    systemName = "doc.on.doc",
                    backdrop = childBackdrop,
                    onClick = {
                        close()
                        clipboard.setText(AnnotatedString(reply.content))
                        AppToastManager.show(copiedText)
                    },
                )
            }
            GlasmioMenuItem(
                title = replyLabel,
                systemName = "arrowshape.turn.up.left",
                backdrop = childBackdrop,
                onClick = {
                    close()
                    onReplyTo(
                        CommentReplyTarget(
                            parentCommentId = parent.id,
                            targetCommentId = reply.id.ifBlank { parent.id },
                            targetNickname = displayName,
                            targetContentPreview = reply.content.ifBlank { emojiFallback },
                        ),
                    )
                },
            )
            if (reply.isSelf && reply.id.isNotBlank()) {
                GlasmioMenuItem(
                    title = deleteLabel,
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
}

/** 评论行下方的小号文字操作（回复 / 展开回复）。 */
@Composable
private fun ReplyAction(
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Text(
        text = label,
        style = IosTypography.caption1,
        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
        color = if (highlighted) colors.accent else colors.secondaryContent,
        modifier = Modifier
            .clip(Capsule())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

/**
 * QQ 音乐评论安全验证可见弹窗：
 * 当 `CommentWriteServer.AddComment` 返回 `VerifyUrl` 时，由用户本人在应用内可见 WebView 完成验证，
 * 完成后点击「已完成，重新发送」（或被动监听官方 `closewebview` 回调）即可自动重发评论。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CommentVerifyWebViewDialog(
    url: String,
    onCompleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(22.dp) }
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val webViewMaxHeight = (screenHeightDp * 0.52f).coerceIn(220f, 380f).dp
    var handled by remember(url) { mutableStateOf(false) }

    fun finish(retry: Boolean) {
        if (handled) return
        handled = true
        if (retry) onCompleted() else onDismiss()
    }

    Dialog(
        onDismissRequest = { finish(retry = false) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(shape)
                .background(if (colors.isDark) Color(0xFF1C1C1E) else Color.White)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.comments_verify_title),
                style = IosTypography.headline,
                fontWeight = FontWeight.Bold,
                color = colors.content,
            )
            Text(
                text = stringResource(R.string.comments_verify_desc),
                style = IosTypography.footnote,
                color = colors.secondaryContent,
            )
            var verifyWebViewRef by remember { mutableStateOf<WebView?>(null) }
            androidx.compose.runtime.DisposableEffect(Unit) {
                onDispose {
                    verifyWebViewRef?.apply {
                        stopLoading()
                        destroy()
                    }
                    verifyWebViewRef = null
                }
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        verifyWebViewRef = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        webChromeClient = object : WebChromeClient() {
                            override fun onCloseWindow(window: WebView?) {
                                post { finish(retry = true) }
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val lower = request?.url?.toString()?.lowercase().orEmpty()
                                if (lower.startsWith("qqmusic://")) {
                                    if (lower.contains("closewebview")) {
                                        post { finish(retry = true) }
                                    }
                                    return true
                                }
                                return false
                            }
                        }
                        loadUrl(url)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(webViewMaxHeight)
                    .clip(ContinuousRoundedRectangle(14.dp)),
            )
            val dialogCanvas = if (colors.isDark) Color(0xFF1C1C1E) else Color.White
            val dialogBtnBackdrop = rememberCanvasBackdrop { drawRect(dialogCanvas) }
            CompositionLocalProvider(
                LocalIosToolbarActionGroup provides null,
                LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
            ) {
                BottomNavigationContact(
                    backdrop = dialogBtnBackdrop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                ) {
                    GlassSurface(
                        onClick = { finish(retry = false) },
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        backdrop = dialogBtnBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.content,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))
                    GlassSurface(
                        onClick = { finish(retry = true) },
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        navigationSurfaceColor = colors.accent.copy(alpha = 0.22f),
                        backdrop = dialogBtnBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier
                            .weight(1.3f)
                            .height(44.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.comments_verify_done),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun relativeTimeText(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return ""
    val relative = TimeUtils.formatRelativeTime(epochSeconds)
    val isChinese = Locale.getDefault().language == Locale.CHINESE.language
    return when (relative) {
        TimeUtils.RelativeTime.JustNow -> stringResource(R.string.comments_time_just_now)
        is TimeUtils.RelativeTime.Minutes -> stringResource(R.string.comments_time_minutes, relative.value)
        is TimeUtils.RelativeTime.Hours -> stringResource(R.string.comments_time_hours, relative.value)
        is TimeUtils.RelativeTime.Days -> stringResource(R.string.comments_time_days, relative.value)
        is TimeUtils.RelativeTime.SameYearDate -> {
            val monthText = if (isChinese) relative.month.toString() else TimeUtils.shortEnglishMonth(relative.month)
            stringResource(R.string.comments_time_same_year_date, monthText, relative.day)
        }
        is TimeUtils.RelativeTime.FullDate -> {
            val monthText = if (isChinese) relative.month.toString() else TimeUtils.shortEnglishMonth(relative.month)
            stringResource(R.string.comments_time_full_date, monthText, relative.day, relative.year)
        }
    }
}
