package br.edu.iffar.biovision.data.local.discovery

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DiscoveryModelsTest {
    private val gson = Gson()

    @Test fun archivedPackageNameIsNotRequiredToReadExistingRecords() {
        val json = """[{"scientificName":"Ramphastos toco","commonName":"Tucano-toco",
            "firstObservedAtMillis":1234,"locationName":"Erval Seco",
            "sources":[{"sourceType":"image","modelName":"BioVision",
            "firstObservedAtMillis":1234,"locationName":"Erval Seco"}]}]"""
        val records = gson.fromJson<List<UserSpeciesDiscovery>>(
            json, object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
        )
        assertEquals("Ramphastos toco", records.single().scientificName)
        assertEquals("Erval Seco", records.single().locationName)
        assertEquals("image", records.single().sources.single().sourceType)
        assertEquals(1234L, records.single().sources.single().firstObservedAtMillis)
        assertEquals(listOf("Erval Seco"), records.single().recordedLocations())
    }

    @Test fun localRecordsKeepTheirExistingJsonFields() {
        val record = UserSpeciesDiscovery("Ramphastos toco", "Tucano-toco", 1234L, "Erval Seco",
            listOf(DiscoverySource("audio", "BirdNET", 1234L, "Erval Seco")))
        val json = JsonParser.parseString(gson.toJson(record)).asJsonObject
        assertEquals(setOf("scientificName", "commonName", "firstObservedAtMillis", "locationName", "sources"),
            json.keySet())
        assertEquals(record, gson.fromJson(json, UserSpeciesDiscovery::class.java))
    }

    @Test fun laterRecognitionInAnotherCityIsStoredWithoutDuplicatingSource() {
        val source = DiscoverySource("image", "BioVision", 100, "Erval Seco, RS, BR")
        val record = UserSpeciesDiscovery("Ramphastos toco", "Tucano-toco", 100, source.locationName, listOf(source))
        val updated = record.withRecognitionSource(source.copy(firstObservedAtMillis = 500, locationName = "Curitiba, PR, BR"))
        assertEquals(listOf("Erval Seco, RS, BR", "Curitiba, PR, BR"), updated.recordedLocations())
        assertEquals(record.sources, updated.sources)
        assertEquals(100L, updated.firstObservedAtMillis)
        assertEquals(updated, gson.fromJson(gson.toJson(updated), UserSpeciesDiscovery::class.java))
    }

    @Test fun repeatedSourceAndNormalizedPlaceDoNotRewriteHistory() {
        val source = DiscoverySource("audio", "BirdNET", 100, "São Paulo, SP, BR")
        val record = UserSpeciesDiscovery("Ramphastos toco", "Tucano-toco", 100, source.locationName, listOf(source))
        assertSame(record, record.withRecognitionSource(source.copy(firstObservedAtMillis = 500, locationName = " SAO   PAULO, SP, BR ")))
    }

    @Test fun anotherRecognitionTypeKeepsBothSourcesAndTheirPlaces() {
        val audio = DiscoverySource("audio", "BirdNET", 100, "Erval Seco")
        val record = UserSpeciesDiscovery("Ramphastos toco", "Tucano-toco", 100, audio.locationName, listOf(audio))
        val image = DiscoverySource("image", "BioVision", 200, "Curitiba")
        val updated = record.withRecognitionSource(image)
        assertEquals(listOf(audio, image), updated.sources)
        assertEquals(listOf("Erval Seco", "Curitiba"), updated.recordedLocations())
    }

    @Test fun missingAndPlaceholderPlacesAreNotSelectable() {
        val audio = DiscoverySource("audio", "BirdNET", 100)
        val record = UserSpeciesDiscovery("Ramphastos toco", "Tucano-toco", 100, "Localização não registrada", listOf(audio),
            listOf("", "Sem localização", "desconhecido", "Curitiba"))
        assertEquals(listOf("Curitiba"), record.recordedLocations())
        assertSame(record, record.withRecognitionSource(audio.copy(locationName = "Sem localização")))
    }
}
