package br.edu.iffar.biovision.util

import android.content.Context
import br.edu.iffar.biovision.data.local.SessionManager
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.BioVisionApplication
import java.io.File

object AppDataCleaner {
    /**
     * Apaga absolutamente todos os dados gerados/salvos localmente pelo app no dispositivo:
     * - Sessão e preferências (SharedPreferences)
     * - Dados de cada conta (áudios, fotos, reconhecimentos e filas offline)
     * - Arquivos temporários e cache (cacheDir)
     */
    fun clearAllData(context: Context) {
        androidx.work.WorkManager.getInstance(context)
            .cancelAllWorkByTag(br.edu.iffar.biovision.data.local.notifications.BackgroundTasks.TAG)
        (context.applicationContext as? BioVisionApplication)?.notificationHistory?.clear()
        context.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        // 1. Limpa SharedPreferences / Sessão de Usuário
        SessionManager(context).clearSession()
        LocalUserSettings(context).clear()

        // 2. Apaga diretórios de dados e arquivos locais
        runCatching {
            File(context.filesDir, "accounts").deleteRecursively()
            // Legacy storage from builds before the per-account isolation.
            File(context.filesDir, "audio_records").deleteRecursively()
            File(context.filesDir, "photo_records").deleteRecursively()
            File(context.filesDir, "recognition_history.json").delete()
            File(context.filesDir, "today_species.json").delete()
            
            // 3. Limpa arquivos temporários do cache
            context.cacheDir.deleteRecursively()
        }
        (context.applicationContext as? BioVisionApplication)?.let { app ->
            app.recognitionHistoryRepository.clearLocalState()
            app.userDiscoveryRepository.clearLocalState()
        }
    }
}
