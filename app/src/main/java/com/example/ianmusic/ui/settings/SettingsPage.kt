package com.example.ianmusic.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.example.ianmusic.ui.components.LiquidButton
import com.example.ianmusic.ui.components.LiquidIconButton
import com.example.ianmusic.ui.components.LiquidToggle
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.imageLoader
import com.example.ianmusic.R
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring

@Composable
fun SettingsPage(
    onBack: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current

    val savedCookie by viewModel.savedCookie.collectAsState(initial = "")
    val themeMode by viewModel.themeMode.collectAsState(initial = "system")
    val audioQuality by viewModel.audioQuality.collectAsState(initial = "high")
    val gaplessPlayback by viewModel.gaplessPlayback.collectAsState(initial = true)
    val showTranslation by viewModel.showTranslation.collectAsState(initial = true)

    var cookieInput by remember { mutableStateOf("") }
    var showQQLogin by remember { mutableStateOf(false) }

    LaunchedEffect(savedCookie) {
        if (cookieInput.isEmpty() && savedCookie.isNotEmpty()) {
            cookieInput = savedCookie
        }
    }

    if (showQQLogin) {
        QQLoginScreen(
            onCookieIntercepted = { cookie ->
                cookieInput = cookie
                viewModel.saveCookie(cookie)
                com.example.ianmusic.ui.components.AppToastManager.show("Cookie 已保存")
                showQQLogin = false
            },
            onClose = { showQQLogin = false }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 顶部栏：和应用其他页面统一的大标题风格
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .statusBarsPadding(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidIconButton(
                onClick = onBack,
                backdrop = LocalGlassBackdrop.current,
                size = 40.dp
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "返回",
                    tint = IanMusicTheme.extendedColors.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "设置",
                style = IanMusicTypography.LargeTitle,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp)
        ) {
            // 播放与音质
            item {
                SettingsSection(title = "播放与音质") {
                    SettingsGroupCard {
                        // 音质选择 — 胶囊分段控件
                        SettingsRowWithIcon(
                            icon = Icons.Outlined.HighQuality,
                            iconColor = Color(0xFFF59E0B),
                            title = "音质选择"
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        AppleSegmentedPicker(
                            options = listOf("standard" to "标准", "high" to "高品", "lossless" to "无损"),
                            selectedId = audioQuality,
                            onSelected = { viewModel.saveAudioQuality(it) }
                        )
                        SettingsDivider()
                        // 无缝播放
                        SettingsToggleRow(
                            icon = Icons.Outlined.SkipNext,
                            iconColor = Color(0xFF3B82F6),
                            title = "无缝播放",
                            description = "歌曲之间无缝衔接",
                            isChecked = gaplessPlayback,
                            onToggle = { viewModel.saveGaplessPlayback(it) }
                        )
                        SettingsDivider()
                        // 歌词翻译
                        SettingsToggleRow(
                            icon = Icons.Outlined.Translate,
                            iconColor = Color(0xFF10B981),
                            title = "歌词翻译",
                            description = "显示歌词的中文翻译（如有）",
                            isChecked = showTranslation,
                            onToggle = { viewModel.saveShowTranslation(it) }
                        )
                    }
                }
            }

            // 外观
            item {
                SettingsSection(title = "外观") {
                    SettingsGroupCard {
                        ThemeOptionRow(
                            icon = Icons.Outlined.SettingsBrightness,
                            iconColor = Color(0xFF8B5CF6),
                            title = "跟随系统",
                            isSelected = themeMode == "system",
                            onClick = { viewModel.saveThemeMode("system") }
                        )
                        SettingsDivider()
                        ThemeOptionRow(
                            icon = Icons.Outlined.LightMode,
                            iconColor = Color(0xFFEAB308),
                            title = "浅色模式",
                            isSelected = themeMode == "light",
                            onClick = { viewModel.saveThemeMode("light") }
                        )
                        SettingsDivider()
                        ThemeOptionRow(
                            icon = Icons.Outlined.DarkMode,
                            iconColor = Color(0xFF6366F1),
                            title = "深色模式",
                            isSelected = themeMode == "dark",
                            onClick = { viewModel.saveThemeMode("dark") }
                        )
                    }
                }
            }

            // 存储
            item {
                SettingsSection(title = "存储") {
                    SettingsGroupCard {
                        SettingsActionRow(
                            icon = Icons.Outlined.DeleteOutline,
                            iconColor = Color(0xFFEF4444),
                            title = "清除图片缓存",
                            description = "释放专辑封面占用的空间",
                            onClick = {
                                @OptIn(coil.annotation.ExperimentalCoilApi::class)
                                context.imageLoader.diskCache?.clear()
                                context.imageLoader.memoryCache?.clear()
                                com.example.ianmusic.ui.components.AppToastManager.show("缓存已清除")
                            }
                        )
                        SettingsDivider()
                        SettingsActionRow(
                            icon = Icons.Outlined.History,
                            iconColor = Color(0xFFF59E0B),
                            title = "清除搜索历史",
                            description = "删除所有搜索记录",
                            onClick = {
                                viewModel.clearSearchHistory()
                                com.example.ianmusic.ui.components.AppToastManager.show("搜索历史已清除")
                            }
                        )
                    }
                }
            }

            // 账号与认证
            item {
                SettingsSection(title = "账号与认证") {
                    SettingsGroupCard {
                        SettingsRowWithIcon(
                            icon = Icons.Outlined.Cookie,
                            iconColor = Color(0xFF10B981),
                            title = "QQ 音乐 Cookie"
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = cookieInput,
                            onValueChange = { cookieInput = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            textStyle = IanMusicTypography.Footnote.copy(
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = IanMusicTheme.extendedColors.accent.copy(alpha = 0.5f),
                                unfocusedBorderColor = IanMusicTheme.extendedColors.surfaceTertiary,
                                focusedContainerColor = IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.3f),
                                unfocusedContainerColor = IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.3f),
                                cursorColor = IanMusicTheme.extendedColors.accent
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "从 y.qq.com 登录后获取 Cookie，可解锁 VIP 音质",
                            style = IanMusicTypography.Caption1,
                            color = IanMusicTheme.extendedColors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // 网页登录按钮
                            LiquidButton(
                                onClick = { showQQLogin = true },
                                backdrop = LocalGlassBackdrop.current,
                                surfaceColor = Color.White.copy(0.3f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "网页登录",
                                    style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                                    color = IanMusicTheme.extendedColors.textPrimary
                                )
                            }
                            // 保存按钮
                            LiquidButton(
                                onClick = {
                                    viewModel.saveCookie(cookieInput)
                                    com.example.ianmusic.ui.components.AppToastManager.show("Cookie 已保存")
                                },
                                backdrop = LocalGlassBackdrop.current,
                                tint = IanMusicTheme.extendedColors.accent,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "保存",
                                    style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // 关于
            item {
                SettingsSection(title = "关于") {
                    SettingsGroupCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(IanMusicTheme.extendedColors.surfaceTertiary),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.app_icon),
                                    contentDescription = "App Icon",
                                    modifier = Modifier.size(56.dp),
                                    contentScale = ContentScale.Fit
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Melodix",
                                style = IanMusicTypography.Title3,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        com.example.ianmusic.ui.components.AppToastManager.show("Melodix 已是最新版本 (1.0.0)")
                                    }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = IanMusicTheme.extendedColors.accent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "检查更新 (v1.0.0)",
                                    style = IanMusicTypography.Caption1.copy(fontWeight = FontWeight.SemiBold),
                                    color = IanMusicTheme.extendedColors.accent
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "基于 Jetpack Compose 构建的现代音乐播放器",
                                style = IanMusicTypography.Caption1,
                                color = IanMusicTheme.extendedColors.textSecondary
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp + bottomPadding)) }
        }
    }
}

// ─── 通用组件 ────────────────────────────────────────────────

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = IanMusicTypography.Footnote.copy(fontWeight = FontWeight.SemiBold),
            color = IanMusicTheme.extendedColors.textSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        content()
    }
}

@Composable
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.5f))
            .border(
                0.5.dp,
                IanMusicTheme.extendedColors.surfaceTertiary.copy(alpha = 0.3f),
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        content = content
    )
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = IanMusicTheme.extendedColors.surfaceTertiary.copy(alpha = 0.3f),
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun SettingsIcon(icon: ImageVector, color: Color) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsRowWithIcon(icon: ImageVector, iconColor: Color, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(icon, iconColor)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = IanMusicTypography.Headline,
            color = IanMusicTheme.extendedColors.textPrimary
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    description: String,
    isChecked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onToggle(!isChecked) }
            )
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(icon, iconColor)
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = IanMusicTheme.extendedColors.textPrimary
                )
                Text(
                    text = description,
                    style = IanMusicTypography.Caption1,
                    color = IanMusicTheme.extendedColors.textSecondary
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        val backdrop = LocalGlassBackdrop.current
        if (backdrop != null) {
            LiquidToggle(
                selected = { isChecked },
                onSelect = onToggle,
                backdrop = backdrop
            )
        } else {
            androidx.compose.material3.Switch(
                checked = isChecked,
                onCheckedChange = onToggle,
                colors = androidx.compose.material3.SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = IanMusicTheme.extendedColors.accent,
                    uncheckedThumbColor = IanMusicTheme.extendedColors.textTertiary,
                    uncheckedTrackColor = IanMusicTheme.extendedColors.surfaceTertiary
                )
            )
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIcon(icon, iconColor)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = IanMusicTheme.extendedColors.textPrimary
            )
            Text(
                text = description,
                style = IanMusicTypography.Caption1,
                color = IanMusicTheme.extendedColors.textSecondary
            )
        }
    }
}

