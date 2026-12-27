package br.edu.iffar.biovision.data.local.discovery

import java.text.Normalizer
import java.util.Locale

data class DiscoverySource(
    val sourceType: String,
    val modelName: String,
    val firstObservedAtMillis: Long,
    val locationName: String? = null
)

data class UserSpeciesDiscovery(
    val scientificName: String,
    val commonName: String,
    val firstObservedAtMillis: Long,
    val locationName: String? = null,
    val sources: List<DiscoverySource> = emptyList(),
    val locations: List<String>? = null
)

private fun String.locationKey(): String = Normalizer.normalize(trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

private fun String?.recordedLocation(): String? = this?.trim()?.takeIf {
    it.isNotEmpty() && it.locationKey() !in setOf("localizacao nao registrada", "desconhecido", "sem localizacao")
}

fun UserSpeciesDiscovery.recordedLocations(): List<String> =
    (listOf(locationName) + sources.map { it.locationName } + locations.orEmpty())
        .mapNotNull { it.recordedLocation() }.distinctBy { it.locationKey() }

internal fun UserSpeciesDiscovery.withRecognitionSource(source: DiscoverySource): UserSpeciesDiscovery {
    val newSource = sources.none { it.sourceType == source.sourceType }
    val places = recordedLocations()
    val place = source.locationName.recordedLocation()
    val newPlace = place != null && places.none { it.locationKey() == place.locationKey() }
    if (!newSource && !newPlace) return this
    return copy(
        sources = if (newSource) sources + source else sources,
        locations = if (newPlace) places + requireNotNull(place) else locations
    )
}
