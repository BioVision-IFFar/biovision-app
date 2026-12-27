package br.edu.iffar.biovision.ui.species

import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import br.edu.iffar.biovision.data.local.discovery.recordedLocations
import java.text.Normalizer
import java.util.Locale

enum class DiscoveryOrder(val label: String) {
    NAME("Ordem alfabética"), NEWEST("Descobertas recentes")
}

internal fun String.searchKey(): String = Normalizer.normalize(trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

private fun String.speciesKey(): String = replace('_', ' ').searchKey()

internal fun UserSpeciesDiscovery.recordedPlaces(): List<String> = recordedLocations()

internal fun discoveryLocations(discoveries: List<UserSpeciesDiscovery>): List<String> = discoveries
    .flatMap { it.recordedPlaces() }.distinctBy { it.searchKey() }.sortedBy { it.searchKey() }

internal data class DiscoveryPlace(val name: String, val speciesCount: Int)

internal fun discoveryPlaces(discoveries: List<UserSpeciesDiscovery>): List<DiscoveryPlace> =
    discoveries.flatMap { discovery ->
        discovery.recordedPlaces().map { place -> place to discovery.scientificName.speciesKey() }
    }.groupBy { it.first.searchKey() }.values.map { entries ->
        DiscoveryPlace(entries.first().first, entries.map { it.second }.distinct().size)
    }.sortedBy { it.name.searchKey() }

internal fun filterSpecies(
    species: List<SpeciesEntity>, discoveries: List<UserSpeciesDiscovery>, query: String,
    location: String?, onlyDiscovered: Boolean, order: DiscoveryOrder
): List<SpeciesEntity> {
    val records = discoveries.groupBy { it.scientificName.speciesKey() }
    val search = query.searchKey()
    val selectedLocation = location?.trim()?.takeIf { it.isNotEmpty() }
    val filtered = species.filter { item ->
        val discovery = records[item.scientificName.speciesKey()]
        (search.isEmpty() || item.scientificName.speciesKey().contains(query.speciesKey()) || item.nomes.searchKey().contains(search)) &&
            (!onlyDiscovered || discovery != null) &&
            (selectedLocation == null || discovery?.any { record ->
                record.recordedPlaces().any { place -> place.searchKey() == selectedLocation.searchKey() }
            } == true)
    }
    return when (order) {
        DiscoveryOrder.NAME -> filtered.sortedBy { it.scientificName.speciesKey() }
        DiscoveryOrder.NEWEST -> filtered.sortedWith(compareBy<SpeciesEntity> { records[it.scientificName.speciesKey()] == null }
            .thenByDescending { records[it.scientificName.speciesKey()]?.minOf { record -> record.firstObservedAtMillis } ?: 0L }
            .thenBy { it.scientificName.speciesKey() })
    }
}
