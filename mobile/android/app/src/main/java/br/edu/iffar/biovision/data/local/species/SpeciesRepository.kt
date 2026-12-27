package br.edu.iffar.biovision.data.local.species

import kotlinx.coroutines.flow.Flow

class SpeciesRepository(private val dao: SpeciesDao) {
    val allSpecies: Flow<List<SpeciesEntity>> = dao.observeAll()

    suspend fun count(): Int = dao.count()

    suspend fun search(query: String): List<SpeciesEntity> =
        if (query.isBlank()) emptyList() else dao.search(query.trim())

    suspend fun findByScientificName(scientificName: String): SpeciesEntity? =
        dao.findByScientificName(scientificName)
}
