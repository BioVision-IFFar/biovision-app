package br.edu.iffar.biovision.data.local

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import org.commonmark.parser.Parser

class TermsDocumentsTest {
    @Test fun documentChangesInvalidatePreviousAcceptance() {
        val original = listOf("Portuguese", "English", "Spanish")
        assertEquals(TermsDocuments.fingerprint(original), TermsDocuments.fingerprint(original.toList()))
        assertNotEquals(TermsDocuments.fingerprint(original), TermsDocuments.fingerprint(original.dropLast(1) + "Changed"))
        assertNotEquals(TermsDocuments.fingerprint(listOf("ab", "c")), TermsDocuments.fingerprint(listOf("a", "bc")))
    }

    @Test fun allBundledLanguagesHaveReadableMarkdownAndCurrentPolicy() {
        val source = File(requireNotNull(System.getProperty("biovision.policySource"))).readText()
        for (language in listOf("pt", "en", "es")) {
            val assets = requireNotNull(System.getProperty("biovision.legalAssetsDir"))
            val text = File(assets, "legal/terms_$language.md").readText()
            val expected = source.substringAfter("<!-- public:$language:start -->")
                .substringBefore("<!-- public:$language:end -->").trim() + "\n"
            assertEquals(expected, text)
            assertTrue(text.startsWith("# "))
            assertTrue(text.lineSequence().count { it.startsWith("## ") } >= 5)
            assertTrue(text.contains("Cloudflare"))
            assertTrue(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}").containsMatchIn(text))
            assertFalse(text.contains("<!-- public:"))
            assertFalse(text.contains("Diretrizes consolidadas da equipe"))
            assertFalse(text.contains("prontidao.json"))
            assertTrue(text.contains("BioTrove"))
            assertTrue(text.contains("GPL-3.0-only"))
            assertTrue(text.contains("AGPL"))
            assertTrue(text.contains("CC BY-NC-SA 4.0"))
            assertNotNull(Parser.builder().build().parse(text).firstChild)
        }
    }

    @Test fun ownLicenseIsBundledUnmodifiedAndSeparatedFromThirdPartyNotices() {
        val policy = File(requireNotNull(System.getProperty("biovision.policySource")))
        val root = policy.parentFile.parentFile.parentFile
        val assets = File(requireNotNull(System.getProperty("biovision.legalAssetsDir")))
        val license = File(root, "LICENSE").readText()
        assertTrue(license.startsWith("GNU GENERAL PUBLIC LICENSE"))
        assertTrue(license.contains("Version 3, 29 June 2007"))
        assertTrue(license.contains("13. Use with the GNU Affero General Public License."))
        assertEquals(license, File(assets, "legal/biovision/BioVision-GPL-3.0.txt").readText())
        val notice = File(assets, "legal/biovision/BioVision-AVISO.txt").readText()
        assertEquals(File(root, "politicas/app/BioVision-AVISO.txt").readText(), notice)
        assertTrue(notice.contains("GPL-3.0-only"))
        assertTrue(notice.contains("CC BY-NC-SA 4.0"))
        assertTrue(notice.contains("nem afirma que todo APK seja exclusivamente GPL"))
        assertTrue(File(assets, "legal/third_party/Ultralytics-LICENSE.txt").readText().contains("GNU AFFERO GENERAL PUBLIC LICENSE"))
        assertTrue(File(assets, "legal/third_party/BirdNET-modelo-AVISO.txt").isFile)
    }
}
