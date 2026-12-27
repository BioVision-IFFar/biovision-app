package br.edu.iffar.biovision.ui.species

import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import br.edu.iffar.biovision.data.local.discovery.DiscoverySource
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import org.junit.Assert.*
import org.junit.Test

class SpeciesFiltersTest {
    private fun species(name: String, common: String = name) = SpeciesEntity(
        scientificName = name, imagem = null, reino = "", filo = "", classe = "", ordem = "", familia = "",
        genero = "", habitat = "", habitatImage = null, morfologia = "", morphologyImage = null,
        reproducao = "", conservacao = "", conservationImage = null, kingdomDescription = null,
        kingdomImage = null, nomes = common, phylumDescription = null, phylumImage = null,
        classDescription = null, classImage = null, orderDescription = null, orderImage = null,
        imageTitle = null, habitatImageTitle = null, morphologyImageTitle = null
    )
    private val catalog = listOf(species("A species", "Gavião"), species("B species"), species("C species"))
    private val records = listOf(
        UserSpeciesDiscovery("A species", "Gavião", 100, "São Paulo", listOf(DiscoverySource("audio", "BirdNET", 200, "Porto Alegre"))),
        UserSpeciesDiscovery("B species", "B", 300, null)
    )

    @Test fun searchIgnoresAccentsAndCombinesWithLocation() {
        assertEquals(listOf(catalog[0]), filterSpecies(catalog, records, "GAVIAO", "sao paulo", false, DiscoveryOrder.NAME))
        assertEquals(listOf(catalog[0]), filterSpecies(catalog, records, "", "porto alegre", true, DiscoveryOrder.NAME))
        assertTrue(filterSpecies(catalog, records, "Gaviao", "Curitiba", false, DiscoveryOrder.NAME).isEmpty())
    }

    @Test fun clearingLocationKeepsCatalogAndSelectedOrder() {
        assertEquals(catalog, filterSpecies(catalog, records, "", "", false, DiscoveryOrder.NAME))
        assertEquals(catalog, filterSpecies(catalog, emptyList(), "", "", false, DiscoveryOrder.NAME))
        assertEquals(listOf(catalog[1], catalog[0], catalog[2]),
            filterSpecies(catalog, records, "", null, false, DiscoveryOrder.NEWEST))
    }

    @Test fun discoveryOrderKeepsUndiscoveredLastAndUsesFirstDiscoveryDate() {
        assertEquals(listOf(catalog[1], catalog[0], catalog[2]), filterSpecies(catalog, records, "", null, false, DiscoveryOrder.NEWEST))
        assertEquals(catalog, filterSpecies(catalog, records, "", null, false, DiscoveryOrder.NAME))
        assertEquals(2, filterSpecies(catalog, records, "", null, true, DiscoveryOrder.NAME).size)
        assertEquals(catalog, filterSpecies(catalog, emptyList(), "", null, false, DiscoveryOrder.NAME))
    }

    @Test fun locationsComeOnlyFromDeviceRecordsAndAreDeduplicated() {
        assertEquals(listOf("Porto Alegre", "São Paulo"), discoveryLocations(records + records[0].copy(locationName = "SAO PAULO")))
    }

    @Test fun allPlacesAreAlphabeticalAndCountEachSpeciesOnce() {
        val sightings = records + listOf(
            records[0].copy(locationName = "SAO PAULO"),
            UserSpeciesDiscovery("C species", "C", 400, "São Paulo"),
            UserSpeciesDiscovery("D species", "D", 500, "Curitiba")
        )
        val places = discoveryPlaces(sightings)
        assertEquals(listOf("Curitiba", "Porto Alegre", "São Paulo"), places.map { it.name })
        assertEquals(2, places.last().speciesCount)
        assertTrue(discoveryPlaces(emptyList()).isEmpty())
    }

    @Test fun everyRecordedCityCanBeSelectedIncludingLaterVisits() {
        val cities = (1..8).map { "Cidade $it, Estado, BR" }
        val sightings = listOf(records[0].copy(locationName = cities.first(), sources = emptyList(), locations = cities))
        assertEquals(cities, discoveryPlaces(sightings).map { it.name })
        cities.forEach { city ->
            assertEquals(listOf(catalog[0]), filterSpecies(catalog, sightings, "", city, false, DiscoveryOrder.NEWEST))
        }
    }

    @Test fun legacyScientificNamesAndDuplicateRecordsKeepTheirPlacesAndFirstDate() {
        val sightings = listOf(
            records[0].copy(scientificName = "A_species", locationName = "Curitiba", sources = emptyList()),
            records[0].copy(firstObservedAtMillis = 500), records[1]
        )
        assertEquals(listOf(catalog[1], catalog[0], catalog[2]),
            filterSpecies(catalog, sightings, "", null, false, DiscoveryOrder.NEWEST))
        assertEquals(listOf(catalog[0]), filterSpecies(catalog, sightings, "A_species", "Curitiba", false, DiscoveryOrder.NAME))
        assertEquals(listOf(catalog[0]), filterSpecies(catalog, sightings, "", "Porto Alegre", false, DiscoveryOrder.NEWEST))
    }

    @Test fun recentOrderCombinesWithCityAndKeepsTiesAlphabetical() {
        val sightings = listOf(
            records[0].copy(locationName = "Curitiba"), records[1].copy(locationName = "Curitiba"),
            UserSpeciesDiscovery("C species", "C", 300, "Curitiba")
        )
        assertEquals(listOf(catalog[1], catalog[2], catalog[0]),
            filterSpecies(catalog.reversed(), sightings, "", "Curitiba", false, DiscoveryOrder.NEWEST))
        assertEquals(catalog, filterSpecies(catalog.reversed(), emptyList(), "", null, false, DiscoveryOrder.NEWEST))
    }
}
