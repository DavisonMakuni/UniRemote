package com.purpleblues.uniremote.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val UniRemoteDarkColorScheme = darkColorScheme(
    primary = PrimaryAccent,
    onPrimary = PrimaryText,
    primaryContainer = SelectedCardBg,
    onPrimaryContainer = PrimaryText,
    secondary = AccentBlue,
    onSecondary = PrimaryText,
    secondaryContainer = ButtonBg,
    onSecondaryContainer = PrimaryText,
    tertiary = PurpleAccent,
    onTertiary = PrimaryText,
    background = BgMain,
    onBackground = PrimaryText,
    surface = CardBg,
    onSurface = PrimaryText,
    surfaceVariant = BgSecondary,
    onSurfaceVariant = SecondaryText,
    outline = BorderColor,
    outlineVariant = BorderColor,
    error = PowerOffRed,
    onError = PrimaryText
)

val UniRemoteShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun UniRemoteTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = UniRemoteDarkColorScheme,
        typography = UniRemoteTypography,
        shapes = UniRemoteShapes,
        content = content
    )
}