@Composable
private fun ThemeOptionRow(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(icon, iconColor)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = IanMusicTypography.Subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = IanMusicTheme.extendedColors.textPrimary
            )
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = IanMusicTheme.extendedColors.accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Apple Music 风格胶囊分段选择器
 */
@Composable
private fun AppleSegmentedPicker(
    options: List<Pair<String, String>>,
    selectedId: String,
    onSelected: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(IanMusicTheme.extendedColors.surfaceTertiary.copy(alpha = 0.4f))
            .padding(3.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val itemWidth = maxWidth / options.size
            val selectedIndex = options.indexOfFirst { it.first == selectedId }.coerceAtLeast(0)

            val animatedOffset by animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.75f,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "segmentOffset"
            )

            // 滑动胶囊
            Box(
                modifier = Modifier
                    .width(itemWidth)
                    .fillMaxHeight()
                    .offset(x = animatedOffset)
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(IanMusicTheme.extendedColors.surfaceSecondary.copy(alpha = 0.9f))
            )

            // 选项文字
            Row(modifier = Modifier.fillMaxSize()) {
                options.forEach { (id, label) ->
                    val selected = id == selectedId
                    val textColor by animateColorAsState(
                        targetValue = if (selected) IanMusicTheme.extendedColors.textPrimary
                        else IanMusicTheme.extendedColors.textSecondary,
                        animationSpec = tween(200),
                        label = "segTextColor"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelected(id) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = IanMusicTypography.Caption1.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = textColor
                        )
                    }
                }
            }
        }
    }
}
