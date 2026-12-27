package br.edu.iffar.biovision.ui.species

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun SpeciesGalleryFilters(
    order: DiscoveryOrder,
    location: String?,
    places: List<DiscoveryPlace>,
    onOrder: (DiscoveryOrder) -> Unit,
    onLocation: (String?) -> Unit
) {
    var showPlaces by remember { mutableStateOf(false) }
    val green = Color(0xFF9AEB7C)
    MaterialTheme(colorScheme = darkColorScheme(
        primary = green, onPrimary = Color(0xFF14240F),
        secondaryContainer = Color(0xFF29432A), onSecondaryContainer = green,
        surface = Color(0xFF1F2321), onSurface = Color.White,
        surfaceVariant = Color(0xFF292E2A), onSurfaceVariant = Color(0xFFB8BEB8),
        outline = Color(0xFF465047)
    )) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DiscoveryOrder.NAME, DiscoveryOrder.NEWEST).forEach { option ->
                    GalleryChoice(option.label, order == option, onClick = { onOrder(option) })
                }
            }
            TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                tooltip = { PlainTooltip { Text("Filtrar por localização") } }, state = rememberTooltipState()) {
                IconButton(onClick = { showPlaces = true }) {
                    Icon(Icons.Default.Place, "Filtrar por localização",
                        tint = if (!location.isNullOrBlank()) green else Color(0xFFB8BEB8))
                }
            }
        }
        if (showPlaces) {
            ModalBottomSheet(onDismissRequest = { showPlaces = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface) {
                Text("Local da descoberta", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        PlaceRow("Sem filtro de localização", null, location.isNullOrBlank()) { onLocation(null); showPlaces = false }
                    }
                    items(places, key = { it.name.searchKey() }) { place ->
                        PlaceRow(place.name, if (place.speciesCount == 1) "1 espécie encontrada" else "${place.speciesCount} espécies encontradas",
                            location?.searchKey() == place.name.searchKey()) { onLocation(place.name); showPlaces = false }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, modifier = Modifier.widthIn(max = 240.dp),
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = if (selected) ({ Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }) else null)
}

@Composable
private fun PlaceRow(name: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    ListItem(modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(name) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(Icons.Default.Place, null) },
        trailingContent = { RadioButton(selected = selected, onClick = onClick) })
}
