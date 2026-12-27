package br.edu.iffar.biovision.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import coil.compose.AsyncImage

@Composable
fun AudioDetailScreen(
    audioId: String,
    onNavigateBack: () -> Unit,
    viewModel: AudioDetailViewModel = viewModel()
) {
    val audioInfo by viewModel.audioInfo.collectAsState()
    val identifications by viewModel.identifications.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val positionSeconds by viewModel.positionSeconds.collectAsState()
    val error by viewModel.error.collectAsState()
    DisposableEffect(viewModel) { onDispose { viewModel.stopPlayback() } }

    LaunchedEffect(audioId) {
        viewModel.loadAudioDetails(audioId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121411))
            .statusBarsPadding()
    ) {
        var showMenu by remember { mutableStateOf(false) }

        // TopBar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = Color.White)
            }
            Row {
                IconButton(onClick = { /* Compartilhar */ }) {
                    Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Mais", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        modifier = Modifier.background(Color(0xFF1F2321))
                    ) {
                        DropdownMenuItem(
                            text = { Text("Favoritar", color = Color.White) },
                            leadingIcon = {
                                Icon(Icons.Default.FavoriteBorder, contentDescription = null, tint = Color.White)
                            },
                            onClick = {
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Excluir", color = Color(0xFFFFB4AB)) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFFFB4AB))
                            },
                            onClick = {
                                showMenu = false
                                viewModel.deleteAudio(onSuccess = onNavigateBack)
                            }
                        )
                    }
                }
            }
        }

        error?.let {
            Text(it, color = Color(0xFFFFB4AB), modifier = Modifier.padding(horizontal = 24.dp))
        }
        audioInfo?.let { info ->
            // Cabeçalho do Áudio
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
                Text(
                    text = "${info.dateLabel} • ${info.fullLocation}",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 28.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${info.time} • ${info.birdsCount} ${if (info.birdsCount == 1) "ave" else "aves"}", 
                        color = Color(0xFF7A807C), 
                        fontSize = 14.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Salvo", tint = Color(0xFF8BEA52), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Salvo localmente", color = Color(0xFF8BEA52), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Player de Áudio (Visualização)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF1F2321)),
                contentAlignment = Alignment.Center
            ) {
                // Placeholder para o espectrograma
                IconButton(
                    onClick = viewModel::togglePlayback,
                    modifier = Modifier
                        .size(56.dp)
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = if (isPlaying) "Pausar" else "Tocar", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Text(
                    text = "%d:%02d".format(positionSeconds / 60, positionSeconds % 60),
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Lista de Identificações
            Text(
                text = "Identificações encontradas",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
            
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (identifications.isEmpty()) {
                    item { Text("Nenhuma identificação salva para este áudio.", color = Color(0xFF7A807C)) }
                }
                items(identifications) { idInfo ->
                    SavedIdentificationCard(idInfo)
                }
            }
        }
    }
}

@Composable
fun SavedIdentificationCard(info: AudioIdentificationUiModel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1F2321))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = SpeciesMedia.imageUrl(info.imageUrl),
            contentDescription = info.commonName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Color(0xFF2A2D2A))
        )
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(text = info.commonName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(text = info.scientificName, color = Color(0xFF7A807C), fontSize = 13.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
        }
        
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${info.certainty}%",
                color = if (info.certainty > 80) Color(0xFF8BEA52) else Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(text = "certeza", color = Color(0xFF7A807C), fontSize = 10.sp)
        }
    }
}
