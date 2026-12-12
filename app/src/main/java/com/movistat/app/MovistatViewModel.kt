package com.movistat.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.util.UUID

class MovistatViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = (app as MovistatApp).db.dao()
    private val prefs = app.getSharedPreferences("movistat", Context.MODE_PRIVATE)

    val catalog = CatalogState()

    private val _apiKey = MutableStateFlow(prefs.getString("tmdb_key", "").orEmpty())

    /** Clave de TMDB guardada en el teléfono (vacía si aún no se ha configurado). */
    val apiKey: StateFlow<String> = _apiKey

    fun saveApiKey(key: String) {
        val k = key.trim()
        prefs.edit().putString("tmdb_key", k).apply()
        _apiKey.value = k
    }

    /** Texto con el que se abre la búsqueda del catálogo (viene del buscador del Diario). */
    var searchSeed: String = ""

    fun consumeSeed(): String {
        val s = searchSeed
        searchSeed = ""
        return s
    }

    private val _draft = MutableStateFlow<Movie?>(null)

    /** Película elegida en TMDB que el formulario muestra ya rellenada. */
    val draft: StateFlow<Movie?> = _draft

    fun clearDraft() {
        _draft.value = null
    }

    /** Descarga los datos completos de TMDB y el póster, y deja el borrador listo para el formulario. */
    suspend fun buildDraft(tmdbId: Long) {
        val d = Tmdb.details(_apiKey.value, tmdbId)
        val local = d.posterPath?.let { downloadPoster("${Tmdb.IMAGE_BASE}w500$it") }
        _draft.value = d.movie.copy(posterPath = local)
    }

    private fun newPosterFile(): File {
        val dir = File(getApplication<Application>().filesDir, "posters").apply { mkdirs() }
        return File(dir, "${UUID.randomUUID()}.jpg")
    }

    private suspend fun downloadPoster(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val file = newPosterFile()
            URL(url).openStream().use { i -> file.outputStream().use { o -> i.copyTo(o) } }
            file.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    /** null mientras carga la base de datos. */
    val entries: StateFlow<List<MovieEntry>?> =
        combine(dao.observeMovies(), dao.observeViewings()) { movies, viewings ->
            val byMovie = viewings.groupBy { it.movieId }
            movies.map { m ->
                MovieEntry(m, byMovie[m.id].orEmpty().sortedByDescending { it.dateEpochDay })
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun saveMovie(movie: Movie, firstViewing: Viewing?, onSaved: (Long) -> Unit) {
        viewModelScope.launch {
            val id = if (movie.id == 0L) {
                dao.insertMovie(movie)
            } else {
                dao.updateMovie(movie)
                movie.id
            }
            if (firstViewing != null) dao.insertViewing(firstViewing.copy(movieId = id))
            onSaved(id)
        }
    }

    fun updateMovie(movie: Movie) {
        viewModelScope.launch { dao.updateMovie(movie) }
    }

    // El archivo del póster no se borra para poder deshacer la eliminación.
    fun deleteMovie(movie: Movie) {
        viewModelScope.launch { dao.deleteMovie(movie) }
    }

    fun deleteMovieById(id: Long) {
        entries.value?.firstOrNull { it.movie.id == id }?.movie?.let { deleteMovie(it) }
    }

    fun restoreMovie(entry: MovieEntry) {
        viewModelScope.launch {
            dao.insertMovie(entry.movie)
            entry.viewings.forEach { dao.insertViewing(it) }
        }
    }

    fun restoreViewing(viewing: Viewing) {
        viewModelScope.launch { dao.insertViewing(viewing) }
    }

    fun saveViewing(viewing: Viewing) {
        viewModelScope.launch {
            if (viewing.id == 0L) dao.insertViewing(viewing) else dao.updateViewing(viewing)
        }
    }

    fun deleteViewing(viewing: Viewing) {
        viewModelScope.launch { dao.deleteViewing(viewing) }
    }

    /** Copia la imagen elegida al almacenamiento de la app para no depender de permisos. */
    suspend fun importPoster(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val context = getApplication<Application>()
            val file = newPosterFile()
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
            input.use { i -> file.outputStream().use { o -> i.copyTo(o) } }
            file.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    fun exportCsv(uri: Uri, onDone: (Boolean) -> Unit) {
        val list = entries.value.orEmpty()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val out = getApplication<Application>().contentResolver.openOutputStream(uri)
                        ?: return@withContext false
                    out.bufferedWriter().use { w ->
                        w.write("﻿")
                        w.write("titulo,anio,director,generos,actores,duracion_min,calificacion,fecha_vista,lugar,medio,acompanantes,notas,resena\n")
                        list.sortedBy { it.movie.title.lowercase() }.forEach { e ->
                            val rows: List<Viewing?> = if (e.viewings.isEmpty()) listOf(null) else e.viewings
                            rows.forEach { v ->
                                val m = e.movie
                                val cols = listOf(
                                    m.title,
                                    m.year?.toString().orEmpty(),
                                    m.director,
                                    m.genres,
                                    m.actors,
                                    m.runtimeMin?.toString().orEmpty(),
                                    if (m.rating > 0) ratingText(m.rating) else "",
                                    v?.let { formatDay(it.dateEpochDay) }.orEmpty(),
                                    v?.place.orEmpty(),
                                    v?.medium.orEmpty(),
                                    v?.companions.orEmpty(),
                                    v?.notes.orEmpty(),
                                    m.review,
                                )
                                w.write(cols.joinToString(",") { csvCell(it) })
                                w.write("\n")
                            }
                        }
                    }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            onDone(ok)
        }
    }

    private fun csvCell(s: String): String = "\"" + s.replace("\"", "\"\"") + "\""
}
