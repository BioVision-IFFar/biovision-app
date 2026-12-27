package br.edu.iffar.biovision.ui.species

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.contributions.ApprovedContributionEntry
import br.edu.iffar.biovision.data.local.contributions.CatalogImageSlot
import br.edu.iffar.biovision.data.local.contributions.ContributionsStore
import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import coil.compose.SubcomposeAsyncImage

private val DetailBackground = Color(0xFF121411)
private val DetailSurface = Color(0xFF1F2321)
private val DetailMuted = Color(0xFF7A807C)
private val DetailAccent = Color(0xFF9AEB7C)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeciesDetailScreen(
    scientificName: String,
    onNavigateBack: () -> Unit,
    viewModel: SpeciesDetailViewModel = viewModel(
        factory = SpeciesDetailViewModel.factory(
            (LocalContext.current.applicationContext as BioVisionApplication).speciesRepository,
            (LocalContext.current.applicationContext as BioVisionApplication).userDiscoveryRepository
        )
    )
) {
    val app = LocalContext.current.applicationContext as BioVisionApplication
    val species by viewModel.speciesDetail.collectAsState()
    val discovery by viewModel.discovery.collectAsState()
    val approvedContributions by app.contributionsStore.approvedItems.collectAsState()
    var showDiscoverySources by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(scientificName) {
        viewModel.loadSpecies(scientificName)
    }

    if (species == null) {
        Box(
            modifier = Modifier.fillMaxSize().background(DetailBackground),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = DetailAccent)
        }
        return
    }

    val data = species!!
    val mainImagePath = remember(data, approvedContributions) {
        ContributionsStore.effectiveImagePath(data, CatalogImageSlot.MAIN_PHOTO, approvedContributions)
    }
    val mainImageTitle = remember(data, approvedContributions) {
        ContributionsStore.effectiveImageTitle(data, CatalogImageSlot.MAIN_PHOTO, approvedContributions)
    }
    val habitatImagePath = remember(data, approvedContributions) {
        ContributionsStore.effectiveImagePath(data, CatalogImageSlot.HABITAT, approvedContributions)
    }
    val habitatImageTitle = remember(data, approvedContributions) {
        ContributionsStore.effectiveImageTitle(data, CatalogImageSlot.HABITAT, approvedContributions)
    }
    val morphologyImagePath = remember(data, approvedContributions) {
        ContributionsStore.effectiveImagePath(data, CatalogImageSlot.MORPHOLOGY, approvedContributions)
    }
    val morphologyImageTitle = remember(data, approvedContributions) {
        ContributionsStore.effectiveImageTitle(data, CatalogImageSlot.MORPHOLOGY, approvedContributions)
    }
    val conservationImagePath = remember(data, approvedContributions) {
        ContributionsStore.effectiveImagePath(data, CatalogImageSlot.CONSERVATION, approvedContributions)
    }
    val conservationImageTitle = remember(data, approvedContributions) {
        ContributionsStore.effectiveImageTitle(data, CatalogImageSlot.CONSERVATION, approvedContributions)
    }
    val taxonomy = listOf(
        TaxonomyEntry("REINO", data.reino),
        TaxonomyEntry("FILO", data.filo),
        TaxonomyEntry("CLASSE", data.classe),
        TaxonomyEntry("ORDEM", data.ordem),
        TaxonomyEntry("FAMÍLIA", data.familia),
        TaxonomyEntry("GÊNERO", data.genero),
        TaxonomyEntry("ESPÉCIE", data.scientificName, emphasized = true)
    )

    val isDiscovered = discovery != null

    Scaffold(
        containerColor = DetailBackground,
        bottomBar = {
            if (isDiscovered) {
                Button(
                    onClick = { showDiscoverySources = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DetailAccent),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        "Animal descoberto",
                        color = Color.Black,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                OutlinedButton(
                    onClick = { /* Ação de registrar ave */ },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(56.dp),
                    border = BorderStroke(1.dp, DetailMuted),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DetailMuted),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        "Este animal ainda não foi descoberto",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
        ) {
            // A imagem principal e os controles continuam no mesmo bloco visual.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .background(DetailSurface)
            ) {
                if (SpeciesMedia.imageUrl(mainImagePath) != null) {
                    SpeciesRemoteImage(
                        path = mainImagePath,
                        contentDescription = data.scientificName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sem foto cadastrada para esta espécie",
                            color = DetailMuted,
                            fontSize = 13.sp
                        )
                    }
                }

                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .padding(16.dp)
                        .size(40.dp)
                        .background(Color(0x80000000), CircleShape)
                        .align(Alignment.TopStart)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Voltar",
                        tint = Color.White
                    )
                }

                PhotoCreditButton(
                    path = mainImagePath,
                    modifier = Modifier
                        .padding(16.dp)
                        .size(40.dp)
                        .background(Color(0x80000000), CircleShape)
                        .align(Alignment.TopEnd),
                    caption = mainImageTitle
                )

                Text(
                    text = if (SpeciesMedia.imageUrl(mainImagePath) != null) "1 de 1" else "0 de 0",
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                )
            }

            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = data.nomes.substringBefore(','),
                            color = Color.White,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = data.scientificName,
                            color = DetailMuted,
                            fontSize = 16.sp,
                            fontStyle = FontStyle.Italic
                        )
                    }
                    IconButton(
                        onClick = { /* Tocar áudio */ },
                        modifier = Modifier
                            .size(40.dp)
                            .border(1.dp, DetailMuted, RoundedCornerShape(12.dp))
                    ) {
                        Icon(Icons.Default.VolumeUp, contentDescription = "Áudio", tint = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text("Taxonomia", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF26352D), RoundedCornerShape(4.dp))
                        .clip(RoundedCornerShape(4.dp))
                ) {
                    taxonomy.forEachIndexed { index, entry ->
                        TaxonomyRow(
                            label = entry.label,
                            value = entry.value,
                            emphasized = entry.emphasized,
                            alternate = index % 2 == 0
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // As descrições longas do site ficam fora da tabela e podem ser abertas sob demanda.
                TaxonomyReferences(data, approvedContributions)

                InfoBlock(
                    title = "Habitat",
                    subtitle = "(ambiente)",
                    content = data.habitat,
                    imagePath = habitatImagePath,
                    imageTitle = habitatImageTitle
                )
                InfoBlock(
                    title = "Morfologia",
                    subtitle = "aparência física",
                    content = data.morfologia,
                    imagePath = morphologyImagePath,
                    imageTitle = morphologyImageTitle
                )
                InfoBlock(
                    title = "Reprodução",
                    subtitle = "comportamento",
                    content = data.reproducao
                )
                InfoBlock(
                    title = "Conservação",
                    subtitle = "status",
                    content = data.conservacao,
                    imagePath = conservationImagePath,
                    imageTitle = conservationImageTitle
                )

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    if (showDiscoverySources && discovery != null) {
        ModalBottomSheet(
            onDismissRequest = { showDiscoverySources = false },
            containerColor = DetailSurface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = DetailMuted) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Como este animal foi descoberto", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                discovery!!.sources.forEach { source ->
                    val sourceLabel = if (source.sourceType == "audio") "Por áudio" else "Por câmera"
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF121411), RoundedCornerShape(12.dp))
                            .padding(16.dp)
                    ) {
                        Text(sourceLabel, color = DetailAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            source.locationName ?: "Localização não registrada",
                            color = Color.White,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(
                            java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale("pt", "BR"))
                                .format(java.util.Date(source.firstObservedAtMillis)),
                            color = DetailMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

private data class TaxonomyEntry(
    val label: String,
    val value: String,
    val emphasized: Boolean = false
)

@Composable
fun TaxonomyRow(
    label: String,
    value: String,
    emphasized: Boolean = false,
    alternate: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (alternate) Color(0xFF0B1912) else Color(0xFF07120D))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFF789080),
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = value.ifBlank { "Não informado" },
            color = Color(0xFFE7EEE9),
            fontSize = 13.sp,
            fontStyle = if (emphasized) FontStyle.Italic else FontStyle.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TaxonomyReferences(
    data: SpeciesEntity,
    approvedContributions: List<ApprovedContributionEntry> = emptyList()
) {
    val references = listOf(
        TaxonomyReference(
            "Reino",
            data.reino,
            data.kingdomDescription,
            ContributionsStore.effectiveImagePath(data, CatalogImageSlot.KINGDOM, approvedContributions)
        ),
        TaxonomyReference(
            "Filo",
            data.filo,
            data.phylumDescription,
            ContributionsStore.effectiveImagePath(data, CatalogImageSlot.PHYLUM, approvedContributions)
        ),
        TaxonomyReference(
            "Classe",
            data.classe,
            data.classDescription,
            ContributionsStore.effectiveImagePath(data, CatalogImageSlot.CLASS, approvedContributions)
        ),
        TaxonomyReference(
            "Ordem",
            data.ordem,
            data.orderDescription,
            ContributionsStore.effectiveImagePath(data, CatalogImageSlot.ORDER, approvedContributions)
        )
    ).filter { !it.description.isNullOrBlank() || !SpeciesMedia.imageUrl(it.imagePath).isNullOrBlank() }

    if (references.isEmpty()) return

    Text(
        text = "Referências taxonômicas",
        color = Color.White,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = "Conteúdo técnico do catálogo",
        color = DetailMuted,
        fontSize = 12.sp
    )
    Spacer(modifier = Modifier.height(8.dp))

    references.forEach { reference ->
        TaxonomyReferenceBlock(reference)
        Spacer(modifier = Modifier.height(8.dp))
    }
}

private data class TaxonomyReference(
    val label: String,
    val value: String,
    val description: String?,
    val imagePath: String?
)

@Composable
private fun TaxonomyReferenceBlock(reference: TaxonomyReference) {
    var expanded by rememberSaveable(reference.label, reference.value) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF171D1A))
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = reference.label,
                    color = DetailAccent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(text = reference.value, color = Color.White, fontSize = 14.sp)
            }
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Recolher" else "Expandir",
                tint = DetailMuted
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column {
                if (!reference.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = reference.description,
                        color = Color(0xFFD9D9D9),
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
                if (!SpeciesMedia.imageUrl(reference.imagePath).isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    SpeciesRemoteImage(
                        path = reference.imagePath,
                        contentDescription = "Diagrama de ${reference.label.lowercase()}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 280.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF0D120F))
                    )
                    PhotoCreditButton(reference.imagePath)
                }
            }
        }
    }
}

