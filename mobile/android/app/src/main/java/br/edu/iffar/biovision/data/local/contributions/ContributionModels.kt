package br.edu.iffar.biovision.data.local.contributions

/**
 * Slots de imagem do catálogo BioVision correspondentes às colunas da tabela `especie`.
 */
enum class CatalogImageSlot(
    val key: String,
    val label: String,
    val uploadable: Boolean
) {
    MAIN_PHOTO("imagem", "Foto principal", true),
    MORPHOLOGY("im_morfologia", "Morfologia", true),
    HABITAT("im_habitat", "Habitat", true),
    CONSERVATION("im_conservacao", "Conservação", true),
    KINGDOM("im_reino", "Reino (referência)", false),
    PHYLUM("im_filo", "Filo (referência)", false),
    CLASS("im_classe", "Classe (referência)", false),
    ORDER("im_ordem", "Ordem (referência)", false);

    companion object {
        fun fromKey(key: String?): CatalogImageSlot? {
            val normalized = key?.trim()?.lowercase() ?: return null
            return values().firstOrNull { it.key == normalized }
        }

        fun uploadableSlots(): List<CatalogImageSlot> = values().filter { it.uploadable }
    }
}

/**
 * Opções explícitas de licença/permissão para envio de fotos.
 * Nenhuma opção deve ser pré-selecionada no formulário.
 */
enum class ContributionLicenseOption(
    val id: String,
    val label: String,
    val description: String,
    val url: String
) {
    CC_BY_4_0(
        id = "CC-BY-4.0",
        label = "CC BY 4.0 (Atribuição)",
        description = "Permite uso e compartilhamento mediante crédito obrigatório ao autor.",
        url = "https://creativecommons.org/licenses/by/4.0/deed.pt-br"
    ),
    CC_BY_SA_4_0(
        id = "CC-BY-SA-4.0",
        label = "CC BY-SA 4.0 (Atribuição-CompartilhaIgual)",
        description = "Permite uso com crédito ao autor, mantendo a mesma licença em obras derivadas.",
        url = "https://creativecommons.org/licenses/by-sa/4.0/deed.pt-br"
    ),
    CC0_1_0(
        id = "CC0-1.0",
        label = "CC0 1.0 (Domínio Público)",
        description = "Dedicação ao domínio público mundial, renunciando a direitos patrimoniais.",
        url = "https://creativecommons.org/publicdomain/zero/1.0/deed.pt-br"
    ),
    BIOVISION_PERMISSION(
        id = "BIOVISION-PERMISSION",
        label = "Permissão de uso no BioVision",
        description = "Autoriza a exibição educacional e não comercial no BioVision mantendo seus direitos autorais.",
        url = ""
    );

    companion object {
        fun fromId(id: String?): ContributionLicenseOption? {
            val normalized = id?.trim() ?: return null
            return values().firstOrNull { it.id.equals(normalized, ignoreCase = true) }
        }
    }
}

/**
 * Motivos estruturados para relato de problemas em imagens do catálogo.
 */
enum class ImageReportReason(
    val id: String,
    val label: String,
    val description: String
) {
    MISSING_OR_WRONG_CREDIT(
        id = "missing_or_wrong_credit",
        label = "Crédito incorreto ou ausente",
        description = "Falta indicação de autoria, fonte ou licença correta."
    ),
    WRONG_SPECIES(
        id = "wrong_species",
        label = "Espécie identificada incorretamente",
        description = "A foto exibida pertence a outro animal ou espécie."
    ),
    COPYRIGHT_OR_TAKEDOWN(
        id = "copyright_or_takedown",
        label = "Direitos autorais / pedido de remoção",
        description = "Uso sem autorização ou pedido de retirada pelo titular."
    ),
    QUALITY_OR_INAPPROPRIATE(
        id = "quality_or_inappropriate",
        label = "Qualidade ou conteúdo inadequado",
        description = "Imagem corrompida, ilegível ou imprópria para o catálogo."
    ),
    OTHER(
        id = "other",
        label = "Outro motivo",
        description = "Outra observação ou correção relacionada à imagem."
    );

    companion object {
        fun fromId(id: String?): ImageReportReason? {
            val normalized = id?.trim() ?: return null
            return values().firstOrNull { it.id.equals(normalized, ignoreCase = true) }
        }
    }
}

data class CatalogImageCandidate(
    val slot: CatalogImageSlot,
    val label: String,
    val url: String,
    val caption: String = "",
    val isCommunityApproved: Boolean = false
)

