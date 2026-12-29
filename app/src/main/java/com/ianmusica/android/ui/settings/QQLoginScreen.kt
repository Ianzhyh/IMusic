package com.ianmusica.android.ui.settings

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.QQLoginPollState
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedPage
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import org.json.JSONObject

/**
 * 新一代 QQ 音乐四通道登录页：
 * 0. **QQ 扫码**（最稳经典 `ptqrshow` + `ptqrlogin` 纯 HTTP 轮询，支持像素级锐利二维码、一键存相册跳转 QQ 扫一扫 + 网页 QQ 兜底）；
 * 1. **QQ 音乐**（对齐 MeiloX 三步协议：`CreateQRCode` -> 直接跳转 QQ 音乐 App + 断线自重连 MQTT -> `LoginServer.Login` 换取正式凭据）；
 * 2. **手机验证码**（直连 `SendPhoneAuthCode` / `Login`，精准监听官方 `setSecureVerificationStatus(0)` 完成回调后再自动关窗重发）；
 * 3. **微信登录**（`open.weixin.qq.com` 像素级锐利二维码 + 一键保存跳转微信扫一扫）。
 */
@Composable
fun QQLoginScreen(
    onCookieIntercepted: (String) -> Unit,
    onClose: () -> Unit,
    viewModel: QQLoginViewModel = hiltViewModel(),
) {
    val qqScanUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val qqScanPollState by viewModel.pollState.collectAsStateWithLifecycle()
    val phoneState by viewModel.phoneState.collectAsStateWithLifecycle()
    val qqMusicUiState by viewModel.qqMusicUiState.collectAsStateWithLifecycle()
    val qqMusicPollState by viewModel.qqMusicPollState.collectAsStateWithLifecycle()
    val weChatUiState by viewModel.weChatUiState.collectAsStateWithLifecycle()
    val weChatPollState by viewModel.weChatPollState.collectAsStateWithLifecycle()
    val colors = LocalGlassColors.current
    val context = LocalContext.current

    BackHandler(onBack = onClose)

    // 默认首屏即是最稳、最熟悉的「QQ扫码」，一键切换 QQ音乐 / 手机 / 微信
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showQqOAuthDialog by remember { mutableStateOf(false) }
    var showCookieFallback by rememberSaveable { mutableStateOf(false) }
    var manualCookie by rememberSaveable { mutableStateOf("") }

    val handleSuccess: (String) -> Unit = { cookie ->
        onCookieIntercepted(cookie)
        onClose()
    }

    LaunchedEffect(selectedTab) {
        when (selectedTab) {
            0 -> {
                viewModel.stopQQMusicAppAuth()
                viewModel.stopWeChatPolling()
                viewModel.refreshQrAndPoll(handleSuccess)
            }
            1 -> {
                viewModel.stopScanPolling()
                viewModel.stopWeChatPolling()
                viewModel.startQQMusicAppAuth(handleSuccess)
            }
            3 -> {
                viewModel.stopScanPolling()
                viewModel.stopQQMusicAppAuth()
                viewModel.fetchWeChatQrCode(handleSuccess)
            }
            else -> {
                viewModel.stopScanPolling()
                viewModel.stopQQMusicAppAuth()
                viewModel.stopWeChatPolling()
            }
        }
    }

    // 用户跳转 QQ 音乐 App 确认后切回本 App 时，若后台 Socket 被国产 ROM 冻结，自动恢复监听拉取 retained cookies
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (selectedTab == 1) {
            viewModel.resumeQQMusicAppAuthIfNeeded(handleSuccess)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopScanPolling()
            viewModel.stopQQMusicAppAuth()
            viewModel.stopWeChatPolling()
        }
    }

    val loginTitle = stringResource(R.string.qq_login_title)
    val tabItems = listOf(
        0 to stringResource(R.string.login_tab_qq_qr),
        1 to stringResource(R.string.login_tab_qq_quick),
        2 to stringResource(R.string.login_tab_phone_sms),
        3 to stringResource(R.string.login_tab_wechat),
    )

    GlasmioPinnedPage(
        title = loginTitle,
        onNavigateBack = onClose,
        navigateBackContentDescription = stringResource(R.string.player_close),
        collapseProgress = 1f,
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            GlasmioSegmentedControl(
                items = tabItems,
                selected = selectedTab,
                onSelected = { selectedTab = it },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(22.dp))

            when (selectedTab) {
                0 -> ClassicQqQrLoginSection(
                    uiState = qqScanUiState,
                    pollState = qqScanPollState,
                    isExchangingWeb = phoneState.isExchangingOAuth,
                    onSaveAndOpenQq = { viewModel.saveQrAndOpenQQScan(context) },
                    onSaveQr = { viewModel.saveQrToGallery() },
                    onRefreshQr = { viewModel.refreshQrAndPoll(handleSuccess) },
                    onFallbackWebQq = { showQqOAuthDialog = true },
                )

                1 -> QQMusicAppLoginSection(
                    uiState = qqMusicUiState,
                    pollState = qqMusicPollState,
                    onJumpToQQMusic = { viewModel.launchQQMusicDirectAuth(context) },
                    onSaveQr = { viewModel.saveQQMusicQrToGallery() },
                    onRefreshQr = { viewModel.startQQMusicAppAuth(handleSuccess) },
                )

                2 -> PhoneSmsLoginSection(
                    state = phoneState,
                    onPhoneChange = viewModel::onPhoneChanged,
                    onCodeChange = viewModel::onCodeChanged,
                    onSendCode = viewModel::onManualSendCodeRequested,
                    onSubmitLogin = {
                        viewModel.submitPhoneLogin(handleSuccess)
                    },
                )

                else -> WeChatLoginSection(
                    uiState = weChatUiState,
                    pollState = weChatPollState,
                    onSaveAndOpenWeChat = { viewModel.saveAndOpenWeChatScan(context) },
                    onRefreshQr = { viewModel.fetchWeChatQrCode(handleSuccess) },
                )
            }

            Spacer(Modifier.height(26.dp))

            // 底部极简可折叠 Cookie 兜底入口
            Row(
                modifier = Modifier
                    .clip(ContinuousRoundedRectangle(10.dp))
                    .clickable(role = Role.Button) { showCookieFallback = !showCookieFallback }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = stringResource(R.string.login_cookie_fallback_toggle),
                    style = IosTypography.footnote,
                    color = colors.secondaryContent,
                )
                SfIcon(
                    systemName = if (showCookieFallback) "chevron.up" else "chevron.down",
                    contentDescription = null,
                    tint = colors.tertiaryContent,
                    size = 11.dp,
                )
            }

            AnimatedVisibility(visible = showCookieFallback) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlasmioGroupedList {
                        GlasmioTextField(
                            value = manualCookie,
                            onValueChange = { manualCookie = it },
                            placeholder = "uin=...; qm_keyst=...",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GlasmioGroupedTableFooter(stringResource(R.string.settings_qq_cookie_hint))
                    GlasmioButton(
                        onClick = {
                            val trimmed = manualCookie.trim()
                            if (trimmed.isNotEmpty()) {
                                handleSuccess(trimmed)
                            } else {
                                AppToastManager.show("请先粘贴有效的 QQ 音乐 Cookie")
                            }
                        },
                        size = GlasmioButtonSize.Medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            }
        }
    }

    // 安全风控滑块验证弹窗（仅在官方后端票据校验真正通过后才自动关闭并重发）
    phoneState.captchaUrl?.let { securityUrl ->
        SecurityCaptchaWebViewDialog(
            url = securityUrl,
            onCompleted = { viewModel.onCaptchaDismissed(retrySendAfterVerify = true) },
            onDismiss = { viewModel.onCaptchaDismissed(retrySendAfterVerify = false) },
        )
    }

    // 移动版 QQ OAuth 网页兜底弹窗
    if (showQqOAuthDialog) {
        QqQuickOAuthWebViewDialog(
            authUrl = remember { viewModel.buildMobileQqOAuthUrl() },
            onAuthCaptured = { code, cookies ->
                showQqOAuthDialog = false
                viewModel.handleWebAuthResult(code, cookies, handleSuccess)
            },
            onDismiss = { showQqOAuthDialog = false },
        )
    }
}

