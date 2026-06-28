package com.example.ianmusic.ui.settings

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import com.example.ianmusic.ui.components.LiquidIconButton
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import kotlinx.coroutines.isActive

/**
 * QQ 音乐登录界面
 *
 * 通过 WebView 加载 y.qq.com 登录页，用户完成登录后自动提取 Cookie。
 * 支持三种登录方式：
 * 1. QQ 扫码（点击登录按钮后显示二维码，用 QQ 扫描）
 * 2. QQ 号密码登录
 * 3. 手机号登录
 *
 * 登录成功后通过 onCookieIntercepted 回调返回完整 Cookie 字符串。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun QQLoginScreen(
    onCookieIntercepted: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var loginDetected by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("等待登录...") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("QQ 音乐登录", style = IanMusicTypography.Title3) },
                navigationIcon = {
                    LiquidIconButton(
                        onClick = onClose,
                        backdrop = LocalGlassBackdrop.current,
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { padding ->
        LaunchedEffect(loginDetected) {
            if (!loginDetected) {
                while (isActive && !loginDetected) {
                    kotlinx.coroutines.delay(2000)
                    val cookieManager = CookieManager.getInstance()
                    val yqqCookies = cookieManager.getCookie("https://y.qq.com") ?: ""
                    val qqCookies = cookieManager.getCookie("https://qq.com") ?: ""
                    val allCookies = mergeCookies(yqqCookies, qqCookies)
                    val hasUin = allCookies.contains("uin=") || allCookies.contains("wxuin=")
                    val hasKey = allCookies.contains("qqmusic_key=") || allCookies.contains("qm_keyst=")
                            || allCookies.contains("skey=") || allCookies.contains("p_skey=")
                    if (hasUin && hasKey) {
                        loginDetected = true
                        CookieManager.getInstance().flush()
                        onCookieIntercepted(allCookies)
                        break
                    }
                }
            }
        }

        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // 登录提示
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "提示：点击页面上的「登录」按钮，选择扫码或账号密码登录。登录成功后会自动返回。",
                    style = IanMusicTypography.Caption1,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(16.dp)
                )
            }

            // 状态提示
            if (loginDetected) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 8.dp),
                        strokeWidth = 2.dp,
                        color = IanMusicTheme.extendedColors.accent
                    )
                    Text(
                        text = "登录成功，正在获取 Cookie...",
                        style = IanMusicTypography.Caption1,
                        color = IanMusicTheme.extendedColors.accent,
                        modifier = Modifier.padding(start = 32.dp)
                    )
                }
            }

            // WebView 登录
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        // 允许第三方 Cookie（Android 10+ 必须）
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            // 使用桌面端 UA 以获取完整登录页面
                            userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            // 允许文件访问以支持 QQ 登录
                            allowFileAccess = true
                            @Suppress("DEPRECATION")
                            databaseEnabled = true
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString() ?: ""
                                // http/https 在 WebView 内加载
                                if (url.startsWith("http:") || url.startsWith("https:")) {
                                    return false
                                }
                                // 尝试调起 QQ 应用（mqqapi:// 或 intent://）
                                try {
                                    val intent = android.content.Intent.parseUri(
                                        url,
                                        android.content.Intent.URI_INTENT_SCHEME
                                    )
                                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    ctx.startActivity(intent)
                                    return true
                                } catch (e: Exception) {
                                    // QQ 应用未安装或无法调起，继续在 WebView 内登录
                                    e.printStackTrace()
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                // 每次页面加载完成后检查 Cookie
                                val cookieManager = CookieManager.getInstance()
                                val yqqCookies = cookieManager.getCookie("https://y.qq.com") ?: ""
                                val qqCookies = cookieManager.getCookie("https://qq.com") ?: ""
                                val allCookies = mergeCookies(yqqCookies, qqCookies)
                                val hasUin = allCookies.contains("uin=") || allCookies.contains("wxuin=")
                                val hasKey = allCookies.contains("qqmusic_key=") || allCookies.contains("qm_keyst=")
                                        || allCookies.contains("skey=") || allCookies.contains("p_skey=")
                                if (hasUin && hasKey) {
                                    loginDetected = true
                                    CookieManager.getInstance().flush()
                                    onCookieIntercepted(allCookies)
                                }
                            }
                        }

                        // 加载 QQ 音乐首页（含登录入口）
                        loadUrl("https://y.qq.com/")
                    }
                },
                modifier = Modifier.fillMaxSize(),
                onRelease = { webView ->
                    webView.destroy()
                }
            )
        }
    }
}

/**
 * 合并多个域名的 Cookie 字符串，去除重复项
 */
private fun mergeCookies(vararg cookieStrings: String): String {
    val cookieMap = mutableMapOf<String, String>()
    for (cookieStr in cookieStrings) {
        if (cookieStr.isBlank()) continue
        cookieStr.split(";").forEach { pair ->
            val trimmed = pair.trim()
            if (trimmed.isBlank()) return@forEach
            val eqIndex = trimmed.indexOf("=")
            if (eqIndex > 0) {
                val key = trimmed.substring(0, eqIndex).trim()
                val value = trimmed.substring(eqIndex + 1).trim()
                // 后出现的覆盖前面的（优先级更高）
                cookieMap[key] = value
            }
        }
    }
    return cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
}
