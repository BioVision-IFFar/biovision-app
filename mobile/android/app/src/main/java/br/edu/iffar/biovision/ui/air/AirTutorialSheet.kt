package br.edu.iffar.biovision.ui.air

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.edu.iffar.biovision.data.local.air.AirLimits

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AirTutorialSheet(onDismiss: () -> Unit, onFinish: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val blue = Color(0xFF2196F3)
    MaterialTheme(colorScheme = darkColorScheme(
        primary = blue, onPrimary = Color.White,
        surface = Color(0xFF1F2321), onSurface = Color(0xFFE3E5E1),
        onSurfaceVariant = Color(0xFFB8BEB8), outlineVariant = Color(0xFF363C37)
    )) {
        ModalBottomSheet(onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 24.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Conheça o BioVision AIR", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, "Fechar tutorial")
                    }
                }
                Text("${step + 1} de 3", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth(),
                    color = blue, trackColor = MaterialTheme.colorScheme.outlineVariant)
                AnimatedContent(step, modifier = Modifier.weight(1f, fill = false), label = "air_tutorial_step") { page ->
                    Column(Modifier.fillMaxWidth().height(280.dp).verticalScroll(rememberScrollState())
                        .padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Icon(when (page) {
                            0 -> Icons.Outlined.PhotoCamera
                            1 -> Icons.Outlined.CenterFocusStrong
                            else -> Icons.Outlined.SaveAlt
                        }, null, tint = Color(0xFF90CAF9), modifier = Modifier.size(40.dp))
                        Text(when (page) {
                            0 -> "Escolha o que contar"
                            1 -> "Feito com YOLO11n"
                            else -> "Guarde sua análise"
                        }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text(when (page) {
                            0 -> "Selecione Humanos, Bovinos ou Equinos. Tire uma foto, grave ou importe um vídeo de até ${AirLimits.MAX_VIDEO_DURATION_MS / 1000} segundos. Uma categoria por análise."
                            1 -> "O AIR combina o YOLO11n da Ultralytics, treinado no conjunto COCO, com o rastreamento de objetos da Equipe BioVision. O modelo já vem no app e a análise acontece no seu celular."
                            else -> "Veja a contagem e as marcações. Salve no aparelho ou baixe a foto ou o vídeo anotado. A análise também pode continuar em segundo plano, com aviso nas notificações."
                        }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (page == 1) Text("A contagem é uma estimativa: movimentos e animais encobertos podem causar erros. O AIR não identifica espécies do catálogo.",
                            style = MaterialTheme.typography.bodyMedium, color = Color(0xFF90CAF9))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (step > 0) IconButton(onClick = { step-- }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Etapa anterior")
                    }
                    Button(onClick = { if (step < 2) step++ else onFinish() },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(if (step < 2) "Próximo" else "Começar")
                    }
                }
            }
        }
    }
}
