package br.edu.iffar.biovision.data.local

import android.content.Context
import java.security.MessageDigest

data class TermsDocument(val markdown: String, val revision: String)

object TermsDocuments {
    private val languages = listOf("pt", "en", "es")

    fun load(context: Context, language: String): TermsDocument {
        val texts = languages.associateWith { code ->
            context.assets.open("legal/terms_$code.md").bufferedReader().use { it.readText() }
        }
        val revision = fingerprint(languages.map { texts.getValue(it) })
        return TermsDocument(texts.getValue(language.takeIf { it in languages } ?: "pt"), revision)
    }

    internal fun fingerprint(documents: List<String>): String = MessageDigest.getInstance("SHA-256")
        .digest(documents.joinToString("\u0000").toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
