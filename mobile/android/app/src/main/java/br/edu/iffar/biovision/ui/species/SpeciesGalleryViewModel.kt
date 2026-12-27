package br.edu.iffar.biovision.ui.species

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.data.local.species.SpeciesEntity
import br.edu.iffar.biovision.data.local.species.SpeciesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class SpeciesGalleryViewModel(
    repository: SpeciesRepository
) : ViewModel() {
    val speciesList: StateFlow<List<SpeciesEntity>> = repository.allSpecies.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    companion object {
        fun factory(repository: SpeciesRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(SpeciesGalleryViewModel::class.java)) {
                        return SpeciesGalleryViewModel(repository) as T
                    }
                    throw IllegalArgumentException("ViewModel desconhecida: ${modelClass.name}")
                }
            }
    }
}
