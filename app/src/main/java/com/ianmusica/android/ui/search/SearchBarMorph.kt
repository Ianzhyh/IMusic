package com.ianmusica.android.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.ui.components.IanBottomBarHorizontalPadding
import com.ianmusica.android.ui.components.IanNavigationBarSurfaceHeight
import com.ianmusica.android.ui.components.LiquidDropletPresence
import com.ianmusica.android.ui.components.SpringPresets
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalBottomControlContactMemberActive
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.CompactBottomControlIconSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/** 手机端底部悬浮搜索条展开高度（与 `MainScreen` MiniPlayer 基准高度对齐）。 */
internal val PhoneSearchBarExpandedHeight = 50.dp

/** 手机端底部悬浮搜索条左右边距。 */
internal val PhoneSearchBarHorizontalPadding = 16.dp

/** 手机端键盘弹起时，悬浮搜索条底边与软键盘顶部之间的呼吸间距。 */
internal val PhoneSearchBarImeGap = 10.dp

/**
 * 计算悬浮搜索栏 / 手机 MiniPlayer 在搜索页随键盘的实时净抬升像素（上行与下行全程逐帧同步，绝不瞬移）：
 * - 当键盘隐藏（`imeBottomPx <= 0`）：抬升为 0，停靠在底部安全区 `restBottomPx`；
 * - 当键盘平滑弹起或收起（`imeBottomPx > 0`）：控件底边目标位置为 `max(restBottomPx, imeBottomPx + imeGapPx)`，
 *   净抬升 `(imeBottomPx + imeGapPx - restBottomPx).coerceIn(0, maxLiftPx)`。
 * 因为 `restBottomPx >= 20dp > imeGapPx (10dp)`，在 `imeBottomPx == restBottomPx - imeGapPx` 处自然平滑归零，
 * 上行与下行全程 C0 连续无阶跃，同时通过 `maxLiftPx` 封顶防止分屏/悬浮窗把控件顶出屏幕。
 */
internal fun computeSearchImeLiftPx(
    imeBottomPx: Int,
    restBottomPx: Int,
    imeGapPx: Int,
    maxLiftPx: Int,
): Int {
    if (imeBottomPx <= 0 || maxLiftPx <= 0) return 0
    return (imeBottomPx + imeGapPx - restBottomPx).coerceIn(0, maxLiftPx)
}

/** 搜索栏右侧 `✕` 关闭球显隐曲线：收拢前段率先柔滑退场，避免收缩成搜索球时挤撞变形。 */
internal fun searchCancelRevealProgress(progress: Float): Float =
    ((progress - 0.30f) / 0.70f).coerceIn(0f, 1f)

/** 搜索输入框文字与占位符显隐曲线：胶囊展开至足够承载文字时淡入，收缩前段率先清空。 */
internal fun searchContentRevealProgress(progress: Float): Float =
    ((progress - 0.22f) / 0.52f).coerceIn(0f, 1f)

/** 底部导航左侧主胶囊随 `searchMorphProgress` 从屏幕侧边推进/退出的水平位移（与 Glasmio 底栏保持同源）。 */
internal fun computeBottomTabSlideOffsetPx(
    mainBarWidthPx: Float,
    extraClearancePx: Float,
    progress: Float,
    isLtr: Boolean = true,
): Int {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.008f) return 0
    val delta = ((mainBarWidthPx + extraClearancePx) * p).roundToInt()
    return if (isLtr) -delta else delta
}

internal data class PhoneSearchBarMorphFrame(
    val fieldLeftPx: Float,
    val fieldWidthPx: Float,
    val fieldHeightPx: Float,
    val closeLeftPx: Float,
    val closeSizePx: Float,
    val closeReveal: Float,
    val contentReveal: Float,
    val showCloseButton: Boolean,
)

/**
 * 手机端「悬浮搜索胶囊 + ✕ 关闭球 ↔ 底栏右侧 58dp 搜索球」纯数学几何插值：
 * - `progress = 0f`：严格收敛至搜索球坐标（`orbLeftPx`, `orbWidthPx × orbHeightPx`），`showCloseButton = false`；
 * - `progress = 1f`：严格展开至全宽搜索栏（左右 `expandedHorizontalPaddingPx`，中间恒定 `restingGapPx = 8dp` + `closeButtonSizePx`）；
 * - 任意中间帧与同步滑入的左侧底部导航主胶囊保持正向呼吸间隙，零重叠、零压扁。
 */