@Composable
private fun ClassicQqQrLoginSection(
    uiState: QQLoginUiState,
    pollState: QQLoginPollState,
    isExchangingWeb: Boolean,
    onSaveAndOpenQq: () -> Unit,
    onSaveQr: () -> Unit,
    onRefreshQr: () -> Unit,
    onFallbackWebQq: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val qqBlue = Color(0xFF12B7F5)
    val qrCardShape = remember { ContinuousRoundedRectangle(20.dp) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(qqBlue.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "qrcode.viewfinder",
                contentDescription = null,
                tint = qqBlue,
                size = 26.dp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.login_qq_scan_title),
            style = IosTypography.title3,
            fontWeight = FontWeight.Bold,
            color = colors.content,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.login_qq_scan_subtitle),
            style = IosTypography.footnote,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        Spacer(Modifier.height(18.dp))

        // 像素级无插值锐利二维码（FilterQuality.None，告别糊边）
        Box(
            modifier = Modifier
                .size(216.dp)
                .clip(qrCardShape)
                .background(Color.White)
                .clickable(role = Role.Button) {
                    if (pollState is QQLoginPollState.Expired || uiState is QQLoginUiState.Error) {
                        onRefreshQr()
                    }
                }
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (uiState) {
                is QQLoginUiState.Loading -> {
                    IanProgressIndicator(color = qqBlue, size = 28.dp)
                }
                is QQLoginUiState.Error -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = uiState.message,
                            style = IosTypography.footnote,
                            color = colors.destructive,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.login_wechat_refresh),
                            style = IosTypography.footnote,
                            fontWeight = FontWeight.SemiBold,
                            color = qqBlue,
                        )
                    }
                }
                is QQLoginUiState.LoginReady -> {
                    val sharpPainter = remember(uiState.bitmap) {
                        BitmapPainter(uiState.bitmap.asImageBitmap(), filterQuality = FilterQuality.None)
                    }
                    Image(
                        painter = sharpPainter,
                        contentDescription = stringResource(R.string.qq_qr_code),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (pollState is QQLoginPollState.Expired) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.68f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.login_wechat_expired_tap),
                                style = IosTypography.subheadline,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        val statusText = when (pollState) {
            is QQLoginPollState.Waiting -> stringResource(R.string.login_qq_scan_status_waiting)
            is QQLoginPollState.Scanned -> stringResource(R.string.login_qq_scan_status_scanned)
            is QQLoginPollState.Confirming -> stringResource(R.string.login_wechat_status_confirming)
            is QQLoginPollState.Expired -> stringResource(R.string.login_wechat_expired_tap)
            is QQLoginPollState.LoginFailed -> stringResource(R.string.qq_state_login_failed)
            is QQLoginPollState.Done -> stringResource(R.string.login_qq_scan_status_done)
        }
        val statusColor = when (pollState) {
            is QQLoginPollState.Scanned, is QQLoginPollState.Confirming, is QQLoginPollState.Done -> qqBlue
            is QQLoginPollState.Expired, is QQLoginPollState.LoginFailed -> colors.destructive
            else -> colors.secondaryContent
        }
        Text(
            text = statusText,
            style = IosTypography.footnote,
            fontWeight = FontWeight.Medium,
            color = statusColor,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(18.dp))

        GlasmioButton(
            onClick = onSaveAndOpenQq,
            enabled = uiState is QQLoginUiState.LoginReady && pollState !is QQLoginPollState.Confirming,
            emphasis = GlassEmphasis.Prominent,
            size = GlasmioButtonSize.Medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SfIcon("qrcode.viewfinder", null, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.login_qq_scan_save_and_open))
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlasmioButton(
                onClick = onSaveQr,
                enabled = uiState is QQLoginUiState.LoginReady,
                size = GlasmioButtonSize.Small,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.login_qq_scan_save_qr))
            }
            GlasmioButton(
                onClick = onRefreshQr,
                size = GlasmioButtonSize.Small,
                modifier = Modifier.weight(1f),
            ) {
                SfIcon("arrow.clockwise", null, size = 13.dp)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.login_wechat_refresh))
            }
        }

        Spacer(Modifier.height(8.dp))

        GlasmioButton(
            onClick = onFallbackWebQq,
            enabled = !isExchangingWeb,
            size = GlasmioButtonSize.Small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.login_qq_web_fallback))
        }
    }
}

