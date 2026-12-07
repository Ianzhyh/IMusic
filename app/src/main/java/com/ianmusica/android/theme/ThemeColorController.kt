package com.ianmusica.android.theme

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 全局动态主色，对齐桌面端 Melodix 的 `applyThemeColor()` 语义。
 *
 * 桌面端把封面主色写进 CSS 变量 `--color-primary` / `--color-primary-20` / `--color-primary-10`
 * （见 `src/utils/colorExtractor.ts`），于是全应用的激活态、进度条、按钮、侧边栏指示条
 * 都会跟着封面变色；切歌时按 HIG 第 5.2 节做 800ms 平滑过渡。
 *
 * Android 没有 CSS 变量，因此用这个 Hilt 单例承载同一个「全局可变主色」，
 * 由 [MusicPlayerViewModel][com.ianmusica.android.playback.MusicPlayerViewModel]
 * 在封面调色板提取完成后写入，`MainActivity` 读取后交给 `MelodixTheme`。
 *
 * 取色优先级与桌面端一致：Vibrant → DarkVibrant → Muted → 品牌默认色 `#6366F1`。
 */
@Singleton
class ThemeColorController @Inject constructor() {

    private val _themeColor = MutableStateFlow(MelodixColors.Primary)

    /** 当前动态主色。初始为品牌默认靛蓝，随封面变化。 */
    val themeColorFlow: StateFlow<Color> = _themeColor.asStateFlow()

    /**
     * 设置动态主色。传入 null 时回落到品牌默认色。
     *
     * 注意：切歌时**不**主动重置为默认色，而是保留上一首的颜色直到新封面取色完成，
     * 避免出现「靛蓝闪一下再变色」的跳变。这与桌面端「先 reset 再覆盖」的写法略有不同，
     * 但视觉结果更平滑。
     */
    fun set(color: Color?) {
        _themeColor.value = color ?: MelodixColors.Primary
    }

    /** 回落到品牌默认色 `#6366F1`。 */
    fun reset() = set(null)
}
