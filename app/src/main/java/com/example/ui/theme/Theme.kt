package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** A colour pair for filled controls plus its quieter wash, for one meaning. */
@Immutable
data class Tone(
    val solid: Color,
    val onSolid: Color,
    val wash: Color,
    val onWash: Color,
)

/** Meanings Material's colour roles have no slot for. */
@Immutable
data class ParchaColors(
    /** The large ink field behind the app bar and screen mastheads. */
    val inkField: Color,
    val onInkField: Color,
    val onInkFieldMuted: Color,
    /** Ruled lines and perforations on a slip. Decorative only. */
    val rule: Color,
    val marigold: Tone,
    val danger: Tone,
    val success: Tone,
    val info: Tone,
)

private val LightParcha = ParchaColors(
    inkField = CarbonInk,
    onInkField = LoktaPaper,
    onInkFieldMuted = CarbonInkMuted,
    rule = RuledLine,
    marigold = Tone(Marigold, MarigoldStem, MarigoldWash, MarigoldText),
    danger = Tone(Laligurans, LoktaPaper, LaliguransWash, LaliguransText),
    success = Tone(Tulsi, LoktaPaper, TulsiWash, TulsiText),
    info = Tone(BallpointInk, LoktaPaper, BagmatiWash, BagmatiText),
)

private val DarkParcha = ParchaColors(
    inkField = NightCarbon,
    onInkField = NightText,
    onInkFieldMuted = CarbonInkMuted,
    rule = NightRuledLine,
    marigold = Tone(NightMarigold, MarigoldStem, NightMarigoldWash, NightMarigoldText),
    danger = Tone(NightLaligurans, LoktaPaper, NightLaliguransWash, NightLaliguransText),
    success = Tone(NightTulsi, NightTulsiInk, NightTulsiWash, NightTulsiText),
    info = Tone(NightBallpoint, NightBallpointText, NightBagmatiWash, NightBagmatiText),
)

val LocalParchaColors = staticCompositionLocalOf { LightParcha }

private val LightColorScheme = lightColorScheme(
    primary = BallpointInk,
    onPrimary = LoktaPaper,
    primaryContainer = InkWash,
    onPrimaryContainer = CarbonInk,
    inversePrimary = NightBallpoint,
    secondary = Tulsi,
    onSecondary = LoktaPaper,
    secondaryContainer = InkWash,
    onSecondaryContainer = CarbonInk,
    tertiary = MarigoldText,
    onTertiary = LoktaPaper,
    tertiaryContainer = MarigoldWash,
    onTertiaryContainer = MarigoldText,
    background = CounterMist,
    onBackground = WrittenText,
    surface = LoktaPaper,
    onSurface = WrittenText,
    surfaceVariant = CounterShade,
    onSurfaceVariant = FadedText,
    surfaceTint = BallpointInk,
    inverseSurface = CarbonInk,
    inverseOnSurface = LoktaPaper,
    outline = FieldOutline,
    outlineVariant = RuledLine,
    error = Laligurans,
    onError = LoktaPaper,
    errorContainer = LaliguransWash,
    onErrorContainer = LaliguransText,
    scrim = InkScrim,
    surfaceBright = LoktaPaper,
    surfaceDim = CounterShade,
    surfaceContainerLowest = LoktaPaper,
    surfaceContainerLow = LoktaPaper,
    surfaceContainer = LoktaPaper,
    surfaceContainerHigh = LoktaPaper,
    surfaceContainerHighest = CounterShade,
)

private val DarkColorScheme = darkColorScheme(
    primary = NightBallpoint,
    onPrimary = NightBallpointText,
    primaryContainer = NightInkWash,
    onPrimaryContainer = NightInkWashText,
    inversePrimary = BallpointInk,
    secondary = NightTulsi,
    onSecondary = NightTulsiInk,
    secondaryContainer = NightInkWash,
    onSecondaryContainer = NightInkWashText,
    tertiary = NightMarigold,
    onTertiary = MarigoldStem,
    tertiaryContainer = NightMarigoldWash,
    onTertiaryContainer = NightMarigoldText,
    background = NightCounter,
    onBackground = NightText,
    surface = NightPaper,
    onSurface = NightText,
    surfaceVariant = NightShade,
    onSurfaceVariant = NightFadedText,
    surfaceTint = NightBallpoint,
    inverseSurface = InkWash,
    inverseOnSurface = CarbonInk,
    outline = NightFieldOutline,
    outlineVariant = NightRuledLine,
    error = NightLaliguransBright,
    onError = NightLaliguransWash,
    errorContainer = NightLaliguransWash,
    onErrorContainer = NightLaliguransText,
    scrim = InkScrim,
    surfaceBright = NightShade,
    surfaceDim = NightCounter,
    surfaceContainerLowest = NightCounter,
    surfaceContainerLow = NightPaper,
    surfaceContainer = NightPaper,
    surfaceContainerHigh = NightPaper,
    surfaceContainerHighest = NightShade,
)

private val ParchaShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun ParchaPulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isNepali: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalParchaColors provides if (darkTheme) DarkParcha else LightParcha) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = if (isNepali) NepaliTypography else EnglishTypography,
            shapes = ParchaShapes,
            content = content,
        )
    }
}