@Composable
private fun PhoneSmsLoginSection(
    state: PhoneLoginUiState,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSendCode: () -> Unit,
    onSubmitLogin: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(colors.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "iphone.gen3",
                contentDescription = null,
                tint = colors.accent,
                size = 28.dp,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.login_phone_title),
            style = IosTypography.title3,
            fontWeight = FontWeight.Bold,
            color = colors.content,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.login_phone_subtitle),
            style = IosTypography.footnote,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(20.dp))

        GlasmioGroupedList {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "+${state.countryCode}",
                    style = IosTypography.body,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.content,
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    GlasmioTextField(
                        value = state.phone,
                        onValueChange = onPhoneChange,
                        placeholder = stringResource(R.string.login_phone_placeholder),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = colors.separator,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    GlasmioTextField(
                        value = state.code,
                        onValueChange = onCodeChange,
                        placeholder = stringResource(R.string.login_sms_code_placeholder),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                GlasmioButton(
                    onClick = onSendCode,
                    enabled = !state.isSendingCode && state.countdownSeconds == 0 && state.phone.length >= 7,
                    size = GlasmioButtonSize.Small,
                ) {
                    when {
                        state.isSendingCode -> IanProgressIndicator(
                            color = colors.content,
                            modifier = Modifier.size(14.dp),
                        )
                        state.countdownSeconds > 0 -> Text("${state.countdownSeconds}s")
                        else -> Text(stringResource(R.string.login_send_code))
                    }
                }
            }
        }

        if (!state.statusMessage.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = state.statusMessage,
                style = IosTypography.footnote,
                color = colors.accent,
                textAlign = TextAlign.Center,
            )
        }
        if (!state.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = state.errorMessage,
                style = IosTypography.footnote,
                color = colors.destructive,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(18.dp))

        GlasmioButton(
            onClick = onSubmitLogin,
            enabled = !state.isLoggingIn && state.phone.length >= 7 && state.code.length >= 4,
            emphasis = GlassEmphasis.Prominent,
            size = GlasmioButtonSize.Medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.isLoggingIn) {
                IanProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(R.string.login_submit_now))
        }
    }
}

