package br.edu.iffar.biovision.data.local.photo

import androidx.exifinterface.media.ExifInterface
import java.io.File

data class PhotoExifInfo(
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val cameraName: String? = null,
    val capturedAt: String? = null,
    val aperture: String? = null,
    val shutterSpeed: String? = null,
    val iso: String? = null,
    val focalLength: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
) {
    val cameraSummary: String?
        get() = listOfNotNull(cameraName, aperture, shutterSpeed, iso, focalLength)
            .takeIf { it.isNotEmpty() }
            ?.joinToString("  ")

    val locationFallback: String?
        get() = if (latitude != null && longitude != null) {
            "GPS: ${"%.5f".format(latitude)}, ${"%.5f".format(longitude)}"
        } else null
}

object PhotoExifReader {
    fun read(file: File): PhotoExifInfo = runCatching {
        val exif = ExifInterface(file)
        val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim()
        val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()
        val cameraName = listOfNotNull(make, model)
            .joinToString(" ")
            .trim()
            .takeIf { it.isNotBlank() }
        val coordinates = FloatArray(2)
        val hasCoordinates = exif.getLatLong(coordinates)
        PhotoExifInfo(
            cameraMake = make,
            cameraModel = model,
            cameraName = cameraName,
            capturedAt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
            aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.toReadableRational()?.let { "f/$it" },
            shutterSpeed = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toReadableRational()?.let { "${it}s" },
            iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO$it" },
            focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.toReadableRational()?.let { "${it}mm" },
            latitude = coordinates.getOrNull(0)?.toDouble()?.takeIf { hasCoordinates },
            longitude = coordinates.getOrNull(1)?.toDouble()?.takeIf { hasCoordinates }
        )
    }.getOrDefault(PhotoExifInfo())
}

private fun String.toReadableRational(): String {
    toDoubleOrNull()?.let { return it.toCompactCameraValue() }
    val parts = split('/', limit = 2)
    if (parts.size != 2) return this
    val numerator = parts[0].toDoubleOrNull() ?: return this
    val denominator = parts[1].toDoubleOrNull() ?: return this
    if (denominator == 0.0) return this
    return (numerator / denominator).toCompactCameraValue()
}

private fun Double.toCompactCameraValue(): String {
    if (!isFinite()) return "-"
    if (this > 0.0 && this < 1.0) {
        val inverse = 1.0 / this
        val roundedInverse = inverse.toLong()
        if (roundedInverse in 2..9999 && kotlin.math.abs(inverse - roundedInverse) < 0.02) {
            return "1/$roundedInverse"
        }
    }
    return java.text.DecimalFormat("0.####", java.text.DecimalFormatSymbols(java.util.Locale.US)).format(this)
}
