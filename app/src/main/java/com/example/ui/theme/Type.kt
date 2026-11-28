package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

val InterFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

object MatrixTextStyles {
    val monoTabular = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontFeatureSettings = "tnum",
        letterSpacing = (-0.2).sp
    )

    val clockDigits = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
        letterSpacing = (-1.2).sp
    )

    val tileEyebrow = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
        fontFeatureSettings = "tnum"
    )

    val monoCaption = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontFeatureSettings = "tnum"
    )

    val monoBody = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum"
    )

    val sansBody = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    val sansTitle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    )
}

val MatrixTypography = Typography(
    displayLarge = MatrixTextStyles.clockDigits.copy(fontSize = 48.sp, lineHeight = 52.sp),
    headlineMedium = MatrixTextStyles.sansTitle.copy(fontSize = 20.sp, lineHeight = 24.sp),
    titleMedium = MatrixTextStyles.sansTitle.copy(fontSize = 14.sp, lineHeight = 18.sp),
    titleSmall = MatrixTextStyles.tileEyebrow,
    bodyMedium = MatrixTextStyles.sansBody,
    bodySmall = MatrixTextStyles.monoBody,
    labelMedium = MatrixTextStyles.monoBody,
    labelSmall = MatrixTextStyles.monoCaption
)
