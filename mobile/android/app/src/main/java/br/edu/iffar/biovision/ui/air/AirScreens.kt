package br.edu.iffar.biovision.ui.air

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import br.edu.iffar.biovision.data.local.air.AirCategory
import br.edu.iffar.biovision.ui.recognition.VideoPlayerView
import br.edu.iffar.biovision.ui.recognition.RecognitionLoadingScreen
import br.edu.iffar.biovision.ui.recognition.RecognitionPresentation
import coil.compose.AsyncImage

private val AirBlue = Color(0xFF2196F3)
private val AirSurface = Color(0xFF1F2321)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AirCategorySheet(onDismiss: () -> Unit, onSelect: (AirCategory) -> Unit) {
    var selected by remember { mutableStateOf<AirCategory?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF121411)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("O que você quer contar?", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            AirCategory.entries.forEach { category ->
                Row(Modifier.fillMaxWidth().testTag("air-category-${category.name}")
                    .clickable { selected = category }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (category == AirCategory.Humans) Icons.Default.Person else Icons.Default.Pets,
                        null, tint = Color(0xFF90CAF9))
                    Text(category.label, Modifier.weight(1f).padding(horizontal = 16.dp), color = Color.White, fontSize = 16.sp)
                    RadioButton(selected = selected == category, onClick = { selected = category },
                        colors = RadioButtonDefaults.colors(selectedColor = AirBlue, unselectedColor = Color.Gray))
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = { selected?.let(onSelect) }, enabled = selected != null,
                modifier = Modifier.fillMaxWidth().height(56.dp).testTag("air-continue"),
                shape = RoundedCornerShape(8.dp), colors = ButtonDefaults.buttonColors(containerColor = AirBlue)) {
                Text("Continuar", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun AirResultOverlay(state: AirState, onDismiss: () -> Unit, onSave: () -> Unit, onDownload: () -> Unit,
                     onBackground: () -> Unit = onDismiss) {
    if (state == AirState.Idle) return
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.statusBarColor = android.graphics.Color.BLACK
                window.navigationBarColor = android.graphics.Color.BLACK
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
                if (android.os.Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = false
            }
        }
        if (state is AirState.Loading) {
            Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
                RecognitionLoadingScreen(state.mediaFile, state.isVideo, onDismiss, onBackground,
                    RecognitionPresentation.FullScreen, allowBackground = true)
            }
            return@Dialog
        }
        MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = AirBlue)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF121411)).systemBarsPadding().testTag("air-result")) {
                val imageHeight = maxHeight * 0.48f
                when (state) {
                    is AirState.Loading -> Unit
                    is AirState.Error -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.ErrorOutline, null, tint = Color(0xFFFFB4AB), modifier = Modifier.size(48.dp))
                        Text(state.message, color = Color.White, modifier = Modifier.padding(vertical = 20.dp))
                        Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = AirBlue)) { Text("Voltar") }
                    }
                    is AirState.Result -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                        item {
                            Box(Modifier.fillMaxWidth().height(imageHeight).background(Color.Black)) {
                                if (state.analysis.annotatedVideo != null) VideoPlayerView(state.analysis.annotatedVideo, Modifier.fillMaxSize())
                                else AsyncImage(state.analysis.annotatedPhoto, "Foto com marcações de contagem",
                                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                IconButton(onClick = onDismiss, enabled = !state.busy,
                                    modifier = Modifier.padding(12.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Color.White)
                                }
                            }
                        }
                        item {
                            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                Text("Contagem de espécimes", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(AirSurface).padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(80.dp)) {
                                        if (state.analysis.crop != null) AsyncImage(state.analysis.crop, "Recorte do espécime detectado",
                                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Color.Black), contentScale = ContentScale.Fit)
                                        else Icon(Icons.Default.SearchOff, null, tint = Color.Gray, modifier = Modifier.align(Alignment.Center).size(32.dp))
                                        Text("${state.analysis.summary.count}x", color = Color.White, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.align(Alignment.TopEnd).background(AirBlue, RoundedCornerShape(4.dp)).padding(4.dp))
                                    }
                                    Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(state.analysis.summary.category, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                        val count = state.analysis.summary.count
                                        Text(if (state.analysis.summary.isVideo) {
                                            if (count == 1) "1 indivíduo estimado" else "$count indivíduos estimados"
                                        } else {
                                            if (count == 1) "1 detectado na foto" else "$count detectados na foto"
                                        }, color = Color(0xFF90CAF9))
                                        if (state.analysis.summary.confidence > 0) Text("Maior confiança: ${state.analysis.summary.confidence}%",
                                            color = Color(0xFFB0B3B0), fontSize = 12.sp)
                                    }
                                }
                                HorizontalDivider(color = AirSurface)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    IconButton(onClick = onDismiss, enabled = !state.busy,
                                        modifier = Modifier.size(56.dp).background(Color.Black, CircleShape)) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Color.White)
                                    }
                                    Button(onClick = onSave, enabled = !state.busy && !state.saved,
                                        modifier = Modifier.weight(1f).height(56.dp), colors = ButtonDefaults.buttonColors(containerColor = AirBlue)) {
                                        Icon(if (state.saved) Icons.Default.Check else Icons.Default.BookmarkAdd, null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (state.busy) "Salvando…" else if (state.saved) "Salvo" else
                                            if (state.analysis.summary.isVideo) "Salvar vídeo" else "Salvar foto", fontWeight = FontWeight.Bold)
                                    }
                                    var menu by remember { mutableStateOf(false) }
                                    Box {
                                        IconButton(onClick = { menu = true }, enabled = !state.busy,
                                            modifier = Modifier.size(56.dp).background(Color.Black, CircleShape)) {
                                            Icon(Icons.Default.MoreVert, "Mais opções", tint = Color.White)
                                        }
                                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                            DropdownMenuItem(text = { Text("Baixar com marcações") },
                                                leadingIcon = { Icon(Icons.Default.Download, null) }, onClick = { menu = false; onDownload() })
                                        }
                                    }
                                }
                                state.message?.let { Text(it, color = Color(0xFFB0B3B0), fontSize = 13.sp) }
                            }
                        }
                    }
                    AirState.Idle -> Unit
                }
            }
        }
    }
}
