package br.edu.iffar.biovision.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun SavedAudiosScreen(
    onNavigateBack: () -> Unit,
    onAudioClick: (String) -> Unit,
    viewModel: SavedAudiosViewModel = viewModel()
) {
    val groupedAudios by viewModel.savedAudios.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { viewModel.refresh() }
    LaunchedEffect(searchQuery) { viewModel.search(searchQuery) }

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
                IconButton(onClick = viewModel::toggleOrder) {
                    Icon(Icons.Default.SwapVert, contentDescription = "Ordenar", tint = Color(0xFF7A807C))
                }
                IconButton(onClick = { /* Mais opções */ }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Mais", tint = Color(0xFF7A807C))
                }
            }
        }

        Text(
            text = "BioVision Sound - Salvamentos",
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

        // Lista de Áudios Salvos
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            if (groupedAudios.isEmpty()) {
                item {
                    Text(
                        if (searchQuery.isBlank()) "Nenhum áudio salvo neste dispositivo." else "Nenhum áudio encontrado.",
                        color = Color(0xFF7A807C),
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
            groupedAudios.forEach { (header, audios) ->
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
                items(audios, key = { it.id }) { audio ->
                    AudioListItem(audio = audio, onClick = { onAudioClick(audio.id) })
                    HorizontalDivider(color = Color(0xFF1F2321), thickness = 1.dp, modifier = Modifier.padding(horizontal = 24.dp))
                }
            }
        }
    }
}

@Composable
fun AudioListItem(audio: SavedAudioUiModel, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Text(
            text = "${audio.dateLabel} • ${audio.fullLocation}",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${audio.time} • ${audio.birdsCount} ${if (audio.birdsCount == 1) "ave" else "aves"}",
            color = Color(0xFF7A807C),
            fontSize = 13.sp
        )
    }
}
