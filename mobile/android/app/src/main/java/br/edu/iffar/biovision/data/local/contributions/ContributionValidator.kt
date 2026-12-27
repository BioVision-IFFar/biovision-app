package br.edu.iffar.biovision.data.local.contributions

import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import java.text.Normalizer
import java.util.Locale

enum class DetectedImageFormat(
    val mimeType: String,
    val extension: String
) {
    JPEG("image/jpeg", "jpg"),
    PNG("image/png", "png"),
    WEBP("image/webp", "webp")
}

object ContributionValidator {
    const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
    const val MIN_IMAGE_DIMENSION_PX = 300
    const val MIN_AUTHOR_NAME_LENGTH = 2
    const val MAX_AUTHOR_NAME_LENGTH = 120
    const val MAX_SOURCE_LENGTH = 300
    const val MAX_TITLE_LENGTH = 200
    const val MIN_REPORT_DESCRIPTION_LENGTH = 10
    const val MAX_REPORT_DESCRIPTION_LENGTH = 2000
    const val MAX_SUGGESTED_CORRECTION_LENGTH = 1000

    private val diacriticsRegex = Regex("\\p{M}+")
    private val whitespaceRegex = Regex("\\s+")

    fun normalizeSearchKey(text: String): String =
        Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
            .replace(diacriticsRegex, "")
            .lowercase(Locale.ROOT)
            .replace(whitespaceRegex, " ")

    fun speciesKey(scientificName: String): String =
        normalizeSearchKey(scientificName.replace('_', ' '))

    fun overlayKey(scientificName: String, slotKey: String): String =
        "${speciesKey(scientificName)}|${slotKey.trim().lowercase(Locale.ROOT)}"

    fun hasEffectiveMainPhoto(
        species: SpeciesEntity,
        approvedOverlay: Map<String, ApprovedContributionEntry> = emptyMap()
    ): Boolean {
        if (SpeciesMedia.imageUrl(species.imagem) != null) return true
        val key = speciesKey(species.scientificName)
        val mainSlotKey = overlayKey(species.scientificName, CatalogImageSlot.MAIN_PHOTO.key)
        val overlayMatch = approvedOverlay[mainSlotKey]
            ?: approvedOverlay[key]?.takeIf {
                it.imageSlot.equals(CatalogImageSlot.MAIN_PHOTO.key, ignoreCase = true)
            }
            ?: approvedOverlay.values.firstOrNull {
                speciesKey(it.speciesScientificName) == key &&
                    it.imageSlot.equals(CatalogImageSlot.MAIN_PHOTO.key, ignoreCase = true)
            }
        return overlayMatch != null && SpeciesMedia.imageUrl(overlayMatch.imageUrl) != null
    }

    /**
     * Busca acento-insensível sobre TODO o catálogo de espécies (incluindo espécies sem foto),
     * por nome científico (`especie`) e nomes populares (`nomes`).
     */
    fun searchCatalog(
        species: List<SpeciesEntity>,
        query: String,
        onlyWithoutPhoto: Boolean = false,
        approvedOverlay: Map<String, ApprovedContributionEntry> = emptyMap()
    ): List<SpeciesEntity> {
        val search = normalizeSearchKey(query)
        val speciesSearch = speciesKey(query)

        val filtered = species.filter { item ->
            if (onlyWithoutPhoto && hasEffectiveMainPhoto(item, approvedOverlay)) {
                return@filter false
            }
            if (search.isEmpty()) return@filter true
            val sciKey = speciesKey(item.scientificName)
            val commonKey = normalizeSearchKey(item.nomes)
            sciKey.contains(speciesSearch) || commonKey.contains(search)
        }

        if (search.isEmpty()) {
            return filtered.sortedBy { speciesKey(it.scientificName) }
        }

        return filtered.sortedWith(
            compareBy<SpeciesEntity> { item ->
                val sciKey = speciesKey(item.scientificName)
                val commonKey = normalizeSearchKey(item.nomes)
                when {
                    sciKey == speciesSearch || commonKey == search -> 0
                    sciKey.startsWith(speciesSearch) || commonKey.startsWith(search) -> 1
                    commonKey.split(',').any { it.trim().startsWith(search) } -> 2
                    else -> 3
                }
            }.thenBy { speciesKey(it.scientificName) }
        )
    }

    /**
     * Retorna todas as imagens reais associadas a [species], combinando o catálogo SQLite
     * com eventuais contribuições aprovadas (que prevalecem no respectivo slot).
     */
    fun existingImagesFor(
        species: SpeciesEntity,
        approvedItems: List<ApprovedContributionEntry> = emptyList()
    ): List<CatalogImageCandidate> {
        val targetSpeciesKey = speciesKey(species.scientificName)
        val approvedBySlot = approvedItems
            .filter { speciesKey(it.speciesScientificName) == targetSpeciesKey }
            .associateBy { it.imageSlot.trim().lowercase(Locale.ROOT) }

        val candidates = mutableListOf<CatalogImageCandidate>()
        for (slot in CatalogImageSlot.values()) {
            val approved = approvedBySlot[slot.key]
            val approvedUrl = approved?.imageUrl?.let(SpeciesMedia::imageUrl)
            if (approved != null && approvedUrl != null) {
                val caption = approved.imageTitle.ifBlank {
                    buildString {
                        append(approved.authorName)
                        if (approved.licenseName.isNotBlank()) {
                            append(" (${approved.licenseName})")
                        }
                    }
                }
                candidates += CatalogImageCandidate(
                    slot = slot,
                    label = slot.label,
                    url = approvedUrl,
                    caption = caption,
                    isCommunityApproved = true
                )
                continue
            }

            val rawPath = slotPathFor(species, slot)
            val resolvedUrl = SpeciesMedia.imageUrl(rawPath) ?: continue
            candidates += CatalogImageCandidate(
                slot = slot,
                label = slot.label,
                url = resolvedUrl,
                caption = slotTitleFor(species, slot).orEmpty(),
                isCommunityApproved = false
            )
        }
        return candidates
    }

