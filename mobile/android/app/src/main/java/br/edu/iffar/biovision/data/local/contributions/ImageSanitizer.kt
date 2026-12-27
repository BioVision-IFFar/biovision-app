package br.edu.iffar.biovision.data.local.contributions

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.max

/**
 * Sanitiza imagens selecionadas pelo usuário antes do envio:
 * - impõe limite rígido de 10 MB na leitura do stream
 * - valida magic bytes reais (JPEG/PNG/WebP) e resolução mínima (>= 300×300 px)
 * - aplica orientação EXIF em memória e re-codifica a imagem sem nenhum metadado EXIF/GPS/câmera
 * - calcula SHA-256 dos bytes finais prontos para envio
 */
object ImageSanitizer {
    private const val MAX_OUTPUT_LONG_EDGE_PX = 3840
    private const val JPEG_QUALITY = 92

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * Lê um stream respeitando [maxBytes] de forma estrita.
     * Retorna `null` se o stream exceder [maxBytes].
     */
    fun readStreamUpTo(input: InputStream, maxBytes: Int = ContributionValidator.MAX_IMAGE_BYTES): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                return null
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    /**
     * Helper puro JVM para validar e empacotar bytes já sanitizados (útil em testes).
     */
    fun prepareValidatedBytes(
        bytes: ByteArray,
        width: Int,
        height: Int,
        originalBytes: Int = bytes.size,
        exifStripped: Boolean = true
    ): Result<PreparedContributionImage> {
        val errors = ContributionValidator.validateImage(bytes, width, height)
        if (errors.isNotEmpty()) {
            return Result.failure(IllegalArgumentException(errors.first()))
        }
        val format = ContributionValidator.detectImageFormat(bytes)
            ?: return Result.failure(IllegalArgumentException("Formato de imagem inválido."))
        return Result.success(
            PreparedContributionImage(
                bytes = bytes,
                mimeType = format.mimeType,
                fileExtension = format.extension,
                width = width,
                height = height,
                sha256 = sha256Hex(bytes),
                originalBytes = originalBytes,
                exifStripped = exifStripped
            )
        )
    }

    fun sanitizeFromUri(context: Context, uri: Uri): Result<PreparedContributionImage> {
        return runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                readStreamUpTo(stream, ContributionValidator.MAX_IMAGE_BYTES)
            } ?: throw IllegalArgumentException("Não foi possível ler a imagem selecionada ou ela excede 10 MB.")

            if (rawBytes.isEmpty()) {
                throw IllegalArgumentException("O arquivo selecionado está vazio.")
            }

            val detectedFormat = ContributionValidator.detectImageFormat(rawBytes)
                ?: throw IllegalArgumentException("Formato não suportado. Selecione uma imagem JPEG, PNG ou WebP.")

            val orientation = runCatching {
                ExifInterface(ByteArrayInputStream(rawBytes))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOptions)
            val rawWidth = boundsOptions.outWidth
            val rawHeight = boundsOptions.outHeight
            if (rawWidth <= 0 || rawHeight <= 0) {
                throw IllegalArgumentException("Não foi possível decodificar a imagem selecionada.")
            }

            val sampleSize = computeInSampleSize(rawWidth, rawHeight, MAX_OUTPUT_LONG_EDGE_PX)
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
                ?: throw IllegalArgumentException("Não foi possível carregar os pixels da imagem.")

            var oriented: Bitmap? = null
            try {
                oriented = applyExifOrientation(decoded, orientation)
                val finalWidth = oriented.width
                val finalHeight = oriented.height
                if (finalWidth < ContributionValidator.MIN_IMAGE_DIMENSION_PX ||
                    finalHeight < ContributionValidator.MIN_IMAGE_DIMENSION_PX
                ) {
                    throw IllegalArgumentException(
                        "A imagem deve ter resolução mínima de " +
                            "${ContributionValidator.MIN_IMAGE_DIMENSION_PX}×${ContributionValidator.MIN_IMAGE_DIMENSION_PX} pixels " +
                            "(atual: ${finalWidth}×${finalHeight})."
                    )
                }

                // Re-codificação limpa remove 100% de EXIF, GPS, câmera, XMP e IPTC.
                val compressedBytes = compressWithoutMetadata(oriented, detectedFormat)
                prepareValidatedBytes(
                    bytes = compressedBytes,
                    width = finalWidth,
                    height = finalHeight,
                    originalBytes = rawBytes.size,
                    exifStripped = true
                ).getOrThrow()
            } finally {
                if (oriented != null && oriented !== decoded) {
                    oriented.recycle()
                }
                decoded.recycle()
            }
        }
    }

    private fun compressWithoutMetadata(bitmap: Bitmap, originalFormat: DetectedImageFormat): ByteArray {
        if (originalFormat == DetectedImageFormat.PNG) {
            val pngOut = ByteArrayOutputStream()
            if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, pngOut)) {
                val pngBytes = pngOut.toByteArray()
                if (pngBytes.size <= ContributionValidator.MAX_IMAGE_BYTES) {
                    return pngBytes
                }
            }
        }
        var quality = JPEG_QUALITY
        while (quality >= 70) {
            val jpgOut = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, jpgOut)) {
                throw IllegalStateException("Falha ao re-codificar a imagem sem metadados.")
            }
            val bytes = jpgOut.toByteArray()
            if (bytes.size <= ContributionValidator.MAX_IMAGE_BYTES) {
                return bytes
            }
            quality -= 8
        }
        throw IllegalArgumentException("A imagem sanitizada ainda ultrapassa o limite de 10 MB.")
    }

    private fun computeInSampleSize(width: Int, height: Int, maxLongEdge: Int): Int {
        var sample = 1
        val longEdge = max(width, height)
        while (longEdge / (sample * 2) >= maxLongEdge) {
            sample *= 2
        }
        return sample
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
