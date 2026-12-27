package br.edu.iffar.biovision.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import br.edu.iffar.biovision.data.local.media.SharedMediaKind

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedMediaModelSheet(kind: SharedMediaKind, onDismiss: () -> Unit, onRecognition: () -> Unit, onCount: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF1F2321)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Escolha o modelo", Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                style = MaterialTheme.typography.titleLarge, color = Color.White)
            ListItem(headlineContent = { Text(if (kind == SharedMediaKind.Video) "Reconhecer vídeo" else "Reconhecer foto") },
                leadingContent = { Icon(if (kind == SharedMediaKind.Video) Icons.Outlined.Videocam else Icons.Outlined.PhotoCamera,
                    null, tint = Color(0xFFA8DAB5)) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent,
                    headlineColor = Color.White), modifier = Modifier.clickable(onClick = onRecognition))
            ListItem(headlineContent = { Text("Contagem de Espécimes") },
                leadingContent = { Icon(Icons.Outlined.Air, null, tint = Color(0xFF90CAF9)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = Color.White),
                modifier = Modifier.clickable(onClick = onCount))
        }
    }
}
