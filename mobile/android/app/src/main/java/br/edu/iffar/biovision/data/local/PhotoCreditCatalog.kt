package br.edu.iffar.biovision.data.local

import android.content.Context
import br.edu.iffar.biovision.data.local.contributions.ApprovedContributionEntry
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.Reader
import java.io.StringReader

data class PhotoCreditAudit(
    val auditStatus: String = "",
    val sourceApi: String = "",
    val collectedAt: String = "",
    val fileSha256: String = "",
    val slotKey: String = "",
    val species: String = "",
    val resolvedScientificName: String = "",
    val sourceRecordId: String = ""
)

data class PhotoCreditEntry(
    val url: String,
    val credit: String = "",
    val source: String = "",
    val authorCandidate: String = "",
    val license: String = "",
    val licenseUrl: String = "",
    val changes: String = "",
    val status: String = STATUS_PENDING,
    val identityConfirmed: Boolean = false,
    val audit: PhotoCreditAudit? = null
) {
    val isVerified: Boolean
        get() = status == STATUS_VERIFIED && identityConfirmed

    val hasVerifiedCc0Audit: Boolean
        get() = isVerified && audit?.auditStatus == AUDIT_STATUS_VERIFIED_CC0

    companion object {
        const val STATUS_PENDING = "pendente"
        const val STATUS_SOURCE_LOCATED = "fonte_localizada"
        const val STATUS_VERIFIED = "direitos_verificados"
        const val AUDIT_STATUS_VERIFIED_CC0 = "verified_cc0"
        const val AUDIT_STATUS_APPROVED_COMMUNITY = "approved_community"
    }
}

/**
 * Loads and merges photo credit inventories bundled under assets/legal/.
 * Supports both legacy runtime entries (`legal/photo_credits.json`) and
 * enriched CC0 pipeline entries (`legal/photo_credits_cc0.json` / `credits_inventory.json`)
 * with optional `audit` metadata, without ever overwriting or promoting legacy URLs.
 */
object PhotoCreditCatalog {
    const val RUNTIME_ASSET_PATH = "legal/photo_credits.json"
    const val CC0_ASSET_PATH = "legal/photo_credits_cc0.json"
    private const val CC0_URL_SEGMENT = "/cc0/"

    @Volatile
    private var cachedEntries: Map<String, PhotoCreditEntry>? = null

    @Volatile
    private var approvedContributionEntries: Map<String, PhotoCreditEntry> = emptyMap()

    /**
     * Registra em memória os créditos verificados das contribuições comunitárias aprovadas
     * (carregadas do manifesto aprovado). Nunca sobrescreve nem promove URLs legadas do catálogo base.
     */
    fun setApprovedContributions(items: List<ApprovedContributionEntry>) {
        val next = LinkedHashMap<String, PhotoCreditEntry>(items.size)
        for (item in items) {
            val url = item.imageUrl.trim()
            if (url.isEmpty()) continue
            val licenseLabel = item.licenseName.ifBlank { item.licenseId }
            val creditSummary = buildString {
                if (item.imageTitle.isNotBlank()) {
                    append(item.imageTitle.trim())
                    append(" — ")
                }
                append(item.authorName.trim())
                if (licenseLabel.isNotBlank()) {
                    append(" (")
                    append(licenseLabel)
                    append(")")
                }
            }
            next[url] = PhotoCreditEntry(
                url = url,
                credit = creditSummary,
                source = item.authorSource.trim(),
                authorCandidate = item.authorName.trim(),
                license = licenseLabel,
                licenseUrl = item.licenseUrl.trim(),
                changes = item.changes.trim(),
                status = PhotoCreditEntry.STATUS_VERIFIED,
                identityConfirmed = true,
                audit = PhotoCreditAudit(
                    auditStatus = PhotoCreditEntry.AUDIT_STATUS_APPROVED_COMMUNITY,
                    sourceApi = "biovision-contributions",
                    collectedAt = item.approvedAt.trim(),
                    fileSha256 = item.fileSha256.trim(),
                    slotKey = item.imageSlot.trim(),
                    species = item.speciesScientificName.trim(),
                    resolvedScientificName = item.speciesScientificName.trim(),
                    sourceRecordId = item.submissionId.trim()
                )
            )
        }
        synchronized(this) {
            approvedContributionEntries = next
        }
    }

    fun clearApprovedContributions() {
        synchronized(this) {
            approvedContributionEntries = emptyMap()
        }
    }

    fun parseJson(json: String): Map<String, PhotoCreditEntry> =
        parseReader(StringReader(json))

    fun parseReader(reader: Reader): Map<String, PhotoCreditEntry> {
        val root = JsonParser.parseReader(reader).asJsonObject
        val result = LinkedHashMap<String, PhotoCreditEntry>(root.size())
        for ((url, element) in root.entrySet()) {
            if (!element.isJsonObject) continue
            result[url] = parseEntry(url, element.asJsonObject)
        }
        return result
    }

