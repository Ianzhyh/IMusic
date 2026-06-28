# Liquid Glass 按钮统一替换实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将项目所有 Material Button/IconButton/自定义 clickable 按钮替换为参考仓库 `AndroidLiquidGlass-kmp` 的 LiquidButton 样式，按原颜色分配 tinted/surface/transparent 三种着色策略。

**Architecture:** 扩展现有 `LiquidButton` 支持 `shape` 参数；新建 `LiquidIconButton` 处理纯图标按钮（正方形、内容居中）。三种样式由 `tint`（Hue 染色+0.75 alpha）/ `surfaceColor`（白雾覆盖）/ 默认（纯玻璃）参数切换，与参考仓库完全一致。所有调用点通过 `LocalGlassBackdrop.current` 获取 backdrop。

**Tech Stack:** Kotlin, Jetpack Compose, kyant backdrop 库（drawBackdrop/vibrancy/blur/lens/InteractiveHighlight）

---

## 着色分配规则

| 原按钮特征 | 目标样式 | 参数 | 文字/图标色 |
|---|---|---|---|
| accent 强调色背景（CTA 主操作） | Tinted | `tint = accent` | 白色 |
| surface/容器色背景（次级操作） | Surface | `surfaceColor = Color.White.copy(0.3f)` | 主题文字色 |
| 透明/无背景（图标按钮、取消、返回） | Transparent | 默认（不传 tint/surfaceColor） | 主题文字色 |
| 已收藏态（accent 图标） | Tinted | `tint = accent` | 白色 |
| 未收藏态（白图标） | Transparent | 默认 | 白色/文字色 |

---

## File Structure

**修改：**
- `app/src/main/java/com/example/ianmusic/ui/components/LiquidButton.kt` — 扩展 shape 参数，新增 LiquidIconButton
- `app/src/main/java/com/example/ianmusic/ui/main/PlayerComponents.kt` — 播放控制 + 顶部按钮
- `app/src/main/java/com/example/ianmusic/ui/library/PlaylistDetailPage.kt` — 返回 + 随机播放
- `app/src/main/java/com/example/ianmusic/ui/components/PlaylistDetailTemplate.kt` — 返回 + 随机播放 + 添加全部
- `app/src/main/java/com/example/ianmusic/ui/settings/SettingsPage.kt` — 返回 + 网页登录 + 保存 Cookie
- `app/src/main/java/com/example/ianmusic/ui/settings/QQLoginScreen.kt` — 关闭
- `app/src/main/java/com/example/ianmusic/ui/library/LibraryPage.kt` — 设置入口 + 删除 + 对话框按钮
- `app/src/main/java/com/example/ianmusic/ui/search/SearchPage.kt` — 清除 + 清空历史 + 重试
- `app/src/main/java/com/example/ianmusic/ui/browse/BrowsePage.kt` — 分类 Chip
- `app/src/main/java/com/example/ianmusic/ui/main/QueueSheet.kt` — 队列上下移
- `app/src/main/java/com/example/ianmusic/ui/components/SongListItem.kt` — 添加到歌单
- `app/src/main/java/com/example/ianmusic/ui/components/SleepTimerDialog.kt` — 取消 + 确定
- `app/src/main/java/com/example/ianmusic/ui/listen/ListenNowPage.kt` — 查看全部（文字按钮）

**不替换：** 列表项 clickable、设置行 clickable、卡片 bounceClick、歌词点击、底部导航（已是玻璃）、分段 Tab、Glance Widget、PlayerComponents.kt:333/534 手势背景区域。

---

## Task 1: 扩展 LiquidButton 并新建 LiquidIconButton

**Files:**
- Modify: `app/src/main/java/com/example/ianmusic/ui/components/LiquidButton.kt`

- [ ] **Step 1: 扩展 LiquidButton 支持 shape 参数**

在 `LiquidButton.kt` 顶部添加 import，并修改函数签名增加 `shape: Shape = CircleShape` 参数。将 `drawBackdrop` 内的 `shape = { CircleShape }` 改为 `shape = { shape }`，fallback 分支的 `.clip(CircleShape)` 改为 `.clip(shape)`。

修改后的签名（替换第 37-46 行）：