@Composable
fun InfoBlock(
    title: String,
    subtitle: String,
    content: String,
    imagePath: String? = null,
    imageTitle: String? = null
) {
    val imageUrl = SpeciesMedia.imageUrl(imagePath)
    if (content.isBlank() && imageUrl == null) return

    Spacer(modifier = Modifier.height(20.dp))
    Row(verticalAlignment = Alignment.Bottom) {
        Text(text = title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = subtitle,
            color = DetailMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 2.dp)
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(DetailSurface, RoundedCornerShape(8.dp))
            .padding(16.dp)
    ) {
        Column {
            if (content.isNotBlank()) {
                Text(text = content, color = Color(0xFFD9D9D9), fontSize = 14.sp, lineHeight = 20.sp)
            }
            if (imageUrl != null) {
                Spacer(modifier = Modifier.height(14.dp))
                SpeciesRemoteImage(
                    path = imagePath,
                    contentDescription = imageTitle ?: "Imagem de $title",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 280.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF0D120F))
                )
                if (!imageTitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = imageTitle, color = DetailMuted, fontSize = 11.sp)
                }
                PhotoCreditButton(path = imagePath, caption = imageTitle)
            }
        }
    }
}

@Composable
private fun SpeciesRemoteImage(
    path: String?,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier
) {
    val url = SpeciesMedia.imageUrl(path) ?: return
    SubcomposeAsyncImage(
        model = url,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
        loading = {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                CircularProgressIndicator(color = DetailAccent, strokeWidth = 2.dp)
            }
        },
        error = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(12.dp)
            ) {
                Text("Imagem indisponível", color = DetailMuted, fontSize = 11.sp)
            }
        }
    )
}