@Composable
private fun QQMusicAppLoginSection(
    uiState: QQLoginUiState,
    pollState: QQLoginPollState,
    onJumpToQQMusic: () -> Unit,
    onSaveQr: () -> Unit,
    onRefreshQr: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val qqMusicGreen = Color(0xFF1ECF82)
    val qrCardShape = remember { ContinuousRoundedRectangle(20.dp) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(qqMusicGreen.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "music.note",
                contentDescription = null,
                tint = qqMusicGreen,
                size = 26.dp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.login_qqmusic_direct_title),
            style = IosTypography.title3,
            fontWeight = FontWeight.Bold,
            color = colors.content,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.login_qqmusic_direct_subtitle),
            style = IosTypography.footnote,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        Spacer(Modifier.height(18.dp))

        GlasmioButton(
            onClick = onJumpToQQMusic,
            enabled = uiState is QQLoginUiState.LoginReady && pollState !is QQLoginPollState.Done,
            emphasis = GlassEmphasis.Prominent,
            size = GlasmioButtonSize.Medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SfIcon("arrow.up.right.square.fill", null, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.login_qqmusic_direct_cta))
        }

        Spacer(Modifier.height(16.dp))

        // 像素级无插值锐利二维码（FilterQuality.None，对齐 MeiloX QQMusicQrLogin）
        Box(
            modifier = Modifier
                .size(204.dp)
                .clip(qrCardShape)
                .background(Color.White)
                .clickable(role = Role.Button) {
                    if (pollState is QQLoginPollState.Expired || uiState is QQLoginUiState.Error) {
                        onRefreshQr()
                    }
                }
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (uiState) {
                is QQLoginUiState.Loading -> {
                    IanProgressIndicator(color = qqMusicGreen, size = 26.dp)
                }
                is QQLoginUiState.Error -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = uiState.message,
                            style = IosTypography.footnote,
                            color = colors.destructive,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.login_wechat_refresh),
                            style = IosTypography.footnote,
                            fontWeight = FontWeight.SemiBold,
                            color = qqMusicGreen,
                        )
                    }
                }
                is QQLoginUiState.LoginReady -> {
                    val sharpPainter = remember(uiState.bitmap) {
                        BitmapPainter(uiState.bitmap.asImageBitmap(), filterQuality = FilterQuality.None)
                    }
                    Image(
                        painter = sharpPainter,
                        contentDescription = stringResource(R.string.login_qqmusic_direct_title),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (pollState is QQLoginPollState.Expired) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.68f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.login_wechat_expired_tap),
                                style = IosTypography.subheadline,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        val statusText = when (pollState) {
            is QQLoginPollState.Waiting -> stringResource(R.string.login_qqmusic_status_waiting)
            is QQLoginPollState.Scanned -> stringResource(R.string.login_qqmusic_status_scanned)
            is QQLoginPollState.Confirming -> stringResource(R.string.login_wechat_status_confirming)
            is QQLoginPollState.Expired -> stringResource(R.string.login_wechat_expired_tap)
            is QQLoginPollState.LoginFailed -> stringResource(R.string.qq_state_login_failed)
            is QQLoginPollState.Done -> stringResource(R.string.qq_state_done)
        }
        val statusColor = when (pollState) {
            is QQLoginPollState.Scanned, is QQLoginPollState.Confirming, is QQLoginPollState.Done -> qqMusicGreen
            is QQLoginPollState.Expired, is QQLoginPollState.LoginFailed -> colors.destructive
            else -> colors.secondaryContent
        }
        Text(
            text = statusText,
            style = IosTypography.footnote,
            fontWeight = FontWeight.Medium,
            color = statusColor,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlasmioButton(
                onClick = onSaveQr,
                enabled = uiState is QQLoginUiState.LoginReady,
                size = GlasmioButtonSize.Small,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.login_qq_scan_save_qr))
            }
            GlasmioButton(
                onClick = onRefreshQr,
                size = GlasmioButtonSize.Small,
                modifier = Modifier.weight(1f),
            ) {
                SfIcon("arrow.clockwise", null, size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.login_wechat_refresh))
            }
        }
    }
}

