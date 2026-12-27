package br.edu.iffar.biovision.data.local.contributions

import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

private data class RecordedRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: ByteArray
)

private data class StubResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap()
)

/**
 * Servidor HTTP/1.1 mínimo sobre [ServerSocket] puro (100% compatível com android.jar
 * nos testes unitários JVM, sem depender de `com.sun.net.httpserver` nem bibliotecas externas).
 */
private class LocalTestHttpServer {
    private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    private val routes = ConcurrentHashMap<String, (RecordedRequest) -> StubResponse>()
    @Volatile private var running = true
    private var worker: Thread? = null

    val baseUrl: String get() = "http://127.0.0.1:${socket.localPort}"

    fun start() {
        worker = thread(isDaemon = true, name = "contributions-test-http") {
            while (running) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                handleClient(client)
            }
        }
    }

    fun route(path: String, handler: (RecordedRequest) -> StubResponse) {
        routes[path] = handler
    }

    fun stop() {
        running = false
        runCatching { socket.close() }
        runCatching { worker?.join(1000) }
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 5000
            val input = BufferedInputStream(sock.getInputStream())
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1].substringBefore('?')

            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            val body = ByteArray(contentLength)
            var offset = 0
            while (offset < contentLength) {
                val read = input.read(body, offset, contentLength - offset)
                if (read <= 0) break
                offset += read
            }

            val req = RecordedRequest(method, path, headers, body)
            val resp = routes[path]?.invoke(req) ?: StubResponse(404, """{"message":"Not Found"}""")
            val respBytes = resp.body.toByteArray(Charsets.UTF_8)

            val out = sock.getOutputStream()
            val headerBuilder = StringBuilder()
            headerBuilder.append("HTTP/1.1 ").append(resp.statusCode).append(" OK\r\n")
            headerBuilder.append("Content-Type: application/json; charset=utf-8\r\n")
            headerBuilder.append("Content-Length: ").append(respBytes.size).append("\r\n")
            headerBuilder.append("Connection: close\r\n")
            resp.headers.forEach { (k, v) ->
                headerBuilder.append(k).append(": ").append(v).append("\r\n")
            }
            headerBuilder.append("\r\n")
            out.write(headerBuilder.toString().toByteArray(Charsets.UTF_8))
            out.write(respBytes)
            out.flush()
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        var sawAny = false
        while (true) {
            val ch = input.read()
            if (ch == -1) return if (sawAny) out.toString(Charsets.UTF_8.name()) else null
            sawAny = true
            if (ch == '\n'.code) {
                val bytes = out.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            out.write(ch)
            prev = ch
        }
    }
}

class ContributionsApiClientTest {

    private lateinit var server: LocalTestHttpServer
    private lateinit var baseUrl: String

    @Before
    fun setUp() {
        server = LocalTestHttpServer().apply { start() }
        baseUrl = server.baseUrl
    }

    @After
    fun tearDown() {
        server.stop()
    }

