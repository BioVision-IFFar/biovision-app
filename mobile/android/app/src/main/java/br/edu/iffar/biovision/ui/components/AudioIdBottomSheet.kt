package br.edu.iffar.biovision.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SheetValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import br.edu.iffar.biovision.util.LocationHelper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import br.edu.iffar.biovision.ui.audio.AudioIdViewModel
import br.edu.iffar.biovision.ui.audio.AudioUiState
import coil.compose.AsyncImage
import java.util.Locale

private val SheetBackground = Color(0xFF121411)
private val PanelBackground = Color(0xFF1A1C1A)
private val BorderColor = Color(0xFF2A2D2A)
private val MutedText = Color(0xFF7A807C)
private val AccentGreen = Color(0xFF8BEA52)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioIdBottomSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    locationName: String,
    importedUri: android.net.Uri? = null
) {
    if (!show) return

    val context = LocalContext.current
    val application = context.applicationContext as BioVisionApplication
    val audioViewModel: AudioIdViewModel = viewModel(
        key = if (importedUri != null) "shared-audio" else null,
        factory = AudioIdViewModel.factory(
            context, 
            application.speciesRepository,
            application.recognitionHistoryRepository
        )
    )
    val state by audioViewModel.state.collectAsState()
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) audioViewModel.start()
    }
    var showDiscardDialog by remember { mutableStateOf(false) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        audioViewModel.updateRecordingLocation()
    }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            if (target == SheetValue.Hidden && !state.isSaved) {
                audioViewModel.pauseForExit()
                showDiscardDialog = true
                false
            } else true
        }
    )

    LaunchedEffect(importedUri) {
        if (importedUri != null) audioViewModel.importAudio(importedUri, locationName)
        else audioViewModel.start()
        if (importedUri == null && !LocationHelper(context.applicationContext).hasLocationPermission()) {
            locationPermission.launch(arrayOf(
                android.Manifest.permission.ACCESS_COARSE_LOCATION,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ))
        }
    }
    DisposableEffect(Unit) {
        onDispose { audioViewModel.dismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (state.isSaved) onDismiss() else {
                audioViewModel.pauseForExit()
                showDiscardDialog = true
            }
        },
        sheetState = sheetState,
        containerColor = SheetBackground,
        dragHandle = { BottomSheetDefaults.DragHandle(color = BorderColor) },
        modifier = Modifier.fillMaxHeight(0.9f)
    ) {
        if (state.isRecording) {
            RecordingStage(
                state = state,
                locationName = state.locationName ?: if (state.isLocating) "Localizando..." else "Localização indisponível",
                onStop = audioViewModel::stop,
                onTogglePause = audioViewModel::toggleRecordingPause
            )
        } else {
            ResultStage(
                state = state,
                onNewRecording = {
                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED) audioViewModel.start()
                    else microphonePermission.launch(android.Manifest.permission.RECORD_AUDIO)
                },
                onSave = audioViewModel::save,
                onTogglePlayback = audioViewModel::togglePlayback
            )
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Descartar gravacao?") },
            text = { Text("O audio ainda nao foi salvo e sera removido deste aparelho.") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    onDismiss()
                }) {
                    Text("Descartar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Continuar")
                }
            }
        )
    }
}

