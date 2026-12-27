package br.edu.iffar.biovision.data.local.species

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SpeciesDao {
    @Query("SELECT * FROM especie ORDER BY especie COLLATE NOCASE")
    fun observeAll(): Flow<List<SpeciesEntity>>

    @Query("SELECT COUNT(*) FROM especie")
    suspend fun count(): Int

    @Query(
        """
        SELECT * FROM especie
        WHERE especie LIKE '%' || :query || '%'
           OR nomes LIKE '%' || :query || '%'
        ORDER BY especie COLLATE NOCASE
        LIMIT 50
        """
    )
    suspend fun search(query: String): List<SpeciesEntity>

    @Query(
        """
        SELECT * FROM especie 
        WHERE LOWER(REPLACE(especie, '_', ' ')) = LOWER(REPLACE(:scientificName, '_', ' '))
           OR especie = :scientificName
        LIMIT 1
        """
    )
    suspend fun findByScientificName(scientificName: String): SpeciesEntity?
}