```kotlin
@Composable
fun LiquidButton(
    onClick: () -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    shape: Shape = CircleShape,
    content: @Composable RowScope.() -> Unit
) {
```

新增 import（第 29 行 `import androidx.compose.foundation.shape.CircleShape` 之后）：

```kotlin
import androidx.compose.ui.graphics.Shape
```

第 61 行 `shape = { CircleShape }` 改为 `shape = { shape }`。

第 107 行 `.clip(CircleShape)` 改为 `.clip(shape)`。

- [ ] **Step 2: 新建 LiquidIconButton 组件**

在 `LiquidButton.kt` 文件末尾追加 `LiquidIconButton`。它用 `Box` 承载单个图标，正方形尺寸，内容居中，复用相同的 drawBackdrop 玻璃效果与 InteractiveHighlight。

```kotlin
@Composable
fun LiquidIconButton(
    onClick: () -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    shape: Shape = CircleShape,
    size: Dp = 40.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(animationScope = animationScope)
    }

    Box(
        modifier
            .then(
                if (backdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            vibrancy()
                            blur(2f.dp.toPx())
                            lens(12f.dp.toPx(), 24f.dp.toPx())
                        },
                        layerBlock = if (isInteractive) {
                            {
                                val w = size.width
                                val h = size.height
                                if (w > 0f && h > 0f) {
                                    val progress = interactiveHighlight.pressProgress
                                    val scale = lerp(1f, 1f + 4f.dp.toPx() / h, progress)
                                    val maxOffset = size.minDimension
                                    val initialDerivative = 0.05f
                                    val offset = interactiveHighlight.offset
                                    translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
                                    translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)
                                    val maxDragScale = 4f.dp.toPx() / h
                                    val offsetAngle = atan2(offset.y, offset.x)
                                    val maxDim = size.maxDimension
                                    scaleX = scale + maxDragScale * abs(cos(offsetAngle) * offset.x / maxDim) * (w / h).fastCoerceAtMost(1f)
                                    scaleY = scale + maxDragScale * abs(sin(offsetAngle) * offset.y / maxDim) * (h / w).fastCoerceAtMost(1f)
                                }
                            }
                        } else null,
                        onDrawSurface = {
                            if (tint.isSpecified) {
                                drawRect(tint, blendMode = BlendMode.Hue)
                                drawRect(tint.copy(alpha = 0.75f))
                            }
                            if (surfaceColor.isSpecified) {
                                drawRect(surfaceColor)
                            }
                        }
                    )
                } else {
                    Modifier
                        .clip(shape)
                        .drawWithContent {
                            if (tint.isSpecified) {
                                drawRect(tint, blendMode = BlendMode.Hue)
                                drawRect(tint.copy(alpha = 0.75f))
                            }
                            if (surfaceColor.isSpecified) {
                                drawRect(surfaceColor)
                            }
                            drawContent()
                        }
                }
            )
            .clickable(
                interactionSource = null,
                indication = if (isInteractive) null else LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .then(
                if (isInteractive) {
                    Modifier.then(interactiveHighlight.modifier).then(interactiveHighlight.gestureModifier)
                } else Modifier
            )
            .size(size),
        contentAlignment = Alignment.Center,
        content = content
    )
}
```

新增 import（文件顶部 import 区追加）：

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
```

- [ ] **Step 3: 编译验证**

Run: `.\gradlew assembleDebug --no-configuration-cache`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/example/ianmusic/ui/components/LiquidButton.kt
git commit -m "feat: extend LiquidButton with shape param, add LiquidIconButton"
```

---

## Task 2: 替换 PlayerComponents.kt 播放控制按钮

**Files:**
- Modify: `app/src/main/java/com/example/ianmusic/ui/main/PlayerComponents.kt`

按原颜色分配：播放/暂停（核心 CTA，原 `Color.White.copy(0.2/0.35)` 背景）→ Surface；上一首/下一首（原无背景）→ Transparent；重复模式（原无背景）→ Transparent。

- [ ] **Step 1: 替换播放/暂停按钮（约 787 行）**