internal fun computePhoneSearchBarMorphFrame(
    hostWidthPx: Float,
    orbLeftPx: Float,
    orbWidthPx: Float,
    orbHeightPx: Float,
    expandedHorizontalPaddingPx: Float,
    expandedFieldHeightPx: Float,
    closeButtonSizePx: Float,
    restingGapPx: Float,
    progress: Float,
    isLtr: Boolean = true,
): PhoneSearchBarMorphFrame {
    val p = progress.coerceIn(0f, 1f)
    val cancelReveal = searchCancelRevealProgress(p)
    val contentReveal = searchContentRevealProgress(p)
    val orbRightPx = orbLeftPx + orbWidthPx
    val expandedLeftPx = expandedHorizontalPaddingPx
    val expandedRightPx = (hostWidthPx - expandedHorizontalPaddingPx).coerceAtLeast(expandedLeftPx + 1f)

    val outerLeft = lerp(orbLeftPx, expandedLeftPx, p)
    val outerRight = lerp(orbRightPx, expandedRightPx, p)
    val outerWidth = (outerRight - outerLeft).coerceAtLeast(1f)
    val closeSlot = (closeButtonSizePx + restingGapPx) * cancelReveal
    val minFieldWidth = minOf(orbWidthPx, expandedFieldHeightPx).coerceAtLeast(1f)
    val fieldWidth = (outerWidth - closeSlot).coerceAtLeast(minFieldWidth)
    val fieldHeight = lerp(orbHeightPx, expandedFieldHeightPx, p).coerceAtLeast(1f)

    val fieldLeft = if (isLtr) outerLeft else (outerRight - fieldWidth)
    val closeLeft = if (isLtr) (outerRight - closeButtonSizePx) else outerLeft

    return PhoneSearchBarMorphFrame(
        fieldLeftPx = fieldLeft,
        fieldWidthPx = fieldWidth,
        fieldHeightPx = fieldHeight,
        closeLeftPx = closeLeft,
        closeSizePx = closeButtonSizePx,
        closeReveal = cancelReveal,
        contentReveal = contentReveal,
        showCloseButton = cancelReveal > 0.01f,
    )
}

/**
 * 手机端主框架层悬浮搜索栏（位于 `MainScreen` overlay 层，与 `GlasmioNavigationBarWithTrailingItem` 共用同一形变进度）：
 * - 进入搜索页：`morphProgress 0f -> 1f`，从右侧搜索球向左液态舒展为搜索胶囊 + `✕` 关闭球，同时底栏左侧主胶囊向左平滑退场；
 * - 退出搜索页：`morphProgress 1f -> 0f`，搜索胶囊向右收拢成 58dp 液态玻璃搜索球（放大镜自动归心、文案与 `✕` 球顺滑隐退），
 *   同时底栏左侧主胶囊从左侧边同步推入，到达终点零闪烁交接给底栏原生搜索球；
 * - 键盘升降：直接消费实时 `WindowInsets.ime` 布局期 `offset`，上行与下行全程 120Hz 跟手无瞬移。
 */
