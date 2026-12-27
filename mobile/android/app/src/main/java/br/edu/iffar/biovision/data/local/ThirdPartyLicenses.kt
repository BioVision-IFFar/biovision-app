package br.edu.iffar.biovision.data.local

import android.content.Context
import com.google.gson.JsonParser

data class ThirdPartyNotice(val file: String, val title: String, val source: String?)

object ThirdPartyLicenses {
    private const val DIRECTORY = "legal/third_party"
    private const val OWN_DIRECTORY = "legal/biovision"
    private val ownNotices = listOf(
        ThirdPartyNotice("BioVision-AVISO.txt", "BioVision: autoria e escopo da licença", null),
        ThirdPartyNotice("BioVision-GPL-3.0.txt", "BioVision: GNU GPL versão 3", "https://www.gnu.org/licenses/gpl-3.0.html")
    )

    fun load(context: Context): List<ThirdPartyNotice> {
        val sources = context.assets.open("$DIRECTORY/fontes.json").bufferedReader().use {
            JsonParser.parseReader(it).asJsonArray
        }.associate { entry ->
            val row = entry.asJsonObject
            row.get("file").asString to row
        }
        val thirdParty = context.assets.list(DIRECTORY).orEmpty().filter { it.endsWith(".txt") }.map { file ->
            val row = sources[file]
            ThirdPartyNotice(file,
                row?.get("component")?.asString ?: file.removeSuffix(".txt").replace('-', ' '),
                row?.get("source")?.asString?.takeIf { it.startsWith("https://") })
        }
        return (ownNotices + thirdParty).sortedBy { it.title.lowercase() }
    }

    fun read(context: Context, notice: ThirdPartyNotice): String {
        require(notice.file.matches(Regex("[A-Za-z0-9._-]+\\.txt")))
        val directory = if (ownNotices.any { it.file == notice.file }) OWN_DIRECTORY else DIRECTORY
        return context.assets.open("$directory/${notice.file}").bufferedReader().use { it.readText() }
    }
}
