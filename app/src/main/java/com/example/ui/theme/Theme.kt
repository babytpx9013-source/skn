package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = NavyDeep,
    onPrimary = PureWhite,
    primaryContainer = InfoBlueSoft,
    onPrimaryContainer = NavyDeep,
    secondary = NavySecondary,
    onSecondary = PureWhite,
    secondaryContainer = SlateSurface,
    onSecondaryContainer = InkDark,
    tertiary = PendingOrange,
    onTertiary = PureWhite,
    tertiaryContainer = PendingOrangeSoft,
    onTertiaryContainer = InkDark,
    background = SlateSurface,
    onBackground = InkDark,
    surface = PureWhite,
    onSurface = InkDark,
    surfaceVariant = ColorTokens.LightSurfaceVariant,
    onSurfaceVariant = SlateMuted,
    outline = SlateBorder,
    error = LiveRed,
    onError = PureWhite,
    errorContainer = LiveRedSoft,
    onErrorContainer = LiveRedDark
)

private val DarkColorScheme = darkColorScheme(
    primary = ColorTokens.DarkPrimary,
    onPrimary = NavyDeep,
    primaryContainer = NavySecondary,
    onPrimaryContainer = PureWhite,
    secondary = InfoBlueSoft,
    onSecondary = NavyDeep,
    secondaryContainer = NavySurface,
    onSecondaryContainer = PureWhite,
    tertiary = PendingOrangeBright,
    onTertiary = NavyDeep,
    background = ColorTokens.DarkBackground,
    onBackground = PureWhite,
    surface = NavyDeep,
    onSurface = PureWhite,
    surfaceVariant = NavySurface,
    onSurfaceVariant = ColorTokens.DarkMutedText,
    outline = ColorTokens.DarkOutline,
    error = LiveRed,
    onError = PureWhite,
    errorContainer = LiveRedDark,
    onErrorContainer = PureWhite
)

private object ColorTokens {
    val LightSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFEBF1F7)
    val DarkPrimary = androidx.compose.ui.graphics.Color(0xFF93C5FD)
    val DarkBackground = androidx.compose.ui.graphics.Color(0xFF061526)
    val DarkMutedText = androidx.compose.ui.graphics.Color(0xFFAEC0D6)
    val DarkOutline = androidx.compose.ui.graphics.Color(0xFF28466B)
}

val SknShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun SknLiveTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SknTypography,
        shapes = SknShapes,
        content = content
    )
}