    fun slotPathFor(species: SpeciesEntity, slot: CatalogImageSlot): String? = when (slot) {
        CatalogImageSlot.MAIN_PHOTO -> species.imagem
        CatalogImageSlot.MORPHOLOGY -> species.morphologyImage
        CatalogImageSlot.HABITAT -> species.habitatImage
        CatalogImageSlot.CONSERVATION -> species.conservationImage
        CatalogImageSlot.KINGDOM -> species.kingdomImage
        CatalogImageSlot.PHYLUM -> species.phylumImage
        CatalogImageSlot.CLASS -> species.classImage
        CatalogImageSlot.ORDER -> species.orderImage
    }

    fun slotTitleFor(species: SpeciesEntity, slot: CatalogImageSlot): String? = when (slot) {
        CatalogImageSlot.MAIN_PHOTO -> species.imageTitle
        CatalogImageSlot.MORPHOLOGY -> species.morphologyImageTitle
        CatalogImageSlot.HABITAT -> species.habitatImageTitle
        else -> null
    }

    /**
     * Identifica o formato real da imagem pelos magic bytes (nunca confia apenas na extensão).
     */
    fun detectImageFormat(bytes: ByteArray): DetectedImageFormat? {
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return DetectedImageFormat.JPEG
        }
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return DetectedImageFormat.PNG
        }
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return DetectedImageFormat.WEBP
        }
        return null
    }

    fun validateImage(bytes: ByteArray, width: Int, height: Int): List<String> {
        val errors = mutableListOf<String>()
        if (bytes.isEmpty()) {
            errors += "Selecione uma imagem válida."
            return errors
        }
        if (bytes.size > MAX_IMAGE_BYTES) {
            errors += "A imagem ultrapassa o limite máximo de 10 MB."
        }
        if (detectImageFormat(bytes) == null) {
            errors += "Formato de imagem inválido. Envie um arquivo JPEG, PNG ou WebP."
        }
        if (width < MIN_IMAGE_DIMENSION_PX || height < MIN_IMAGE_DIMENSION_PX) {
            errors += "A imagem deve ter resolução mínima de ${MIN_IMAGE_DIMENSION_PX}×${MIN_IMAGE_DIMENSION_PX} pixels."
        }
        return errors
    }

    fun validateContribution(
        draft: ContributionDraft,
        image: PreparedContributionImage?
    ): List<String> {
        val errors = mutableListOf<String>()
        if (draft.speciesScientificName.trim().isEmpty()) {
            errors += "Selecione a espécie correspondente no catálogo."
        }
        if (!draft.imageSlot.uploadable) {
            errors += "Selecione um tipo de foto válido (Foto principal, Morfologia, Habitat ou Conservação)."
        }
        if (image == null) {
            errors += "Escolha uma foto para enviar."
        } else {
            errors += validateImage(image.bytes, image.width, image.height)
        }
        val author = draft.authorName.trim()
        if (author.length < MIN_AUTHOR_NAME_LENGTH) {
            errors += "Informe o nome ou pseudônimo do(a) autor(a) (mínimo de $MIN_AUTHOR_NAME_LENGTH caracteres)."
        } else if (author.length > MAX_AUTHOR_NAME_LENGTH) {
            errors += "O nome do(a) autor(a) deve ter no máximo $MAX_AUTHOR_NAME_LENGTH caracteres."
        }
        val source = draft.authorSource.trim()
        if (source.length > MAX_SOURCE_LENGTH) {
            errors += "A fonte ou perfil deve ter no máximo $MAX_SOURCE_LENGTH caracteres."
        } else if (source.startsWith("http://", ignoreCase = true)) {
            errors += "Quando informar um link de fonte, utilize endereço seguro https://."
        }
        if (draft.imageTitle.trim().length > MAX_TITLE_LENGTH) {
            errors += "O título ou descrição da imagem deve ter no máximo $MAX_TITLE_LENGTH caracteres."
        }
        if (draft.license == null) {
            errors += "Selecione explicitamente a licença ou permissão de uso da imagem."
        }
        if (!draft.authorDeclarationAccepted) {
            errors += "Confirme a declaração explícita de autoria ou autorização antes de enviar."
        }
        return errors
    }

    fun validateReport(draft: ImageReportDraft): List<String> {
        val errors = mutableListOf<String>()
        if (draft.speciesScientificName.trim().isEmpty()) {
            errors += "Selecione a espécie relacionada ao relato."
        }
        val url = draft.imageUrl.trim()
        if (url.isEmpty() || !url.startsWith("https://", ignoreCase = true)) {
            errors += "Selecione uma imagem válida da espécie para reportar."
        }
        if (draft.reason == null) {
            errors += "Selecione o motivo do relato."
        }
        val description = draft.description.trim()
        if (description.length < MIN_REPORT_DESCRIPTION_LENGTH) {
            errors += "Descreva o problema com pelo menos $MIN_REPORT_DESCRIPTION_LENGTH caracteres."
        } else if (description.length > MAX_REPORT_DESCRIPTION_LENGTH) {
            errors += "A descrição deve ter no máximo $MAX_REPORT_DESCRIPTION_LENGTH caracteres."
        }
        if (draft.suggestedCorrection.trim().length > MAX_SUGGESTED_CORRECTION_LENGTH) {
            errors += "A correção sugerida deve ter no máximo $MAX_SUGGESTED_CORRECTION_LENGTH caracteres."
        }
        return errors
    }
}
