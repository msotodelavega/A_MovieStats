package com.movistat.app

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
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
    /** Países de producción, separados por comas (en español). */
    val country: String = "",
    /** Título original e inglés (solo para buscar). */
    val altTitle: String = "",
    /** Colección (saga) de TMDB a la que pertenece. */
    val collectionId: Long? = null,
    val collectionName: String = "",
    /** Palabras clave (temas) de TMDB: "id:nombre;id:nombre". */
    val keywords: String = "",
    /** Actores que figuran como voz ("(voice)" en TMDB); también están en [actors]. */
    val voiceActors: String = "",
    /** Cuándo se agregó a la app (epoch millis); 0 = se desconoce (películas anteriores). */
    val addedAt: Long = 0,
)

/** Película guardada para ver más adelante ("Por ver"). El póster es la ruta remota de TMDB. */
@Entity(tableName = "watchlist")
data class WatchItem(
    @PrimaryKey val tmdbId: Long,
    val title: String,
    val year: Int? = null,
    val posterPath: String? = null,
    val addedDay: Long,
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
    /** 0 = día exacto, 1 = solo mes y año (día = 1), 2 = solo año (día = 1 de enero). */
    val datePrecision: Int = 0,
    /** Hora de la vista en minutos desde medianoche (0..1439); -1 = sin hora. Solo con día exacto. */
    val minuteOfDay: Int = -1,
)

data class MovieEntry(val movie: Movie, val viewings: List<Viewing>) {
    val lastDay: Long get() = viewings.maxOfOrNull { it.dateEpochDay } ?: 0L

    val searchText: String
        get() = buildString {
            append(movie.title).append(' ')
            append(movie.altTitle).append(' ')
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

    @Query("SELECT * FROM movies")
    suspend fun getMovies(): List<Movie>

    @Query("SELECT * FROM movies WHERE id = :id")
    suspend fun getMovie(id: Long): Movie?

    @Query("SELECT * FROM viewings")
    suspend fun getViewings(): List<Viewing>

    @Query("SELECT * FROM watchlist ORDER BY addedDay DESC, title")
    fun observeWatch(): Flow<List<WatchItem>>

    @Query("SELECT * FROM watchlist")
    suspend fun getWatch(): List<WatchItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWatch(item: WatchItem)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWatchIfMissing(item: WatchItem)

    @Query("DELETE FROM watchlist WHERE tmdbId = :tmdbId")
    suspend fun deleteWatch(tmdbId: Long)

    @Query("DELETE FROM viewings")
    suspend fun deleteAllViewings()

    @Query("DELETE FROM movies")
    suspend fun deleteAllMovies()

    @Query("DELETE FROM watchlist")
    suspend fun deleteAllWatch()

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

@Database(entities = [Movie::class, Viewing::class, WatchItem::class], version = 10, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): MovieDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN tmdbId INTEGER")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN country TEXT NOT NULL DEFAULT ''")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS watchlist (" +
                "tmdbId INTEGER NOT NULL, title TEXT NOT NULL, year INTEGER, posterPath TEXT, " +
                "addedDay INTEGER NOT NULL, PRIMARY KEY(tmdbId))",
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE viewings ADD COLUMN datePrecision INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN addedAt INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN voiceActors TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN keywords TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN collectionId INTEGER")
        db.execSQL("ALTER TABLE movies ADD COLUMN collectionName TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movies ADD COLUMN altTitle TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE viewings ADD COLUMN minuteOfDay INTEGER NOT NULL DEFAULT -1")
    }
}

/** Palabras clave de la película como (id, nombre). */
fun Movie.keywordList(): List<Pair<Long, String>> =
    keywords.split(';').mapNotNull { p ->
        val id = p.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
        id to p.substringAfter(':')
    }

/** Reparto dividido en (actores en pantalla, actores de voz). */
fun Movie.castSplit(): Pair<List<String>, List<String>> {
    val voices = voiceActors.splitTags()
    val voiceSet = voices.map { it.lowercase() }.toSet()
    return actors.splitTags().filter { it.lowercase() !in voiceSet } to voices
}
