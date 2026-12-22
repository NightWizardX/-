package com.nwx.expensetracker.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// The app's own green, for Android 8 to 11. Every role is set: the ones left out would be Material's
// purple. Text has a contrast of at least 4.5:1 on every surface it is used on.
private val LightColors = lightColorScheme(
    primary = Color(0xFF217228),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB9F0B8),
    onPrimaryContainer = Color(0xFF002204),
    inversePrimary = Color(0xFF8BD986),
    secondary = Color(0xFF52634F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E8D0),
    onSecondaryContainer = Color(0xFF101F10),
    tertiary = Color(0xFF007063),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF94F4E2),
    onTertiaryContainer = Color(0xFF00201B),
    background = Color(0xFFF8FBF4),
    onBackground = Color(0xFF191D18),
    surface = Color(0xFFF8FBF4),
    onSurface = Color(0xFF191D18),
    surfaceVariant = Color(0xFFDAE6D8),
    onSurfaceVariant = Color(0xFF40493F),
    surfaceTint = Color(0xFF217228),
    inverseSurface = Color(0xFF2D322D),
    inverseOnSurface = Color(0xFFEDF2EC),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF707A6E),
    outlineVariant = Color(0xFFBECABD),
    scrim = Color.Black,
    surfaceBright = Color(0xFFF8FBF4),
    surfaceDim = Color(0xFFD6DCD5),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5EE),
    surfaceContainer = Color(0xFFECF0E8),
    surfaceContainerHigh = Color(0xFFE6EAE2),
    surfaceContainerHighest = Color(0xFFDEE4DD),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DD49D),
    onPrimary = Color(0xFF00390C),
    primaryContainer = Color(0xFF145218),
    onPrimaryContainer = Color(0xFFB9F0B8),
    inversePrimary = Color(0xFF1A6D23),
    secondary = Color(0xFFB8CCB5),
    onSecondary = Color(0xFF243423),
    secondaryContainer = Color(0xFF3A4B39),
    onSecondaryContainer = Color(0xFFD5E8D0),
    tertiary = Color(0xFF80CBC4),
    onTertiary = Color(0xFF003830),
    tertiaryContainer = Color(0xFF005047),
    onTertiaryContainer = Color(0xFF94F4E2),
    background = Color(0xFF111410),
    onBackground = Color(0xFFDEE4DD),
    surface = Color(0xFF111410),
    onSurface = Color(0xFFDEE4DD),
    surfaceVariant = Color(0xFF40493F),
    onSurfaceVariant = Color(0xFFBECABD),
    surfaceTint = Color(0xFF9DD49D),
    inverseSurface = Color(0xFFDEE4DD),
    inverseOnSurface = Color(0xFF2D322D),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF899487),
    outlineVariant = Color(0xFF40493F),
    scrim = Color.Black,
    surfaceBright = Color(0xFF363A35),
    surfaceDim = Color(0xFF111410),
    surfaceContainerLowest = Color(0xFF091008),
    surfaceContainerLow = Color(0xFF191D18),
    surfaceContainer = Color(0xFF1D211C),
    surfaceContainerHigh = Color(0xFF282B26),
    surfaceContainerHighest = Color(0xFF313631),
)

/** The colours of the user's wallpaper on Android 12 and later, else the app's own; light or dark as the phone. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), content = content)
}
