package br.edu.iffar.biovision.ui.photo
import br.edu.iffar.biovision.data.local.air.AirCount

/**
 * Representa um registro de captura de foto salvo no dispositivo.
 */
data class SavedPhotoUiModel(
    val id: String,
    val dateLabel: String, // ex: "set. 1"
    val fullLocation: String, // ex: "Frederico Westphalen, Rio Grande do Sul, BR"
    val time: String, // ex: "08:02"
    val statusLabel: String = "Foto capturada",
    val photoFilePath: String,
    val identificationsCount: Int = 0,
    val isVideo: Boolean = false,
    val videoFilePath: String? = null,
    val airCount: AirCount? = null
)

/**
 * Representa uma identificação de animal reconhecida em uma foto.
 */
data class PhotoIdentificationUiModel(
    val id: String,
    val commonName: String,
    val scientificName: String,
    val certainty: Int,
    val imageUrl: String? = null
)