    private fun samplePreparedImage(): PreparedContributionImage {
        val bytes = ByteArray(64) { 0x55 }.apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
        }
        return ImageSanitizer.prepareValidatedBytes(bytes, 640, 480).getOrThrow()
    }

    private fun sampleDraft(): ContributionDraft = ContributionDraft(
        speciesScientificName = "Ramphastos toco",
        speciesCommonNames = "Tucano-toco",
        imageSlot = CatalogImageSlot.MAIN_PHOTO,
        authorName = "Carla Bióloga",
        authorSource = "https://example.org/carla",
        imageTitle = "Tucano em árvore",
        license = ContributionLicenseOption.CC_BY_4_0,
        authorDeclarationAccepted = true,
        appVersion = "1.0"
    )

    private fun sampleReportDraft(): ImageReportDraft = ImageReportDraft(
        speciesScientificName = "Ramphastos toco",
        speciesCommonNames = "Tucano-toco",
        imageSlot = CatalogImageSlot.MAIN_PHOTO,
        imageUrl = "https://biovision-images.pedrohenriquetoazza.workers.dev/especies886/Especie/Ramphastos_toco.jpg",
        currentCredit = "Pendente",
        reason = ImageReportReason.MISSING_OR_WRONG_CREDIT,
        description = "O nome do fotógrafo original não está exibido no crédito.",
        suggestedCorrection = "Autor: Fulano de Tal (CC BY 4.0)",
        appVersion = "1.0"
    )

    @Test
    fun unconfiguredEndpointNeverFakesSuccess() {
        val emptyClient = ContributionsApiClient("")
        assertFalse(emptyClient.isConfigured)
        assertTrue(emptyClient.submitContribution(sampleDraft(), samplePreparedImage()) is ContributionApiResult.Unconfigured)
        assertTrue(emptyClient.submitReport(sampleReportDraft()) is ContributionApiResult.Unconfigured)
        assertTrue(emptyClient.fetchSubmissionStatus("contrib_123") is ContributionApiResult.Unconfigured)
        assertTrue(emptyClient.fetchApprovedManifest() is ContributionApiResult.Unconfigured)

        // HTTP inseguro em modo produção também é rejeitado como não configurado
        val insecureProdClient = ContributionsApiClient("http://127.0.0.1:8080", allowInsecureLocalhostForTests = false)
        assertFalse(insecureProdClient.isConfigured)
        assertTrue(insecureProdClient.fetchApprovedManifest() is ContributionApiResult.Unconfigured)
    }

    @Test
    fun submitContributionMultipartSucceedsWith201PendingReview() {
        var capturedRequest: RecordedRequest? = null

        server.route("/v1/contributions") { req ->
            capturedRequest = req
            StubResponse(
                statusCode = 201,
                body = """
                    {
                      "submissionId": "contrib_20261227_abc",
                      "status": "pending_review",
                      "receivedAt": "2026-12-27T15:00:00Z",
                      "imageSha256": "${samplePreparedImage().sha256}",
                      "message": "Contribuição recebida para revisão manual."
                    }
                """.trimIndent()
            )
        }

        val client = ContributionsApiClient(baseUrl, allowInsecureLocalhostForTests = true)
        assertTrue(client.isConfigured)

        val result = client.submitContribution(sampleDraft(), samplePreparedImage())
        assertTrue("Expected Success but got $result", result is ContributionApiResult.Success)
        val data = (result as ContributionApiResult.Success).data
        assertEquals("contrib_20261227_abc", data.submissionId)
        assertEquals(SubmissionRecord.STATUS_PENDING_REVIEW, data.status)
        assertEquals("2026-12-27T15:00:00Z", data.receivedAt)

        val req = requireNotNull(capturedRequest)
        assertEquals("POST", req.method)
        assertTrue(req.headers["content-type"].orEmpty().startsWith("multipart/form-data; boundary="))
        val bodyText = req.body.toString(Charsets.UTF_8)
        assertTrue(bodyText.contains("name=\"metadata\""))
        assertTrue(bodyText.contains("name=\"image\"; filename=\"contribution.jpg\""))
        assertTrue(bodyText.contains("\"speciesScientificName\":\"Ramphastos toco\""))
        assertTrue(bodyText.contains("\"licenseId\":\"CC-BY-4.0\""))
        assertTrue(bodyText.contains("\"authorDeclarationAccepted\":true"))
    }

    @Test
    fun submitReportJsonSucceedsWith201() {
        var capturedRequest: RecordedRequest? = null
        server.route("/v1/reports") { req ->
            capturedRequest = req
            StubResponse(
                statusCode = 201,
                body = """
                    {
                      "reportId": "report_20261227_xyz",
                      "status": "pending_review",
                      "receivedAt": "2026-12-27T15:05:00Z",
                      "message": "Relato registrado."
                    }
                """.trimIndent()
            )
        }

        val client = ContributionsApiClient(baseUrl, allowInsecureLocalhostForTests = true)
        val result = client.submitReport(sampleReportDraft())
        assertTrue(result is ContributionApiResult.Success)
        val data = (result as ContributionApiResult.Success).data
        assertEquals("report_20261227_xyz", data.reportId)
        assertEquals(SubmissionRecord.STATUS_PENDING_REVIEW, data.status)

        val req = requireNotNull(capturedRequest)
        assertEquals("POST", req.method)
        val sentJson = JsonParser.parseString(req.body.toString(Charsets.UTF_8)).asJsonObject
        assertEquals("Ramphastos toco", sentJson.get("speciesScientificName").asString)
        assertEquals("missing_or_wrong_credit", sentJson.get("reason").asString)
        assertEquals("imagem", sentJson.get("imageSlot").asString)
    }

    @Test
    fun mapsHttpErrorsAndOfflineConnectionsHonestly() {
        server.route("/v1/reports") {
            StubResponse(429, """{"message":"Limite de taxa excedido"}""", mapOf("Retry-After" to "60"))
        }
        server.route("/v1/contributions") {
            StubResponse(415, """{"message":"Tipo de imagem não suportado"}""")
        }
        server.route("/v1/approved-manifest.json") {
            StubResponse(500, """{"error":"Falha interna temporária"}""")
        }
        server.route("/v1/submissions/bad/status") {
            StubResponse(400, """{"message":"Parâmetro inválido"}""")
        }

        val client = ContributionsApiClient(baseUrl, allowInsecureLocalhostForTests = true)

        val rateLimited = client.submitReport(sampleReportDraft())
        assertTrue(rateLimited is ContributionApiResult.RateLimited)
        assertEquals(60, (rateLimited as ContributionApiResult.RateLimited).retryAfterSeconds)

        val validation415 = client.submitContribution(sampleDraft(), samplePreparedImage())
        assertTrue(validation415 is ContributionApiResult.ValidationError)
        assertEquals(415, (validation415 as ContributionApiResult.ValidationError).httpCode)

        val validation400 = client.fetchSubmissionStatus("bad")
        assertTrue(validation400 is ContributionApiResult.ValidationError)
        assertEquals(400, (validation400 as ContributionApiResult.ValidationError).httpCode)

        val server500 = client.fetchApprovedManifest()
        assertTrue(server500 is ContributionApiResult.ServerError)
        assertEquals(500, (server500 as ContributionApiResult.ServerError).httpCode)

        // Porta fechada simula falha de conexão / offline
        val closedPort = ServerSocket(0).use { it.localPort }
        val offlineClient = ContributionsApiClient(
            "http://127.0.0.1:$closedPort",
            allowInsecureLocalhostForTests = true,
            connectTimeoutMs = 1500,
            readTimeoutMs = 1500
        )
        assertTrue(offlineClient.fetchApprovedManifest() is ContributionApiResult.Offline)
    }

    @Test
    fun fetchesSubmissionStatusAndApprovedManifest() {
        server.route("/v1/submissions/contrib_1/status") {
            StubResponse(
                statusCode = 200,
                body = """
                    {
                      "id": "contrib_1",
                      "kind": "contribution",
                      "status": "approved",
                      "updatedAt": "2026-12-27T16:00:00Z",
                      "reviewNote": "Aprovada após conferência taxonômica."
                    }
                """.trimIndent()
            )
        }
        server.route("/v1/submissions/contrib_2/status") {
            StubResponse(
                statusCode = 200,
                body = """
                    {
                      "id": "contrib_2",
                      "kind": "contribution",
                      "status": "rejected",
                      "updatedAt": "2026-12-27T16:05:00Z",
                      "reviewNote": "Espécie diferente da selecionada."
                    }
                """.trimIndent()
            )
        }
        server.route("/v1/approved-manifest.json") {
            StubResponse(
                statusCode = 200,
                body = """
                    {
                      "schemaVersion": 1,
                      "updatedAt": "2026-12-27T16:10:00Z",
                      "items": [
                        {
                          "submissionId": "contrib_1",
                          "speciesScientificName": "Pipile jacutinga",
                          "imageSlot": "imagem",
                          "imageUrl": "https://cdn.example.org/approved/pipile_jacutinga.jpg",
                          "authorName": "Luciana Campo",
                          "authorSource": "https://inaturalist.org/people/luciana",
                          "imageTitle": "Jacutinga na copa",
                          "licenseId": "CC-BY-4.0",
                          "licenseName": "CC BY 4.0 (Atribuição)",
                          "licenseUrl": "https://creativecommons.org/licenses/by/4.0/deed.pt-br",
                          "approvedAt": "2026-12-27T16:00:00Z",
                          "fileSha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                          "changes": "EXIF removido"
                        },
                        {
                          "submissionId": "invalid_row",
                          "speciesScientificName": "Bad",
                          "imageSlot": "slot_inexistente",
                          "imageUrl": "https://cdn.example.org/bad.jpg",
                          "authorName": "X",
                          "licenseId": "CC-BY-4.0"
                        }
                      ]
                    }
                """.trimIndent()
            )
        }

        val client = ContributionsApiClient(baseUrl, allowInsecureLocalhostForTests = true)

        val approvedStatus = client.fetchSubmissionStatus("contrib_1")
        assertTrue(approvedStatus is ContributionApiResult.Success)
        assertEquals("approved", (approvedStatus as ContributionApiResult.Success).data.status)
        assertEquals("Aprovada após conferência taxonômica.", approvedStatus.data.reviewNote)

        val rejectedStatus = client.fetchSubmissionStatus("contrib_2")
        assertTrue(rejectedStatus is ContributionApiResult.Success)
        assertEquals("rejected", (rejectedStatus as ContributionApiResult.Success).data.status)
        assertEquals("Espécie diferente da selecionada.", rejectedStatus.data.reviewNote)

        val manifestRes = client.fetchApprovedManifest()
        assertTrue(manifestRes is ContributionApiResult.Success)
        val manifest = (manifestRes as ContributionApiResult.Success).data
        assertEquals(1, manifest.schemaVersion)
        assertEquals(1, manifest.items.size)
        assertEquals("Pipile jacutinga", manifest.items.single().speciesScientificName)
        assertEquals("CC-BY-4.0", manifest.items.single().licenseId)
    }
}
