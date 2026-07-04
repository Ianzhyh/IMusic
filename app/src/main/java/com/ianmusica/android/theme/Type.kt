package com.ianmusica.android.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// We will use standard fonts as close to San Francisco as possible
val AppleMusicFontFamily = FontFamily.Default

val AppleMusicMaterialTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        letterSpacing = 0.4.sp
    ),
    titleLarge = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = 0.36.sp
    ),
    titleMedium = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        letterSpacing = 0.35.sp
    ),
    titleSmall = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = 0.38.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        letterSpacing = (-0.41).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        letterSpacing = (-0.24).sp
    ),
    labelLarge = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = (-0.08).sp
    ),
    labelMedium = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.sp
    )
)

object IanMusicTypography {
    val LargeTitle = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        letterSpacing = 0.37.sp
    )
    val Title1 = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        letterSpacing = 0.36.sp
    )
    val Title2 = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = 0.35.sp
    )
    val Title3 = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.SemiBold, // 600
        fontSize = 25.sp,
        letterSpacing = 0.38.sp
    )
    val Headline = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        letterSpacing = (-0.41).sp
    )
    val Body = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Medium, // 500
        fontSize = 17.sp,
        letterSpacing = (-0.41).sp
    )
    val Subheadline = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Medium, // 500
        fontSize = 15.sp,
        letterSpacing = (-0.24).sp
    )
    val Footnote = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Normal, // 400
        fontSize = 13.sp,
        letterSpacing = (-0.08).sp
    )
    val Caption1 = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.sp
    )
    val Caption2 = TextStyle(
        fontFamily = AppleMusicFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.06.sp
    )
}
