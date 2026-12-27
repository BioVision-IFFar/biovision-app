package br.edu.iffar.biovision

import android.app.Application
import br.edu.iffar.biovision.data.local.recognition.RecognitionHistoryRepository
import br.edu.iffar.biovision.data.local.recognition.TodaySpeciesRepository
import br.edu.iffar.biovision.data.local.discovery.UserDiscoveryRepository
import br.edu.iffar.biovision.data.local.species.BioVisionDatabase
import br.edu.iffar.biovision.data.local.species.SpeciesRepository

class BioVisionApplication : Application() {
    val notificationHistory by lazy {
        br.edu.iffar.biovision.data.local.notifications.NotificationHistory(this)
    }
    val speciesRepository: SpeciesRepository by lazy {
        SpeciesRepository(
            BioVisionDatabase.getInstance(this).speciesDao()
        )
    }

    val recognitionHistoryRepository: RecognitionHistoryRepository by lazy {
        RecognitionHistoryRepository(this)
    }

    val todaySpeciesRepository: TodaySpeciesRepository by lazy {
        TodaySpeciesRepository(this)
    }

    val userDiscoveryRepository: UserDiscoveryRepository by lazy {
        UserDiscoveryRepository(this)
    }

    val modelDownloadManager: br.edu.iffar.biovision.data.local.model.ModelDownloadManager by lazy {
        br.edu.iffar.biovision.data.local.model.ModelDownloadManager(this)
    }
}
