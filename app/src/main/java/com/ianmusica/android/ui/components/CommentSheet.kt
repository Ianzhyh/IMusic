package com.ianmusica.android.ui.components

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.Comment
import com.ianmusica.android.domain.CommentSortType
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.ui.main.CommentReplyTarget
import com.ianmusica.android.ui.main.CommentUiState
import com.ianmusica.android.ui.main.CommentViewModel
import com.ianmusica.android.utils.TimeUtils
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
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
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState
import kotlinx.coroutines.launch
import kotlin.math.abs

/** QQ 音乐行内表情标记，例如 `[em]e400822[/em]`。 */
private val QqInlineEmojiRegex = Regex("""\[em](e\d+)\[/em]""")

/**
 * 歌曲评论面板（基于 [GlasmioBottomSheet] + 液态玻璃回复引用条 + 悬浮输入栏 + 完整楼中楼与表情）：
 * - 抽屉本体锁高（仅避让状态栏），`WindowInsets.ime` 仅在底部组合器布局期 `offset` 与列表尾占位消费（零重组）；
 * - 点击主评论或楼中楼任意回复时，自动弹起输入栏与软键盘，并在输入栏上方 `6.dp` 弹性冒出液态玻璃引用条；
 * - 完整渲染 `\n` 换行、QQ 行内 `[em]e...[/em]` 表情、`EmoPic` 表情贴图、`Pic` 配图与楼中楼用户头像/点赞；
 * - 命中 QQ 安全验证 `VerifyUrl` 时弹出应用内可见验证窗，验证完成后自动重发。
 */
