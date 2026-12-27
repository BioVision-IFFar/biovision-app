package br.edu.iffar.biovision.data.local

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

class PhotoCreditCatalogTest {
    private fun legalDir(): File = File(requireNotNull(System.getProperty("biovision.legalAssetsDir")), "legal")
    private fun stagingDir(): File = File(requireNotNull(System.getProperty("biovision.cc0StagingDir")))

    @Test
    fun parsesRealStagingCreditsInventoryWithEnrichedAuditMetadata() {
        val stagingCreditsFile = File(stagingDir(), "credits_inventory.json")
        assertTrue("Missing staging credits_inventory.json at ${stagingCreditsFile.absolutePath}", stagingCreditsFile.isFile)

        val entries = PhotoCreditCatalog.parseJson(stagingCreditsFile.readText(Charsets.UTF_8))
        assertEquals(1752, entries.size)

        val cc0Entries = entries.values.filter { it.url.contains("/cc0/") }
        assertEquals(20, cc0Entries.size)

        val sha256Regex = Regex("^[0-9a-f]{64}$")
        cc0Entries.forEach { entry ->
            assertTrue("Expected verified status for ${entry.url}", entry.isVerified)
            assertTrue("Expected verified_cc0 audit for ${entry.url}", entry.hasVerifiedCc0Audit)
            assertEquals("CC0-1.0", entry.license)
            assertTrue(entry.licenseUrl.startsWith("https://"))
            assertTrue(entry.source.startsWith("https://"))
            assertTrue(entry.credit.isNotBlank())
            val audit = requireNotNull(entry.audit) { "Missing audit block for ${entry.url}" }
            assertEquals("verified_cc0", audit.auditStatus)
            assertTrue(audit.sourceApi in setOf("inaturalist", "gbif", "wikimedia"))
            assertTrue(audit.collectedAt.isNotBlank())
            assertTrue("Invalid SHA-256 for ${entry.url}: ${audit.fileSha256}", sha256Regex.matches(audit.fileSha256))
        }

        // No legacy URL may be falsely promoted to direitos_verificados
        val legacyEntries = entries.values.filterNot { it.url.contains("/cc0/") }
        assertTrue(legacyEntries.isNotEmpty())
        assertTrue(legacyEntries.none { it.status == PhotoCreditEntry.STATUS_VERIFIED })
        assertTrue(legacyEntries.none { it.isVerified })
    }

    @Test
    fun safeMergeKeepsLegacyUrlsUntouchedAndAddsVerifiedCc0Entries() {
        val runtimeFile = File(legalDir(), "photo_credits.json")
        val bundledCc0File = File(legalDir(), "photo_credits_cc0.json")
        val stagingCreditsFile = File(stagingDir(), "credits_inventory.json")
        assertTrue(runtimeFile.isFile)
        assertTrue(bundledCc0File.isFile)

        val baseRuntime = PhotoCreditCatalog.parseJson(runtimeFile.readText(Charsets.UTF_8))
        val bundledCc0 = PhotoCreditCatalog.parseJson(bundledCc0File.readText(Charsets.UTF_8))
        val stagingAll = PhotoCreditCatalog.parseJson(stagingCreditsFile.readText(Charsets.UTF_8))

        assertEquals(1752, baseRuntime.size)
        assertEquals(20, bundledCc0.size)

        val merged = PhotoCreditCatalog.mergeSafely(baseRuntime, stagingAll)
        assertEquals(1752 + 20, merged.size)

        // Legacy URL for Aburria jacutinga MUST stay unverified
        val legacyUrl = "https://biovision-images.pedrohenriquetoazza.workers.dev/especies886/Especie/Aburria_jacutinga.jfif"
        val legacyEntry = requireNotNull(merged[legacyUrl])
        assertEquals(PhotoCreditEntry.STATUS_PENDING, legacyEntry.status)
        assertFalse(legacyEntry.isVerified)
        assertNull(legacyEntry.audit)

        // CC0 URL for Aburria jacutinga MUST resolve as verified with audit block
        val cc0Url = "https://biovision-images.pedrohenriquetoazza.workers.dev/cc0/species/Aburria_jacutinga.jpg"
        val cc0Entry = requireNotNull(merged[cc0Url])
        assertTrue(cc0Entry.isVerified)
        assertTrue(cc0Entry.hasVerifiedCc0Audit)
        assertEquals("CC0-1.0", cc0Entry.license)
        assertNotNull(cc0Entry.audit)
        assertEquals("inaturalist", cc0Entry.audit!!.sourceApi)

        // Even if a malicious/erroneous map tries to overwrite a legacy URL, mergeSafely refuses
        val forgedOverride = mapOf(
            legacyUrl to PhotoCreditEntry(
                url = legacyUrl,
                credit = "Forged",
                status = PhotoCreditEntry.STATUS_VERIFIED,
                identityConfirmed = true
            )
        )
        val protectedMerged = PhotoCreditCatalog.mergeSafely(baseRuntime, forgedOverride)
        assertFalse(protectedMerged.getValue(legacyUrl).isVerified)
        assertEquals(PhotoCreditEntry.STATUS_PENDING, protectedMerged.getValue(legacyUrl).status)
    }

    @Test
    fun realStagingCatalogGzipAndSqliteHeaderMatchCreditsInventory() {
        val catalogGz = File(stagingDir(), "species_catalog.staging.json.gz")
        val stagingDb = File(stagingDir(), "biovision_species.staging.db")
        val stagingCredits = PhotoCreditCatalog.parseJson(File(stagingDir(), "credits_inventory.json").readText(Charsets.UTF_8))

        assertTrue(catalogGz.isFile && catalogGz.length() > 0)
        assertTrue(stagingDb.isFile && stagingDb.length() > 100_000L)

        // SQLite 3 magic header check
        val header = ByteArray(16)
        stagingDb.inputStream().use { assertEquals(16, it.read(header)) }
        assertEquals("SQLite format 3\u0000", header.toString(Charsets.US_ASCII))

        // Decompress and validate species_catalog.staging.json.gz
        val jsonText = GZIPInputStream(catalogGz.inputStream()).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JsonParser.parseString(jsonText).asJsonObject
        assertEquals("r2-staging", root.get("url_mode").asString)
        assertEquals(1, root.get("room_user_version").asInt)
        assertEquals("b272546df124d77068d08520d05639bc", root.get("room_identity_hash").asString)
        assertEquals(876, root.get("species_count").asInt)

        val speciesArray = root.getAsJsonArray("species")
        assertEquals(876, speciesArray.size())

        var cc0ImageRefs = 0
        speciesArray.forEach { element ->
            val row = element.asJsonObject
            assertTrue(row.get("especie").asString.isNotBlank())
            listOf("imagem", "im_morfologia", "im_habitat", "im_conservacao", "im_reino", "im_filo", "im_classe", "im_ordem")
                .forEach { field ->
                    val raw = row.get(field)?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                    if (raw.isNotEmpty()) {
                        val fullUrl = br.edu.iffar.biovision.data.local.species.SpeciesMedia.imageUrl(raw)!!
                        val creditEntry = PhotoCreditCatalog.find(stagingCredits, fullUrl)
                        assertNotNull("Catalog URL missing from credits_inventory.json: $fullUrl", creditEntry)
                        if (fullUrl.contains("/cc0/")) {
                            cc0ImageRefs++
                            assertTrue(creditEntry!!.isVerified)
                        }
                    }
                }
        }
        assertEquals(20, cc0ImageRefs)
    }
}
