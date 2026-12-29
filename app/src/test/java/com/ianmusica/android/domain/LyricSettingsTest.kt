package com.ianmusica.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [LyricSettings] 的钳制与序列化契约。 */
class LyricSettingsTest {

    @Test
    fun `默认值符合 v6 半粗体立体对比与精致景深标准`() {
        val s = LyricSettings()
        assertEquals(28f, s.activeSizeSp, 0.01f)
        assertEquals(28f, s.inactiveSizeSp, 0.01f)
        assertEquals(18f, s.translationSizeSp, 0.01f)
        assertEquals(600, s.activeWeight)
        assertEquals(600, s.inactiveWeight)
        assertEquals(600, s.translationWeight)
        assertEquals(0.40f, s.inactiveBrightness, 0.01f)
        assertEquals(0.98f, s.inactiveScale, 0.01f)
        assertEquals(1.20f, s.lineHeightEm, 0.01f)
        assertEquals(1.0f, s.blurDelta, 0.01f)
        assertEquals(48f, s.offsetDp, 0.01f)
        assertEquals(0.08f, s.readingPosition, 0.01f)
        assertTrue(s.blurEnabled)
        assertTrue(s.glowEnabled)
        assertTrue(s.liftEnabled)
        assertTrue(s.longToneEnabled)
        assertTrue(s.autoFollowEnabled)
        assertEquals(LyricStyle.KARAOKE, s.style)
        assertEquals(LyricFontPreset.APPLE, s.fontPreset)
        assertEquals("", s.customFontPath)
        assertEquals("", s.customFontName)
    }

    @Test
    fun `越界值被钳制回合法区间`() {
        val crazy = LyricSettings(
            fontScale = 5f,
            activeSizeSp = 100f,
            inactiveSizeSp = 1f,
            translationSizeSp = 0f,
            lineHeightEm = 5f,
            blurDelta = 99f,
            offsetDp = -20f,
            readingPosition = 2f
        ).sanitized()

        assertEquals(LyricSettings.MAX_FONT_SCALE, crazy.fontScale, 0.001f)
        assertEquals(LyricSettings.MAX_ACTIVE_SP, crazy.activeSizeSp, 0.01f)
        assertEquals(LyricSettings.MIN_INACTIVE_SP, crazy.inactiveSizeSp, 0.01f)
        assertEquals(LyricSettings.MIN_TRANSLATION_SP, crazy.translationSizeSp, 0.01f)
        assertEquals(LyricSettings.MAX_LINE_HEIGHT_EM, crazy.lineHeightEm, 0.01f)
        assertEquals(LyricSettings.MAX_INACTIVE_BRIGHTNESS, LyricSettings(inactiveBrightness = 9f).sanitized().inactiveBrightness, 0.01f)
        assertEquals(LyricSettings.MIN_INACTIVE_BRIGHTNESS, LyricSettings(inactiveBrightness = -1f).sanitized().inactiveBrightness, 0.01f)
        assertEquals(LyricSettings.MAX_INACTIVE_SCALE, LyricSettings(inactiveScale = 5f).sanitized().inactiveScale, 0.01f)
        assertEquals(LyricSettings.MIN_INACTIVE_SCALE, LyricSettings(inactiveScale = 0.1f).sanitized().inactiveScale, 0.01f)
        assertEquals(LyricSettings.MAX_BLUR_DELTA, crazy.blurDelta, 0.01f)
        assertEquals(LyricSettings.MIN_OFFSET_DP, crazy.offsetDp, 0.01f)
        assertEquals(LyricSettings.MAX_READING_POSITION, crazy.readingPosition, 0.001f)
    }

    @Test
    fun `字重吸附到最近的离散档`() {
        assertEquals(800, LyricSettings(activeWeight = 780).sanitized().activeWeight)
        assertEquals(700, LyricSettings(activeWeight = 690).sanitized().activeWeight)
        assertEquals(900, LyricSettings(activeWeight = 1000).sanitized().activeWeight)
        assertEquals(400, LyricSettings(activeWeight = 100).sanitized().activeWeight)
        // 550 与 500/600 等距；minByOrNull 取先出现的 500（档位表升序），这是刻意的确定性行为
        assertEquals(500, LyricSettings(activeWeight = 550).sanitized().activeWeight)
    }

    @Test
    fun `缩放后的实际字号成正比`() {
        val s = LyricSettings(fontScale = 1.5f, activeSizeSp = 30f)
        assertEquals(45f, s.activeSp, 0.01f)
    }

    @Test
    fun `JSON 往返保持全部字段`() {
        val original = LyricSettings(
            style = LyricStyle.JELLY,
            fontPreset = LyricFontPreset.CUSTOM,
            customFontPath = "/data/user/0/app/files/fonts/pingfang.ttf",
            customFontName = "PingFangSC-Semibold.ttf",
            fontScale = 1.2f,
            activeSizeSp = 30f,
            inactiveSizeSp = 18f,
            translationSizeSp = 13f,
            activeWeight = 900,
            inactiveWeight = 500,
            translationWeight = 600,
            lineHeightEm = 1.4f,
            inactiveBrightness = 0.55f,
            inactiveScale = 0.95f,
            blurEnabled = false,
            blurDelta = 1.5f,
            glowEnabled = false,
            liftEnabled = false,
            longToneEnabled = false,
            autoFollowEnabled = false,
            showTranslation = false,
            showPhonetic = false,
            phoneticPosition = LyricPhoneticPosition.ABOVE_SYLLABLE,
            offsetDp = 48f,
            readingPosition = 0.3f
        )
        val restored = LyricSettings.parse(original.toJson())
        assertEquals(original, restored)
        assertEquals(LyricPhoneticPosition.AUTO, LyricSettings().phoneticPosition)
        assertEquals(LyricPhoneticPosition.AUTO, LyricPhoneticPosition.fromKey("unknown"))
    }

