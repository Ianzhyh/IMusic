package com.ianmusica.android.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.domain.QQLoginPollState
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.ui.components.LiquidButton
import com.ianmusica.android.ui.components.LiquidIconButton
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QQLoginScreen(
    onCookieIntercepted: (String) -> Unit,
    onClose: () -> Unit
) {
    val viewModel: QQLoginViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pollState by viewModel.pollState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var lastQqScanTime by remember { mutableStateOf(0L) }

    LaunchedEffect(Unit) {
        viewModel.fetchQrCode()
    }

    LaunchedEffect(Unit) {
        viewModel.startPolling { cookie ->
            onCookieIntercepted(cookie)
        }
    }

    // Close screen after login success (matching original delay)
    LaunchedEffect(pollState) {
        if (pollState is QQLoginPollState.Done) {
            delay(1000L)
            onClose()
        }
    }

    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).layerBackdrop(backdrop)
        )
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("QQ 登录", style = IanMusicTypography.Title3) },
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
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (val state = uiState) {
                        is QQLoginUiState.Loading -> {
                            Spacer(Modifier.height(120.dp))
                            CircularProgressIndicator()
                            Spacer(Modifier.height(16.dp))
                            Text("正在获取二维码...", style = IanMusicTypography.Caption1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        is QQLoginUiState.Error -> {
                            Spacer(Modifier.height(120.dp))
                            Text(state.message, style = IanMusicTypography.Body, color = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(16.dp))
                            LiquidButton(onClick = { viewModel.fetchQrCode() }, backdrop = LocalGlassBackdrop.current) { Text("重试") }
                        }
                        is QQLoginUiState.LoginReady -> {
                            Spacer(Modifier.height(24.dp))
                            Image(
                                bitmap = state.bitmap.asImageBitmap(),
                                contentDescription = "登录二维码",
                                modifier = Modifier.size(240.dp)
                            )
                            Spacer(Modifier.height(16.dp))
                            val statusText = when (pollState) {
                                is QQLoginPollState.Waiting -> "等待扫描..."
                                is QQLoginPollState.Scanned -> "已扫描，请在 QQ 中确认"
                                is QQLoginPollState.Confirming -> "正在登录..."
                                is QQLoginPollState.Expired -> "二维码已失效"
                                is QQLoginPollState.LoginFailed -> "登录失败，请重试"
                                is QQLoginPollState.Done -> "登录成功！"
                            }
                            val statusColor = when (pollState) {
                                is QQLoginPollState.Expired -> MaterialTheme.colorScheme.error
                                is QQLoginPollState.LoginFailed -> MaterialTheme.colorScheme.error
                                is QQLoginPollState.Done -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(statusText, style = IanMusicTypography.Body, color = statusColor)
                            if (pollState is QQLoginPollState.Expired || pollState is QQLoginPollState.LoginFailed) {
                                Spacer(Modifier.height(12.dp))
                                LiquidButton(onClick = { viewModel.fetchQrCode() }, backdrop = LocalGlassBackdrop.current) { Text("重新获取二维码") }
                            } else if (pollState !is QQLoginPollState.Done && pollState !is QQLoginPollState.Confirming) {
                                Spacer(Modifier.height(20.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    LiquidButton(onClick = {
                                        viewModel.saveQrToGallery(context)
                                    }, backdrop = LocalGlassBackdrop.current) { Text("保存到相册") }
                                    LiquidButton(onClick = {
                                        val now = System.currentTimeMillis()
                                        if (now - lastQqScanTime > 2000) {
                                            lastQqScanTime = now
                                            viewModel.openQQScan(context)
                                        }
                                    }, backdrop = LocalGlassBackdrop.current) { Text("跳转 QQ 扫一扫") }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "保存二维码后，在 QQ 扫一扫里从相册选择",
                                    style = IanMusicTypography.Caption1,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
