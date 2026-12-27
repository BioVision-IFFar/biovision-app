package br.edu.iffar.biovision.data.local.species

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SpeciesEntity::class],
    version = 1,
    exportSchema = true
)
abstract class BioVisionDatabase : RoomDatabase() {
    abstract fun speciesDao(): SpeciesDao

    companion object {
        @Volatile
        private var instance: BioVisionDatabase? = null

        fun getInstance(context: Context): BioVisionDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BioVisionDatabase::class.java,
                    "biovision_species.db"
                )
                    .createFromAsset("databases/biovision_species.db")
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