将原 `Box.clickable`（88dp、CircleShape、`Color.White.copy(0.2f 或 0.35f)` 背景、按下缩放）替换为 `LiquidIconButton`，size=88dp，surfaceColor=`Color.White.copy(0.3f)`。

读取当前 787 行附近代码确认确切实现后，替换为：

```kotlin
LiquidIconButton(
    onClick = { /* 原 onClick 逻辑 */ },
    backdrop = LocalGlassBackdrop.current,
    modifier = Modifier,
    surfaceColor = Color.White.copy(alpha = 0.3f),
    shape = CircleShape,
    size = 88.dp
) {
    Icon(
        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
        contentDescription = if (isPlaying) "暂停" else "播放",
        tint = Color.White,
        modifier = Modifier.size(40.dp)
    )
}
```

- [ ] **Step 2: 替换上一首/下一首按钮（约 765、841 行）**

将原 `Box.clickable`（64dp、无背景、按下缩放 0.95）替换为 `LiquidIconButton`，size=64dp，transparent（不传 tint/surfaceColor）。

```kotlin
LiquidIconButton(
    onClick = { /* 原 onClick */ },
    backdrop = LocalGlassBackdrop.current,
    size = 64.dp
) {
    Icon(
        imageVector = Icons.Filled.SkipPrevious,
        contentDescription = "上一首",
        tint = Color.White,
        modifier = Modifier.size(32.dp)
    )
}
```

下一首同理，图标换 `Icons.Filled.SkipNext`。

- [ ] **Step 3: 替换重复模式按钮（约 858 行）**

将原 `Box.bounceClick`（48dp、RoundedCornerShape(8.dp)、无背景）替换为 `LiquidIconButton`，size=48dp，transparent，shape=`RoundedCornerShape(8.dp)`。

```kotlin
LiquidIconButton(
    onClick = { /* 原 onClick */ },
    backdrop = LocalGlassBackdrop.current,
    size = 48.dp,
    shape = RoundedCornerShape(8.dp)
) {
    Icon(
        imageVector = repeatIcon,
        contentDescription = "重复模式",
        tint = if (repeatMode != REPEAT_MODE_OFF) accent else Color.White.copy(0.5f),
        modifier = Modifier.size(24.dp)
    )
}
```

- [ ] **Step 4: 移除旧的 bounceClick/按下缩放相关 import（如不再使用）**

确认 `BounceClick`、`graphicsLayer` 缩放等是否在该文件其他地方仍被使用，若无则移除 import。

- [ ] **Step 5: 编译验证**