data class ContributionDraft(
    val speciesScientificName: String = "",
    val speciesCommonNames: String = "",
    val imageSlot: CatalogImageSlot = CatalogImageSlot.MAIN_PHOTO,
    val authorName: String = "",
    val authorSource: String = "",
    val imageTitle: String = "",
    val license: ContributionLicenseOption? = null,
    val authorDeclarationAccepted: Boolean = false,
    val declarationText: String = DEFAULT_DECLARATION_TEXT,
    val appVersion: String = ""
) {
    companion object {
        const val DEFAULT_DECLARATION_TEXT =
            "Declaro ser autor(a) desta imagem ou possuir autorização expressa do titular para " +
                "disponibilizá-la exclusivamente sob a licença/permissão selecionada acima, " +
                "ciente de que a imagem passará por revisão manual antes de qualquer publicação."
    }
}

data class PreparedContributionImage(
    val bytes: ByteArray,
    val mimeType: String,
    val fileExtension: String,
    val width: Int,
    val height: Int,
    val sha256: String,
    val originalBytes: Int = bytes.size,
    val exifStripped: Boolean = true
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PreparedContributionImage) return false
        return bytes.contentEquals(other.bytes) &&
            mimeType == other.mimeType &&
            fileExtension == other.fileExtension &&
            width == other.width &&
            height == other.height &&
            sha256 == other.sha256 &&
            originalBytes == other.originalBytes &&
            exifStripped == other.exifStripped
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + fileExtension.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + sha256.hashCode()
        result = 31 * result + originalBytes
        result = 31 * result + exifStripped.hashCode()
        return result
    }
}

data class ImageReportDraft(
    val speciesScientificName: String = "",
    val speciesCommonNames: String = "",
    val imageSlot: CatalogImageSlot = CatalogImageSlot.MAIN_PHOTO,
    val imageUrl: String = "",
    val currentCredit: String = "",
    val reason: ImageReportReason? = null,
    val description: String = "",
    val suggestedCorrection: String = "",
    val appVersion: String = ""
)

data class SubmissionRecord(
    val id: String,
    val kind: String,
    val speciesScientificName: String,
    val speciesCommonNames: String = "",
    val imageSlot: String,
    val status: String = STATUS_PENDING_REVIEW,
    val summary: String = "",
    val licenseId: String = "",
    val reasonId: String = "",
    val imageSha256: String = "",
    val submittedAt: String = "",
    val updatedAt: String = "",
    val reviewNote: String = ""
) {
    companion object {
        const val KIND_CONTRIBUTION = "contribution"
        const val KIND_REPORT = "report"

        const val STATUS_PENDING_REVIEW = "pending_review"
        const val STATUS_APPROVED = "approved"
        const val STATUS_REJECTED = "rejected"
        const val STATUS_RESOLVED = "resolved"

        fun localizedStatus(status: String): String = when (status.lowercase()) {
            STATUS_PENDING_REVIEW -> "Pendente de revisão"
            STATUS_APPROVED -> "Aprovada"
            STATUS_REJECTED -> "Recusada"
            STATUS_RESOLVED -> "Resolvido"
            else -> status.ifBlank { "Em análise" }
        }
    }
}

data class ApprovedContributionEntry(
    val submissionId: String,
    val speciesScientificName: String,
    val imageSlot: String,
    val imageUrl: String,
    val authorName: String,
    val authorSource: String = "",
    val imageTitle: String = "",
    val licenseId: String,
    val licenseName: String,
    val licenseUrl: String = "",
    val approvedAt: String = "",
    val fileSha256: String = "",
    val changes: String = ""
)

data class ApprovedContributionsManifest(
    val schemaVersion: Int = 1,
    val updatedAt: String = "",
    val items: List<ApprovedContributionEntry> = emptyList()
)

data class ContributionSubmissionResponse(
    val submissionId: String,
    val status: String,
    val receivedAt: String,
    val imageSha256: String = "",
    val message: String = ""
)

data class ReportSubmissionResponse(
    val reportId: String,
    val status: String,
    val receivedAt: String,
    val message: String = ""
)

data class SubmissionStatusResponse(
    val id: String,
    val kind: String,
    val status: String,
    val updatedAt: String = "",
    val reviewNote: String = ""
)

sealed class ContributionApiResult<out T> {
    data class Success<T>(val data: T) : ContributionApiResult<T>()
    data class Unconfigured(val message: String) : ContributionApiResult<Nothing>()
    data class Offline(val message: String) : ContributionApiResult<Nothing>()
    data class RateLimited(val retryAfterSeconds: Int? = null, val message: String) : ContributionApiResult<Nothing>()
    data class ValidationError(val httpCode: Int, val message: String) : ContributionApiResult<Nothing>()
    data class ServerError(val httpCode: Int, val message: String) : ContributionApiResult<Nothing>()
}