@Composable
private fun WeChatLoginSection(
    uiState: QQLoginUiState,
    pollState: QQLoginPollState,
    onSaveAndOpenWeChat: () -> Unit,
    onRefreshQr: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val weChatGreen = Color(0xFF07C160)
    val qrCardShape = remember { ContinuousRoundedRectangle(20.dp) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(weChatGreen.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "message.fill",
                contentDescription = null,
                tint = weChatGreen,
                size = 26.dp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.login_wechat_title),
            style = IosTypography.title3,
            fontWeight = FontWeight.Bold,
            color = colors.content,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.login_wechat_subtitle),
            style = IosTypography.footnote,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        Spacer(Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .size(216.dp)
                .clip(qrCardShape)
                .background(Color.White)
                .clickable(role = Role.Button) {
                    if (pollState is QQLoginPollState.Expired || uiState is QQLoginUiState.Error) {
                        onRefreshQr()
                    }
                }
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (uiState) {
                is QQLoginUiState.Loading -> {
                    IanProgressIndicator(color = weChatGreen, size = 28.dp)
                }

                is QQLoginUiState.Error -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = uiState.message,
                            style = IosTypography.footnote,
                            color = colors.destructive,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.login_wechat_refresh),
                            style = IosTypography.footnote,
                            fontWeight = FontWeight.SemiBold,
                            color = weChatGreen,
                        )
                    }
                }

                is QQLoginUiState.LoginReady -> {
                    val sharpPainter = remember(uiState.bitmap) {
                        BitmapPainter(uiState.bitmap.asImageBitmap(), filterQuality = FilterQuality.None)
                    }
                    Image(
                        painter = sharpPainter,
                        contentDescription = stringResource(R.string.login_wechat_title),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (pollState is QQLoginPollState.Expired) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.68f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.login_wechat_expired_tap),
                                style = IosTypography.subheadline,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        val statusText = when (pollState) {
            is QQLoginPollState.Waiting -> stringResource(R.string.login_wechat_status_waiting)
            is QQLoginPollState.Scanned -> stringResource(R.string.login_wechat_status_scanned)
            is QQLoginPollState.Confirming -> stringResource(R.string.login_wechat_status_confirming)
            is QQLoginPollState.Expired -> stringResource(R.string.login_wechat_expired_tap)
            is QQLoginPollState.LoginFailed -> stringResource(R.string.login_wechat_failed)
            is QQLoginPollState.Done -> stringResource(R.string.login_wechat_success)
        }
        val statusColor = when (pollState) {
            is QQLoginPollState.Scanned, is QQLoginPollState.Confirming, is QQLoginPollState.Done -> weChatGreen
            is QQLoginPollState.Expired, is QQLoginPollState.LoginFailed -> colors.destructive
            else -> colors.secondaryContent
        }
        Text(
            text = statusText,
            style = IosTypography.footnote,
            fontWeight = FontWeight.Medium,
            color = statusColor,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(18.dp))

        GlasmioButton(
            onClick = onSaveAndOpenWeChat,
            enabled = uiState is QQLoginUiState.LoginReady && pollState !is QQLoginPollState.Confirming,
            emphasis = GlassEmphasis.Prominent,
            size = GlasmioButtonSize.Medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SfIcon("qrcode.viewfinder", null, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.login_wechat_save_and_open))
        }

        Spacer(Modifier.height(10.dp))

        GlasmioButton(
            onClick = onRefreshQr,
            size = GlasmioButtonSize.Medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SfIcon("arrow.clockwise", null, size = 15.dp)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.login_wechat_refresh))
        }
    }
}