@Composable
fun CommentSheet(
    songmid: String,
    songTitle: String,
    viewModel: CommentViewModel,
    onDismiss: () -> Unit,
    currentUserNickname: String = "",
    currentUserAvatarUrl: String = "",
) {
    LaunchedEffect(songmid) { viewModel.load(songmid) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sortType by viewModel.sortType.collectAsStateWithLifecycle()
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val listState = key(songmid, sortType) { rememberLazyListState() }
    val scrollEdge = rememberGlasmioHeaderScrollEdgeState(listState)
    val colors = LocalGlassColors.current
    val commentsTitle = stringResource(R.string.comments_title)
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
            // 等待引用条开始入场一帧后再聚焦，避免与主线程首帧布局争抢
            withFrameNanos { }
            runCatching {
                composerFocusRequester.requestFocus()
                keyboard?.show()
            }
        }
    }

    // 抽屉内部专属三层光学背板：供顶栏排序菜单、回复引用条与悬浮输入栏共享，绝不采样背后播放页
    val listBackdrop = rememberLayerBackdrop()
    val sheetCanvasColor = colors.groupedBackground
    val baseBackdrop = rememberCanvasBackdrop { drawRect(sheetCanvasColor) }
    val sheetBackdrop = rememberSharedGlassBackdrop(baseBackdrop, listBackdrop)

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
                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                        text = when (val s = state) {
                            is CommentUiState.Success ->
                                if (s.total > 0) stringResource(R.string.comments_count_format, s.total)
                                else songTitle
                            else -> songTitle
                        },
                        style = IosTypography.caption1,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // 推荐 / 最热 / 最新 排序菜单（折射当前抽屉玻璃与列表内容，保持真实液态玻璃透光）
                GlasmioMenu(
                    expanded = sortMenuExpanded,
                    onExpandedChange = { sortMenuExpanded = it },
                    itemCount = CommentSortType.entries.size,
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
                    CommentSortType.entries.forEach { option ->
                        GlasmioMenuItem(
                            title = commentSortLabel(option),
                            systemName = if (sortType == option) "checkmark" else null,
                            backdrop = childBackdrop,
                            onClick = {
                                close()
                                viewModel.setSortType(songmid, option)
                            },
                        )
                    }
                }
            }
        },
    ) {
        val sheetPadding = LocalGlasmioSheetContentPadding.current
        val density = LocalDensity.current
        val successState = state as? CommentUiState.Success
        val isPosting = successState?.isPosting == true || successState?.replyingTo != null

        val imeInsets = WindowInsets.ime
        val restBottomPadding = sheetPadding.calculateBottomPadding() + 10.dp
        var composerAreaHeight by remember { mutableStateOf(56.dp) }
        val listBottomInset = composerAreaHeight + restBottomPadding + 14.dp
        // IME 抬升上界：键盘占满（分屏 / 悬浮窗）时回复栏也必须留在屏幕内
        val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.roundToPx() }

        val statePhase = when (val s = state) {
            is CommentUiState.Loading -> 0
            is CommentUiState.Error -> 1
            is CommentUiState.Success -> if (s.comments.isEmpty()) 2 else 3
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(listBackdrop)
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
                        0 -> CenterBox(sheetPadding, listBottomInset) {
                            IanProgressIndicator(color = colors.content, size = 24.dp)
                        }

                        1 -> CenterBox(sheetPadding, listBottomInset) {
                            Text(
                                text = stringResource(R.string.comments_failed),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                                textAlign = TextAlign.Center,
                            )
                        }

                        2 -> CenterBox(sheetPadding, listBottomInset) {
                            Text(
                                text = stringResource(R.string.comments_empty),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                                textAlign = TextAlign.Center,
                            )
                        }

                        else -> {
                            val s = state as? CommentUiState.Success
                            if (s != null) {
                                CommentList(
                                    listState = listState,
                                    sheetPadding = sheetPadding,
                                    bottomPadding = listBottomInset,
                                    comments = s.comments,
                                    loadingMore = s.loadingMore,
                                    exhausted = s.exhausted,
                                    replies = s.replies,
                                    loadingReplies = s.loadingReplies,
                                    repliesHasMore = s.repliesHasMore,
                                    collapsedReplyIds = s.collapsedReplyIds,
                                    replyErrors = s.replyErrors,
                                    sheetBackdrop = sheetBackdrop,
                                    onLoadMore = { viewModel.loadMore(songmid) },
                                    onToggleLike = { comment, parentId ->
                                        viewModel.toggleLike(songmid, comment, parentId)
                                    },
                                    onToggleReplies = { viewModel.toggleReplies(songmid, it) },
                                    onLoadMoreReplies = { viewModel.loadMoreReplies(songmid, it) },
                                    onReplyTo = { target ->
                                        replyTarget = target
                                        replyFocusTrigger++
                                    },
                                    onDeleteComment = { comment, parentId ->
                                        viewModel.deleteComment(songmid, comment, parentId)
                                    },
                                    onImageClick = { url, title ->
                                        viewerMedia = url to title.ifBlank { songTitle }
                                    },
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
                    .offset {
                        // 净抬升 = 键盘遮挡高度 - 已施加的抽屉底部安全区；
                        // 按屏幕高度钳位，杜绝分屏 / 悬浮窗下键盘占满时回复栏被顶出屏幕顶部。
                        val imePx = imeInsets.getBottom(this)
                        val restPx = sheetPadding.calculateBottomPadding().roundToPx()
                        val maxLiftPx = (screenHeightPx - composerAreaHeight.roundToPx())
                            .coerceAtLeast(0)
                        val liftPx = (imePx - restPx).coerceIn(0, maxLiftPx)
                        IntOffset(0, -liftPx)
                    }
                    .onSizeChanged { composerAreaHeight = with(density) { it.height.toDp() } },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                var rememberedReplyTarget by remember(songmid) { mutableStateOf<CommentReplyTarget?>(null) }
                if (replyTarget != null) {
                    rememberedReplyTarget = replyTarget
                }
                AnimatedVisibility(
                    visible = replyTarget != null,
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
                            onCancel = { replyTarget = null },
                        )
                    }
                }

                FloatingGlassCommentComposer(
                    value = draftComment,
                    onValueChange = { draftComment = it.take(300) },
                    isPosting = isPosting,
                    backdrop = sheetBackdrop,
                    focusRequester = composerFocusRequester,
                    onSend = ::sendDraft,
                    replyToNickname = replyTarget?.targetNickname.orEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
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

@Composable
private fun commentSortLabel(type: CommentSortType): String = stringResource(
    when (type) {
        CommentSortType.RECOMMEND -> R.string.comment_sort_recommended
        CommentSortType.HOT -> R.string.comment_sort_hot
        CommentSortType.LATEST -> R.string.comment_sort_latest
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
                emphasis = GlassEmphasis.Regular,
                style = GlassSurfaceStyle.Navigation,
                shape = Capsule(),
                navigationSurfaceColor = if (canSend) colors.accent.copy(alpha = 0.16f) else null,
                backdrop = backdrop,
                nativeNavigationFlex = true,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPosting) {
                        IanProgressIndicator(color = colors.accent, size = 18.dp)
                    } else {
                        Text(
                            text = stringResource(
                                if (replyToNickname.isBlank()) R.string.comments_send
                                else R.string.comments_reply_send
                            ),
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canSend) colors.accent else colors.tertiaryContent,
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

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = sheetPadding.calculateTopPadding() + 6.dp,
            bottom = bottomPadding,
        ),
    ) {
        comments.forEachIndexed { index, comment ->
            val cachedReplies = replies[comment.id]
            // 展开态由 collapsedReplyIds 决定：收起时保留缓存（replies 仍在），
            // 所以不能再用「replies 里有 key」推断是否展开。
            val isExpanded = cachedReplies != null && comment.id !in collapsedReplyIds
            val displayReplies = if (isExpanded) cachedReplies!! else comment.previewReplies
            val hasMoreReplies = isExpanded && comment.id in repliesHasMore
            val isLoadingReplies = comment.id in loadingReplies

            item(key = "cm_${comment.id}_$index", contentType = "comment_header") {
                CommentHeaderItem(
                    comment = comment,
                    sheetBackdrop = sheetBackdrop,
                    onToggleLike = { onToggleLike(comment, null) },
                    onReplyTo = onReplyTo,
                    onDelete = { onDeleteComment(comment, null) },
                    onImageClick = { url -> onImageClick(url, comment.nickname) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(180),
                        placementSpec = SpringPresets.liquidDroplet(),
                        fadeOutSpec = tween(140),
                    ),
                )
            }

            if (displayReplies.isNotEmpty()) {
                val seenKeys = HashSet<String>(displayReplies.size)
                displayReplies.forEachIndexed { rIdx, reply ->
                    val rawKey = reply.id.ifBlank { "anon_${reply.nickname}_${reply.timeSeconds}_$rIdx" }
                    val uniquePart = if (seenKeys.add(rawKey)) rawKey else "${rawKey}_$rIdx"
                    val itemKey = "rep_${comment.id}_${index}_$uniquePart"
                    val isFirst = rIdx == 0
                    val isLast = rIdx == displayReplies.lastIndex && !hasMoreReplies
                    item(key = itemKey, contentType = "comment_reply") {
                        ReplyCardRow(
                            reply = reply,
                            parent = comment,
                            isFirst = isFirst,
                            isLast = isLast,
                            showTopDivider = rIdx > 0,
                            sheetBackdrop = sheetBackdrop,
                            onToggleLike = { onToggleLike(reply, comment.id) },
                            onReplyTo = onReplyTo,
                            onDelete = { onDeleteComment(reply, comment.id) },
                            onImageClick = { url -> onImageClick(url, reply.nickname) },
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(200),
                                placementSpec = SpringPresets.liquidDroplet(),
                                fadeOutSpec = tween(150),
                            ),
                        )
                    }
                }
            }

            if (hasMoreReplies) {
                item(key = "rep_more_${comment.id}_$index", contentType = "comment_reply_more") {
                    ReplyLoadMoreRow(
                        isFirst = displayReplies.isEmpty(),
                        isLoadingReplies = isLoadingReplies,
                        onLoadMoreReplies = { onLoadMoreReplies(comment) },
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(180),
                            placementSpec = SpringPresets.liquidDroplet(),
                            fadeOutSpec = tween(140),
                        ),
                    )
                }
            }

            item(key = "cact_${comment.id}_$index", contentType = "comment_actions") {
                CommentActionsFooter(
                    comment = comment,
                    isExpanded = isExpanded,
                    isLoadingReplies = isLoadingReplies,
                    replyError = replyErrors[comment.id],
                    showDivider = index < comments.lastIndex,
                    onReplyTo = onReplyTo,
                    onToggleReplies = { onToggleReplies(comment) },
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
        item(key = "comments-ime-spacer", contentType = "ime_spacer") {
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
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
    val pressScale by animateFloatAsState(
        targetValue = if (menuExpanded) 0.985f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "CommentLongPressScale",
    )

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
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
                    Text(
                        text = metaText,
                        style = IosTypography.caption1,
                        color = colors.tertiaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    CommentLikeButton(
                        isLiked = comment.isLiked,
                        likedCount = comment.likedCount,
                        onToggle = onToggleLike,
                    )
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

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (avatarUrl.isBlank() && initial.isNotEmpty()) monogramBg else placeholderBg)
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
        if (avatarUrl.isNotBlank()) {
            // 头像图片盖在首字母之上。
            // 关键：不能用 IanAsyncImage —— 它的 loading/error 槽画不透明圆形弧线，
            // 会把底下的首字母和「已加载好的图」都盖住，表现就是折叠态只看到转圈、点展开才出头像。
            // 这里用 AsyncImage（无 loading 槽 → 加载中完全透明，露出底层首字母）+ Crossfade 淡入。
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(avatarUrl)
                    .crossfade(180)
                    .build(),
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
    val inlineContent = remember(emojiCodes) {
        emojiCodes.associateWith { code ->
            InlineTextContent(
                Placeholder(
                    width = 1.28.em,
                    height = 1.28.em,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                )
            ) {
                SubcomposeAsyncImage(
                    model = "https://y.qq.com/mediastyle/global/emoji/img/$code.png",
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        SfIcon(
                            systemName = "face.smiling",
                            contentDescription = null,
                            tint = LocalGlassColors.current.secondaryContent,
                            size = 15.dp,
                        )
                    },
                )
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
    val pressScale by animateFloatAsState(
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
                    scaleX = pressScale
                    scaleY = pressScale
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
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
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
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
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
                    .height(340.dp)
                    .clip(ContinuousRoundedRectangle(14.dp)),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlasmioButton(
                    onClick = { finish(retry = false) },
                    size = GlasmioButtonSize.Medium,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                GlasmioButton(
                    onClick = { finish(retry = true) },
                    emphasis = GlassEmphasis.Prominent,
                    size = GlasmioButtonSize.Medium,
                    modifier = Modifier.weight(1.3f),
                ) {
                    Text(stringResource(R.string.comments_verify_done))
                }
            }
        }
    }
}

@Composable
private fun relativeTimeText(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return ""
    val diffSec = (System.currentTimeMillis() / 1000L - epochSeconds).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> stringResource(R.string.comments_time_just_now)
        diffSec < 3600L -> stringResource(R.string.comments_time_minutes, (diffSec / 60L).toInt())
        diffSec < 86400L -> stringResource(R.string.comments_time_hours, (diffSec / 3600L).toInt())
        else -> stringResource(R.string.comments_time_days, (diffSec / 86400L).toInt())
    }
}
