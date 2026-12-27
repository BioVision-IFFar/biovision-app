package br.edu.iffar.biovision.ui.audio

/**
 * Representa um registro de áudio salvo no dispositivo.
 * Dados de apresentação derivados do repositório local de gravações.
 */
data class SavedAudioUiModel(
    val id: String,
    val dateLabel: String, // ex: "set. 1"
    val fullLocation: String, // ex: "Erval Seco, Rio Grande do Sul, BR"
    val time: String, // ex: "23:15"
    val birdsCount: Int,
    val audioFilePath: String,
    val createdAt: Long = 0,
    val searchText: String = ""
)

/**
 * Representa uma identificação de espécie associada a um áudio.
 */
data class AudioIdentificationUiModel(
    val id: String,
    val commonName: String,
    val scientificName: String,
    val certainty: Int,
    val imageUrl: String? // Caminho/URL da imagem do animal
)

fun br.edu.iffar.biovision.data.local.audio.SavedAudioRecord.toUiModel(): SavedAudioUiModel {
    val locale = java.util.Locale.forLanguageTag("pt-BR")
    val date = java.util.Date(createdAt)
    return SavedAudioUiModel(
        id = id,
        dateLabel = java.text.SimpleDateFormat("MMM d", locale).format(date),
        fullLocation = locationName?.takeIf { it.isNotBlank() } ?: "Localização não registrada",
        time = java.text.SimpleDateFormat("HH:mm", locale).format(date),
        birdsCount = recognitions.size,
        audioFilePath = file.absolutePath,
        createdAt = createdAt,
        searchText = recognitions.joinToString(" ") { "${it.commonNames} ${it.scientificName}" } +
            " " + java.text.SimpleDateFormat("dd/MM/yyyy", locale).format(date)
    )
}
