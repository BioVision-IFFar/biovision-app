package br.edu.iffar.biovision.data.local.species

object SpeciesMedia {
    private const val BASE_URL = "https://biovision-images.pedrohenriquetoazza.workers.dev"

    fun imageUrl(path: String?): String? {
        val value = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        // O banco atual guarda caminhos relativos, mas aceitamos URLs completas para futuras atualizações.
        return if (value.startsWith("http://", ignoreCase = true) ||
            value.startsWith("https://", ignoreCase = true)
        ) {
            value
        } else {
            "$BASE_URL/${value.trimStart('/')}"
        }
    }
}
