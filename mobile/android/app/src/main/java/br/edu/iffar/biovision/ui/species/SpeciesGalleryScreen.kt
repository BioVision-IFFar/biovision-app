package br.edu.iffar.biovision.ui.species

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalContext
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.contributions.CatalogImageSlot
import br.edu.iffar.biovision.data.local.contributions.ContributionsStore
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import coil.compose.AsyncImage

@Composable
fun SpeciesGalleryScreen(
    onNavigateBack: () -> Unit,
    onNavigateToDetail: (String) -> Unit,
    viewModel: SpeciesGalleryViewModel = viewModel(
        factory = SpeciesGalleryViewModel.factory(
            (LocalContext.current.applicationContext as BioVisionApplication).speciesRepository
        )
    )
) {
    val speciesList by viewModel.speciesList.collectAsState()
    var showUpdateInfo by remember { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val app = LocalContext.current.applicationContext as BioVisionApplication
    val discoveries by app.userDiscoveryRepository.discoveries.collectAsState()
    val approvedContributions by app.contributionsStore.approvedItems.collectAsState()
    var location by rememberSaveable { mutableStateOf<String?>(null) }
    var order by rememberSaveable { mutableStateOf(DiscoveryOrder.NAME) }
    val places = remember(discoveries) { discoveryPlaces(discoveries) }
    val gridState = rememberLazyGridState()
    val displayedSpecies = remember(speciesList, discoveries, searchQuery, location, order) {
        filterSpecies(speciesList, discoveries, searchQuery, location, false, order)
    }
    LaunchedEffect(order, location, searchQuery) {
        gridState.scrollToItem(0)
    }

    // Pop-up de informações de atualização
    if (showUpdateInfo) {
        AlertDialog(
            onDismissRequest = { showUpdateInfo = false },
            containerColor = Color(0xFF1F2321),
            title = {
                Text("Banco de Dados", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "O catálogo de espécies está incluído no aplicativo. Para receber novas espécies e modelos, atualize o aplicativo.",
                    color = Color(0xFFB0B3B0)
                )
            },
            confirmButton = {
                TextButton(onClick = { showUpdateInfo = false }) {
                    Text("Entendido", color = Color(0xFF9AEB7C), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121411))
            .statusBarsPadding() // Garante que o conteúdo comece abaixo da barra de status
    ) {
        // Cabeçalho: Lista Pessoal
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp), // Ajustado para start/end em vez de horizontal
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Voltar",
                    tint = Color.White
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Todas as espécies",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${displayedSpecies.size} espécies",
                    color = Color(0xFF7A807C),
                    fontSize = 14.sp
                )
            }
            IconButton(onClick = { showSearch = !showSearch }) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Procurar espécies",
                    tint = if (showSearch) Color(0xFF9AEB7C) else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(onClick = { showUpdateInfo = true }) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Informações",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        AnimatedVisibility(visible = showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 16.dp),
                placeholder = { Text("Nome popular ou científico") },
                singleLine = true,
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null)
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xFF1F2321),
                    unfocusedContainerColor = Color(0xFF1F2321),
                    focusedBorderColor = Color(0xFF9AEB7C),
                    unfocusedBorderColor = Color(0xFF3A403C),
                    focusedPlaceholderColor = Color(0xFF7A807C),
                    unfocusedPlaceholderColor = Color(0xFF7A807C),
                    focusedLeadingIconColor = Color(0xFF9AEB7C),
                    unfocusedLeadingIconColor = Color(0xFF7A807C)
                ),
                shape = RoundedCornerShape(12.dp)
            )
        }

        HorizontalDivider(color = Color(0xFF1F2321), thickness = 1.dp)

        SpeciesGalleryFilters(
            order = order, location = location, places = places,
            onOrder = { order = it }, onLocation = { location = it }
        )

        if (displayedSpecies.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(24.dp)) {
                Text("Nenhuma espécie para estes filtros.", color = Color.White)
                TextButton(onClick = { location = null; searchQuery = ""; order = DiscoveryOrder.NAME }) {
                    Text("Limpar filtros", color = Color(0xFF9AEB7C))
                }
            }
        }

        // Grade de Espécies
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(
                items = displayedSpecies,
                key = { it.scientificName }
            ) { species ->
                val effectiveMainImage = ContributionsStore.effectiveImagePath(
                    species = species,
                    slot = CatalogImageSlot.MAIN_PHOTO,
                    approvedItems = approvedContributions
                )
                SpeciesCard(
                    scientificName = species.scientificName,
                    commonNames = species.nomes,
                    imageUrl = SpeciesMedia.imageUrl(effectiveMainImage),
                    onClick = { onNavigateToDetail(species.scientificName) }
                )
            }
        }
    }
}

@Composable
fun SpeciesCard(scientificName: String, commonNames: String, imageUrl: String?, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.85f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1F2321))
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = scientificName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.75f)
                .align(Alignment.TopCenter)
        )
        
        // Fundo escuro para o texto na base
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.25f)
                .align(Alignment.BottomCenter)
                .background(Color(0xFF1A1C1A))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column {
                Text(
                    text = scientificName,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Text(
                    text = commonNames,
                    color = Color(0xFF9AEB7C),
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}
