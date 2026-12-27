package br.edu.iffar.biovision.data.local.contributions

import br.edu.iffar.biovision.data.local.PhotoCreditCatalog
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.LocalCrypto
import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import br.edu.iffar.biovision.data.local.storage.StorageLayout
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

private data class ApprovedCachePayload(
    val schemaVersion: Int = 1,
    val updatedAt: String = "",
    val items: List<ApprovedContributionEntry> = emptyList()
)

/**
 * Armazena de forma criptografada (AES-256-GCM em `biovision/catalogo/`) o histórico local
 * de envios/relatos do usuário e o cache local do manifesto de contribuições aprovadas.
 *
 * Regra fundamental: envios pendentes NUNCA são associados às espécies. Apenas itens presentes
 * no manifesto aprovado (`approved_contributions.enc`) passam a compor a imagem efetiva e
 * os créditos verificados da espécie.
 */
class ContributionsStore(
    private val historyFile: File,
    private val approvedFile: File,
    crypto: LocalCrypto,
    private val onApprovedUpdated: (List<ApprovedContributionEntry>) -> Unit = {
        PhotoCreditCatalog.setApprovedContributions(it)
    }
) {
    private val lock = Any()
    private val fileStore = EncryptedFileStore(crypto)
    private val gson = Gson()
    private val submissionsListType = object : TypeToken<List<SubmissionRecord>>() {}.type

    private val _submissions = MutableStateFlow<List<SubmissionRecord>>(emptyList())
    val submissions: StateFlow<List<SubmissionRecord>> = _submissions.asStateFlow()

    private val _approvedItems = MutableStateFlow<List<ApprovedContributionEntry>>(emptyList())
    val approvedItems: StateFlow<List<ApprovedContributionEntry>> = _approvedItems.asStateFlow()

    private val _lastApprovedSyncAt = MutableStateFlow<String?>(null)
    val lastApprovedSyncAt: StateFlow<String?> = _lastApprovedSyncAt.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        synchronized(lock) {
            val loadedSubmissions = readSubmissionsLocked()
            val loadedApproved = readApprovedPayloadLocked()
            _submissions.value = loadedSubmissions
            _approvedItems.value = loadedApproved.items
            _lastApprovedSyncAt.value = loadedApproved.updatedAt.takeIf { it.isNotBlank() }
            onApprovedUpdated(loadedApproved.items)
        }
    }

    fun syncCatalogCredits() {
        onApprovedUpdated(_approvedItems.value)
    }

    /**
     * Registra um envio (contribuição ou relato) no histórico criptografado local.
     * Não altera o manifesto aprovado nem associa imagem à espécie.
     */
    fun recordSubmission(record: SubmissionRecord) {
        synchronized(lock) {
            val updated = listOf(record) + _submissions.value.filterNot { it.id == record.id }
            val trimmed = updated.take(MAX_HISTORY_RECORDS)
            writeSubmissionsLocked(trimmed)
            _submissions.value = trimmed
        }
    }

    fun updateSubmissionStatus(statusResponse: SubmissionStatusResponse) {
        synchronized(lock) {
            var changed = false
            val updated = _submissions.value.map { current ->
                if (current.id == statusResponse.id) {
                    changed = true
                    current.copy(
                        status = statusResponse.status.ifBlank { current.status },
                        updatedAt = statusResponse.updatedAt.ifBlank { current.updatedAt },
                        reviewNote = statusResponse.reviewNote
                    )
                } else {
                    current
                }
            }
            if (changed) {
                writeSubmissionsLocked(updated)
                _submissions.value = updated
            }
        }
    }

    fun refreshSubmissionStatus(
        client: ContributionsApiClient,
        submissionId: String
    ): ContributionApiResult<SubmissionStatusResponse> {
        val result = client.fetchSubmissionStatus(submissionId)
        if (result is ContributionApiResult.Success) {
            updateSubmissionStatus(result.data)
        }
        return result
    }

    /**
     * Sincroniza o manifesto público de contribuições aprovadas (`GET /v1/approved-manifest.json`),
     * persiste criptografado no armazenamento local e atualiza o [PhotoCreditCatalog].
     */
    fun syncApprovedManifest(
        client: ContributionsApiClient
    ): ContributionApiResult<ApprovedContributionsManifest> {
        val result = client.fetchApprovedManifest()
        if (result is ContributionApiResult.Success) {
            applyApprovedManifest(result.data)
        }
        return result
    }

    fun applyApprovedManifest(manifest: ApprovedContributionsManifest) {
        synchronized(lock) {
            val payload = ApprovedCachePayload(
                schemaVersion = manifest.schemaVersion,
                updatedAt = manifest.updatedAt,
                items = manifest.items
            )
            writeApprovedPayloadLocked(payload)
            _approvedItems.value = manifest.items
            _lastApprovedSyncAt.value = manifest.updatedAt.takeIf { it.isNotBlank() }

            // Atualiza status local para itens que já constam como aprovados no manifesto.
            val approvedIds = manifest.items.mapTo(mutableSetOf()) { it.submissionId }
            if (approvedIds.isNotEmpty()) {
                var historyChanged = false
                val updatedHistory = _submissions.value.map { rec ->
                    if (rec.id in approvedIds && rec.status != SubmissionRecord.STATUS_APPROVED) {
                        historyChanged = true
                        rec.copy(
                            status = SubmissionRecord.STATUS_APPROVED,
                            updatedAt = manifest.updatedAt.ifBlank { rec.updatedAt }
                        )
                    } else {
                        rec
                    }
                }
                if (historyChanged) {
                    writeSubmissionsLocked(updatedHistory)
                    _submissions.value = updatedHistory
                }
            }
            onApprovedUpdated(manifest.items)
        }
    }

    fun approvedFor(scientificName: String, slot: CatalogImageSlot): ApprovedContributionEntry? =
        findApproved(_approvedItems.value, scientificName, slot)

    fun approvedForSpecies(scientificName: String): List<ApprovedContributionEntry> {
        val key = ContributionValidator.speciesKey(scientificName)
        return _approvedItems.value.filter {
            ContributionValidator.speciesKey(it.speciesScientificName) == key
        }
    }

    fun approvedOverlayMap(): Map<String, ApprovedContributionEntry> =
        toOverlayMap(_approvedItems.value)

    fun effectiveImagePath(species: SpeciesEntity, slot: CatalogImageSlot): String? =
        effectiveImagePath(species, slot, _approvedItems.value)

    fun effectiveImageTitle(species: SpeciesEntity, slot: CatalogImageSlot): String? =
        effectiveImageTitle(species, slot, _approvedItems.value)

    fun clearLocalState() {
        synchronized(lock) {
            runCatching { historyFile.delete() }
            runCatching { approvedFile.delete() }
            _submissions.value = emptyList()
            _approvedItems.value = emptyList()
            _lastApprovedSyncAt.value = null
            onApprovedUpdated(emptyList())
        }
    }

    private fun readSubmissionsLocked(): List<SubmissionRecord> {
        if (!historyFile.isFile) return emptyList()
        return runCatching {
            val json = fileStore.readText(
                historyFile,
                StorageLayout.AAD_CONTRIBUTIONS_HISTORY,
                allowLegacyPlaintext = false
            ) ?: return emptyList()
            if (json.isBlank()) return emptyList()
            gson.fromJson<List<SubmissionRecord>>(json, submissionsListType).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun writeSubmissionsLocked(records: List<SubmissionRecord>) {
        fileStore.writeText(
            historyFile,
            gson.toJson(records),
            StorageLayout.AAD_CONTRIBUTIONS_HISTORY
        )
    }

    private fun readApprovedPayloadLocked(): ApprovedCachePayload {
        if (!approvedFile.isFile) return ApprovedCachePayload()
        return runCatching {
            val json = fileStore.readText(
                approvedFile,
                StorageLayout.AAD_APPROVED_CONTRIBUTIONS,
                allowLegacyPlaintext = false
            ) ?: return ApprovedCachePayload()
            if (json.isBlank()) return ApprovedCachePayload()
            gson.fromJson(json, ApprovedCachePayload::class.java) ?: ApprovedCachePayload()
        }.getOrDefault(ApprovedCachePayload())
    }

    private fun writeApprovedPayloadLocked(payload: ApprovedCachePayload) {
        fileStore.writeText(
            approvedFile,
            gson.toJson(payload),
            StorageLayout.AAD_APPROVED_CONTRIBUTIONS
        )
    }

    companion object {
        private const val MAX_HISTORY_RECORDS = 200

        fun toOverlayMap(
            approvedItems: List<ApprovedContributionEntry>
        ): Map<String, ApprovedContributionEntry> {
            val map = LinkedHashMap<String, ApprovedContributionEntry>(approvedItems.size)
            for (item in approvedItems) {
                map[ContributionValidator.overlayKey(item.speciesScientificName, item.imageSlot)] = item
            }
            return map
        }

        fun findApproved(
            approvedItems: List<ApprovedContributionEntry>,
            scientificName: String,
            slot: CatalogImageSlot
        ): ApprovedContributionEntry? {
            if (approvedItems.isEmpty()) return null
            val targetSpecies = ContributionValidator.speciesKey(scientificName)
            val targetSlot = slot.key.lowercase(Locale.ROOT)
            return approvedItems.lastOrNull { item ->
                ContributionValidator.speciesKey(item.speciesScientificName) == targetSpecies &&
                    item.imageSlot.trim().lowercase(Locale.ROOT) == targetSlot
            }
        }

        fun effectiveImagePath(
            species: SpeciesEntity,
            slot: CatalogImageSlot,
            approvedItems: List<ApprovedContributionEntry>
        ): String? {
            val approved = findApproved(approvedItems, species.scientificName, slot)
            if (approved != null && approved.imageUrl.isNotBlank()) {
                return approved.imageUrl
            }
            return ContributionValidator.slotPathFor(species, slot)
        }

        fun effectiveImageTitle(
            species: SpeciesEntity,
            slot: CatalogImageSlot,
            approvedItems: List<ApprovedContributionEntry>
        ): String? {
            val approved = findApproved(approvedItems, species.scientificName, slot)
            if (approved != null) {
                return approved.imageTitle.ifBlank {
                    buildString {
                        append(approved.authorName)
                        if (approved.licenseName.isNotBlank()) {
                            append(" (${approved.licenseName})")
                        }
                    }
                }
            }
            return ContributionValidator.slotTitleFor(species, slot)
        }
    }
}
