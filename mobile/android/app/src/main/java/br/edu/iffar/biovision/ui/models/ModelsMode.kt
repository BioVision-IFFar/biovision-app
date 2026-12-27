package br.edu.iffar.biovision.ui.models

import androidx.compose.ui.graphics.Color

enum class ModelsMode {
    Recognition,
    Air;

    val actionColor: Color get() = if (this == Air) Color(0xFF2196F3) else Color(0xFF4CAF50)
    val navigationColor: Color get() = if (this == Air) Color(0xFF2196F3) else Color(0xFF3DD368)
    val highlightColor: Color get() = if (this == Air) Color(0xFF90CAF9) else Color(0xFF8BEA52)
}
