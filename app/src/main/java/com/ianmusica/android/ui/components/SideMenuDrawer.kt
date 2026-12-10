package com.ianmusica.android.ui.components

import com.ianmusica.android.ui.icons.IanIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.theme.Corners
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.theme.isLightThemeNow
import io.github.neoruaa.glasmio.glass.render.Backdrop
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import android.widget.Toast

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton

import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.launch
import android.os.Build
import com.ianmusica.android.BuildConfig
import com.ianmusica.android.R

private fun getCacheSize(context: android.content.Context): String {
    var size: Long = 0
    val cacheDir = context.cacheDir
    if (cacheDir != null && cacheDir.isDirectory) {
        size = cacheDir.walkTopDown().map { it.length() }.sum()
    }
    return String.format(java.util.Locale.US, "%.2f MB", size / 1024f / 1024f)
}

@Composable
fun SideMenuDrawer(
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToDownloads: () -> Unit = {},
    /**
     * 清缓存。由调用方通过 `MediaDownloadCache.clearAll()` 实现。
     *
     * 这里**不能**自己 `context.cacheDir.deleteRecursively()`：
     * `cacheDir/media` 是正在使用的 Media3 SimpleCache 目录（内含打开的 SQLite 索引），
     * 从文件系统直接删会让索引指向不存在的文件，之后播放读缓存就会出错。
     */
    onClearCache: () -> Unit = {},
    onSleepTimerClick: () -> Unit,
    onClose: () -> Unit,
    backdrop: Backdrop,
    drawerOffsetProvider: () -> Float = { 0f },
    modifier: Modifier = Modifier
) {
    // 用 App 的语义色令牌，而不是纯黑/纯白：
    // 其它页面用的是 extendedColors.textPrimary(#0F172A / #F8FAFC)，
    // 侧边栏如果直接上纯白，切换页面时文字会有可见的色差（割裂感）。
    val contentColor = IanMusicTheme.extendedColors.textPrimary
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheSizeStr by remember { mutableStateOf("0.00 MB") }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showEasterEgg by remember { mutableStateOf(false) }

    val aboutTitle = stringResource(R.string.side_menu_about_title)
    val aboutDesc = stringResource(R.string.side_menu_about_description)
    val confirmText = stringResource(R.string.action_confirm)
    val easterEggWhatAreYouClicking = stringResource(R.string.easter_egg_what_are_you_clicking)
    val easterEggDevModeRemaining = stringResource(R.string.easter_egg_dev_mode_remaining)
    val themeDarkTitle = stringResource(R.string.settings_theme_dark)
    val themeSystemText = stringResource(R.string.settings_theme_system)
    val themeOnText = stringResource(R.string.settings_theme_on)
    val themeOffText = stringResource(R.string.settings_theme_off)
    val clearCacheTitle = stringResource(R.string.side_menu_clear_cache)
    val cacheClearedText = stringResource(R.string.side_menu_cache_cleared)
    val backupRestoreTitle = stringResource(R.string.side_menu_backup_restore)
    val featureComingText = stringResource(R.string.side_menu_feature_coming)
    val sleepTimerTitleText = stringResource(R.string.sleep_timer_title)
    val aboutText = stringResource(R.string.side_menu_about)
    val settingsText = stringResource(R.string.nav_settings)
    val moreText = stringResource(R.string.side_menu_more)

    LaunchedEffect(Unit) {
        val size = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            getCacheSize(context)
        }
        cacheSizeStr = size
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text(aboutTitle, style = IanMusicTypography.Headline) },
            text = {
                var clickCount by remember { mutableStateOf(0) }
                var currentToast by remember { mutableStateOf<Toast?>(null) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    clickCount++
                                    currentToast?.cancel()
                                    if (clickCount >= 7) {
                                        currentToast = Toast.makeText(context, easterEggWhatAreYouClicking, Toast.LENGTH_SHORT)
                                        currentToast?.show()
                                        clickCount = 0
                                        showAboutDialog = false
                                        showEasterEgg = true
                                    } else if (clickCount >= 3) {
                                        currentToast = Toast.makeText(context, String.format(easterEggDevModeRemaining, 7 - clickCount), Toast.LENGTH_SHORT)
                                        currentToast?.show()
                                    }
                                }
                            )
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_brand_version, BuildConfig.VERSION_NAME),
                            style = IanMusicTypography.Body.copy(
                                color = IanMusicTheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = aboutDesc,
                        style = IanMusicTypography.Body,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text(confirmText, color = IanMusicTheme.primary) }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showEasterEgg) {
        DisposableEffect(Unit) {
            val mp = android.media.MediaPlayer.create(context, com.ianmusica.android.R.raw.nailong_laugh)
            mp?.start()
            onDispose {
                mp?.stop()
                mp?.release()
            }
        }

        AlertDialog(
            onDismissRequest = {
                showEasterEgg = false
            },
            confirmButton = {},
            text = {
                val imageLoader = coil.ImageLoader.Builder(context)
                    .components {
                        if (Build.VERSION.SDK_INT >= 28) {
                            add(ImageDecoderDecoder.Factory())
                        } else {
                            add(GifDecoder.Factory())
                        }
                    }
                    .build()

                androidx.compose.foundation.Image(
                    painter = rememberAsyncImagePainter(
                        ImageRequest.Builder(context)
                            .data(com.ianmusica.android.R.drawable.nailong_easter_egg)
                            .build(),
                        imageLoader = imageLoader
                    ),
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                )
            },
            containerColor = Color.Transparent,
            modifier = Modifier.fillMaxWidth()
        )
    }

    val isLight = isLightThemeNow()
    val drawerBackdrop = rememberIanDrawerBackdrop(
        baseBackdrop = backdrop,
        offsetProvider = drawerOffsetProvider
    )
    val drawerTint = if (isLight) {
        MelodixColors.LightGlassBgHeavy.copy(alpha = 0.6f)
    } else {
        Color.White.copy(alpha = 0.05f) // 彻底去掉暗色模式自带的厚重黑色底色，使用通透轻盈的微白磨砂光泽
    }

    // The drawer container
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(320.dp)
            .glassSurface(
                backdrop = drawerBackdrop,
                shape = RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp),
                role = GlassRole.Sheet,
                tint = drawerTint
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 边到边显示下必须用真实窗口 insets：
                // 之前是硬编码 top = 48.dp，在状态栏更高的机型上内容会被压住，
                // 在有灵动岛/挖孔的机型上又会顶进状态栏。
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp, bottom = 8.dp)
        ) {
            // Menu Items
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Corners.xl))
                            .background(IanMusicTheme.extendedColors.surfaceHover)
                    ) {
                        DrawerMenuItem(
                            icon = IanIcons.DarkMode,
                            title = themeDarkTitle,
                            subtitle = if (themeMode == "system") themeSystemText else if (themeMode == "dark") themeOnText else themeOffText,
                            contentColor = contentColor,
                            onClick = {
                                val nextMode = when (themeMode) {
                                    "system" -> "dark"
                                    "dark" -> "light"
                                    else -> "system"
                                }
                                onThemeModeChange(nextMode)
                            }
                        )
                    }
                }
                
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Corners.xl))
                            .background(IanMusicTheme.extendedColors.surfaceHover)
                    ) {
                        DrawerMenuItem(
                            icon = IanIcons.Download,
                            title = stringResource(R.string.offline_merged_title),
                            contentColor = contentColor,
                            onClick = { onNavigateToDownloads() }
                        )
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(IanMusicTheme.extendedColors.separator))
                        DrawerMenuItem(
                            icon = IanIcons.CleaningServices,
                            title = clearCacheTitle,
                            contentColor = contentColor,
                            subtitle = cacheSizeStr,
                            onClick = {
                                onClearCache()
                                // 清完重新测一遍，而不是直接写 "0.00 MB"：
                                // 清缓存走的是 MediaDownloadCache，图片缓存（image_cache）等还在，
                                // 硬编码 0 会显示成假的。
                                scope.launch {
                                    cacheSizeStr = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        getCacheSize(context)
                                    }
                                }
                                Toast.makeText(context, cacheClearedText, Toast.LENGTH_SHORT).show()
                            }
                        )
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(IanMusicTheme.extendedColors.separator))
                        DrawerMenuItem(
                            icon = IanIcons.SettingsBackupRestore,
                            title = backupRestoreTitle,
                            contentColor = contentColor,
                            onClick = {
                                Toast.makeText(context, featureComingText, Toast.LENGTH_SHORT).show()
                            }
                        )
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(IanMusicTheme.extendedColors.separator))
                        DrawerMenuItem(
                            icon = IanIcons.Timer,
                            title = sleepTimerTitleText,
                            contentColor = contentColor,
                            onClick = { onSleepTimerClick() }
                        )
                    }
                }
                
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Corners.xl))
                            .background(IanMusicTheme.extendedColors.surfaceHover)
                    ) {
                        DrawerMenuItem(
                            icon = IanIcons.Info,
                            title = aboutText,
                            contentColor = contentColor,
                            badge = "v1.0",
                            onClick = { showAboutDialog = true }
                        )
                    }
                }
            }

            // Bottom Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // insets 只在这里补一次；之前 LazyColumn 的 bottom=24dp 和
                    // 这里的 navigationBarsPadding 叠加，手势导航机型上会多出一截空白
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(Corners.full)
                        .background(IanMusicTheme.extendedColors.surfaceHover)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { 
                                onClose()
                                onNavigateToSettings() 
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(IanIcons.Settings, contentDescription = null, modifier = Modifier.size(20.dp), tint = IanMusicTheme.extendedColors.icon)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(settingsText, color = IanMusicTheme.extendedColors.textPrimary, style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Bold))
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(Corners.full)
                        .background(IanMusicTheme.extendedColors.surfaceHover)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                // 这个按钮以前只是把抽屉关掉，什么也不做（设置页里也没有对应入口）。
                                // 明确告知「还没做」，别让用户以为是坏了。
                                Toast.makeText(context, featureComingText, Toast.LENGTH_SHORT).show()
                                onClose()
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(IanIcons.GridView, contentDescription = null, modifier = Modifier.size(20.dp), tint = IanMusicTheme.extendedColors.icon)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(moreText, color = IanMusicTheme.extendedColors.textPrimary, style = IanMusicTypography.Body.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerMenuItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    contentColor: Color,
    onClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = contentColor.copy(alpha = 0.8f),
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = IanMusicTypography.Body.copy(fontSize = 16.sp),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.weight(1f))
        
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = IanMusicTypography.Caption1,
                color = contentColor.copy(alpha = 0.5f),
                maxLines = 1
            )
        } else if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(Corners.full)
                    // 之前是硬编码的粉色 0xFFE9B3B8，跟主题完全无关
                    .background(IanMusicTheme.primary.copy(alpha = 0.18f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge,
                    style = IanMusicTypography.Caption2.copy(fontWeight = FontWeight.Bold),
                    color = IanMusicTheme.primary
                )
            }
        }
    }
}