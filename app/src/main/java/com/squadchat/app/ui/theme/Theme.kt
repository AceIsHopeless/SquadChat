package com.squadchat.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SquadColorScheme = darkColorScheme(
    primary = PrimaryPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B1A7A),
    onPrimaryContainer = Color(0xFFEDE4FF),
    secondary = Lavender,
    onSecondary = Color(0xFF1B1030),
    secondaryContainer = Color(0xFF2B1D45),
    onSecondaryContainer = Lavender,
    tertiary = Color(0xFFF0ABFC),
    onTertiary = Color(0xFF2A0A31),
    background = BgDeep,
    onBackground = TextPrimary,
    surface = BgDeep,
    onSurface = TextPrimary,
    surfaceVariant = CardElevated,
    onSurfaceVariant = LavenderMuted,
    surfaceContainerLowest = BgDeep,
    surfaceContainerLow = CardDark,
    surfaceContainer = CardDark,
    surfaceContainerHigh = CardElevated,
    surfaceContainerHighest = CardElevated,
    surfaceTint = PrimaryPurple,
    outline = OutlinePurple,
    outlineVariant = OutlineSoft,
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorContainer,
    onErrorContainer = OnErrorContainer,
    inverseSurface = TextPrimary,
    inverseOnSurface = BgDeep,
    scrim = Color(0xCC000000),
)

@Composable
fun SquadChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SquadColorScheme,
        typography = SquadTypography,
        content = content,
    )
}