    /**
     * Merges verified `/cc0/` entries into [baseRuntime] without overwriting or promoting
     * any legacy URL already present in [baseRuntime].
     */
    fun mergeSafely(
        baseRuntime: Map<String, PhotoCreditEntry>,
        cc0Inventory: Map<String, PhotoCreditEntry>
    ): Map<String, PhotoCreditEntry> {
        val merged = LinkedHashMap<String, PhotoCreditEntry>(baseRuntime.size + cc0Inventory.size)
        merged.putAll(baseRuntime)
        for ((url, entry) in cc0Inventory) {
            if (url in merged) continue
            if (!isCc0Url(url)) continue
            merged[url] = entry
        }
        return merged
    }

    fun loadFromAssets(context: Context): Map<String, PhotoCreditEntry> {
        cachedEntries?.let { return it }
        return synchronized(this) {
            cachedEntries?.let { return@synchronized it }
            val assets = context.applicationContext.assets
            val base = assets.open(RUNTIME_ASSET_PATH).bufferedReader(Charsets.UTF_8).use {
                parseReader(it)
            }
            val cc0 = runCatching {
                assets.open(CC0_ASSET_PATH).bufferedReader(Charsets.UTF_8).use {
                    parseReader(it)
                }
            }.getOrDefault(emptyMap())
            mergeSafely(base, cc0).also { cachedEntries = it }
        }
    }

    fun lookup(context: Context, url: String): PhotoCreditEntry? =
        find(loadFromAssets(context), url)

    /**
     * Resolves [url] directly or via RFC 3986 path percent-encoding fallback so legacy
     * SQLite paths containing accents or parentheses match encoded inventory keys.
     * Checks [entries] first so bundled legacy URLs are never overwritten or promoted,
     * falling back to verified community-approved contributions when absent from [entries].
     */
    fun find(entries: Map<String, PhotoCreditEntry>, url: String): PhotoCreditEntry? {
        entries[url]?.let { return it }
        val encoded = percentEncodeUrlPath(url)
        if (encoded != null) {
            entries[encoded]?.let { return it }
        }
        val approved = approvedContributionEntries
        if (approved.isNotEmpty()) {
            approved[url]?.let { return it }
            if (encoded != null) {
                approved[encoded]?.let { return it }
            }
        }
        return null
    }

    internal fun percentEncodeUrlPath(url: String): String? {
        val schemeIdx = url.indexOf("://")
        if (schemeIdx < 0) return null
        val pathStart = url.indexOf('/', schemeIdx + 3)
        if (pathStart < 0) return null
        val prefix = url.substring(0, pathStart)
        val rawPath = url.substring(pathStart)
        val encodedPath = buildString(rawPath.length) {
            for (byte in rawPath.toByteArray(Charsets.UTF_8)) {
                val unsigned = byte.toInt() and 0xFF
                val ch = unsigned.toChar()
                if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
                    ch == '/' || ch == '-' || ch == '.' || ch == '_' || ch == '~' || ch == '%'
                ) {
                    append(ch)
                } else {
                    append('%')
                    append("0123456789ABCDEF"[unsigned ushr 4])
                    append("0123456789ABCDEF"[unsigned and 0x0F])
                }
            }
        }
        return prefix + encodedPath
    }

    fun clearCache() {
        synchronized(this) {
            cachedEntries = null
        }
    }

    internal fun isCc0Url(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) && url.contains(CC0_URL_SEGMENT)

    private fun parseEntry(url: String, obj: JsonObject): PhotoCreditEntry {
        val auditObj = obj.get("audit")?.takeIf { it.isJsonObject }?.asJsonObject
        return PhotoCreditEntry(
            url = url,
            credit = obj.optString("credit"),
            source = obj.optString("source"),
            authorCandidate = obj.optString("authorCandidate"),
            license = obj.optString("license"),
            licenseUrl = obj.optString("licenseUrl"),
            changes = obj.optString("changes"),
            status = obj.optString("status").ifBlank { PhotoCreditEntry.STATUS_PENDING },
            identityConfirmed = obj.optBoolean("identityConfirmed"),
            audit = auditObj?.let(::parseAudit)
        )
    }

    private fun parseAudit(obj: JsonObject): PhotoCreditAudit = PhotoCreditAudit(
        auditStatus = obj.optString("auditStatus"),
        sourceApi = obj.optString("sourceApi"),
        collectedAt = obj.optString("collectedAt"),
        fileSha256 = obj.optString("fileSha256"),
        slotKey = obj.optString("slotKey"),
        species = obj.optString("species"),
        resolvedScientificName = obj.optString("resolvedScientificName"),
        sourceRecordId = obj.optString("sourceRecordId")
    )

    private fun JsonObject.optString(key: String): String {
        val el: JsonElement = get(key) ?: return ""
        return if (el.isJsonPrimitive) el.asString else ""
    }

    private fun JsonObject.optBoolean(key: String): Boolean {
        val el: JsonElement = get(key) ?: return false
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) el.asBoolean else false
    }
}
