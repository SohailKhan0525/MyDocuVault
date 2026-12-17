package com.mydocvault.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary            = Color(0xFF1652C5),
    onPrimary          = Color.White,
    primaryContainer   = Color(0xFFDCE9FF),
    onPrimaryContainer = Color(0xFF0C3677),
    secondary          = Color(0xFF006B5C),
    onSecondary        = Color.White,
    secondaryContainer = Color(0xFFD4F4EA),
    onSecondaryContainer = Color(0xFF09483C),
    surface            = Color(0xFFFFFFFF),
    onSurface          = Color(0xFF142849),
    surfaceVariant     = Color(0xFFE8EEF8),
    onSurfaceVariant   = Color(0xFF485A74),
    background         = Color(0xFFEFF4FC),
    onBackground       = Color(0xFF142849),
    tertiary           = Color(0xFF8D5204),
    tertiaryContainer  = Color(0xFFFFEBC2),
    onTertiaryContainer = Color(0xFF502E00),
    error              = Color(0xFFAA342C),
    onError            = Color.White,
    outline            = Color(0xFF64748D),
    outlineVariant     = Color(0xFFD5DEED)
)

private val DarkColors = darkColorScheme(
    primary            = Color(0xFFA7C7FF),
    onPrimary          = Color(0xFF082B60),
    primaryContainer   = Color(0xFF1C3963),
    onPrimaryContainer = Color(0xFFDCE9FF),
    secondary          = Color(0xFF83DFCA),
    onSecondary        = Color(0xFF053C32),
    secondaryContainer = Color(0xFF115348),
    onSecondaryContainer = Color(0xFFD4F4EA),
    surface            = Color(0xFF18253D),
    onSurface          = Color(0xFFE5EFFF),
    surfaceVariant     = Color(0xFF24344F),
    onSurfaceVariant   = Color(0xFFB6C7E0),
    background         = Color(0xFF0C1729),
    onBackground       = Color(0xFFE5EFFF),
    tertiary           = Color(0xFFFFCE82),
    tertiaryContainer  = Color(0xFF583F13),
    onTertiaryContainer = Color(0xFFFFEBBF),
    error              = Color(0xFFFFB4AB),
    onError            = Color(0xFF4A0000),
    outline            = Color(0xFF8A9EBB),
    outlineVariant     = Color(0xFF34445F)
)

@Composable
fun MyDocVaultTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        typography = VaultTypography,
        content = content
    )
}
