package com.example.tallyup.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.tallyup.R

// Fonts and type scale adapted from Kanri (GPL-3.0, see NOTICE-UI-ATTRIBUTION.md).
/** Used only for screen titles / the wordmark. */
val Panchang = FontFamily(Font(R.font.panchang_bold, FontWeight.Bold))

val GoogleSans = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_medium, FontWeight.Medium),
    Font(R.font.google_sans_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_bold, FontWeight.Bold),
    Font(R.font.google_sans_extrabold, FontWeight.ExtraBold)
)

private fun ts(w: FontWeight, size: Int, line: Int, ls: Double) =
    TextStyle(fontFamily = GoogleSans, fontWeight = w, fontSize = size.sp, lineHeight = line.sp, letterSpacing = ls.sp)

val TallyTypography = Typography(
    displayLarge = ts(FontWeight.Normal, 57, 64, -0.25),
    displayMedium = ts(FontWeight.Normal, 45, 52, 0.0),
    displaySmall = ts(FontWeight.Normal, 36, 44, 0.0),
    headlineLarge = ts(FontWeight.Normal, 32, 40, 0.0),
    headlineMedium = ts(FontWeight.Normal, 28, 36, 0.0),
    headlineSmall = ts(FontWeight.Normal, 24, 32, 0.0),
    titleLarge = ts(FontWeight.SemiBold, 22, 28, 0.0),
    titleMedium = ts(FontWeight.SemiBold, 16, 24, 0.15),
    titleSmall = ts(FontWeight.Medium, 14, 20, 0.1),
    bodyLarge = ts(FontWeight.Normal, 16, 24, 0.5),
    bodyMedium = ts(FontWeight.Normal, 14, 20, 0.25),
    bodySmall = ts(FontWeight.Normal, 12, 16, 0.4),
    labelLarge = ts(FontWeight.Medium, 14, 20, 0.1),
    labelMedium = ts(FontWeight.Medium, 12, 16, 0.5),
    labelSmall = ts(FontWeight.Medium, 11, 16, 0.5)
)
