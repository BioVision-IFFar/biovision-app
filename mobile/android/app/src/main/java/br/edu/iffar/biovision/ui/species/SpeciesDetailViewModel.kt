package br.edu.iffar.biovision.ui.species

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import br.edu.iffar.biovision.data.local.species.SpeciesRepository
import br.edu.iffar.biovision.data.local.discovery.UserDiscoveryRepository
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class SpeciesDetailViewModel(
    private val repository: SpeciesRepository,
    discoveryRepository: UserDiscoveryRepository
) : ViewModel() {

    private val _speciesDetail = MutableStateFlow<SpeciesEntity?>(null)
    val speciesDetail: StateFlow<SpeciesEntity?> = _speciesDetail.asStateFlow()
    private val selectedScientificName = MutableStateFlow<String?>(null)

    val discovery: StateFlow<UserSpeciesDiscovery?> = discoveryRepository.discoveries
        .combine(selectedScientificName) { discoveries, scientificName ->
            if (scientificName == null) null else {
            discoveries.firstOrNull { it.scientificName.equals(scientificName, ignoreCase = true) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun loadSpecies(scientificName: String) {
        viewModelScope.launch {
            selectedScientificName.value = scientificName
            _speciesDetail.value = repository.findByScientificName(scientificName)
        }
    }

    companion object {
        fun factory(repository: SpeciesRepository, discoveryRepository: UserDiscoveryRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(SpeciesDetailViewModel::class.java)) {
                        return SpeciesDetailViewModel(repository, discoveryRepository) as T
                    }
                    throw IllegalArgumentException("ViewModel desconhecida: ${modelClass.name}")
                }
            }
    }
}
