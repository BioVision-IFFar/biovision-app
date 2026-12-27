package br.edu.iffar.biovision.ui.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun SavedPhotosScreen(
    onNavigateBack: () -> Unit,
    onPhotoClick: (String) -> Unit,
    viewModel: SavedPhotosViewModel = viewModel()
) {
    val groupedPhotos by viewModel.savedPhotos.collectAsState()
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.loadPhotos()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121411))
            .statusBarsPadding()
    ) {
        // TopBar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = Color(0xFF7A807C))
            }
            Row {
                IconButton(onClick = { /* Ordenar */ }) {
                    Icon(Icons.Default.SwapVert, contentDescription = "Ordenar", tint = Color(0xFF7A807C))
                }
                IconButton(onClick = { /* Mais opções */ }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Mais", tint = Color(0xFF7A807C))
                }
            }
        }

        Text(
            text = "BioVision Vision - Mídias Salvas",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
        )

        // Barra de Pesquisa
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Data, localização ou espécie", color = Color(0xFF7A807C), fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF7A807C), modifier = Modifier.size(20.dp)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .height(54.dp),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = Color(0xFF1F2321),
                focusedContainerColor = Color(0xFF1F2321),
                unfocusedBorderColor = Color.Transparent,
                focusedBorderColor = Color.Transparent,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            singleLine = true
        )

        // Lista de Mídias Salvas
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            if (groupedPhotos.isEmpty()) {
                item {
                    Text(
                        text = if (searchQuery.isBlank()) {
                            "Nenhuma mídia salva neste dispositivo."
                        } else {
                            "Nenhuma mídia encontrada."
                        },
                        color = Color(0xFF7A807C),
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
            groupedPhotos.forEach { (header, photos) ->
                item {
                    Text(
                        text = header.uppercase(),
                        color = Color(0xFF7A807C),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)
                    )
                }
                items(photos) { photo ->
                    PhotoListItem(photo = photo, onClick = { onPhotoClick(photo.id) })
                    HorizontalDivider(color = Color(0xFF1F2321), thickness = 1.dp, modifier = Modifier.padding(horizontal = 24.dp))
                }
            }
        }
    }
}

@Composable
fun PhotoListItem(photo: SavedPhotoUiModel, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1F2321)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (photo.isVideo) Icons.Default.Videocam else Icons.Default.PhotoCamera,
                contentDescription = if (photo.isVideo) "Vídeo" else "Foto",
                tint = if (photo.isVideo) Color(0xFF8BEA52) else Color(0xFFABB1AD),
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${photo.dateLabel} • ${photo.fullLocation}",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = photo.airCount?.let { "${photo.time} • AIR • ${it.count}x ${it.category}" }
                    ?: "${photo.time} • ${photo.statusLabel} • ${photo.identificationsCount} ${if (photo.identificationsCount == 1) "animal" else "animais"}",
                color = Color(0xFF7A807C),
                fontSize = 13.sp
            )
        }
    }
}
