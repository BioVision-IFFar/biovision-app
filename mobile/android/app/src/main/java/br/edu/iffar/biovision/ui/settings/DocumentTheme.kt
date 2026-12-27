package br.edu.iffar.biovision.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
internal fun DocumentTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFFA8DAB5), onPrimary = Color(0xFF103820),
        background = Color(0xFF121413), surface = Color(0xFF121413),
        onBackground = Color(0xFFE3E5E1), onSurface = Color(0xFFE3E5E1),
        surfaceVariant = Color(0xFF252925), onSurfaceVariant = Color(0xFFB8BEB8),
        outline = Color(0xFF7A847C), outlineVariant = Color(0xFF363C37)
    ), content = content)
}