@Composable
internal fun PhoneFloatingSearchBarOverlay(
    searchViewModel: SearchViewModel,
    isSearchRoute: Boolean,
    isPlayerOpen: Boolean,
    morphProgress: State<Float>,
    showsBottomNavTarget: Boolean,
    restBottomPadding: Dp,
    sourceOrbBoundsInWindow: Rect?,
    backdrop: Backdrop,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val colors = LocalGlassColors.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.roundToPx() }

    val categoriesHint = stringResource(R.string.search_hint)
    val clearText = stringResource(R.string.action_clear)
    val cancelText = stringResource(R.string.action_cancel)

    val focusRequester = remember { FocusRequester() }
    var queryField by remember { mutableStateOf(TextFieldValue(uiState.query, TextRange(uiState.query.length))) }
    var hostOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    val imeInsets = WindowInsets.ime

    LaunchedEffect(uiState.query) {
        if (queryField.text != uiState.query) {
            queryField = TextFieldValue(uiState.query, TextRange(uiState.query.length))
        }
    }

    // 入场弹簧启动后轻量错峰 120ms 再拉起软键盘（配合 620f 高响应弹簧既防首帧争抢又不拖沓），退场立即收键盘清焦点
    LaunchedEffect(isSearchRoute) {
        if (isSearchRoute) {
            if (uiState.query.isBlank()) {
                delay(120L)
                runCatching {
                    focusRequester.requestFocus()
                    keyboard?.show()
                }
            }
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    fun submitQuery(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        queryField = TextFieldValue(trimmed, TextRange(trimmed.length))
        focusManager.clearFocus()
        keyboard?.hide()
        searchViewModel.updateQuery(trimmed)
        searchViewModel.search(trimmed)
    }

    fun closeSearch() {
        focusManager.clearFocus()
        keyboard?.hide()
        onCloseSearch()
    }

    BackHandler(enabled = isSearchRoute && !isPlayerOpen) {
        if (uiState.query.isNotBlank()) {
            queryField = TextFieldValue("")
            searchViewModel.updateQuery("")
        } else {
            closeSearch()
        }
    }

    val isMorphing by remember(morphProgress) {
        derivedStateOf { morphProgress.value in 0.008f..0.992f }
    }
    val closeContactActive = remember(morphProgress) {
        { searchCancelRevealProgress(morphProgress.value) > 0.01f }
    }

    CompositionLocalProvider(
        LocalIosToolbarActionGroup provides null,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
    ) {
        BottomNavigationContact(
            backdrop = backdrop,
            modifier = modifier
                .fillMaxWidth()
                .padding(bottom = restBottomPadding)
                .offset {
                    val imePx = imeInsets.getBottom(this)
                    val restPx = restBottomPadding.roundToPx()
                    val gapPx = PhoneSearchBarImeGap.roundToPx()
                    val barHeightPx = max(
                        PhoneSearchBarExpandedHeight.roundToPx(),
                        IanNavigationBarSurfaceHeight.roundToPx(),
                    )
                    val maxLiftPx = (screenHeightPx - barHeightPx).coerceAtLeast(0)
                    val liftPx = computeSearchImeLiftPx(
                        imeBottomPx = imePx,
                        restBottomPx = restPx,
                        imeGapPx = gapPx,
                        maxLiftPx = maxLiftPx,
                    )
                    IntOffset(0, -liftPx)
                }
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) hostOriginInWindow = coords.positionInWindow()
                }
                .graphicsLayer {
                    val p = morphProgress.value.coerceIn(0f, 1f)
                    // 退回主 Tab 时保持完全不透明直到底栏搜索球零闪烁接替；跳往无底栏详情页时柔和淡出
                    alpha = if (isSearchRoute || showsBottomNavTarget) {
                        1f
                    } else {
                        (p * 1.6f).coerceIn(0f, 1f)
                    }
                },
        ) {
            Layout(
                modifier = Modifier.fillMaxWidth(),
                content = {
                    // Child 0：搜索胶囊（在 p=0 时自然收拢为 58dp×58dp 液态搜索球）
                    GlassSurface(
                        modifier = Modifier.fillMaxSize(),
                        shape = Capsule(),
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        backdrop = backdrop,
                        nativeNavigationFlex = true,
                        cancelPressFeedback = isMorphing,
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            // 放大镜图标：p=0 时精准居中于搜索球，p=1 时平滑过渡至 16dp 左侧起点
                            Box(
                                modifier = Modifier
                                    .size(CompactBottomControlIconSize)
                                    .align(Alignment.CenterStart)
                                    .offset {
                                        val p = morphProgress.value.coerceIn(0f, 1f)
                                        val orbPx = sourceOrbBoundsInWindow
                                            ?.takeIf { isSearchRoute && it.width > 1f }
                                            ?.width
                                            ?: IanNavigationBarSurfaceHeight.toPx()
                                        val iconBoxPx = CompactBottomControlIconSize.toPx()
                                        val centeredStartPx = (orbPx - iconBoxPx) / 2f
                                        val expandedStartPx = 11.dp.toPx()
                                        val xPx = lerp(centeredStartPx, expandedStartPx, p)
                                        IntOffset(xPx.roundToInt(), 0)
                                    }
                                    .graphicsLayer {
                                        val p = morphProgress.value.coerceIn(0f, 1f)
                                        val contentRev = searchContentRevealProgress(p)
                                        val iconScale = lerp(1f, 0.86f, p)
                                        scaleX = iconScale
                                        scaleY = iconScale
                                        alpha = lerp(1f, 0.65f, contentRev)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon(
                                    symbol = SfSymbol.Search,
                                    contentDescription = null,
                                    tint = colors.content,
                                    size = CompactBottomControlIconSize,
                                    fontSize = 16.sp,
                                    weight = FontWeight.Medium,
                                    fontFeatureSettings = "'ss16' 1",
                                    fitGlyphToBounds = false,
                                )
                            }

                            // 输入框 + 清除球（随展开进度平滑显隐，避免在窄球形态下折行裁切）
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 44.dp, end = 14.dp)
                                    .graphicsLayer {
                                        alpha = searchContentRevealProgress(morphProgress.value)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicTextField(
                                        value = queryField,
                                        onValueChange = { next ->
                                            queryField = next
                                            searchViewModel.updateQuery(next.text)
                                        },
                                        enabled = isSearchRoute,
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
                                    visible = queryField.text.isNotEmpty() && isSearchRoute,
                                    expandFromEnd = true,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) {
                                                queryField = TextFieldValue("")
                                                searchViewModel.updateQuery("")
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
                    }

                    // Child 1：右侧 50dp `✕` 关闭球（过渡缩球前段率先柔和隐退并停用接触体成员）
                    CompositionLocalProvider(
                        LocalBottomControlContactMemberActive provides closeContactActive,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(PhoneSearchBarExpandedHeight)
                                .graphicsLayer {
                                    val reveal = searchCancelRevealProgress(morphProgress.value)
                                    alpha = reveal
                                    val s = 0.62f + 0.38f * reveal
                                    scaleX = s
                                    scaleY = s
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            GlasmioIconButton(
                                onClick = ::closeSearch,
                                enabled = isSearchRoute,
                                size = PhoneSearchBarExpandedHeight,
                                backdrop = backdrop,
                                style = GlassSurfaceStyle.Navigation,
                                nativeNavigationFlex = true,
                            ) {
                                SfIcon(
                                    symbol = SfSymbol.Close,
                                    contentDescription = cancelText,
                                    tint = colors.content,
                                    size = 18.dp,
                                )
                            }
                        }
                    }
                },
            ) { measurables, constraints ->
                val hostW = constraints.maxWidth.coerceAtLeast(1)
                val restingOrbPx = IanNavigationBarSurfaceHeight.toPx()
                val bottomBarPadPx = IanBottomBarHorizontalPadding.toPx()
                val expandedPadPx = PhoneSearchBarHorizontalPadding.toPx()
                val expandedHeightPx = PhoneSearchBarExpandedHeight.toPx()
                val gapPx = SpringPresets.LiquidContactRestingGap.toPx()

                // 退场回主 Tab 时底栏已恢复展开态（58dp 搜索球），固定瞄准展开态球位实现亚像素对齐；
                // 入场时若刚从紧凑滚动态点开搜索球，则直接使用实测球尺寸/位置无缝起跳。
                val measuredSource = sourceOrbBoundsInWindow
                    ?.takeIf { isSearchRoute && it.width > 1f && it.height > 1f && it.left.isFinite() }
                val orbW = measuredSource?.width ?: restingOrbPx
                val orbH = measuredSource?.height ?: restingOrbPx
                val fallbackOrbLeft = if (isLtr) hostW - bottomBarPadPx - orbW else bottomBarPadPx
                val orbLeft = if (measuredSource != null) {
                    (measuredSource.left - hostOriginInWindow.x).coerceIn(0f, (hostW - orbW).coerceAtLeast(0f))
                } else {
                    fallbackOrbLeft
                }

                val frame = computePhoneSearchBarMorphFrame(
                    hostWidthPx = hostW.toFloat(),
                    orbLeftPx = orbLeft,
                    orbWidthPx = orbW,
                    orbHeightPx = orbH,
                    expandedHorizontalPaddingPx = expandedPadPx,
                    expandedFieldHeightPx = expandedHeightPx,
                    closeButtonSizePx = expandedHeightPx,
                    restingGapPx = gapPx,
                    progress = morphProgress.value,
                    isLtr = isLtr,
                )

                val envelopeH = max(restingOrbPx, expandedHeightPx).roundToInt().coerceAtLeast(1)
                val fieldW = frame.fieldWidthPx.roundToInt().coerceIn(1, hostW)
                val fieldH = frame.fieldHeightPx.roundToInt().coerceIn(1, envelopeH)
                val fieldPlaceable = measurables[0].measure(Constraints.fixed(fieldW, fieldH))

                val closeSize = frame.closeSizePx.roundToInt().coerceAtLeast(1)
                val closePlaceable = measurables[1].measure(Constraints.fixed(closeSize, closeSize))

                layout(hostW, envelopeH) {
                    fieldPlaceable.place(
                        x = frame.fieldLeftPx.roundToInt(),
                        y = envelopeH - fieldH,
                    )
                    if (frame.showCloseButton) {
                        closePlaceable.place(
                            x = frame.closeLeftPx.roundToInt(),
                            y = envelopeH - closeSize,
                        )
                    }
                }
            }
        }
    }
}
