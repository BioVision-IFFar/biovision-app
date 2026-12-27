package br.edu.iffar.biovision.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.R
import br.edu.iffar.biovision.data.local.recognition.FoundSpecies
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import coil.compose.AsyncImage

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FoundSpeciesCard(
    speciesList: List<FoundSpecies>,
    onSpeciesClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val recent = remember(speciesList) { speciesList.sortedByDescending { it.createdAt }.take(3) }
    val pager = rememberPagerState(pageCount = { recent.size })
    LaunchedEffect(recent.map { it.id }) {
        if (recent.isNotEmpty()) pager.scrollToPage(0)
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Text("Últimas descobertas", color = Color.White, fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        if (recent.isEmpty()) {
            Column(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1F2321)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Icon(painterResource(R.drawable.biovision_toucan_silhouette), null,
                    tint = Color(0xFF68776B), modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(16.dp))
                Text("Nenhuma descoberta ainda", color = Color(0xFFB8BEB8), fontSize = 14.sp,
                    textAlign = TextAlign.Center)
            }
        } else {
            HorizontalPager(state = pager, key = { recent[it].id }, pageSpacing = 12.dp,
                modifier = Modifier.fillMaxWidth().testTag("latest-discoveries-pager").semantics {
                    stateDescription = "Descoberta ${pager.currentPage + 1} de ${recent.size}"
                }) { page ->
                val item = recent[page]
                DiscoveryPhoto(item, onClick = { onSpeciesClick(item.scientificName) })
            }
        }
    }
}

@Composable
private fun DiscoveryPhoto(item: FoundSpecies, onClick: () -> Unit) {
    val localPhoto = remember(item.localPhotoFile) { item.localPhotoFile?.takeIf { it.isFile && it.length() > 0 } }
    val catalogPhoto = SpeciesMedia.imageUrl(item.imageUrl)
    var localPhotoFailed by remember(localPhoto, catalogPhoto) { mutableStateOf(false) }
    val imageModel = if (item.sourceType == "audio") catalogPhoto ?: localPhoto
        else localPhoto?.takeUnless { localPhotoFailed } ?: catalogPhoto
    val (sourceIcon, sourceDescription) = when (item.sourceType) {
        "image" -> Icons.Default.CameraAlt to "Reconhecida por câmera"
        "audio" -> Icons.Default.Mic to "Reconhecida por áudio"
        "video" -> Icons.Default.Videocam to "Reconhecida por vídeo"
        else -> Icons.Default.Pets to "Espécie descoberta"
    }
    Box(Modifier.fillMaxWidth().height(288.dp).clip(RoundedCornerShape(16.dp))
        .testTag("discovery-photo-${item.id}")
        .background(Color(0xFF26312A))
        .clickable(role = Role.Button, onClickLabel = "Ver detalhes de ${item.scientificName}", onClick = onClick)) {
        Icon(painterResource(R.drawable.biovision_toucan_silhouette), null, tint = Color(0xFF68776B),
            modifier = Modifier.size(80.dp).align(Alignment.Center))
        if (imageModel != null) {
            AsyncImage(model = imageModel, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(), onError = {
                    if (imageModel == localPhoto) localPhotoFailed = true
                })
        }
        Row(Modifier.fillMaxWidth().align(Alignment.BottomStart)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
            .padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(item.scientificName, color = Color.White, fontSize = 20.sp, lineHeight = 26.sp,
                fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Icon(sourceIcon, sourceDescription, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}
