package br.edu.iffar.biovision.data.local.contributions

import br.edu.iffar.biovision.data.local.PhotoCreditCatalog
import br.edu.iffar.biovision.data.local.PhotoCreditEntry
import br.edu.iffar.biovision.data.local.security.AesGcmEnvelope
import br.edu.iffar.biovision.data.local.security.SoftwareAesGcmCrypto
import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import br.edu.iffar.biovision.data.local.storage.StorageLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ContributionsStoreAndOverlayTest {
    @get:Rule val temp = TemporaryFolder()

    @After
    fun tearDown() {
        PhotoCreditCatalog.clearApprovedContributions()
    }

    private fun speciesWithoutPhoto() = SpeciesEntity(
        scientificName = "Pipile jacutinga",
        imagem = null,
        reino = "Animalia",
        filo = "Chordata",
        classe = "Aves",
        ordem = "Galliformes",
        familia = "Cracidae",
        genero = "Pipile",
        habitat = "Mata Atlântica",
        habitatImage = null,
        morfologia = "Ave florestal de grande porte",
        morphologyImage = null,
        reproducao = "Ninho em árvores",
        conservacao = "Em perigo",
        conservationImage = null,
        kingdomDescription = null,
        kingdomImage = null,
        nomes = "Jacutinga",
        phylumDescription = null,
        phylumImage = null,
        classDescription = null,
        classImage = null,
        orderDescription = null,
        orderImage = null,
        imageTitle = null,
        habitatImageTitle = null,
        morphologyImageTitle = null
    )

    @Test
    fun encryptedStorageAtRestAndPostApprovalOverlayAssociationWithExactCredits() {
        val layout = StorageLayout(temp.newFolder("biovision_app_files")).apply { ensureDirectories() }
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val store = ContributionsStore(
            historyFile = layout.contributionsHistoryFile,
            approvedFile = layout.approvedContributionsFile,
            crypto = crypto
        )
        val species = speciesWithoutPhoto()

        // 1. Registra envio pendente de revisão
        val pendingRecord = SubmissionRecord(
            id = "contrib_pending_42",
            kind = SubmissionRecord.KIND_CONTRIBUTION,
            speciesScientificName = "Pipile jacutinga",
            speciesCommonNames = "Jacutinga",
            imageSlot = CatalogImageSlot.MAIN_PHOTO.key,
            status = SubmissionRecord.STATUS_PENDING_REVIEW,
            summary = "Dra. Helena Campos",
            licenseId = ContributionLicenseOption.CC_BY_4_0.id,
            imageSha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            submittedAt = "2026-12-27T14:00:00Z"
        )
        store.recordSubmission(pendingRecord)

        // Verifica criptografia em disco (envelope BVE1 e sem vazamento em texto plano)
        assertTrue(layout.contributionsHistoryFile.isFile)
        val historyDiskBytes = layout.contributionsHistoryFile.readBytes()
        assertTrue(AesGcmEnvelope.isEnvelope(historyDiskBytes))
        val historyRawUtf8 = historyDiskBytes.toString(Charsets.UTF_8)
        assertFalse(historyRawUtf8.contains("Pipile jacutinga"))
        assertFalse(historyRawUtf8.contains("Dra. Helena Campos"))
        assertFalse(historyRawUtf8.contains("contrib_pending_42"))

        // Envio pendente JAMAIS associa imagem à espécie!
        assertNull(store.effectiveImagePath(species, CatalogImageSlot.MAIN_PHOTO))
        assertFalse(ContributionValidator.hasEffectiveMainPhoto(species, store.approvedOverlayMap()))
        assertTrue(store.approvedItems.value.isEmpty())

        // 2. Após revisão e aprovação, o manifesto aprovado associa a imagem à espécie antes sem foto
        val approvedUrl = "https://cdn.biovision.example/approved/contrib_pending_42.jpg"
        val approvedEntry = ApprovedContributionEntry(
            submissionId = "contrib_pending_42",
            speciesScientificName = "Pipile jacutinga",
            imageSlot = CatalogImageSlot.MAIN_PHOTO.key,
            imageUrl = approvedUrl,
            authorName = "Dra. Helena Campos",
            authorSource = "https://inaturalist.org/people/helena_campos",
            imageTitle = "Jacutinga em palmito-juçara",
            licenseId = ContributionLicenseOption.CC_BY_4_0.id,
            licenseName = ContributionLicenseOption.CC_BY_4_0.label,
            licenseUrl = ContributionLicenseOption.CC_BY_4_0.url,
            approvedAt = "2026-12-27T18:30:00Z",
            fileSha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            changes = "Metadados EXIF/GPS removidos no envio"
        )
        store.applyApprovedManifest(
            ApprovedContributionsManifest(
                schemaVersion = 1,
                updatedAt = "2026-12-27T18:35:00Z",
                items = listOf(approvedEntry)
            )
        )

        // Verifica criptografia do manifesto aprovado no disco
        assertTrue(layout.approvedContributionsFile.isFile)
        val approvedDiskBytes = layout.approvedContributionsFile.readBytes()
        assertTrue(AesGcmEnvelope.isEnvelope(approvedDiskBytes))
        val approvedRawUtf8 = approvedDiskBytes.toString(Charsets.UTF_8)
        assertFalse(approvedRawUtf8.contains("Dra. Helena Campos"))
        assertFalse(approvedRawUtf8.contains(approvedUrl))

        // Verifica associação à espécie antes sem foto
        assertEquals(approvedUrl, store.effectiveImagePath(species, CatalogImageSlot.MAIN_PHOTO))
        assertEquals("Jacutinga em palmito-juçara", store.effectiveImageTitle(species, CatalogImageSlot.MAIN_PHOTO))
        assertTrue(ContributionValidator.hasEffectiveMainPhoto(species, store.approvedOverlayMap()))
        assertEquals(SubmissionRecord.STATUS_APPROVED, store.submissions.value.single().status)

        // Verifica PhotoCreditCatalog com autor, título, fonte, licença exata e auditoria
        val legacyUrl = "https://biovision-images.pedrohenriquetoazza.workers.dev/especies886/Especie/Aburria_jacutinga.jfif"
        val legacyBase = mapOf(
            legacyUrl to PhotoCreditEntry(
                url = legacyUrl,
                credit = "Legado pendente",
                status = PhotoCreditEntry.STATUS_PENDING,
                identityConfirmed = false
            )
        )
        val resolvedApproved = PhotoCreditCatalog.find(legacyBase, approvedUrl)
        assertNotNull(resolvedApproved)
        assertTrue(resolvedApproved!!.isVerified)
        assertEquals("Dra. Helena Campos", resolvedApproved.authorCandidate)
        assertEquals("https://inaturalist.org/people/helena_campos", resolvedApproved.source)
        assertEquals(ContributionLicenseOption.CC_BY_4_0.label, resolvedApproved.license)
        assertEquals(ContributionLicenseOption.CC_BY_4_0.url, resolvedApproved.licenseUrl)
        assertTrue(resolvedApproved.credit.contains("Jacutinga em palmito-juçara"))
        assertTrue(resolvedApproved.credit.contains("Dra. Helena Campos"))
        assertEquals("Metadados EXIF/GPS removidos no envio", resolvedApproved.changes)
        assertNotNull(resolvedApproved.audit)
        assertEquals(PhotoCreditEntry.AUDIT_STATUS_APPROVED_COMMUNITY, resolvedApproved.audit!!.auditStatus)
        assertEquals("biovision-contributions", resolvedApproved.audit!!.sourceApi)
        assertEquals("contrib_pending_42", resolvedApproved.audit!!.sourceRecordId)
        assertEquals(approvedEntry.fileSha256, resolvedApproved.audit!!.fileSha256)

        // URL legada nunca é sobrescrita ou promovida
        val resolvedLegacy = PhotoCreditCatalog.find(legacyBase, legacyUrl)
        assertNotNull(resolvedLegacy)
        assertFalse(resolvedLegacy!!.isVerified)
        assertEquals(PhotoCreditEntry.STATUS_PENDING, resolvedLegacy.status)

        // 3. Reload a partir do disco criptografado preserva histórico e aprovações
        val reloadedStore = ContributionsStore(
            historyFile = layout.contributionsHistoryFile,
            approvedFile = layout.approvedContributionsFile,
            crypto = crypto
        )
        assertEquals(1, reloadedStore.submissions.value.size)
        assertEquals(1, reloadedStore.approvedItems.value.size)
        assertEquals(approvedUrl, reloadedStore.effectiveImagePath(species, CatalogImageSlot.MAIN_PHOTO))

        // 4. clearLocalState remove tudo e limpa PhotoCreditCatalog
        reloadedStore.clearLocalState()
        assertFalse(layout.contributionsHistoryFile.exists())
        assertFalse(layout.approvedContributionsFile.exists())
        assertTrue(reloadedStore.submissions.value.isEmpty())
        assertTrue(reloadedStore.approvedItems.value.isEmpty())
        assertNull(PhotoCreditCatalog.find(legacyBase, approvedUrl))
    }
}
