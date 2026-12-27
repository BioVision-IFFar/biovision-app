package br.edu.iffar.biovision.data.local.contributions

import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ContributionValidatorTest {

    private fun sampleSpecies(
        scientificName: String,
        nomes: String,
        imagem: String? = null,
        habitatImage: String? = null,
        morphologyImage: String? = null,
        imageTitle: String? = null
    ) = SpeciesEntity(
        scientificName = scientificName,
        imagem = imagem,
        reino = "Animalia",
        filo = "Chordata",
        classe = "Aves",
        ordem = "Passeriformes",
        familia = "Turdidae",
        genero = scientificName.substringBefore(' '),
        habitat = "Mata Atlântica",
        habitatImage = habitatImage,
        morfologia = "Plumagem característica",
        morphologyImage = morphologyImage,
        reproducao = "Ninho em taça",
        conservacao = "Pouco preocupante",
        conservationImage = null,
        kingdomDescription = null,
        kingdomImage = null,
        nomes = nomes,
        phylumDescription = null,
        phylumImage = null,
        classDescription = null,
        classImage = null,
        orderDescription = null,
        orderImage = null,
        imageTitle = imageTitle,
        habitatImageTitle = null,
        morphologyImageTitle = null
    )

    private fun fakeJpegBytes(size: Int = 512): ByteArray =
        ByteArray(size) { 0x42 }.apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
        }

    private fun fakePngBytes(size: Int = 512): ByteArray =
        ByteArray(size) { 0x11 }.apply {
            val magic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            magic.copyInto(this)
        }

    private fun fakeWebpBytes(size: Int = 512): ByteArray =
        ByteArray(size) { 0x22 }.apply {
            "RIFF".toByteArray(Charsets.US_ASCII).copyInto(this, 0)
            "WEBP".toByteArray(Charsets.US_ASCII).copyInto(this, 8)
        }

    @Test
    fun searchCatalogCoversAllSpeciesIncludingWithoutPhotoAndAccentInsensitive() {
        val withPhoto = sampleSpecies(
            scientificName = "Turdus rufiventris",
            nomes = "Sabiá-laranjeira, sabiá-cavalo",
            imagem = "especies886/Especie/Turdus_rufiventris.jpg"
        )
        val withoutPhoto = sampleSpecies(
            scientificName = "Pipile_jacutinga",
            nomes = "Jacutinga, Peru-do-mato",
            imagem = null
        )
        val anotherWithoutPhoto = sampleSpecies(
            scientificName = "Ramphastos dicolorus",
            nomes = "Tucano-de-bico-verde",
            imagem = "   "
        )
        val catalog = listOf(withPhoto, withoutPhoto, anotherWithoutPhoto)

        // Busca vazia retorna todas (incluindo sem foto)
        assertEquals(3, ContributionValidator.searchCatalog(catalog, "", onlyWithoutPhoto = false).size)

        // Busca acento-insensível por nome comum
        val sabiaResult = ContributionValidator.searchCatalog(catalog, "sabia", onlyWithoutPhoto = false)
        assertEquals(listOf("Turdus rufiventris"), sabiaResult.map { it.scientificName })

        // Busca por nome científico com espaço encontrando registro com underscore e sem foto
        val jacutingaResult = ContributionValidator.searchCatalog(catalog, "pipile jacutinga", onlyWithoutPhoto = false)
        assertEquals(listOf("Pipile_jacutinga"), jacutingaResult.map { it.scientificName })

        // Filtro somente sem foto retorna apenas as 2 sem imagem
        val onlyNoPhoto = ContributionValidator.searchCatalog(catalog, "", onlyWithoutPhoto = true)
        assertEquals(
            setOf("Pipile_jacutinga", "Ramphastos dicolorus"),
            onlyNoPhoto.map { it.scientificName }.toSet()
        )

        // Quando uma espécie sem foto recebe contribuição aprovada no overlay, deixa de aparecer em onlyWithoutPhoto
        val approved = ApprovedContributionEntry(
            submissionId = "contrib_001",
            speciesScientificName = "Ramphastos dicolorus",
            imageSlot = CatalogImageSlot.MAIN_PHOTO.key,
            imageUrl = "https://cdn.example.org/approved/Ramphastos_dicolorus.jpg",
            authorName = "Ana Silva",
            licenseId = ContributionLicenseOption.CC_BY_4_0.id,
            licenseName = ContributionLicenseOption.CC_BY_4_0.label
        )
        val overlay = ContributionsStore.toOverlayMap(listOf(approved))
        val remainingNoPhoto = ContributionValidator.searchCatalog(
            catalog,
            query = "",
            onlyWithoutPhoto = true,
            approvedOverlay = overlay
        )
        assertEquals(listOf("Pipile_jacutinga"), remainingNoPhoto.map { it.scientificName })
    }

    @Test
    fun existingImagesForCombinesLegacyAndApprovedContributions() {
        val species = sampleSpecies(
            scientificName = "Aburria jacutinga",
            nomes = "Jacutinga",
            imagem = "especies886/Especie/Aburria_jacutinga.jfif",
            habitatImage = null,
            morphologyImage = "especies886/Morfologia/Aburria_morf.jpg",
            imageTitle = "Foto legada"
        )
        val approvedHabitat = ApprovedContributionEntry(
            submissionId = "contrib_hab_1",
            speciesScientificName = "Aburria jacutinga",
            imageSlot = CatalogImageSlot.HABITAT.key,
            imageUrl = "https://cdn.example.org/approved/habitat_jacutinga.jpg",
            authorName = "João Observador",
            imageTitle = "Mata de araucária",
            licenseId = ContributionLicenseOption.CC_BY_4_0.id,
            licenseName = ContributionLicenseOption.CC_BY_4_0.label
        )

        val candidates = ContributionValidator.existingImagesFor(species, listOf(approvedHabitat))
        assertEquals(3, candidates.size)
        assertEquals(CatalogImageSlot.MAIN_PHOTO, candidates[0].slot)
        assertFalse(candidates[0].isCommunityApproved)
        assertEquals("Foto legada", candidates[0].caption)

        assertEquals(CatalogImageSlot.MORPHOLOGY, candidates[1].slot)
        assertFalse(candidates[1].isCommunityApproved)

        assertEquals(CatalogImageSlot.HABITAT, candidates[2].slot)
        assertTrue(candidates[2].isCommunityApproved)
        assertEquals("https://cdn.example.org/approved/habitat_jacutinga.jpg", candidates[2].url)
        assertEquals("Mata de araucária", candidates[2].caption)
    }

    @Test
    fun detectImageFormatChecksRealMagicBytes() {
        assertEquals(DetectedImageFormat.JPEG, ContributionValidator.detectImageFormat(fakeJpegBytes()))
        assertEquals(DetectedImageFormat.PNG, ContributionValidator.detectImageFormat(fakePngBytes()))
        assertEquals(DetectedImageFormat.WEBP, ContributionValidator.detectImageFormat(fakeWebpBytes()))
        assertNull(ContributionValidator.detectImageFormat("NOT AN IMAGE".toByteArray()))
        assertNull(ContributionValidator.detectImageFormat(byteArrayOf(0x25, 0x50, 0x44, 0x46))) // %PDF
        assertNull(ContributionValidator.detectImageFormat(ByteArray(0)))
    }

    @Test
    fun validateImageRejectsOversizedLowResAndInvalidFormat() {
        // Válida
        assertTrue(ContributionValidator.validateImage(fakeJpegBytes(), 800, 600).isEmpty())

        // > 10 MB
        val oversized = fakeJpegBytes(ContributionValidator.MAX_IMAGE_BYTES + 1)
        val sizeErrors = ContributionValidator.validateImage(oversized, 800, 600)
        assertTrue(sizeErrors.any { it.contains("10 MB") })

        // readStreamUpTo rejeita stream > 10 MB sem estourar
        val exceededStream = ImageSanitizer.readStreamUpTo(
            ByteArrayInputStream(ByteArray(1024)),
            maxBytes = 512
        )
        assertNull(exceededStream)

        // Resolução < 300x300
        val lowResErrors = ContributionValidator.validateImage(fakePngBytes(), 299, 400)
        assertTrue(lowResErrors.any { it.contains("300×300") })

        // Formato inválido
        val badFmtErrors = ContributionValidator.validateImage("fake".toByteArray(), 800, 600)
        assertTrue(badFmtErrors.any { it.contains("JPEG, PNG ou WebP") })
    }

    @Test
    fun validateContributionRequiresExplicitLicenseAndDeclarationAndNeverAssumesCc0() {
        val defaultDraft = ContributionDraft()
        assertNull("Nenhuma licença pode ser pré-selecionada por padrão", defaultDraft.license)
        assertFalse("Declaração não pode vir marcada por padrão", defaultDraft.authorDeclarationAccepted)

        val validImage = ImageSanitizer.prepareValidatedBytes(fakeJpegBytes(), 1024, 768).getOrThrow()

        // Sem licença selecionada -> rejeitado
        val missingLicenseDraft = ContributionDraft(
            speciesScientificName = "Ramphastos toco",
            speciesCommonNames = "Tucano-toco",
            imageSlot = CatalogImageSlot.MAIN_PHOTO,
            authorName = "Maria Fotógrafa",
            license = null,
            authorDeclarationAccepted = true
        )
        val missingLicenseErrors = ContributionValidator.validateContribution(missingLicenseDraft, validImage)
        assertTrue(missingLicenseErrors.any { it.contains("licença", ignoreCase = true) })

        // Sem declaração -> rejeitado
        val missingDeclDraft = missingLicenseDraft.copy(
            license = ContributionLicenseOption.CC_BY_4_0,
            authorDeclarationAccepted = false
        )
        val missingDeclErrors = ContributionValidator.validateContribution(missingDeclDraft, validImage)
        assertTrue(missingDeclErrors.any { it.contains("declaração", ignoreCase = true) })

        // Fonte com http:// inseguro -> rejeitado
        val insecureSourceDraft = missingDeclDraft.copy(
            authorDeclarationAccepted = true,
            authorSource = "http://site-inseguro.example/foto"
        )
        assertTrue(
            ContributionValidator.validateContribution(insecureSourceDraft, validImage)
                .any { it.contains("https://") }
        )

        // Completo e válido (incluindo permissão sem transferência de direitos)
        val validDraft = missingDeclDraft.copy(
            license = ContributionLicenseOption.BIOVISION_PERMISSION,
            authorDeclarationAccepted = true,
            authorSource = "@maria_aves"
        )
        assertTrue(ContributionValidator.validateContribution(validDraft, validImage).isEmpty())
    }

    @Test
    fun validateReportValidatesAllRequiredFields() {
        val emptyErrors = ContributionValidator.validateReport(ImageReportDraft())
        assertTrue(emptyErrors.size >= 4)

        val shortDescErrors = ContributionValidator.validateReport(
            ImageReportDraft(
                speciesScientificName = "Ramphastos toco",
                imageSlot = CatalogImageSlot.MAIN_PHOTO,
                imageUrl = "https://cdn.example.org/toco.jpg",
                reason = ImageReportReason.MISSING_OR_WRONG_CREDIT,
                description = "curta"
            )
        )
        assertTrue(shortDescErrors.any { it.contains("10 caracteres") })

        val validReport = ImageReportDraft(
            speciesScientificName = "Ramphastos toco",
            speciesCommonNames = "Tucano-toco",
            imageSlot = CatalogImageSlot.MAIN_PHOTO,
            imageUrl = "https://cdn.example.org/toco.jpg",
            currentCredit = "Desconhecido",
            reason = ImageReportReason.COPYRIGHT_OR_TAKEDOWN,
            description = "Sou o autor desta foto e solicito a atualização do crédito ou remoção.",
            suggestedCorrection = "Crédito correto: João Silva (CC BY 4.0)"
        )
        assertTrue(ContributionValidator.validateReport(validReport).isEmpty())
    }
}
