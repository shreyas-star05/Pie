package com.shreyas.pie.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.shreyas.pie.core.Kind

private val Light = lightColorScheme(
    primary = Color(0xFFD0651C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCC2),
    onPrimaryContainer = Color(0xFF3A1A04),
    secondary = Color(0xFF7A5A43),
    onSecondary = Color.White,
    background = Color(0xFFFFF8F1),
    onBackground = Color(0xFF2B2118),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF2B2118),
    surfaceVariant = Color(0xFFF5E9DD),
    onSurfaceVariant = Color(0xFF6E5E52),
    outline = Color(0xFFD5C3B3),
    error = Color(0xFFB3261E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF29B57),
    onPrimary = Color(0xFF2B1406),
    primaryContainer = Color(0xFF5A2D0C),
    onPrimaryContainer = Color(0xFFFFDCC2),
    secondary = Color(0xFFD8BBA3),
    onSecondary = Color(0xFF2B1406),
    background = Color(0xFF1C1410),
    onBackground = Color(0xFFF3E7DC),
    surface = Color(0xFF261C16),
    onSurface = Color(0xFFF3E7DC),
    surfaceVariant = Color(0xFF34271F),
    onSurfaceVariant = Color(0xFFC9B7A8),
    outline = Color(0xFF5A4A3E),
    error = Color(0xFFFFB4AB),
)

@Composable
fun PieTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

/** Red for money out, green for money in. */
object PieColors {
    val expense: Color
        @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFF8A80) else Color(0xFFC6463F)

    val income: Color
        @Composable get() = if (isSystemInDarkTheme()) Color(0xFF6FD69A) else Color(0xFF2E8B57)

    val warn: Color
        @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFC46B) else Color(0xFFB86200)

    @Composable
    fun of(kind: Kind): Color = if (kind == Kind.INCOME) income else expense
}
