package br.edu.iffar.biovision.data.local.species

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(tableName = "especie", primaryKeys = ["especie"])
data class SpeciesEntity(
    @ColumnInfo(name = "especie") val scientificName: String,
    val imagem: String?,
    val reino: String,
    val filo: String,
    val classe: String,
    val ordem: String,
    val familia: String,
    val genero: String,
    val habitat: String,
    @ColumnInfo(name = "im_habitat") val habitatImage: String?,
    val morfologia: String,
    @ColumnInfo(name = "im_morfologia") val morphologyImage: String?,
    val reproducao: String,
    val conservacao: String,
    @ColumnInfo(name = "im_conservacao") val conservationImage: String?,
    @ColumnInfo(name = "carac_reino") val kingdomDescription: String?,
    @ColumnInfo(name = "im_reino") val kingdomImage: String?,
    val nomes: String,
    @ColumnInfo(name = "carac_filo") val phylumDescription: String?,
    @ColumnInfo(name = "im_filo") val phylumImage: String?,
    @ColumnInfo(name = "carac_classe") val classDescription: String?,
    @ColumnInfo(name = "im_classe") val classImage: String?,
    @ColumnInfo(name = "carac_ordem") val orderDescription: String?,
    @ColumnInfo(name = "im_ordem") val orderImage: String?,
    @ColumnInfo(name = "title_imagem") val imageTitle: String?,
    @ColumnInfo(name = "title_im_habitat") val habitatImageTitle: String?,
    @ColumnInfo(name = "title_im_morfologia") val morphologyImageTitle: String?
)
