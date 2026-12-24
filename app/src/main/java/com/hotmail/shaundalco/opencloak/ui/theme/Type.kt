package com.hotmail.shaundalco.opencloak.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.hotmail.shaundalco.opencloak.R

private val Archivo = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
)
private val ArchivoExpanded = FontFamily(Font(R.font.archivo_expanded, FontWeight.SemiBold))

private fun wide(size: Int, line: Int) = TextStyle(
    fontFamily = ArchivoExpanded,
    fontWeight = FontWeight.SemiBold,
    fontSize = size.sp,
    lineHeight = line.sp,
)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Archivo,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

val Typography = Typography(
    displaySmall = wide(36, 40),
    headlineSmall = wide(24, 30),
    titleLarge = wide(18, 24),
    titleMedium = text(16, 22, FontWeight.SemiBold),
    titleSmall = text(15, 20, FontWeight.SemiBold),
    bodyLarge = text(16, 23),
    bodyMedium = text(15, 21),
    bodySmall = text(14, 19),
    labelLarge = text(15, 20, FontWeight.SemiBold),
    labelMedium = text(13, 18),
    labelSmall = text(12, 16),
)
