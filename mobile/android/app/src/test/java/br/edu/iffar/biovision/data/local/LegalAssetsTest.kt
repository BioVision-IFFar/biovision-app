package br.edu.iffar.biovision.data.local

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LegalAssetsTest {
    private fun legalDir() = File(requireNotNull(System.getProperty("biovision.legalAssetsDir")), "legal")

    @Test fun creditInventoryDoesNotInventMissingLicenses() {
        val credits = JsonParser.parseString(File(legalDir(), "photo_credits.json").readText()).asJsonObject
        assertEquals(1752, credits.size())
        assertTrue(credits.entrySet().all { (url, value) ->
            url.startsWith("https://") && value.asJsonObject.has("status")
        })
        credits.entrySet().forEach { (_, value) ->
            val row = value.asJsonObject
            if (row.get("status").asString == "direitos_verificados") {
                assertTrue(row.get("identityConfirmed").asBoolean)
            }
        }
    }

    @Test fun noticeIndexOnlyReferencesSafeNamesAndAvailableCollectedTexts() {
        val directory = File(legalDir(), "third_party")
        val index = JsonParser.parseString(File(directory, "fontes.json").readText()).asJsonArray
        assertTrue(index.size() > 0)
        index.forEach { value ->
            val row = value.asJsonObject
            val name = row.get("file").asString
            assertTrue(name.matches(Regex("[A-Za-z0-9._-]+\\.txt")))
            if (row.get("status")?.asString != "retrieval_failed") {
                assertTrue("Missing notice: $name", File(directory, name).isFile)
                assertTrue(File(directory, name).readText().isNotBlank())
            }
        }
    }
}
