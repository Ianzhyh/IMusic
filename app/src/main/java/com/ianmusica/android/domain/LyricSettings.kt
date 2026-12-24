package com.ianmusica.android.domain

import androidx.compose.ui.text.font.FontWeight
import org.json.JSONObject

/**
 * 歌词排版样式。
 *
 * - [KARAOKE] 走逐字卡拉 OK 渲染（丝滑流光擦亮 + 逐字抬升 + 长音呼吸光晕 + 平衡换行）；
 * - [JELLY] 保留本项目原有的「果冻波浪」逐行位移，作为差异化样式保留可选。
 */
enum class LyricStyle(val key: String) {
    KARAOKE("karaoke"),
    JELLY("jelly");

    companion object {
        fun fromKey(key: String?): LyricStyle =
            entries.firstOrNull { it.key == key } ?: KARAOKE
    }
}

/**
 * 注音 / 音译排布位置：
 * - [AUTO]（默认）：智能适配 —— 日语歌词自动逐字顶标（Ruby），粤语/韩语等与翻译一致行下显示；
 * - [BELOW_LINE]：统一与翻译一致放在主歌词下方，保持主歌词原字距与清爽节奏；
 * - [ABOVE_SYLLABLE]：统一逐字居中顶标（Ruby）在对应汉字/假名上方。
 */
enum class LyricPhoneticPosition(val key: String) {
    AUTO("auto"),
    BELOW_LINE("below_line"),
    ABOVE_SYLLABLE("above_syllable");

