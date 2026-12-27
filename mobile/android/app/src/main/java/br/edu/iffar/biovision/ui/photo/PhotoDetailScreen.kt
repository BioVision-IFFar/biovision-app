package br.edu.iffar.biovision.ui.photo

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
import br.edu.iffar.biovision.ui.recognition.VideoPlayerView
import coil.compose.AsyncImage
import java.io.File

@Composable
fun PhotoDetailScreen(
    photoId: String,
    onNavigateBack: () -> Unit,
    viewModel: PhotoDetailViewModel = viewModel()
) {
    val photoInfo by viewModel.photoInfo.collectAsState()
    val identifications by viewModel.identifications.collectAsState()
    val error by viewModel.error.collectAsState()

    LaunchedEffect(photoId) {
        viewModel.loadPhotoDetails(photoId)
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
                                viewModel.deletePhoto(onSuccess = onNavigateBack)
                            }
                        )
                    }
                }
            }
        }

        photoInfo?.let { info ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                // Cabeçalho da Foto / Vídeo
                item {
                    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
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
                                text = "${info.time} • ${info.statusLabel}",
                                color = Color(0xFF7A807C),
                                fontSize = 14.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Salvo", tint = Color(0xFF8BEA52), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Salvo", color = Color(0xFF8BEA52), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }

                // Imagem / Vídeo Capturado
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .padding(horizontal = 24.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF1F2321)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (info.isVideo && !info.videoFilePath.isNullOrBlank()) {
                            VideoPlayerView(
                                videoFile = File(info.videoFilePath),
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AsyncImage(
                                model = info.photoFilePath,
                                contentDescription = "Foto capturada",
                                contentScale = if (info.airCount != null) ContentScale.Fit else ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                // Título da Lista
                item {
                    Spacer(modifier = Modifier.height(32.dp))
                    Text(
                        text = if (info.airCount != null) "Contagem de espécimes" else if (info.isVideo) "Animais reconhecidos no vídeo" else "Animais reconhecidos na foto",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Lista de Identificações
                if (info.airCount != null) {
                    item {
                        Text("${info.airCount.count}x ${info.airCount.category}${if (info.isVideo) " · estimativa de indivíduos" else ""}",
                            color = Color(0xFF90CAF9), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 24.dp))
                    }
                } else if (identifications.isEmpty()) {
                    item {
                        Text(
                            text = if (info.isVideo) "Nenhum animal identificado neste vídeo." else "Nenhum animal identificado nesta foto.",
                            color = Color(0xFF7A807C),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                    }
                } else {
                    items(identifications) { idInfo ->
                        Box(modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) {
                            PhotoIdentificationCard(idInfo)
                        }
                    }
                }
            }
        }

        error?.let { message ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = message,
                    color = Color(0xFF7A807C),
                    modifier = Modifier.padding(24.dp)
                )
            }
        }
    }
}

@Composable
fun PhotoIdentificationCard(info: PhotoIdentificationUiModel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1F2321))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = SpeciesMedia.imageUrl(info.imageUrl),
            contentDescription = info.commonName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(Color(0xFF2A2D2A))
        )

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(text = info.commonName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = info.scientificName, color = Color(0xFF7A807C), fontSize = 14.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
        }

        Text(
            text = "Certeza: ${info.certainty}%",
            color = Color(0xFFB0B3B0),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.Bottom)
        )
    }
}
