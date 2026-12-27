package br.edu.iffar.biovision.util

import android.content.Context
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.data.local.SessionManager
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import java.io.File

object AppDataCleaner {
    /**
     * Apaga todos os dados pessoais e registros locais gerados pelo app no dispositivo:
     * - Configurações, descobertas, histórico e notificações em biovision/catalogo/
     * - Fotos, vídeos e áudios salvos em biovision/files/
     * - Resíduos legados (SharedPreferences, accounts/, *_records/)
     * - Arquivos temporários e cache (cacheDir)
     * Preserva modelos de IA baixados em biovision/models/.
     */
    fun clearAllData(context: Context) {
        androidx.work.WorkManager.getInstance(context)
            .cancelAllWorkByTag(br.edu.iffar.biovision.data.local.notifications.BackgroundTasks.TAG)
        (context.applicationContext as? BioVisionApplication)?.notificationHistory?.clear()
        context.getSystemService(android.app.NotificationManager::class.java).cancelAll()

        // 1. Limpa preferências criptografadas e legadas
        SessionManager(context).clearSession()
        LocalUserSettings(context).clear()
        context.applicationContext.getSharedPreferences("biovision_local_user", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.applicationContext.getSharedPreferences("notification_permission", Context.MODE_PRIVATE)
            .edit().clear().commit()

        // 2. Apaga diretórios de dados do usuário (preservando biovision/models/)
        runCatching {
            val layout = BioVisionStorage.layout(context)
            layout.filesDir.deleteRecursively()
            layout.catalogoDir.deleteRecursively()
            layout.ensureDirectories()

            // Legacy storage from builds before biovision/ consolidation
            File(context.filesDir, "accounts").deleteRecursively()
            File(context.filesDir, "audio_records").deleteRecursively()
            File(context.filesDir, "photo_records").deleteRecursively()
            File(context.filesDir, "video_records").deleteRecursively()
            File(context.filesDir, "recognition_history.json").delete()
            File(context.filesDir, "today_species.json").delete()

            // 3. Limpa arquivos temporários do cache
            context.cacheDir.deleteRecursively()
        }

        BioVisionStorage.invalidateInitialization()
        BioVisionStorage.ensureInitialized(context)

        (context.applicationContext as? BioVisionApplication)?.let { app ->
            app.recognitionHistoryRepository.clearLocalState()
            app.userDiscoveryRepository.clearLocalState()
            app.contributionsStore.clearLocalState()
            app.notificationHistory.reload()
        }
    }
}
