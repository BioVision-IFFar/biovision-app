package br.edu.iffar.biovision.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.data.local.contributions.ApprovedContributionEntry
import br.edu.iffar.biovision.data.local.contributions.ContributionValidator
import br.edu.iffar.biovision.data.local.contributions.ContributionsStore
import br.edu.iffar.biovision.data.local.species.SpeciesEntity

private val PickerBg = Color(0xFF121411)
private val PickerSurface = Color(0xFF1F2321)
private val PickerCardAlt = Color(0xFF171C19)
private val PickerBorder = Color(0xFF3A403C)
private val PickerAccent = Color(0xFF8BEA52)
private val PickerMuted = Color(0xFF9EA5A0)
private val PickerWarningBg = Color(0xFF2B2618)
private val PickerWarningFg = Color(0xFFFFD87A)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogSpeciesPicker(
    allSpecies: List<SpeciesEntity>,
    approvedItems: List<ApprovedContributionEntry>,
    selectedSpecies: SpeciesEntity?,
    onSelectSpecies: (SpeciesEntity) -> Unit,
    modifier: Modifier = Modifier,
    allowWithoutPhotoFilter: Boolean = true,
    emptyHint: String = "Toque para buscar entre todas as espécies do catálogo (com ou sem foto)."
) {
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var onlyWithoutPhoto by rememberSaveable { mutableStateOf(false) }

    val approvedOverlay = remember(approvedItems) {
        ContributionsStore.toOverlayMap(approvedItems)
    }

    val withoutPhotoCount = remember(allSpecies, approvedOverlay) {
        allSpecies.count { !ContributionValidator.hasEffectiveMainPhoto(it, approvedOverlay) }
    }

    val filteredSpecies = remember(allSpecies, searchQuery, onlyWithoutPhoto, approvedOverlay) {
        ContributionValidator.searchCatalog(
            species = allSpecies,
            query = searchQuery,
            onlyWithoutPhoto = onlyWithoutPhoto && allowWithoutPhotoFilter,
            approvedOverlay = approvedOverlay
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = PickerSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (selectedSpecies != null) PickerAccent.copy(alpha = 0.7f) else PickerBorder
        )
    ) {
        if (selectedSpecies != null) {
            val hasPhoto = ContributionValidator.hasEffectiveMainPhoto(selectedSpecies, approvedOverlay)
            val primaryCommon = selectedSpecies.nomes.substringBefore(',').trim().ifBlank { selectedSpecies.scientificName }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Alterar espécie selecionada"
                    ) { sheetOpen = true }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Espécie selecionada",
                    tint = PickerAccent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = primaryCommon,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = selectedSpecies.scientificName,
                        color = PickerMuted,
                        fontStyle = FontStyle.Italic,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    PhotoStatusBadge(hasPhoto = hasPhoto)
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { sheetOpen = true },
                    border = BorderStroke(1.dp, PickerAccent),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Trocar", color = PickerAccent, fontSize = 12.sp)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Buscar espécie no catálogo"
                    ) { sheetOpen = true }
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = PickerAccent
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Selecionar espécie no catálogo",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (allSpecies.isNotEmpty()) {
                        "$emptyHint (${allSpecies.size} espécies, $withoutPhotoCount sem foto principal)"
                    } else {
                        "Carregando catálogo local de espécies…"
                    },
                    color = PickerMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }

    if (sheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = sheetState,
            containerColor = PickerBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Escolher espécie",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Busque por nome popular ou científico em todas as ${allSpecies.size} espécies.",
                    color = PickerMuted,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Campo de busca por nome popular ou científico" },
                    placeholder = { Text("Ex.: Bem-te-vi, Ramphastos, Jacutinga…") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Limpar busca")
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = PickerSurface,
                        unfocusedContainerColor = PickerSurface,
                        focusedBorderColor = PickerAccent,
                        unfocusedBorderColor = PickerBorder,
                        focusedPlaceholderColor = PickerMuted,
                        unfocusedPlaceholderColor = PickerMuted,
                        focusedLeadingIconColor = PickerAccent,
                        unfocusedLeadingIconColor = PickerMuted,
                        focusedTrailingIconColor = Color.White,
                        unfocusedTrailingIconColor = PickerMuted,
                        cursorColor = PickerAccent
                    ),
                    shape = RoundedCornerShape(10.dp)
                )

                if (allowWithoutPhotoFilter) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FilterChip(
                            selected = onlyWithoutPhoto,
                            onClick = { onlyWithoutPhoto = !onlyWithoutPhoto },
                            label = {
                                Text(
                                    text = "Sem foto ($withoutPhotoCount)",
                                    fontSize = 13.sp
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = PickerSurface,
                                labelColor = Color.White,
                                selectedContainerColor = PickerAccent,
                                selectedLabelColor = Color.Black
                            )
                        )
                        Text(
                            text = "${filteredSpecies.size} resultado(s)",
                            color = PickerMuted,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${filteredSpecies.size} resultado(s)",
                        color = PickerMuted,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = PickerBorder)

                if (filteredSpecies.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Nenhuma espécie encontrada para a busca atual.",
                            color = PickerMuted,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item { Spacer(Modifier.height(4.dp)) }
                        items(
                            items = filteredSpecies,
                            key = { it.scientificName }
                        ) { species ->
                            val hasPhoto = ContributionValidator.hasEffectiveMainPhoto(species, approvedOverlay)
                            val isSelected = selectedSpecies?.scientificName == species.scientificName
                            val commonDisplay = species.nomes.trim().ifBlank { "Sem nome popular registrado" }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) Color(0xFF223024) else PickerCardAlt)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Selecionar ${species.scientificName}"
                                    ) {
                                        onSelectSpecies(species)
                                        sheetOpen = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = species.scientificName,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontStyle = FontStyle.Italic,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = commonDisplay,
                                        color = PickerMuted,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                PhotoStatusBadge(hasPhoto = hasPhoto)
                            }
                        }
                        item { Spacer(Modifier.height(12.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoStatusBadge(hasPhoto: Boolean) {
    val bg = if (hasPhoto) Color(0xFF182A1E) else PickerWarningBg
    val fg = if (hasPhoto) Color(0xFF9AEB7C) else PickerWarningFg
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (hasPhoto) Icons.Default.Photo else Icons.Default.ImageNotSupported,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (hasPhoto) "Com foto" else "Sem foto",
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
