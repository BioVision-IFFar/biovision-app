package br.edu.iffar.biovision

import android.app.Application
import br.edu.iffar.biovision.data.local.backup.CatalogBackupManager
import br.edu.iffar.biovision.data.local.contributions.ContributionsApiClient
import br.edu.iffar.biovision.data.local.contributions.ContributionsStore
import br.edu.iffar.biovision.data.local.discovery.UserDiscoveryRepository
import br.edu.iffar.biovision.data.local.recognition.RecognitionHistoryRepository
import br.edu.iffar.biovision.data.local.recognition.TodaySpeciesRepository
import br.edu.iffar.biovision.data.local.species.BioVisionDatabase
import br.edu.iffar.biovision.data.local.species.SpeciesRepository
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage

class BioVisionApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        BioVisionStorage.ensureInitialized(this)
        runCatching { contributionsStore.syncCatalogCredits() }
    }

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

    val catalogBackupManager: CatalogBackupManager by lazy {
        CatalogBackupManager(
            layout = BioVisionStorage.layout(this),
            crypto = BioVisionStorage.crypto(this)
        )
    }

    val contributionsApiClient: ContributionsApiClient by lazy {
        ContributionsApiClient(BuildConfig.CONTRIBUTIONS_API_BASE_URL)
    }

    val contributionsStore: ContributionsStore by lazy {
        val layout = BioVisionStorage.layout(this)
        ContributionsStore(
            historyFile = layout.contributionsHistoryFile,
            approvedFile = layout.approvedContributionsFile,
            crypto = BioVisionStorage.crypto(this)
        )
    }
}