Run: `.\gradlew assembleDebug --no-configuration-cache`
Expected: BUILD SUCCESSFUL

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/example/ianmusic/ui/main/PlayerComponents.kt
git commit -m "feat: replace playback control buttons with LiquidIconButton"
```

---

## Task 3: 替换 PlayerComponents.kt 顶部图标按钮

**Files:**
- Modify: `app/src/main/java/com/example/ianmusic/ui/main/PlayerComponents.kt`

- [ ] **Step 1: 替换收藏按钮（约 579 行）**

原 `IconButton`（28dp，tint = accent 已收藏 / Color.White 未收藏）。已收藏→Tinted(accent)，未收藏→Transparent。

```kotlin
LiquidIconButton(
    onClick = { /* 原 onClick */ },
    backdrop = LocalGlassBackdrop.current,
    tint = if (isFavorite) accent else Color.Unspecified,
    size = 40.dp
) {
    Icon(
        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
        contentDescription = "收藏",
        tint = if (isFavorite) Color.White else Color.White,
        modifier = Modifier.size(24.dp)
    )
}
```

- [ ] **Step 2: 替换更多按钮（约 593 行）**

原 `IconButton`（MoreHoriz，tint=Color.White，28dp）→ Surface（次要操作）。

```kotlin
LiquidIconButton(
    onClick = { /* 原 onClick */ },
    backdrop = LocalGlassBackdrop.current,
    surfaceColor = Color.White.copy(0.3f),
    size = 40.dp
) {
    Icon(Icons.Filled.MoreHoriz, "更多", tint = Color.White, modifier = Modifier.size(24.dp))
}
```

- [ ] **Step 3: 替换歌词/队列按钮（约 685、706 行）**

原 `IconButton`（24dp，tint=Color.White 或 0.5f）→ Transparent。

```kotlin
LiquidIconButton(
    onClick = { /* 原 onClick */ },
    backdrop = LocalGlassBackdrop.current,
    size = 40.dp
) {
    Icon(Icons.Filled.Lyrics, "歌词", tint = Color.White.copy(0.7f), modifier = Modifier.size(22.dp))
}
```

队列按钮同理，图标 `Icons.Filled.QueueMusic`。

- [ ] **Step 4: 替换错误提示关闭（约 630 行）**

原 `Text.clickable`（"关闭"，Color.White.copy(0.6f)）→ Transparent 文字按钮。用 `LiquidButton`：

```kotlin
LiquidButton(
    onClick = { /* 原 onClick */ },
    backdrop = LocalGlassBackdrop.current,
    modifier = Modifier,
    shape = CircleShape
) {
    Text("关闭", color = Color.White.copy(0.7f), style = IanMusicTypography.Caption1)
}
```

- [ ] **Step 5: 编译验证 + Commit**

Run: `.\gradlew assembleDebug --no-configuration-cache`

```bash
git add app/src/main/java/com/example/ianmusic/ui/main/PlayerComponents.kt
git commit -m "feat: replace player top bar icon buttons with LiquidIconButton"
```

---

## Task 4: 替换各页面返回按钮

**Files:**
- Modify: `PlaylistDetailPage.kt`、`PlaylistDetailTemplate.kt`、`SettingsPage.kt`、`QQLoginScreen.kt`、`LibraryPage.kt`

所有返回/关闭 IconButton（ArrowBack/Close，tint=textColor/accent）→ LiquidIconButton Transparent。

- [ ] **Step 1: PlaylistDetailPage.kt 返回按钮（约 131 行）**

```kotlin
LiquidIconButton(
    onClick = { /* 原 onBack */ },
    backdrop = LocalGlassBackdrop.current,
    size = 40.dp
) {
    Icon(Icons.Filled.ArrowBack, "返回", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
}
```

- [ ] **Step 2: PlaylistDetailTemplate.kt 返回按钮（约 112 行）**

同 Step 1 模式。

- [ ] **Step 3: SettingsPage.kt 返回按钮（约 127 行）**

原 tint=accent，保持视觉一致用 Transparent（图标仍可用 accent 色）：

```kotlin
LiquidIconButton(
    onClick = { /* 原 onBack */ },
    backdrop = LocalGlassBackdrop.current,
    size = 40.dp
) {
    Icon(Icons.Filled.ArrowBack, "返回", tint = accent, modifier = Modifier.size(24.dp))
}
```

- [ ] **Step 4: QQLoginScreen.kt 关闭按钮（约 54 行）**

```kotlin
LiquidIconButton(
    onClick = { /* 原 onClose */ },
    backdrop = LocalGlassBackdrop.current,
    size = 40.dp
) {
    Icon(Icons.Filled.Close, "关闭", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
}
```

- [ ] **Step 5: LibraryPage.kt 设置入口（约 115 行）**

原 IconButton（Settings 图标，tint=textSecondary，24dp）→ Transparent：

```kotlin
LiquidIconButton(
    onClick = { /* 原 onNavigateToSettings */ },
    backdrop = LocalGlassBackdrop.current,
    size = 40.dp
) {
    Icon(Icons.Outlined.Settings, "设置", tint = IanMusicTheme.extendedColors.textSecondary, modifier = Modifier.size(22.dp))
}
```

- [ ] **Step 6: 编译验证 + Commit**

Run: `.\gradlew assembleDebug --no-configuration-cache`

```bash
git add app/src/main/java/com/example/ianmusic/ui/library/PlaylistDetailPage.kt app/src/main/java/com/example/ianmusic/ui/components/PlaylistDetailTemplate.kt app/src/main/java/com/example/ianmusic/ui/settings/SettingsPage.kt app/src/main/java/com/example/ianmusic/ui/settings/QQLoginScreen.kt app/src/main/java/com/example/ianmusic/ui/library/LibraryPage.kt
git commit -m "feat: replace back/close buttons with LiquidIconButton"
```

---

## Task 5: 替换列表操作图标按钮

**Files:**
- Modify: `QueueSheet.kt`、`SongListItem.kt`、`LibraryPage.kt`、`SearchPage.kt`

- [ ] **Step 1: QueueSheet.kt 队列上下移（约 218、229 行）**

原 IconButton（24dp，tint=textSecondary）→ Transparent，size=36dp：

```kotlin
LiquidIconButton(
    onClick = { /* 原 onClick */ },
    backdrop = LocalGlassBackdrop.current,
    size = 36.dp
) {
    Icon(Icons.Filled.KeyboardArrowUp, "上移", tint = IanMusicTheme.extendedColors.textSecondary, modifier = Modifier.size(20.dp))
}
```

下移用 `KeyboardArrowDown`。

- [ ] **Step 2: SongListItem.kt 添加到歌单（约 102 行）**

原 IconButton（32dp，Add 图标，tint=trailingIconColor）→ Transparent，size=36dp：

```kotlin
LiquidIconButton(
    onClick = { /* 原 onAdd */ },
    backdrop = LocalGlassBackdrop.current,
    size = 36.dp
) {
    Icon(Icons.Filled.Add, "添加到歌单", tint = trailingIconColor, modifier = Modifier.size(20.dp))
}
```

- [ ] **Step 3: LibraryPage.kt 删除歌单（约 587 行）**

原 IconButton（Delete，24dp，tint=textSecondary）→ Transparent，size=36dp。

- [ ] **Step 4: SearchPage.kt 清除搜索词（约 73 行）**

原 IconButton（Close，20dp，tint=textSecondary）→ Transparent，size=32dp。

- [ ] **Step 5: SearchPage.kt 清空历史（约 152 行）**

原 TextButton（"清除"，textTertiary）→ LiquidButton Transparent：

```kotlin
LiquidButton(
    onClick = { /* 原 onClearHistory */ },
    backdrop = LocalGlassBackdrop.current
) {
    Text("清除", color = IanMusicTheme.extendedColors.textTertiary, style = IanMusicTypography.Caption1)
}
```

- [ ] **Step 6: 编译验证 + Commit**

Run: `.\gradlew assembleDebug --no-configuration-cache`

```bash
git add app/src/main/java/com/example/ianmusic/ui/main/QueueSheet.kt app/src/main/java/com/example/ianmusic/ui/components/SongListItem.kt app/src/main/java/com/example/ianmusic/ui/library/LibraryPage.kt app/src/main/java/com/example/ianmusic/ui/search/SearchPage.kt
git commit -m "feat: replace list action icon buttons with LiquidIconButton"
```

---

## Task 6: 替换对话框按钮

**Files:**
- Modify: `LibraryPage.kt`、`SleepTimerDialog.kt`

对话框内需确认 backdrop 可用。若对话框 ContentRender 在 `LocalGlassBackdrop` 提供树外，传 `backdrop = null` 会退化为纯色 fallback（仍有 tint/surfaceColor 效果，无玻璃模糊）。

- [ ] **Step 1: LibraryPage.kt 创建歌单对话框（约 260、277 行）**

取消（原 CircleShape、containerColor.copy(0.2f)、48dp）→ Transparent：

```kotlin
LiquidButton(
    onClick = { /* 取消 */ },
    backdrop = LocalGlassBackdrop.current,
    modifier = Modifier.weight(1f)
) {
    Text("取消", color = IanMusicTheme.extendedColors.textPrimary)
}
```

确定（原 accent 背景）→ Tinted：

```kotlin
LiquidButton(
    onClick = { /* 确定 */ },
    backdrop = LocalGlassBackdrop.current,
    tint = accent,
    modifier = Modifier.weight(1f)
) {
    Text("确定", color = Color.White)
}
```

- [ ] **Step 2: LibraryPage.kt 导入对话框（约 424、446 行）**

关闭（原 containerColor.copy(0.2f)）→ Transparent，同 Step 1 取消。

导入（原 accent / accent.copy(0.3f) 禁用态）→ Tinted。禁用态用 `isInteractive = false`：

```kotlin
LiquidButton(
    onClick = { /* 导入 */ },
    backdrop = LocalGlassBackdrop.current,
    tint = accent,
    isInteractive = enabled,
    modifier = Modifier.weight(1f)
) {
    Text("导入", color = Color.White)
}
```

- [ ] **Step 3: SleepTimerDialog.kt 取消/确定（约 149、166 行）**

取消（原 containerColor.copy(0.2f)）→ Transparent，确定（原 accent）→ Tinted，模式同 Step 1。

- [ ] **Step 4: 编译验证 + Commit**

Run: `.\gradlew assembleDebug --no-configuration-cache`

```bash
git add app/src/main/java/com/example/ianmusic/ui/library/LibraryPage.kt app/src/main/java/com/example/ianmusic/ui/components/SleepTimerDialog.kt
git commit -m "feat: replace dialog buttons with LiquidButton"
```

---

## Task 7: 替换 SettingsPage 操作按钮（矩形）

**Files:**
- Modify: `app/src/main/java/com/example/ianmusic/ui/settings/SettingsPage.kt`

- [ ] **Step 1: 网页登录按钮（约 298 行）**

原 Box.clickable（RoundedCornerShape(12.dp)、surfaceTertiary 背景、44dp）→ Surface，矩形：

```kotlin
LiquidButton(
    onClick = { /* 原打开网页 */ },
    backdrop = LocalGlassBackdrop.current,
    surfaceColor = Color.White.copy(0.3f),
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.fillMaxWidth()
) {
    Text("网页登录", color = IanMusicTheme.extendedColors.textPrimary)
}
```

注意：LiquidButton 内部固定 height=48dp，原 44dp 差异可接受（或扩展 height 参数，但 YAGNI，48dp 更符合参考规范）。

- [ ] **Step 2: 保存 Cookie 按钮（约 314 行）**

原 Box.clickable（RoundedCornerShape(12.dp)、accent 背景、44dp）→ Tinted，矩形：

```kotlin
LiquidButton(
    onClick = { /* 原保存 */ },
    backdrop = LocalGlassBackdrop.current,
    tint = accent,
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.fillMaxWidth()
) {
    Text("保存", color = Color.White)
}
```

- [ ] **Step 3: 编译验证 + Commit**

Run: `.\gradlew assembleDebug --no-configuration-cache`

```bash
git add app/src/main/java/com/example/ianmusic/ui/settings/SettingsPage.kt
git commit -m "feat: replace settings action buttons with LiquidButton"
```

---

## Task 8: 替换 SearchPage 和 BrowsePage 按钮

**Files:**
- Modify: `SearchPage.kt`、`BrowsePage.kt`

- [ ] **Step 1: SearchPage.kt 重试按钮（约 261 行）**

原 TextButton（"重试"，accent）→ Tinted：

```kotlin
LiquidButton(
    onClick = { /* 原重试 */ },
    backdrop = LocalGlassBackdrop.current,
    tint = accent
) {
    Text("重试", color = Color.White)
}
```

- [ ] **Step 2: BrowsePage.kt 分类 Chip（约 370 行）**

原 Box.clickable（RoundedCornerShape(20.dp)，选中=accent+白字 / 未选中=accent.copy(0.12f)+accent字）。选中→Tinted，未选中→Transparent：

```kotlin
LiquidButton(
    onClick = { /* 原 onClick */ },
    backdrop = LocalGlassBackdrop.current,
    tint = if (selected) accent else Color.Unspecified,
    shape = RoundedCornerShape(20.dp)
) {
    Text(
        category,
        color = if (selected) Color.White else accent,
        style = IanMusicTypography.Caption1
    )
}
```

- [ ] **Step 3: 编译验证 + Commit**

Run: `.\gradlew assembleDebug --no-configuration-cache`

```bash
git add app/src/main/java/com/example/ianmusic/ui/search/SearchPage.kt app/src/main/java/com/example/ianmusic/ui/browse/BrowsePage.kt
git commit -m "feat: replace search/browse buttons with LiquidButton"
```

---

## Task 9: 替换 PlaylistDetail 播放控制按钮

**Files:**
- Modify: `PlaylistDetailPage.kt`、`PlaylistDetailTemplate.kt`

- [ ] **Step 1: PlaylistDetailPage.kt 随机播放（约 229 行）**

原 Box.bounceClick（56dp、CircleShape、surfaceSecondary 背景）→ Surface，size=56dp：

```kotlin
LiquidIconButton(
    onClick = { /* 原随机播放 */ },
    backdrop = LocalGlassBackdrop.current,
    surfaceColor = Color.White.copy(0.3f),
    size = 56.dp
) {
    Icon(Icons.Filled.Shuffle, "随机播放", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(28.dp))
}
```

- [ ] **Step 2: PlaylistDetailTemplate.kt 随机播放 + 添加全部（约 193、219 行）**

同 Step 1 模式。添加全部图标用 `Icons.Filled.PlaylistAdd`。

- [ ] **Step 3: 编译验证 + Commit**

Run: `.\gradlew assembleDebug --no-configuration-cache`

```bash
git add app/src/main/java/com/example/ianmusic/ui/library/PlaylistDetailPage.kt app/src/main/java/com/example/ianmusic/ui/components/PlaylistDetailTemplate.kt
git commit -m "feat: replace playlist detail buttons with LiquidIconButton"
```

---

## Task 10: 替换 ListenNowPage 文字按钮

**Files:**
- Modify: `app/src/main/java/com/example/ianmusic/ui/listen/ListenNowPage.kt`

- [ ] **Step 1: "查看全部"文字按钮（约 342 行）**

原 Text.bounceClick（accent 文字，Caption1）→ LiquidButton Transparent（小尺寸文字按钮）：

```kotlin
LiquidButton(
    onClick = { /* 原查看全部 */ },
    backdrop = LocalGlassBackdrop.current
) {
    Text("查看全部", color = accent, style = IanMusicTypography.Caption1)
}
```

- [ ] **Step 2: 编译验证 + 最终 Commit**

Run: `.\gradlew assembleDebug --no-configuration-cache`
Expected: BUILD SUCCESSFUL

```bash
git add app/src/main/java/com/example/ianmusic/ui/listen/ListenNowPage.kt
git commit -m "feat: replace listen now text buttons with LiquidButton"
```

---

## Task 11: 全量编译与设备验证

- [ ] **Step 1: 全量编译**

Run: `.\gradlew assembleDebug --rerun-tasks --no-configuration-cache`
Expected: BUILD SUCCESSFUL

- [ ] **Step 2: 安装设备并视觉检查**

```bash
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.example.ianmusic/.MainActivity
```

检查项：
- 播放器播放/暂停按钮为 surface 玻璃质感
- 上一首/下一首/收藏/更多/歌词/队列为透明玻璃
- 设置页"保存 Cookie"为 accent tinted 矩形、"网页登录"为 surface 矩形
- 各对话框取消/确定为 transparent/tinted
- 分类 Chip 选中为 tinted、未选中为 transparent
- 返回按钮为透明玻璃图标

- [ ] **Step 3: 检查 backdrop 可用性**

若某些按钮（尤其对话框内）玻璃效果失效（退化为纯色），确认 `LocalGlassBackdrop.current` 在该 Composable 树内是否为 null。若为 null，按钮仍能工作（fallback 到 clip+drawWithContent），只是无模糊折射，符合预期。

---

## 关键约束

1. **backdrop 来源**：所有调用点用 `LocalGlassBackdrop.current`（已在 MainScreen 通过 `CompositionLocalProvider(LocalGlassBackdrop provides backdrop)` 提供）。对话框内若为 null，fallback 分支仍渲染 tint/surfaceColor，只是无玻璃模糊。

2. **LiquidButton 高度**：固定 48dp（参考仓库规范）。原 44dp 的设置按钮差异可接受。若必须保留 44dp，在 Task 1 扩展时增加 `height: Dp = 48.dp` 参数。

3. **不替换的 clickable**：列表项、设置行、卡片、歌词点击、底部导航、分段 Tab、Glance Widget 保持原样。

4. **图标颜色**：Tinted 按钮图标/文字统一白色；Surface/Transparent 按钮保持原 tint 色。

5. **import 清理**：每个文件替换后，移除不再使用的 `IconButton`/`TextButton`/`bounceClick`/`graphicsLayer` 缩放相关 import，避免 lint 警告。
