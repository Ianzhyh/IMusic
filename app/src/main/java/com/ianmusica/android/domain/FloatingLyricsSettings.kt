package com.ianmusica.android.domain

import androidx.compose.runtime.Immutable
import org.json.JSONObject

/** 桌面悬浮歌词视觉风格。 */
enum class FloatingLyricsStyle(val key: String) {
    /** Apple Music 液态磨砂深色胶囊（半透明暗底 + 柔和微光描边）。 */
    FROSTED_CAPSULE("frosted_capsule"),

    /** 无框通透微光文字（无底板遮挡，高对比暗影描边）。 */
    BORDERLESS_GLOW("borderless_glow");

    companion object {
        fun fromKey(key: String?): FloatingLyricsStyle =
            entries.firstOrNull { it.key == key } ?: FROSTED_CAPSULE
    }
}

/**
 * 独立悬浮窗桌面歌词配置（纯手工 JSON 编解码，免反射，R8 Full Mode 100% 安全）。
 */
@Immutable
data class FloatingLyricsSettings(
    val enabled: Boolean = false,
    val style: FloatingLyricsStyle = FloatingLyricsStyle.FROSTED_CAPSULE,
    val fontSizeSp: Float = DEFAULT_FONT_SP,
    val showTranslation: Boolean = true,
    val locked: Boolean = false,
    val yFraction: Float = DEFAULT_Y_FRACTION,
    val backgroundAlpha: Float = DEFAULT_BG_ALPHA,
    /** 是否随当前播放歌曲的专辑主题色动态变化（默认开启；关闭后固定使用 [customColorArgb]）。 */
    val followThemeColor: Boolean = true,
    /** 固定自定义歌词颜色（不透明 ARGB，`0xFFRRGGBB`），仅在 [followThemeColor] 为 false 时生效。 */
    val customColorArgb: Long = DEFAULT_CUSTOM_COLOR_ARGB,
) {
    fun sanitized(): FloatingLyricsSettings = copy(
        fontSizeSp = if (fontSizeSp.isFinite()) fontSizeSp.coerceIn(MIN_FONT_SP, MAX_FONT_SP) else DEFAULT_FONT_SP,
        yFraction = if (yFraction.isFinite()) yFraction.coerceIn(MIN_Y_FRACTION, MAX_Y_FRACTION) else DEFAULT_Y_FRACTION,
        backgroundAlpha = if (backgroundAlpha.isFinite()) backgroundAlpha.coerceIn(MIN_BG_ALPHA, MAX_BG_ALPHA) else DEFAULT_BG_ALPHA,
        customColorArgb = sanitizeOpaqueArgb(customColorArgb),
    )

    fun toJson(): String = JSONObject().apply {
        put(KEY_ENABLED, enabled)
        put(KEY_STYLE, style.key)
        put(KEY_FONT_SP, fontSizeSp.toDouble())
        put(KEY_SHOW_TRANSLATION, showTranslation)
        put(KEY_LOCKED, locked)
        put(KEY_Y_FRACTION, yFraction.toDouble())
        put(KEY_BG_ALPHA, backgroundAlpha.toDouble())
        put(KEY_FOLLOW_THEME_COLOR, followThemeColor)
        put(KEY_CUSTOM_COLOR_ARGB, sanitizeOpaqueArgb(customColorArgb))
    }.toString()

    companion object {
        const val DEFAULT_FONT_SP = 19f
        const val MIN_FONT_SP = 14f
        const val MAX_FONT_SP = 28f

        const val DEFAULT_Y_FRACTION = 0.14f
        const val MIN_Y_FRACTION = 0.04f
        const val MAX_Y_FRACTION = 0.86f

        const val DEFAULT_BG_ALPHA = 0.72f
        const val MIN_BG_ALPHA = 0.35f
        const val MAX_BG_ALPHA = 0.92f

        /** 默认自定义色：纯净高对比月光白。 */
        const val DEFAULT_CUSTOM_COLOR_ARGB = 0xFFFFFFFFL

        /** 精选高可读桌面歌词预设色板（在深浅壁纸与磨砂/无框模式下均有清晰层次）。 */
        val COLOR_PRESETS: List<Long> = listOf(
            0xFFFFFFFFL, // 纯净白
            0xFFFF5E7EL, // 苹果莓红
            0xFFFFB84DL, // 琥珀暖金
            0xFF5EEAD4L, // 薄荷青光
            0xFF7CC4FFL, // 晴空冰蓝
            0xFFC084FCL, // 薰衣草紫
            0xFF86EFACL, // 翡翠清绿
            0xFFFF8A65L, // 珊瑚暖橙
        )

        fun sanitizeOpaqueArgb(raw: Long): Long = (raw and 0x00FFFFFFL) or 0xFF000000L

        private const val KEY_ENABLED = "enabled"
        private const val KEY_STYLE = "style"
        private const val KEY_FONT_SP = "fontSizeSp"
        private const val KEY_SHOW_TRANSLATION = "showTranslation"
        private const val KEY_LOCKED = "locked"
        private const val KEY_Y_FRACTION = "yFraction"
        private const val KEY_BG_ALPHA = "backgroundAlpha"
        private const val KEY_FOLLOW_THEME_COLOR = "followThemeColor"
        private const val KEY_CUSTOM_COLOR_ARGB = "customColorArgb"

        fun parse(raw: String?): FloatingLyricsSettings {
            if (raw.isNullOrBlank()) return FloatingLyricsSettings()
            return runCatching {
                val obj = JSONObject(raw)
                FloatingLyricsSettings(
                    enabled = obj.optBoolean(KEY_ENABLED, false),
                    style = FloatingLyricsStyle.fromKey(obj.optString(KEY_STYLE, "")),
                    fontSizeSp = obj.optDouble(KEY_FONT_SP, DEFAULT_FONT_SP.toDouble()).toFloat(),
                    showTranslation = obj.optBoolean(KEY_SHOW_TRANSLATION, true),
                    locked = obj.optBoolean(KEY_LOCKED, false),
                    yFraction = obj.optDouble(KEY_Y_FRACTION, DEFAULT_Y_FRACTION.toDouble()).toFloat(),
                    backgroundAlpha = obj.optDouble(KEY_BG_ALPHA, DEFAULT_BG_ALPHA.toDouble()).toFloat(),
                    followThemeColor = obj.optBoolean(KEY_FOLLOW_THEME_COLOR, true),
                    customColorArgb = obj.optLong(KEY_CUSTOM_COLOR_ARGB, DEFAULT_CUSTOM_COLOR_ARGB),
                ).sanitized()
            }.getOrDefault(FloatingLyricsSettings())
        }
    }
}
