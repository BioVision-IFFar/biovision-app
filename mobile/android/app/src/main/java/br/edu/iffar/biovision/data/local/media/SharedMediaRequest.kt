package br.edu.iffar.biovision.data.local.media

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import java.util.UUID

enum class SharedMediaKind { Photo, Video, Audio }

data class SharedMediaRequest(val id: String, val uri: Uri, val kind: SharedMediaKind, val mimeType: String) {
    companion object {
        fun fromIntent(intent: Intent, id: String = UUID.randomUUID().toString()): SharedMediaRequest? {
            if (intent.action != Intent.ACTION_SEND) return null
            val type = intent.type.orEmpty().lowercase(java.util.Locale.ROOT)
            val kind = when {
                type.startsWith("image/") -> SharedMediaKind.Photo
                type.startsWith("video/") -> SharedMediaKind.Video
                type.startsWith("audio/") -> SharedMediaKind.Audio
                else -> error("Compartilhe uma foto, um vídeo ou um áudio.")
            }
            val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.uri
                ?: error("O compartilhamento não contém um arquivo.")
            require(uri.scheme == "content") { "Este aplicativo não forneceu acesso seguro ao arquivo. Compartilhe pelo gerenciador de arquivos." }
            return SharedMediaRequest(id, uri, kind, type)
        }
    }
}