    companion object {
        fun fromKey(key: String?): LyricPhoneticPosition =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/** 播放器背景样式（对齐 MeiloX 多样式体系）。 */
enum class PlayerBackgroundStyle(val key: String) {
    /** MeiloX 同款 AGSL 流光网格（AMLL 色彩预处理 + 三轨道流光 + 歌词态柔化）。 */
    MESH("mesh"),

    /** MeiloX Ambient 同款四色球 100dp 流体柔光。 */
    AMBIENT("ambient"),

    /** 全屏封面深度虚化（封面高斯模糊 + 呼吸漂移 + 可读性暗角）。 */
    COVER_BLUR("cover_blur"),

    /** 多层径向极光丝带（轻盈丝滑极光漂移）。 */
    AURORA("aurora"),

    /** 经典深邃（静态封面主色暗调渐变，极致专注歌词与省电）。 */
    CLASSIC("classic"),

    /** Apple Music 风格动态封面（循环播放 QQ 音乐动态封面视频，无动效时平滑回退封面虚化）。 */
    DYNAMIC_COVER("dynamic_cover");

    companion object {
        fun fromKey(key: String?): PlayerBackgroundStyle =
            entries.firstOrNull { it.key == key } ?: CLASSIC
    }
}

/**
 * 歌词外观设置。
 *
 * 所有字段都可被设置页直接修改，且都必须带上**钳制**（见 [sanitized]）：
 * 用户手改 DataStore / 旧版本 JSON 残留都不应该让界面出现 0sp 或 100sp 的歌词。
 */
data class LyricSettings(
    val style: LyricStyle = LyricStyle.KARAOKE,

    /** 全局字号缩放，作用于当前行 / 非当前行 / 翻译三档。 */
    val fontScale: Float = 1f,

    /** 当前行字号（sp，缩放前）。默认 28sp 中等字重，搭配宽行距呈现清透舒展的视觉重心。 */
    val activeSizeSp: Float = 28f,

    /**
     * 非当前行字号（sp，缩放前）。
     *
     * 默认与 [activeSizeSp] 同为 28sp：
     * 非当前行不缩字号，靠弹性缩放、亮度与景深模糊自然退后，避免切句重新换行引起画面跳动。
     */
    val inactiveSizeSp: Float = 28f,

    /** 翻译字号（sp，缩放前）。 */
    val translationSizeSp: Float = 18f,

    /** 当前行字重（默认 600 / SemiBold，兼顾明暗立体对比与清透精致感）。 */
    val activeWeight: Int = 600,

    /** 非当前行字重（默认 600 / SemiBold，切行字形骨架完全一致零跳动）。 */
    val inactiveWeight: Int = 600,

    /** 翻译歌词字重（默认 600 / SemiBold，柔和半透明叠色不抢主歌词重心）。 */
    val translationWeight: Int = 600,

    /** 行高倍数（em），默认 1.20×，紧凑舒展与主视口黄金密度一致。 */
    val lineHeightEm: Float = 1.20f,

    /**
     * 非当前行亮度（0..1）。
     *
     * 与逐字未唱态透明度（0.20）共同在单一 `BlendMode.Plus` 离屏合成层内以纯净 Alpha 表达明暗层次，
     * 默认 0.40 让焦点行如纯白跃出、非焦点行柔和退后，亮色封面下也对比分明且零深灰闪帧。
     */
    val inactiveBrightness: Float = 0.40f,

    /** 非当前行缩放比例（默认 0.98，焦点切换温和呼吸放大不剧烈晃动）。 */
    val inactiveScale: Float = 0.98f,

    /** 非当前行模糊开关。 */
    val blurEnabled: Boolean = true,

    /** 每远一行的模糊增量（dp；默认 1.0dp ≈ 3px/级，4 级景深精致柔焦不糊成雾）。 */
    val blurDelta: Float = 1.0f,

    /** 逐字光晕。 */
    val glowEnabled: Boolean = true,

    /** 逐字抬升。 */
    val liftEnabled: Boolean = true,

    /** 长音延音（拖长音的字有额外起伏与柔光呼吸）。 */
    val longToneEnabled: Boolean = true,

    /** 自动跟随当前行。 */
    val autoFollowEnabled: Boolean = true,

    /** 显示翻译。 */
    val showTranslation: Boolean = true,

    /** 显示注音 / 音译（粤语注音、日语罗马音、韩语音译等）。 */
    val showPhonetic: Boolean = true,

    /** 注音 / 音译排布位置：默认智能适配（日语逐字顶标、粤语等与翻译一致行下显示）。 */
    val phoneticPosition: LyricPhoneticPosition = LyricPhoneticPosition.AUTO,

    /** 列表顶部阅读锚点偏移（dp，默认 48dp，当前句紧贴封面顶栏下方，上方留 1 句、下方完整展示 7~8 句）。 */
    val offsetDp: Float = 48f,

    /** 当前行在视口中的垂直位置比例（0..1，默认 0.08，与 offsetDp 取较大值保证高位沉浸阅读）。 */
    val readingPosition: Float = 0.08f
) {

    /** 实际渲染用的当前行字号。 */
    val activeSp: Float get() = activeSizeSp * fontScale

    /** 实际渲染用的非当前行字号。 */
    val inactiveSp: Float get() = inactiveSizeSp * fontScale

    /** 实际渲染用的翻译字号。 */
    val translationSp: Float get() = translationSizeSp * fontScale

    val activeFontWeight: FontWeight
        get() = when {
            activeWeight >= 900 -> FontWeight.Black
            activeWeight >= 800 -> FontWeight.ExtraBold
            activeWeight >= 700 -> FontWeight.Bold
            activeWeight >= 600 -> FontWeight.SemiBold
            activeWeight >= 500 -> FontWeight.Medium
            else -> FontWeight.Normal
        }

    val inactiveFontWeight: FontWeight
        get() = when {
            inactiveWeight >= 900 -> FontWeight.Black
            inactiveWeight >= 800 -> FontWeight.ExtraBold
            inactiveWeight >= 700 -> FontWeight.Bold
            inactiveWeight >= 600 -> FontWeight.SemiBold
            inactiveWeight >= 500 -> FontWeight.Medium
            else -> FontWeight.Normal
        }

    val translationFontWeight: FontWeight
        get() = when {
            translationWeight >= 900 -> FontWeight.Black
            translationWeight >= 800 -> FontWeight.ExtraBold
            translationWeight >= 700 -> FontWeight.Bold
            translationWeight >= 600 -> FontWeight.SemiBold
            translationWeight >= 500 -> FontWeight.Medium
            else -> FontWeight.Normal
        }

    /**
     * 白名单钳制。所有入口（JSON 反序列化 / 设置页滑块）都先过这里。
     */
    fun sanitized(): LyricSettings = copy(
        fontScale = fontScale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE),
        activeSizeSp = activeSizeSp.coerceIn(MIN_ACTIVE_SP, MAX_ACTIVE_SP),
        inactiveSizeSp = inactiveSizeSp.coerceIn(MIN_INACTIVE_SP, MAX_INACTIVE_SP),
        translationSizeSp = translationSizeSp.coerceIn(MIN_TRANSLATION_SP, MAX_TRANSLATION_SP),
        activeWeight = snapWeight(activeWeight),
        inactiveWeight = snapWeight(inactiveWeight),
        translationWeight = snapWeight(translationWeight),
        lineHeightEm = lineHeightEm.coerceIn(MIN_LINE_HEIGHT_EM, MAX_LINE_HEIGHT_EM),
        inactiveBrightness = inactiveBrightness.coerceIn(MIN_INACTIVE_BRIGHTNESS, MAX_INACTIVE_BRIGHTNESS),
        inactiveScale = inactiveScale.coerceIn(MIN_INACTIVE_SCALE, MAX_INACTIVE_SCALE),
        blurDelta = blurDelta.coerceIn(MIN_BLUR_DELTA, MAX_BLUR_DELTA),
        offsetDp = offsetDp.coerceIn(MIN_OFFSET_DP, MAX_OFFSET_DP),
        readingPosition = readingPosition.coerceIn(MIN_READING_POSITION, MAX_READING_POSITION)
    )

    fun toJson(): String = JSONObject().apply {
        put("schemaVersion", CURRENT_SCHEMA_VERSION)
        put("style", style.key)
        put("fontScale", fontScale.toDouble())
        put("activeSizeSp", activeSizeSp.toDouble())
        put("inactiveSizeSp", inactiveSizeSp.toDouble())
        put("translationSizeSp", translationSizeSp.toDouble())
        put("activeWeight", activeWeight)
        put("inactiveWeight", inactiveWeight)
        put("translationWeight", translationWeight)
        put("lineHeightEm", lineHeightEm.toDouble())
        put("inactiveBrightness", inactiveBrightness.toDouble())
        put("inactiveScale", inactiveScale.toDouble())
        put("blurEnabled", blurEnabled)
        put("blurDelta", blurDelta.toDouble())
        put("glowEnabled", glowEnabled)
        put("liftEnabled", liftEnabled)
        put("longToneEnabled", longToneEnabled)
        put("autoFollowEnabled", autoFollowEnabled)
        put("showTranslation", showTranslation)
        put("showPhonetic", showPhonetic)
        put("phoneticPosition", phoneticPosition.key)
        put("offsetDp", offsetDp.toDouble())
        put("readingPosition", readingPosition.toDouble())
    }.toString()

    companion object {
        private const val CURRENT_SCHEMA_VERSION = 6
        const val MIN_FONT_SCALE = 0.8f
        const val MAX_FONT_SCALE = 1.6f

        const val MIN_ACTIVE_SP = 20f
        const val MAX_ACTIVE_SP = 48f
        const val MIN_INACTIVE_SP = 14f
        const val MAX_INACTIVE_SP = 36f
        const val MIN_TRANSLATION_SP = 11f
        const val MAX_TRANSLATION_SP = 24f

        const val MIN_LINE_HEIGHT_EM = 1.0f
        const val MAX_LINE_HEIGHT_EM = 1.8f

        const val MIN_INACTIVE_BRIGHTNESS = 0.15f
        const val MAX_INACTIVE_BRIGHTNESS = 1f

        const val MIN_INACTIVE_SCALE = 0.9f
        const val MAX_INACTIVE_SCALE = 1f

        const val MIN_BLUR_DELTA = 0f
        const val MAX_BLUR_DELTA = 5f

        const val MIN_OFFSET_DP = 8f
        const val MAX_OFFSET_DP = 120f

        const val MIN_READING_POSITION = 0.08f
        const val MAX_READING_POSITION = 0.45f

        /** 字重只能落在 Material 的离散档位上，避免出现 651 这种无字体的值。 */
        val WEIGHT_STEPS = listOf(400, 500, 600, 700, 800, 900)

        private fun snapWeight(value: Int): Int =
            WEIGHT_STEPS.minByOrNull { kotlin.math.abs(it - value) } ?: 600

        fun parse(raw: String?): LyricSettings {
            if (raw.isNullOrBlank()) return LyricSettings()
            return runCatching {
                val o = JSONObject(raw)
                val schemaVersion = o.optInt("schemaVersion", 1)
                var activeSizeSp = o.optDouble("activeSizeSp", 28.0).toFloat()
                var inactiveSizeSp = o.optDouble("inactiveSizeSp", 28.0).toFloat()
                var translationSizeSp = o.optDouble("translationSizeSp", 18.0).toFloat()
                var activeWeight = o.optInt("activeWeight", 600)
                var inactiveWeight = o.optInt("inactiveWeight", 600)
                var translationWeight = o.optInt("translationWeight", 600)
                var lineHeightEm = o.optDouble("lineHeightEm", 1.20).toFloat()
                var inactiveBrightness = o.optDouble("inactiveBrightness", 0.40).toFloat()
                var inactiveScale = o.optDouble("inactiveScale", 0.98).toFloat()
                var blurDelta = o.optDouble("blurDelta", 1.0).toFloat()
                var offsetDp = o.optDouble("offsetDp", 48.0).toFloat()
                var readingPosition = o.optDouble("readingPosition", 0.08).toFloat()

                // 自动迁移旧版未手动调整的默认参数至 v6（28sp SemiBold / 0.40 对比 / 1.0dp 精致景深 / 48dp 顶部锚点）
                if (schemaVersion < CURRENT_SCHEMA_VERSION) {
                    val isLegacyExtraBoldDefault =
                        activeWeight == 800 && inactiveWeight == 800 &&
                            (activeSizeSp in 27.9f..34.1f && inactiveSizeSp in 27.9f..34.1f)
                    val isLegacyV3Default =
                        activeSizeSp in 27.9f..28.1f && inactiveSizeSp in 27.9f..28.1f &&
                            activeWeight == 700 && inactiveWeight == 700
                    val isLegacyV4Default =
                        activeSizeSp in 29.9f..30.1f && inactiveSizeSp in 29.9f..30.1f &&
                            activeWeight == 700 && inactiveWeight == 700 &&
                            (!o.has("translationWeight") || translationWeight == 700)
                    val isLegacyV5Default =
                        activeSizeSp in 27.9f..28.1f && inactiveSizeSp in 27.9f..28.1f &&
                            activeWeight == 500 && inactiveWeight == 400 &&
                            (!o.has("translationWeight") || translationWeight == 400)
                    val isLegacyOversizedDefault =
                        activeSizeSp >= 33.9f && inactiveSizeSp >= 33.9f &&
                            activeWeight >= 700 && inactiveWeight >= 700
                    if (isLegacyExtraBoldDefault || isLegacyOversizedDefault || isLegacyV3Default || isLegacyV4Default || isLegacyV5Default) {
                        activeSizeSp = 28f
                        inactiveSizeSp = 28f
                        if (translationSizeSp >= 19.5f || translationSizeSp in 16.9f..18.1f) {
                            translationSizeSp = 18f
                        }
                        activeWeight = 600
                        inactiveWeight = 600
                        translationWeight = 600
                        if (lineHeightEm in 1.19f..1.30f) lineHeightEm = 1.20f
                        if (inactiveBrightness in 0.37f..0.44f) inactiveBrightness = 0.40f
                        if (inactiveScale in 0.945f..0.99f) inactiveScale = 0.98f
                        if (blurDelta in 1.55f..1.85f) blurDelta = 1.0f
                        if (offsetDp in 31.5f..32.5f) offsetDp = 48f
                        if (readingPosition in 0.14f..0.21f) readingPosition = 0.08f
                    }
                    // 旧版 blurDelta 单位是 px（默认 3.0），仅在明确写入旧字段时转换为 dp
                    if (schemaVersion <= 3 && o.has("blurDelta")) {
                        blurDelta = if (blurDelta in 2.9f..3.1f) 1.0f else (blurDelta / 3f).coerceIn(MIN_BLUR_DELTA, MAX_BLUR_DELTA)
                    }
                }

                LyricSettings(
                    style = LyricStyle.fromKey(o.optString("style", LyricStyle.KARAOKE.key)),
                    fontScale = o.optDouble("fontScale", 1.0).toFloat(),
                    activeSizeSp = activeSizeSp,
                    inactiveSizeSp = inactiveSizeSp,
                    translationSizeSp = translationSizeSp,
                    activeWeight = activeWeight,
                    inactiveWeight = inactiveWeight,
                    translationWeight = translationWeight,
                    lineHeightEm = lineHeightEm,
                    inactiveBrightness = inactiveBrightness,
                    inactiveScale = inactiveScale,
                    blurEnabled = o.optBoolean("blurEnabled", true),
                    blurDelta = blurDelta,
                    glowEnabled = o.optBoolean("glowEnabled", true),
                    liftEnabled = o.optBoolean("liftEnabled", true),
                    longToneEnabled = o.optBoolean("longToneEnabled", true),
                    autoFollowEnabled = o.optBoolean("autoFollowEnabled", true),
                    showTranslation = o.optBoolean("showTranslation", true),
                    showPhonetic = o.optBoolean("showPhonetic", true),
                    phoneticPosition = LyricPhoneticPosition.fromKey(o.optString("phoneticPosition", null)),
                    offsetDp = offsetDp,
                    readingPosition = readingPosition,
                ).sanitized()
            }.getOrDefault(LyricSettings())
        }
    }
}