@Composable
private fun RecordingStage(
    state: AudioUiState,
    locationName: String,
    onStop: () -> Unit,
    onTogglePause: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        Text(
            text = "Ouvindo as aves...",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Reconhecimento imediato - $locationName",
            color = MutedText,
            fontSize = 13.sp
        )
        state.errorMessage?.let { message ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(message, color = Color(0xFFFF8A80), fontSize = 12.sp)
        }

        Spacer(modifier = Modifier.height(24.dp))
        SpectrogramVisualizer(columns = state.spectrogram)
        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Analise em tempo real", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    if (state.isPaused) "Gravacao pausada" else if (state.isProcessing) "Processando a ultima janela..." else "Escutando o microfone",
                    color = MutedText,
                    fontSize = 12.sp
                )
            }
            Text(
                text = String.format(Locale.getDefault(), "0:%02d", state.elapsedSeconds),
                color = AccentGreen,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
        Text("Provaveis identificacoes", color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(8.dp))

        if (state.recognitions.isEmpty()) {
            Text(
                "Aguardando uma identificacao com confianca suficiente...",
                color = MutedText,
                fontSize = 12.sp
            )
        } else {
            // Mostra todas as identificações por confiança durante a gravação
            val sortedRecognitions = state.recognitions
                .sortedByDescending { it.confidence }

            LazyColumn(
                modifier = Modifier.height(240.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sortedRecognitions, key = { it.scientificName }) { recognition ->
                    val isTop = recognition == sortedRecognitions.first()
                    RecognitionRow(recognition, isHighlighted = isTop)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
        androidx.compose.material3.IconButton(
            onClick = onTogglePause,
            modifier = Modifier.size(64.dp).background(PanelBackground, CircleShape)
        ) {
            Icon(
                if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                contentDescription = if (state.isPaused) "Retomar gravacao" else "Pausar gravacao",
                tint = AccentGreen
            )
        }
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Color(0xFF8B3030))
                .clickable(onClick = onStop),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Stop, contentDescription = "Parar gravacao", tint = Color.White)
        }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun ResultStage(
    state: AudioUiState,
    onNewRecording: () -> Unit,
    onSave: () -> Unit,
    onTogglePlayback: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(if (state.isImported) "Áudio compartilhado" else "Audio gravado", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(if (state.isProcessing) "Analisando áudio…" else "Pronto para ouvir ou salvar localmente", color = MutedText, fontSize = 13.sp)
                state.errorMessage?.let { message ->
                    Text(message, color = Color(0xFFFF8A80), fontSize = 12.sp)
                }
            }
            Button(
                onClick = onSave,
                enabled = !state.isSaved && state.temporaryFile != null && !state.isProcessing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isSaved) Color(0xFF315D2D) else PanelBackground,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    if (state.isSaved) Icons.Default.Check else Icons.Default.Save,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (state.isSaved) "Salvo" else "Salvar", fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        if (state.isProcessing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentGreen)
        else AudioPlayer(state = state, onTogglePlayback = onTogglePlayback)
        Spacer(modifier = Modifier.height(24.dp))

        Text("Animais reconhecidos", color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(8.dp))
        if (state.recognitions.isEmpty() && !state.isProcessing) {
            Text("Nenhuma especie alcancou a confianca minima.", color = MutedText, fontSize = 12.sp)
        } else {
            val sortedResults = state.recognitions.sortedByDescending { it.confidence }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sortedResults, key = { it.scientificName }) { recognition ->
                    val isTop = recognition == sortedResults.first()
                    RecognitionRow(recognition, isHighlighted = isTop)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onNewRecording,
            enabled = !state.isProcessing,
            colors = ButtonDefaults.buttonColors(containerColor = PanelBackground),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Mic, contentDescription = null, tint = AccentGreen)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Nova gravacao", color = Color.White)
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun SpectrogramVisualizer(columns: List<List<Float>>) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(100.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(PanelBackground)
            .border(1.dp, BorderColor, RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(100.dp)) {
            drawSpectrogram(columns)
        }
    }
}

private fun DrawScope.drawSpectrogram(columns: List<List<Float>>) {
    val displayColumns = 64
    val displayBins = 96
    val columnWidth = size.width / displayColumns
    val binHeight = size.height / displayBins
    val firstColumn = (columns.size - displayColumns).coerceAtLeast(0)

    for (columnIndex in 0 until displayColumns) {
        val column = columns.getOrNull(firstColumn + columnIndex)
        for (binIndex in 0 until displayBins) {
            val intensity = column?.getOrNull(binIndex) ?: 0f
            val top = size.height - (binIndex + 1) * binHeight
            drawRect(
                color = spectrogramColor(intensity),
                topLeft = Offset(columnIndex * columnWidth, top),
                size = androidx.compose.ui.geometry.Size(columnWidth + 1f, binHeight + 1f)
            )
        }
    }

    drawLine(
        color = Color.White.copy(alpha = 0.10f),
        start = Offset(0f, size.height / 3f),
        end = Offset(size.width, size.height / 3f),
        strokeWidth = 1.dp.toPx()
    )
    drawLine(
        color = Color.White.copy(alpha = 0.10f),
        start = Offset(0f, size.height * 2f / 3f),
        end = Offset(size.width, size.height * 2f / 3f),
        strokeWidth = 1.dp.toPx()
    )
    drawLine(
        color = AccentGreen.copy(alpha = 0.3f),
        start = Offset(0f, size.height - 1.dp.toPx()),
        end = Offset(size.width, size.height - 1.dp.toPx()),
        strokeWidth = 1.dp.toPx(),
    )
}

private fun spectrogramColor(value: Float): Color {
    val intensity = value.coerceIn(0f, 1f)
    return when {
        intensity < 0.12f -> Color(0xFF151A17)
        intensity < 0.40f -> blendColors(
            Color(0xFF1D3824),
            Color(0xFF4C963A),
            (intensity - 0.12f) / 0.28f
        )
        intensity < 0.72f -> blendColors(
            Color(0xFF4C963A),
            AccentGreen,
            (intensity - 0.40f) / 0.32f
        )
        else -> blendColors(
            AccentGreen,
            Color(0xFFE6FFB8),
            (intensity - 0.72f) / 0.28f
        )
    }
}

private fun blendColors(start: Color, end: Color, fraction: Float): Color {
    val value = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * value,
        green = start.green + (end.green - start.green) * value,
        blue = start.blue + (end.blue - start.blue) * value,
        alpha = start.alpha + (end.alpha - start.alpha) * value
    )
}

@Composable
private fun AudioPlayer(state: AudioUiState, onTogglePlayback: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelBackground)
            .border(1.dp, BorderColor, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (state.isProcessing) MutedText else AccentGreen)
                .clickable(
                    enabled = !state.isProcessing && (state.temporaryFile != null || state.savedFile != null),
                    onClick = onTogglePlayback
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (state.isPlaying) "Pausar audio" else "Ouvir audio",
                tint = Color.Black
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text("Gravacao local", color = Color.White, fontWeight = FontWeight.Medium)
            Text(
                if (state.isSaved) "Salva em audio_records" else "Preview temporario",
                color = MutedText,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun RecognitionRow(data: BirdNetRecognition, isHighlighted: Boolean = false) {
    val backgroundColor = if (isHighlighted) AccentGreen.copy(alpha = 0.15f) else PanelBackground
    val borderColor = if (isHighlighted) AccentGreen else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = SpeciesMedia.imageUrl(data.imageUrl),
            contentDescription = data.commonNames,
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(Color(0xFF2A2D2A)),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(
                data.displayName,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(data.scientificName, color = MutedText, fontSize = 11.sp)
        }
        Text("${data.confidence}%", color = AccentGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
