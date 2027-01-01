package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.R

// Each file holds the regular weight only. Declaring it once lets Android embolden heavier text;
// listing it again as Bold would draw "bold" text at the regular weight.
private val Fraunces = FontFamily(Font(R.font.fraunces))
private val IbmPlexSans = FontFamily(Font(R.font.ibm_plex_sans))
private val IbmPlexMono = FontFamily(Font(R.font.ibm_plex_mono))

/** Doses, phone numbers and registration numbers: monospaced, so digits line up. */
object DataType {
    val hotline = data(56.sp, 56.sp, FontWeight.Bold)
    val title = data(16.sp, 22.sp, FontWeight.SemiBold)
    val body = data(14.sp, 20.sp, FontWeight.Normal)

    private fun data(size: TextUnit, line: TextUnit, weight: FontWeight) = TextStyle(
        fontFamily = IbmPlexMono,
        fontWeight = weight,
        fontSize = size,
        lineHeight = line,
        fontFeatureSettings = "tnum",
    )
}

internal val EnglishTypography = parchaTypography(Fraunces, IbmPlexSans, tighten = true)

// Android draws Devanagari letters with its own Noto font, since neither family has them. The marks
// above and below the line need more room, so Nepali is never tightened.
internal val NepaliTypography = parchaTypography(Fraunces, IbmPlexSans, tighten = false)

private fun parchaTypography(display: FontFamily, body: FontFamily, tighten: Boolean): Typography {
    val extraLine = if (tighten) 0 else 6

    fun style(family: FontFamily, weight: FontWeight, size: Int, line: Int, tracking: Double = 0.0) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = (line + if (size >= 20) extraLine else extraLine / 3).sp,
        letterSpacing = if (tighten) tracking.sp else 0.sp,
    )

    return Typography(
        displayLarge = style(display, FontWeight.SemiBold, 46, 48, -1.4),
        displayMedium = style(display, FontWeight.SemiBold, 38, 41, -1.0),
        displaySmall = style(display, FontWeight.SemiBold, 32, 36, -0.7),
        headlineLarge = style(display, FontWeight.SemiBold, 29, 34, -0.5),
        headlineMedium = style(display, FontWeight.SemiBold, 25, 30, -0.4),
        headlineSmall = style(display, FontWeight.SemiBold, 21, 27, -0.2),
        titleLarge = style(display, FontWeight.SemiBold, 19, 25, -0.1),
        titleMedium = style(body, FontWeight.SemiBold, 17, 23),
        titleSmall = style(body, FontWeight.SemiBold, 15, 21),
        bodyLarge = style(body, FontWeight.Normal, 16, 24),
        bodyMedium = style(body, FontWeight.Normal, 15, 22),
        bodySmall = style(body, FontWeight.Normal, 13, 19),
        labelLarge = style(body, FontWeight.SemiBold, 15, 20),
        labelMedium = style(body, FontWeight.SemiBold, 13, 17),
        labelSmall = style(body, FontWeight.Medium, 12, 16),
    )
}
