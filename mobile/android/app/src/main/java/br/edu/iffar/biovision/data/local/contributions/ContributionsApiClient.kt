package br.edu.iffar.biovision.data.local.contributions

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException

/**
 * Cliente HTTP nativo (java.net.HttpURLConnection) para a API v1 de contribuições e relatos do BioVision.
 *
 * Em produção exige URL configurada em HTTPS (`https://`). Quando `baseUrl` está vazia ou inválida,
 * retorna explicitamente [ContributionApiResult.Unconfigured] e nunca simula sucesso.
 */
class ContributionsApiClient(
    rawBaseUrl: String,
    private val allowInsecureLocalhostForTests: Boolean = false,
    private val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS
) {
    val baseUrl: String = rawBaseUrl.trim().trimEnd('/')

    val isConfigured: Boolean
        get() = baseUrl.isNotEmpty() && isAllowedEndpointUrl(baseUrl)

    fun submitContribution(
        draft: ContributionDraft,
        image: PreparedContributionImage
    ): ContributionApiResult<ContributionSubmissionResponse> {
        if (!isConfigured) {
            return unconfiguredResult()
        }
        val license = draft.license
            ?: return ContributionApiResult.ValidationError(
                400,
                "Selecione explicitamente a licença ou permissão antes de enviar."
            )

        val metadataJson = JsonObject().apply {
            addProperty("speciesScientificName", draft.speciesScientificName.trim())
            addProperty("speciesCommonNames", draft.speciesCommonNames.trim())
            addProperty("imageSlot", draft.imageSlot.key)
            addProperty("authorName", draft.authorName.trim())
            addProperty("authorSource", draft.authorSource.trim())
            addProperty("imageTitle", draft.imageTitle.trim())
            addProperty("licenseId", license.id)
            addProperty("licenseName", license.label)
            addProperty("licenseUrl", license.url)
            addProperty("authorDeclarationAccepted", draft.authorDeclarationAccepted)
            addProperty("declarationText", draft.declarationText.trim())
            addProperty("appVersion", draft.appVersion.trim())
        }.toString()

        val boundary = "BioVisionBoundary-${UUID.randomUUID().toString().replace("-", "")}"
        val bodyBytes = buildMultipartBody(
            boundary = boundary,
            metadataJson = metadataJson,
            image = image
        )

        return executeRequest(
            method = "POST",
            urlString = "$baseUrl/v1/contributions",
            contentType = "multipart/form-data; boundary=$boundary",
            body = bodyBytes
        ) { statusCode, responseBody ->
            if (statusCode !in 200..299) {
                return@executeRequest mapHttpError(statusCode, responseBody, null)
            }
            val root = parseJsonObject(responseBody)
                ?: return@executeRequest ContributionApiResult.ServerError(
                    statusCode,
                    "Resposta inválida do servidor ao registrar a contribuição."
                )
            val submissionId = root.optString("submissionId")
            if (submissionId.isBlank()) {
                return@executeRequest ContributionApiResult.ServerError(
                    statusCode,
                    "O servidor não retornou o identificador da contribuição."
                )
            }
            ContributionApiResult.Success(
                ContributionSubmissionResponse(
                    submissionId = submissionId,
                    status = root.optString("status").ifBlank { SubmissionRecord.STATUS_PENDING_REVIEW },
                    receivedAt = root.optString("receivedAt"),
                    imageSha256 = root.optString("imageSha256").ifBlank { image.sha256 },
                    message = root.optString("message")
                )
            )
        }
    }

    fun submitReport(draft: ImageReportDraft): ContributionApiResult<ReportSubmissionResponse> {
        if (!isConfigured) {
            return unconfiguredResult()
        }
        val reason = draft.reason
            ?: return ContributionApiResult.ValidationError(400, "Selecione o motivo do relato.")

        val payloadJson = JsonObject().apply {
            addProperty("speciesScientificName", draft.speciesScientificName.trim())
            addProperty("speciesCommonNames", draft.speciesCommonNames.trim())
            addProperty("imageSlot", draft.imageSlot.key)
            addProperty("imageUrl", draft.imageUrl.trim())
            addProperty("currentCredit", draft.currentCredit.trim())
            addProperty("reason", reason.id)
            addProperty("reasonLabel", reason.label)
            addProperty("description", draft.description.trim())
            addProperty("suggestedCorrection", draft.suggestedCorrection.trim())
            addProperty("appVersion", draft.appVersion.trim())
        }.toString().toByteArray(Charsets.UTF_8)

        return executeRequest(
            method = "POST",
            urlString = "$baseUrl/v1/reports",
            contentType = "application/json; charset=utf-8",
            body = payloadJson
        ) { statusCode, responseBody ->
            if (statusCode !in 200..299) {
                return@executeRequest mapHttpError(statusCode, responseBody, null)
            }
            val root = parseJsonObject(responseBody)
                ?: return@executeRequest ContributionApiResult.ServerError(
                    statusCode,
                    "Resposta inválida do servidor ao registrar o relato."
                )
            val reportId = root.optString("reportId")
            if (reportId.isBlank()) {
                return@executeRequest ContributionApiResult.ServerError(
                    statusCode,
                    "O servidor não retornou o identificador do relato."
                )
            }
            ContributionApiResult.Success(
                ReportSubmissionResponse(
                    reportId = reportId,
                    status = root.optString("status").ifBlank { SubmissionRecord.STATUS_PENDING_REVIEW },
                    receivedAt = root.optString("receivedAt"),
                    message = root.optString("message")
                )
            )
        }
    }

    fun fetchSubmissionStatus(submissionId: String): ContributionApiResult<SubmissionStatusResponse> {
        if (!isConfigured) {
            return unconfiguredResult()
        }
        val trimmedId = submissionId.trim()
        if (trimmedId.isEmpty()) {
            return ContributionApiResult.ValidationError(400, "Identificador de envio inválido.")
        }
        val encodedId = URLEncoder.encode(trimmedId, "UTF-8").replace("+", "%20")
        return executeRequest(
            method = "GET",
            urlString = "$baseUrl/v1/submissions/$encodedId/status",
            contentType = null,
            body = null
        ) { statusCode, responseBody ->
            if (statusCode !in 200..299) {
                return@executeRequest mapHttpError(statusCode, responseBody, null)
            }
            val root = parseJsonObject(responseBody)
                ?: return@executeRequest ContributionApiResult.ServerError(
                    statusCode,
                    "Resposta inválida ao consultar status."
                )
            val id = root.optString("id").ifBlank { trimmedId }
            val status = root.optString("status")
            if (status.isBlank()) {
                return@executeRequest ContributionApiResult.ServerError(
                    statusCode,
                    "Status ausente na resposta do servidor."
                )
            }
            ContributionApiResult.Success(
                SubmissionStatusResponse(
                    id = id,
                    kind = root.optString("kind"),
                    status = status,
                    updatedAt = root.optString("updatedAt"),
                    reviewNote = root.optString("reviewNote")
                )
            )
        }
    }

    fun fetchApprovedManifest(): ContributionApiResult<ApprovedContributionsManifest> {
        if (!isConfigured) {
            return unconfiguredResult()
        }
        return executeRequest(
            method = "GET",
            urlString = "$baseUrl/v1/approved-manifest.json",
            contentType = null,
            body = null
        ) { statusCode, responseBody ->
            if (statusCode !in 200..299) {
                return@executeRequest mapHttpError(statusCode, responseBody, null)
            }
            val root = parseJsonObject(responseBody)
                ?: return@executeRequest ContributionApiResult.ServerError(
                    statusCode,
                    "Manifesto de contribuições aprovadas em formato inválido."
                )
            val schemaVersion = root.optInt("schemaVersion", 1)
            val updatedAt = root.optString("updatedAt")
            val itemsElement = root.get("items")
            val parsedItems = mutableListOf<ApprovedContributionEntry>()
            if (itemsElement != null && itemsElement.isJsonArray) {
                for (element in itemsElement.asJsonArray) {
                    if (!element.isJsonObject) continue
                    val obj = element.asJsonObject
                    val species = obj.optString("speciesScientificName").trim()
                    val slot = obj.optString("imageSlot").trim().lowercase()
                    val imageUrl = obj.optString("imageUrl").trim()
                    val authorName = obj.optString("authorName").trim()
                    val licenseId = obj.optString("licenseId").trim()
                    if (species.isEmpty() ||
                        CatalogImageSlot.fromKey(slot) == null ||
                        !isAllowedImageUrl(imageUrl) ||
                        authorName.isEmpty() ||
                        licenseId.isEmpty()
                    ) {
                        continue
                    }
                    parsedItems += ApprovedContributionEntry(
                        submissionId = obj.optString("submissionId").trim(),
                        speciesScientificName = species,
                        imageSlot = slot,
                        imageUrl = imageUrl,
                        authorName = authorName,
                        authorSource = obj.optString("authorSource").trim(),
                        imageTitle = obj.optString("imageTitle").trim(),
                        licenseId = licenseId,
                        licenseName = obj.optString("licenseName").trim().ifBlank { licenseId },
                        licenseUrl = obj.optString("licenseUrl").trim(),
                        approvedAt = obj.optString("approvedAt").trim(),
                        fileSha256 = obj.optString("fileSha256").trim(),
                        changes = obj.optString("changes").trim()
                    )
                }
            }
            ContributionApiResult.Success(
                ApprovedContributionsManifest(
                    schemaVersion = schemaVersion,
                    updatedAt = updatedAt,
                    items = parsedItems
                )
            )
        }
    }

    private fun <T> executeRequest(
        method: String,
        urlString: String,
        contentType: String?,
        body: ByteArray?,
        parser: (Int, String) -> ContributionApiResult<T>
    ): ContributionApiResult<T> {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                useCaches = false
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "BioVision-Android")
                if (contentType != null) {
                    setRequestProperty("Content-Type", contentType)
                }
                if (body != null) {
                    doOutput = true
                    setFixedLengthStreamingMode(body.size)
                }
            }

            if (body != null) {
                connection.outputStream.use { out ->
                    out.write(body)
                    out.flush()
                }
            }

            val statusCode = connection.responseCode
            val retryAfter = connection.getHeaderField("Retry-After")?.trim()?.toIntOrNull()
            val responseStream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val responseBody = responseStream?.use { readResponseText(it) }.orEmpty()
            if (statusCode == 429) {
                mapHttpError(statusCode, responseBody, retryAfter)
            } else {
                parser(statusCode, responseBody)
            }
        } catch (e: UnknownHostException) {
            ContributionApiResult.Offline("Sem conexão com a internet ou servidor indisponível.")
        } catch (e: ConnectException) {
            ContributionApiResult.Offline("Não foi possível conectar ao servidor de contribuições.")
        } catch (e: SocketTimeoutException) {
            ContributionApiResult.Offline("Tempo limite esgotado ao comunicar com o servidor.")
        } catch (e: NoRouteToHostException) {
            ContributionApiResult.Offline("Sem rota de rede até o servidor de contribuições.")
        } catch (e: SSLException) {
            ContributionApiResult.Offline("Falha na conexão segura HTTPS com o servidor.")
        } catch (e: IOException) {
            ContributionApiResult.Offline("Falha de rede durante o envio: ${e.message ?: "verifique sua conexão"}")
        } finally {
            connection?.disconnect()
        }
    }

    private fun mapHttpError(
        statusCode: Int,
        responseBody: String,
        retryAfterSeconds: Int?
    ): ContributionApiResult<Nothing> {
        val serverMessage = extractServerMessage(responseBody)
        return when (statusCode) {
            429 -> ContributionApiResult.RateLimited(
                retryAfterSeconds = retryAfterSeconds,
                message = serverMessage ?: "Muitas solicitações em pouco tempo. Aguarde alguns instantes e tente novamente."
            )
            400, 413, 415, 422 -> ContributionApiResult.ValidationError(
                httpCode = statusCode,
                message = serverMessage ?: "Os dados ou a imagem enviados foram recusados na validação (HTTP $statusCode)."
            )
            else -> ContributionApiResult.ServerError(
                httpCode = statusCode,
                message = serverMessage ?: "O servidor retornou um erro temporário (HTTP $statusCode)."
            )
        }
    }

    private fun extractServerMessage(responseBody: String): String? {
        val obj = parseJsonObject(responseBody) ?: return null
        val msg = obj.optString("message").ifBlank { obj.optString("error") }
        return msg.takeIf { it.isNotBlank() }
    }

    private fun buildMultipartBody(
        boundary: String,
        metadataJson: String,
        image: PreparedContributionImage
    ): ByteArray {
        val crlf = "\r\n"
        val out = ByteArrayOutputStream()
        fun writeAscii(text: String) = out.write(text.toByteArray(Charsets.UTF_8))

        writeAscii("--$boundary$crlf")
        writeAscii("Content-Disposition: form-data; name=\"metadata\"$crlf")
        writeAscii("Content-Type: application/json; charset=utf-8$crlf$crlf")
        writeAscii(metadataJson)
        writeAscii(crlf)

        writeAscii("--$boundary$crlf")
        writeAscii(
            "Content-Disposition: form-data; name=\"image\"; filename=\"contribution.${image.fileExtension}\"$crlf"
        )
        writeAscii("Content-Type: ${image.mimeType}$crlf$crlf")
        out.write(image.bytes)
        writeAscii(crlf)

        writeAscii("--$boundary--$crlf")
        return out.toByteArray()
    }

    private fun readResponseText(stream: InputStream): String {
        val buffer = ByteArray(8 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > MAX_RESPONSE_BYTES) {
                out.write(buffer, 0, read - (total - MAX_RESPONSE_BYTES))
                break
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun isAllowedEndpointUrl(url: String): Boolean {
        if (url.startsWith("https://", ignoreCase = true)) return true
        if (allowInsecureLocalhostForTests && (
                url.startsWith("http://127.0.0.1", ignoreCase = true) ||
                    url.startsWith("http://localhost", ignoreCase = true)
                )
        ) {
            return true
        }
        return false
    }

    private fun isAllowedImageUrl(url: String): Boolean = isAllowedEndpointUrl(url)

    private fun unconfiguredResult(): ContributionApiResult.Unconfigured =
        ContributionApiResult.Unconfigured(
            "O servidor de contribuições ainda não está configurado nesta versão do aplicativo. " +
                "Nenhum dado foi enviado."
        )

    private fun parseJsonObject(raw: String): JsonObject? {
        if (raw.isBlank()) return null
        return runCatching {
            val el = JsonParser.parseString(raw)
            if (el.isJsonObject) el.asJsonObject else null
        }.getOrNull()
    }

    private fun JsonObject.optString(key: String): String {
        val el: JsonElement = get(key) ?: return ""
        return if (el.isJsonPrimitive) el.asString else ""
    }

    private fun JsonObject.optInt(key: String, default: Int): Int {
        val el: JsonElement = get(key) ?: return default
        return if (el.isJsonPrimitive) runCatching { el.asInt }.getOrDefault(default) else default
    }

    companion object {
        const val DEFAULT_CONNECT_TIMEOUT_MS = 15_000
        const val DEFAULT_READ_TIMEOUT_MS = 30_000
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    }
}