/**
 * 腾讯短信安全验证（错误码 20276）可见弹窗：
 * - 由用户本人手动完成滑块校验；
 * - 精准被动监听 `safety_captcha/index.html` 的官方完成回调（仅当后端 `verifyTencentCaptcha`
 *   票据校验通过并调用 `Music.client.open('ui', 'setSecureVerificationStatus', { status: 0 })`
 *   或 `notifyParentClose('verifySuccess')` 时才自动关闭并重发验证码），绝不在 302 跳转或
 *   前端滑块初检阶段误判关闭。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SecurityCaptchaWebViewDialog(
    url: String,
    onCompleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(22.dp) }
    var alreadyHandled by remember(url) { mutableStateOf(false) }

    fun notifyVerifiedOnce() {
        if (alreadyHandled) return
        alreadyHandled = true
        AppToastManager.show("安全验证已通过，正在发送验证码…")
        onCompleted()
    }

    fun notifyCanceledOnce() {
        if (alreadyHandled) return
        alreadyHandled = true
        onDismiss()
    }

    // 仅被动挂接官方 safety_captcha/index.html 的最终结果回调（绝不模拟、干预或绕过任何滑块交互）
    val passiveOfficialHookJs = remember {
        """
        (function() {
            if (window.__ianSafetyHooked) return;
            window.__ianSafetyHooked = true;
            function hookClient(client) {
                if (!client || client.__ianOpenHooked || typeof client.open !== 'function') return;
                client.__ianOpenHooked = true;
                var origOpen = client.open;
                client.open = function(mod, method, params) {
                    try {
                        if (mod === 'ui' && method === 'setSecureVerificationStatus') {
                            var st = params && params.status;
                            if (st === 0 || st === '0') {
                                window.IanCaptchaObserver.onStatus(0);
                            } else if (st === 1 || st === '1') {
                                window.IanCaptchaObserver.onStatus(1);
                            }
                        }
                    } catch (e) {}
                    return origOpen.apply(this, arguments);
                };
            }
            function hookNotifyClose() {
                if (typeof window.notifyParentClose === 'function' && !window.notifyParentClose.__ianHooked) {
                    var origNotify = window.notifyParentClose;
                    var wrapped = function(reason) {
                        try {
                            if (reason === 'verifySuccess') window.IanCaptchaObserver.onStatus(0);
                            else if (reason === 'initiativeClose') window.IanCaptchaObserver.onStatus(1);
                        } catch (e) {}
                        return origNotify.apply(this, arguments);
                    };
                    wrapped.__ianHooked = true;
                    window.notifyParentClose = wrapped;
                }
            }
            function tryHook() {
                if (window.Music && window.Music.client) hookClient(window.Music.client);
                if (window.qqmusicClient) hookClient(window.qqmusicClient);
                hookNotifyClose();
            }
            tryHook();
            var attempts = 0;
            var timer = setInterval(function() {
                tryHook();
                if (++attempts >= 15) clearInterval(timer);
            }, 200);
        })();
        """.trimIndent()
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                text = stringResource(R.string.login_security_verify_title),
                style = IosTypography.headline,
                fontWeight = FontWeight.Bold,
                color = colors.content,
            )
            Text(
                text = stringResource(R.string.login_security_verify_desc),
                style = IosTypography.footnote,
                color = colors.secondaryContent,
            )
            var webViewRef by remember { mutableStateOf<WebView?>(null) }
            DisposableEffect(Unit) {
                onDispose {
                    webViewRef?.apply {
                        stopLoading()
                        removeJavascriptInterface("IanCaptchaObserver")
                        destroy()
                    }
                    webViewRef = null
                }
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onStatus(status: Int) {
                                    post {
                                        if (status == 0) notifyVerifiedOnce()
                                        else if (status == 1) notifyCanceledOnce()
                                    }
                                }
                            },
                            "IanCaptchaObserver",
                        )
                        webChromeClient = object : WebChromeClient() {
                            override fun onCloseWindow(window: WebView?) {
                                post { notifyCanceledOnce() }
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val uri = request?.url ?: return false
                                val target = uri.toString()
                                val lower = target.lowercase()
                                if (lower.startsWith("qqmusic://")) {
                                    if (lower.contains("setsecureverificationstatus")) {
                                        val pJson = runCatching { JSONObject(uri.getQueryParameter("p").orEmpty()) }.getOrNull()
                                        val st = pJson?.optInt("status", -1) ?: -1
                                        if (st == 0) post { notifyVerifiedOnce() }
                                        else if (st == 1) post { notifyCanceledOnce() }
                                    } else if (lower.contains("closewebview")) {
                                        post { notifyCanceledOnce() }
                                    }
                                    return true
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                super.onPageFinished(view, finishedUrl)
                                view?.evaluateJavascript(passiveOfficialHookJs, null)
                            }
                        }
                        loadUrl(url)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(ContinuousRoundedRectangle(14.dp)),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlasmioButton(
                    onClick = { notifyCanceledOnce() },
                    size = GlasmioButtonSize.Medium,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                GlasmioButton(
                    onClick = { notifyVerifiedOnce() },
                    emphasis = GlassEmphasis.Prominent,
                    size = GlasmioButtonSize.Medium,
                    modifier = Modifier.weight(1.3f),
                ) {
                    Text(stringResource(R.string.login_security_verify_done))
                }
            }
        }
    }
}

/**
 * 移动版 QQ OAuth 网页兜底 WebView：
 * - 允许跳转 `wtloginmqq://` / `mqqapi://` / `tim://` 拉起本机手机 QQ 一键授权；
 * - 授权跳回 `y.qq.com` 或携带 `code=` 时自动截获并换取 QQ 音乐正式凭证。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun QqQuickOAuthWebViewDialog(
    authUrl: String,
    onAuthCaptured: (authCode: String?, cookies: Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(22.dp) }
    var captured by remember { mutableStateOf(false) }

    fun collectCookies(): Map<String, String> {
        val cm = CookieManager.getInstance()
        val result = linkedMapOf<String, String>()
        listOf(
            "https://y.qq.com",
            "https://graph.qq.com",
            "https://ui.ptlogin2.qq.com",
            "https://ssl.ptlogin2.qq.com",
            "https://ptlogin2.qq.com",
            "https://qq.com",
        ).forEach { domain ->
            cm.getCookie(domain)?.split(";")?.forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = pair.substring(0, idx).trim()
                    val v = pair.substring(idx + 1).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) result[k] = v
                }
            }
        }
        return result
    }

    fun tryCaptureUrl(url: String): Boolean {
        if (captured) return true
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val code = uri.getQueryParameter("code")
        val cookies = collectCookies()
        val reachedLoginJump = url.contains("graph.qq.com/oauth2.0/login_jump") &&
            !cookies["p_skey"].isNullOrEmpty()
        val isRedirectBack = reachedLoginJump ||
            url.contains("y.qq.com/portal/wx_redirect") ||
            (!code.isNullOrEmpty() && (url.contains("y.qq.com") || url.contains("graph.qq.com"))) ||
            (!cookies["qm_keyst"].isNullOrEmpty() && !cookies["uin"].isNullOrEmpty())
        if (isRedirectBack) {
            captured = true
            onAuthCaptured(code, cookies)
            return true
        }
        return false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 24.dp)
                .clip(shape)
                .background(if (colors.isDark) Color(0xFF1C1C1E) else Color.White)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.login_qq_quick_title),
                    style = IosTypography.headline,
                    fontWeight = FontWeight.Bold,
                    color = colors.content,
                )
                GlasmioButton(
                    onClick = onDismiss,
                    size = GlasmioButtonSize.Small,
                ) {
                    Text(stringResource(R.string.player_close))
                }
            }

            var oauthWebViewRef by remember { mutableStateOf<WebView?>(null) }
            DisposableEffect(Unit) {
                onDispose {
                    oauthWebViewRef?.apply {
                        stopLoading()
                        destroy()
                    }
                    oauthWebViewRef = null
                }
            }
            AndroidView(
                factory = { ctx ->
                    CookieManager.getInstance().setAcceptCookie(true)
                    WebView(ctx).apply {
                        oauthWebViewRef = this
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val target = request?.url?.toString().orEmpty()
                                if (target.isEmpty()) return false
                                if (tryCaptureUrl(target)) return true

                                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                if (scheme != "http" && scheme != "https") {
                                    return try {
                                        val intent = if (scheme == "intent") {
                                            Intent.parseUri(target, Intent.URI_INTENT_SCHEME).apply {
                                                // 加固 intent:// 解析，阻止任意组件/Selector 劫持跳转到私有 Activity
                                                component = null
                                                selector = null
                                                addCategory(Intent.CATEGORY_BROWSABLE)
                                            }
                                        } else {
                                            Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                                                addCategory(Intent.CATEGORY_BROWSABLE)
                                            }
                                        }.apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                        true
                                    } catch (e: Exception) {
                                        Log.w("QQLogin", "无法跳转外部 QQ Scheme: $scheme", e)
                                        AppToastManager.show("未检测到手机 QQ，可直接在页面内输入账号登录")
                                        true
                                    }
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!url.isNullOrEmpty()) {
                                    tryCaptureUrl(url)
                                }
                            }
                        }
                        loadUrl(authUrl)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(460.dp)
                    .clip(ContinuousRoundedRectangle(14.dp)),
            )
        }
    }
}
