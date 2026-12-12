package com.movistat.app

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Película registrada. Géneros y reparto se guardan separados por comas.
 * [rating] va de 0 a 10 (0 = sin calificar); cada punto es media estrella.
 */
@Entity(tableName = "movies")
data class Movie(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val year: Int? = null,
    val director: String = "",
    val genres: String = "",
    val actors: String = "",
    val runtimeMin: Int? = null,
    val posterPath: String? = null,
    val rating: Int = 0,
    val review: String = "",
    val favorite: Boolean = false,
    val tmdbId: Long? = null,
)

/** Una vez que se vio una película (puede haber varias por película). */
@Entity(
    tableName = "viewings",
    foreignKeys = [
        ForeignKey(
            entity = Movie::class,
            parentColumns = ["id"],
            childColumns = ["movieId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("movieId")],
)
data class Viewing(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val movieId: Long,
    val dateEpochDay: Long,
    val place: String = "",
    val medium: String = "Cine",
    val companions: String = "",
    val notes: String = "",
)

data class MovieEntry(val movie: Movie, val viewings: List<Viewing>) {
    val lastDay: Long get() = viewings.maxOfOrNull { it.dateEpochDay } ?: 0L

    val searchText: String
        get() = buildString {
            append(movie.title).append(' ')
            append(movie.director).append(' ')
            append(movie.actors).append(' ')
            append(movie.genres).append(' ')
            viewings.forEach { append(it.place).append(' ') }
        }
}

@Dao
interface MovieDao {
    @Query("SELECT * FROM movies")
    fun observeMovies(): Flow<List<Movie>>

    @Query("SELECT * FROM viewings")
    fun observeViewings(): Flow<List<Viewing>>

    @Insert
    suspend fun insertMovie(movie: Movie): Long

    @Update
    suspend fun updateMovie(movie: Movie)

    @Delete
    suspend fun deleteMovie(movie: Movie)

    @Insert
    suspend fun insertViewing(viewing: Viewing): Long

    @Update
    suspend fun updateViewing(viewing: Viewing)

    @Delete
    suspend fun deleteViewing(viewing: Viewing)
}

@Database(entities = [Movie::class, Viewing::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): MovieDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN tmdbId INTEGER")
    }
}
