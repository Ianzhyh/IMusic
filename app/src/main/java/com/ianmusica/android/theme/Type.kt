package com.ianmusica.android.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 字体族：桌面端 `--font-main` 是 Apple 系统字体栈
 * （`SF Pro Text / PingFang SC / Microsoft YaHei`），Android 上对应系统默认字体。
 */
val MelodixFontFamily = FontFamily.Default

/** 旧名兼容包装。 */
val AppleMusicFontFamily = MelodixFontFamily

/**
 * Material3 排版标尺，对齐桌面端 Melodix HIG 第 10 章。
 *
 * 关键差异（对齐前 → 对齐后）：
 * - 桌面端标题一律**收紧**字距（H1 `-0.02em`、区块标题 `-0.6px`），
 *   而旧实现沿用了 iOS 的**放宽**字距（`+0.36sp`）——本文件已全部改为收紧。
 * - 桌面端正文/元数据字距接近 0（不额外调整），旧实现给了 `-0.41sp` 的过紧字距。
 * - 元数据（Caption）桌面端是 400 字重，旧实现误用 500。
 */
val MelodixMaterialTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        letterSpacing = (-0.6).sp
    ),
    titleLarge = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = (-0.5).sp
    ),
    titleMedium = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        letterSpacing = (-0.3).sp
    ),
    titleSmall = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = (-0.2).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        letterSpacing = (-0.2).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        letterSpacing = (-0.1).sp
    ),
    bodySmall = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 0.sp
    ),
    labelMedium = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.01.sp
    ),
    labelSmall = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 0.15.sp
    )
)

/** 旧名兼容包装。 */
val AppleMusicMaterialTypography = MelodixMaterialTypography

/**
 * 业务排版角色，命名与数值对齐桌面端实测标尺。
 *
 * 字号保持了移动端可读性（桌面 14px 正文在手机上偏小，故正文档保持 17/15），
 * 但**字距、字重、层级关系**已与桌面端一致。
 */
object IanMusicTypography {
    /** 页面大标题（桌面 `.home-greeting`）：32/700，收紧字距 */
    val LargeTitle = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        letterSpacing = (-0.6).sp
    )

    /** 页面标题 H1（桌面歌单页 / 搜索页 `32px/700/-0.5px`） */
    val Title1 = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        letterSpacing = (-0.5).sp
    )

    /** 次级页面标题（桌面设置页 H2 `24px/700/-0.5px`） */
    val Title2 = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = (-0.5).sp
    )

    /** 区块标题（桌面 `.section-title` `24px/700/-0.6px`） */
    val Title3 = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.6).sp
    )

    /**
     * 全屏播放器的歌名。
     *
     * 单独一个令牌，因为它正好落在 Title3(24sp) 与 Headline(17sp) 之间的空档：
     * 之前用 Title2 = 28sp，在 375dp 宽的屏幕上占掉近半屏宽，一行放不下只能跑马灯，
     * 观感很挤。20sp 是移动端播放器歌名的常规量级。
     */
    val PlayerTitle = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        letterSpacing = (-0.3).sp
    )

    /** 区块标题的语义别名，对应桌面 `.section-title`。 */
    val SectionTitle = Title3

    /** 小节标题（桌面设置卡标题 `16px/600`） */
    val Headline = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        letterSpacing = (-0.2).sp
    )

    /** 列表项标题（桌面歌曲行 `14px/500`、卡片名 `14.5px/650/-0.2px`） */
    val Body = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        letterSpacing = (-0.2).sp
    )

    /** 列表项标题的紧凑档（桌面歌曲行 14px） */
    val ItemTitle = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        letterSpacing = (-0.1).sp
    )

    /** 副标题 / 歌手名（桌面 `13px` 元数据） */
    val Subheadline = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        letterSpacing = (-0.1).sp
    )

    /** 正文（桌面 Body `14px/400`） */
    val BodySmall = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        letterSpacing = 0.sp
    )

    /** 元数据 / 时长 / 歌手（桌面 `13px/400`） */
    val Footnote = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        letterSpacing = 0.sp
    )

    /** 说明文字（桌面 Caption `12px/400/+0.01em`） */
    val Caption1 = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        letterSpacing = 0.01.sp
    )

    /** 极小标注（桌面 Micro Label `10px/600/+0.15em`，文案通常大写） */
    val Caption2 = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.02.sp
    )

    /** 列表表头（桌面 `.common-list-header`：`12px/600/+0.5px` + 大写） */
    val TableHeader = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 0.5.sp
    )

    /** 微标签（桌面 HIG §10.2 Micro Label：`10px/600/+0.15em` + 大写） */
    val MicroLabel = TextStyle(
        fontFamily = MelodixFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 0.15.sp
    )
}

/** 语义别名：新代码用这个名字。 */
val MelodixTypography = IanMusicTypography
