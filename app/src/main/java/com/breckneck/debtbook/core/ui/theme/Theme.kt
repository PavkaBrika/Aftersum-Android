package com.breckneck.debtbook.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * Mirrors the [darkTheme] argument passed to [DebtBookTheme]. Use instead of
 * [androidx.compose.foundation.isSystemInDarkTheme] so cards and surfaces stay in sync
 * when the app later forces light/dark independently of the system.
 */
val LocalDebtBookDarkTheme = staticCompositionLocalOf { false }

private val LightColorScheme = lightPalette.materialScheme(lightColorScheme(), darkPalette)
private val DarkColorScheme = darkPalette.materialScheme(darkColorScheme(), lightPalette)

@Composable
fun DebtBookTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    CompositionLocalProvider(
        LocalSpacing provides Spacing(),
        LocalElevation provides Elevation(),
        LocalDebtBookDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DebtBookTypography,
            shapes = Shapes,
            content = content
        )
    }
}
