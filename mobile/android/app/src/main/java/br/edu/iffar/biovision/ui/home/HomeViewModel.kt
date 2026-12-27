package br.edu.iffar.biovision.ui.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.data.local.recognition.FoundSpecies
import br.edu.iffar.biovision.data.local.recognition.TodaySpeciesStatistics
import br.edu.iffar.biovision.util.LocationHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class HomeViewModel : ViewModel() {
    var userName by mutableStateOf("Usuário")
        private set

    var locationName by mutableStateOf("LOCALIZAÇÃO · BioVision")
        private set

    var observationLocationName by mutableStateOf<String?>(null)
        private set

    var todayStatistics by mutableStateOf(TodaySpeciesStatistics())
        private set

    var personalSpeciesCount by mutableStateOf(0)
        private set

    var foundSpeciesList by mutableStateOf<List<FoundSpecies>>(emptyList())
        private set

    var totalFoundSpeciesCount by mutableStateOf(0)
        private set

    private var locationHelper: LocationHelper? = null
    private var locationJob: Job? = null
    private var personalDiscoveriesJob: Job? = null
    private var localStatisticsJob: Job? = null
    private var foundSpeciesJob: Job? = null
    private var foundCountJob: Job? = null

    fun initLocation(context: Context) {
        initStatistics(context)
        observePersonalDiscoveries(context)
        refreshUser(context)
        if (locationHelper == null) {
            locationHelper = LocationHelper(context.applicationContext)
            updateLocation()
        }
    }

    private fun initStatistics(context: Context) {
        val app = context.applicationContext as? br.edu.iffar.biovision.BioVisionApplication ?: return
        if (localStatisticsJob == null) {
            localStatisticsJob = viewModelScope.launch {
                app.todaySpeciesRepository.statistics.collect { statistics ->
                    todayStatistics = statistics
                }
            }
        }
        if (foundSpeciesJob == null) {
            foundSpeciesJob = viewModelScope.launch {
                app.todaySpeciesRepository.foundSpecies.collect { list ->
                    foundSpeciesList = list
                }
            }
        }
        if (foundCountJob == null) {
            foundCountJob = viewModelScope.launch {
                app.todaySpeciesRepository.totalFoundCount.collect { count ->
                    totalFoundSpeciesCount = count
                    personalSpeciesCount = count
                }
            }
        }
        refreshStatistics(context)
    }

    private fun observePersonalDiscoveries(context: Context) {
        val app = context.applicationContext as? br.edu.iffar.biovision.BioVisionApplication ?: return
        personalDiscoveriesJob?.cancel()
        personalDiscoveriesJob = viewModelScope.launch {
            app.userDiscoveryRepository.discoveries.collect { discoveries ->
                if (discoveries.size > totalFoundSpeciesCount) {
                    totalFoundSpeciesCount = discoveries.size
                    personalSpeciesCount = discoveries.size
                }
            }
        }
    }

    fun refreshStatistics(context: Context) {
        val app = context.applicationContext as? br.edu.iffar.biovision.BioVisionApplication ?: return
        viewModelScope.launch {
            try {
                app.todaySpeciesRepository.refresh()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun refreshUser(context: Context) {
        userName = LocalUserSettings(context).name() ?: "Usuário"
    }

    fun updateLocation() {
        val helper = locationHelper ?: return
        if (locationJob?.isActive == true) return
        locationJob = viewModelScope.launch {
            val locationData = helper.getCurrentLocationDetails()
            if (locationData != null) {
                observationLocationName = locationData.toFullString()
                locationName = "${locationData.toCityOnly()} · BioVision"
            }
        }
    }
}
