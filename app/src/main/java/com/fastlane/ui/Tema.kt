package com.fastlane.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Claro = lightColorScheme(
    primary = Color(0xFFB33C00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCE),
    onPrimaryContainer = Color(0xFF380D00),
    secondary = Color(0xFFB33C00),
    secondaryContainer = Color(0xFFFFDBCE),
    onSecondaryContainer = Color(0xFF380D00),
    background = Color(0xFFFCFCFD),
    surface = Color(0xFFFCFCFD),
    surfaceVariant = Color(0xFFE9EAED),
    surfaceContainerLow = Color(0xFFF5F5F7),
    surfaceContainer = Color(0xFFF0F1F3),
    surfaceContainerHigh = Color(0xFFEAEBEE),
    surfaceContainerHighest = Color(0xFFE4E5E9),
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFFFF8A57),
    onPrimary = Color(0xFF3A1000),
    primaryContainer = Color(0xFF6B2500),
    onPrimaryContainer = Color(0xFFFFDBCE),
    secondary = Color(0xFFFF8A57),
    secondaryContainer = Color(0xFF4A2414),
    onSecondaryContainer = Color(0xFFFFDBCE),
    background = Color(0xFF0B0C0E),
    onBackground = Color(0xFFE4E6EA),
    surface = Color(0xFF0B0C0E),
    onSurface = Color(0xFFE4E6EA),
    surfaceVariant = Color(0xFF2A2D31),
    onSurfaceVariant = Color(0xFFB4B9C0),
    surfaceContainerLow = Color(0xFF131417),
    surfaceContainer = Color(0xFF17191C),
    surfaceContainerHigh = Color(0xFF1F2124),
    surfaceContainerHighest = Color(0xFF292B2F),
    outline = Color(0xFF8A9099),
    outlineVariant = Color(0xFF33363B),
)

/** Claro u oscuro, según el sistema. */
@Composable
fun TemaFastLane(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Oscuro else Claro, content = content)
}