    @Test
    fun `损坏 JSON 回落到默认值而不是崩溃`() {
        assertEquals(LyricSettings(), LyricSettings.parse("{not json"))
        assertEquals(LyricSettings(), LyricSettings.parse(null))
        assertEquals(LyricSettings(), LyricSettings.parse(""))
    }

    @Test
    fun `未知样式键回落到卡拉 OK`() {
        assertEquals(LyricStyle.KARAOKE, LyricStyle.fromKey("nope"))
        assertEquals(LyricStyle.JELLY, LyricStyle.fromKey("jelly"))
        assertEquals(LyricFontPreset.APPLE, LyricFontPreset.fromKey("unknown"))
        assertEquals(LyricFontPreset.SYSTEM, LyricFontPreset.fromKey("system"))
        assertEquals(LyricFontPreset.CUSTOM, LyricFontPreset.fromKey("custom"))
        // 自定义字体路径为空时自动安全回落苹果体
        assertEquals(
            LyricFontPreset.APPLE,
            LyricSettings(fontPreset = LyricFontPreset.CUSTOM, customFontPath = "   ").sanitized().fontPreset,
        )
    }

    @Test
    fun `未知背景样式键回落到经典`() {
        assertEquals(PlayerBackgroundStyle.CLASSIC, PlayerBackgroundStyle.fromKey("nope"))
        assertEquals(PlayerBackgroundStyle.MESH, PlayerBackgroundStyle.fromKey("mesh"))
        assertEquals(PlayerBackgroundStyle.AMBIENT, PlayerBackgroundStyle.fromKey("ambient"))
        assertEquals(PlayerBackgroundStyle.COVER_BLUR, PlayerBackgroundStyle.fromKey("cover_blur"))
        assertEquals(PlayerBackgroundStyle.AURORA, PlayerBackgroundStyle.fromKey("aurora"))
        assertEquals(PlayerBackgroundStyle.DYNAMIC_COVER, PlayerBackgroundStyle.fromKey("dynamic_cover"))
    }

    @Test
    fun `旧版未改动的默认配置自动迁移到 v6 半粗体立体对比与精致景深标准`() {
        val legacyJson = """{"activeSizeSp":34.0,"inactiveSizeSp":34.0,"translationSizeSp":20.0,"activeWeight":800,"inactiveWeight":800,"lineHeightEm":1.25}"""
        val migrated = LyricSettings.parse(legacyJson)
        assertEquals(28f, migrated.activeSizeSp, 0.01f)
        assertEquals(28f, migrated.inactiveSizeSp, 0.01f)
        assertEquals(18f, migrated.translationSizeSp, 0.01f)
        assertEquals(600, migrated.activeWeight)
        assertEquals(600, migrated.inactiveWeight)
        assertEquals(600, migrated.translationWeight)
        assertEquals(1.20f, migrated.lineHeightEm, 0.01f)
        assertEquals(1.0f, migrated.blurDelta, 0.01f)
        assertEquals(48f, migrated.offsetDp, 0.01f)
        assertEquals(0.08f, migrated.readingPosition, 0.01f)

        val legacyV5Default = """{"schemaVersion":5,"activeSizeSp":28.0,"inactiveSizeSp":28.0,"translationSizeSp":17.0,"activeWeight":500,"inactiveWeight":400,"translationWeight":400,"lineHeightEm":1.28,"inactiveBrightness":0.42,"inactiveScale":0.95,"blurDelta":1.6,"offsetDp":32.0,"readingPosition":0.20}"""
        val migratedV5 = LyricSettings.parse(legacyV5Default)
        assertEquals(28f, migratedV5.activeSizeSp, 0.01f)
        assertEquals(600, migratedV5.activeWeight)
        assertEquals(600, migratedV5.inactiveWeight)
        assertEquals(600, migratedV5.translationWeight)
        assertEquals(18f, migratedV5.translationSizeSp, 0.01f)
        assertEquals(0.40f, migratedV5.inactiveBrightness, 0.01f)
        assertEquals(0.98f, migratedV5.inactiveScale, 0.01f)
        assertEquals(1.0f, migratedV5.blurDelta, 0.01f)
        assertEquals(48f, migratedV5.offsetDp, 0.01f)
        assertEquals(0.08f, migratedV5.readingPosition, 0.01f)

        // 用户主动自定义的粗体大号配置应完整保留，不被迁移覆盖
        val customBold = """{"schemaVersion":5,"activeSizeSp":36.0,"inactiveSizeSp":26.0,"translationSizeSp":16.0,"activeWeight":700,"inactiveWeight":600,"translationWeight":500}"""
        val preserved = LyricSettings.parse(customBold)
        assertEquals(36f, preserved.activeSizeSp, 0.01f)
        assertEquals(700, preserved.activeWeight)
        assertEquals(600, preserved.inactiveWeight)
        assertEquals(500, preserved.translationWeight)
    }
}