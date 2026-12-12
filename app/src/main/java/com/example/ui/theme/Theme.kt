package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class FinSemanticColors(
    val gain: Color,
    val gainSoft: Color,
    val loss: Color,
    val lossSoft: Color,
    val benchmark: Color,
    val benchmarkSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val heroBg: Color,
    val heroFg: Color,
    val cardBorder: Color,
    val raisedSurface: Color
)

val LocalFinColors = staticCompositionLocalOf {
    FinSemanticColors(
        gain = FinEmerald,
        gainSoft = FinEmeraldSoft,
        loss = FinLossLight,
        lossSoft = FinLossSoftLight,
        benchmark = FinBenchmarkLight,
        benchmarkSoft = FinBenchmarkSoftLight,
        warning = FinAmberLight,
        warningSoft = FinAmberSoftLight,
        heroBg = FinEmeraldHero,
        heroFg = Color.White,
        cardBorder = FinLightBorder,
        raisedSurface = FinLightRaised
    )
}

private val LightColorScheme = lightColorScheme(
    primary = FinEmerald,
    onPrimary = Color.White,
    primaryContainer = FinEmeraldSoft,
    onPrimaryContainer = FinEmeraldHero,
    secondary = FinBenchmarkLight,
    onSecondary = Color.White,
    secondaryContainer = FinBenchmarkSoftLight,
    onSecondaryContainer = Color(0xFF281951),
    tertiary = FinAmberLight,
    onTertiary = Color.White,
    tertiaryContainer = FinAmberSoftLight,
    onTertiaryContainer = Color(0xFF422400),
    background = FinLightBg,
    onBackground = FinLightInk,
    surface = FinLightCard,
    onSurface = FinLightInk,
    surfaceVariant = FinLightRaised,
    onSurfaceVariant = FinLightMuted,
    outline = FinLightBorder,
    outlineVariant = Color(0xFFE7ECF1),
    error = FinLossLight,
    onError = Color.White,
    errorContainer = FinLossSoftLight,
    onErrorContainer = Color(0xFF6B0E20)
)

private val DarkColorScheme = darkColorScheme(
    primary = FinMint,
    onPrimary = Color(0xFF04261B),
    primaryContainer = FinMintSoft,
    onPrimaryContainer = FinMint,
    secondary = FinBenchmarkDark,
    onSecondary = Color(0xFF20153E),
    secondaryContainer = FinBenchmarkSoftDark,
    onSecondaryContainer = FinBenchmarkDark,
    tertiary = FinAmberDark,
    onTertiary = Color(0xFF2E1B00),
    tertiaryContainer = FinAmberSoftDark,
    onTertiaryContainer = FinAmberDark,
    background = FinDarkBg,
    onBackground = FinDarkInk,
    surface = FinDarkCard,
    onSurface = FinDarkInk,
    surfaceVariant = FinDarkRaised,
    onSurfaceVariant = FinDarkMuted,
    outline = FinDarkBorder,
    outlineVariant = Color(0xFF1F2B43),
    error = FinLossDark,
    onError = Color(0xFF4C0816),
    errorContainer = FinLossSoftDark,
    onErrorContainer = FinLossDark
)

private val FinSightShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun FinSightTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val finColors = if (darkTheme) {
        FinSemanticColors(
            gain = FinMint,
            gainSoft = FinMintSoft,
            loss = FinLossDark,
            lossSoft = FinLossSoftDark,
            benchmark = FinBenchmarkDark,
            benchmarkSoft = FinBenchmarkSoftDark,
            warning = FinAmberDark,
            warningSoft = FinAmberSoftDark,
            heroBg = FinEmeraldHeroDark,
            heroFg = Color(0xFFECF9F3),
            cardBorder = FinDarkBorder,
            raisedSurface = FinDarkRaised
        )
    } else {
        FinSemanticColors(
            gain = FinEmerald,
            gainSoft = FinEmeraldSoft,
            loss = FinLossLight,
            lossSoft = FinLossSoftLight,
            benchmark = FinBenchmarkLight,
            benchmarkSoft = FinBenchmarkSoftLight,
            warning = FinAmberLight,
            warningSoft = FinAmberSoftLight,
            heroBg = FinEmeraldHero,
            heroFg = Color.White,
            cardBorder = FinLightBorder,
            raisedSurface = FinLightRaised
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalFinColors provides finColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FinSightTypography,
            shapes = FinSightShapes,
            content = content
        )
    }
}
