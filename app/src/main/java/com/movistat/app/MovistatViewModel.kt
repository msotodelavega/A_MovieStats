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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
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

    /** Ruta remota (TMDB) del póster de la película del borrador, para guardarla en "Por ver". */
    var draftRemotePoster: String? = null
        private set

    /** Descarga los datos completos de TMDB y el póster, y deja el borrador listo para el formulario. */
    suspend fun buildDraft(tmdbId: Long) {
        val d = Tmdb.details(_apiKey.value, tmdbId)
        draftRemotePoster = d.posterPath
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

    /** Películas guardadas para ver más adelante. */
    val watchlist: StateFlow<List<WatchItem>> =
        dao.observeWatch().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addToWatchlist(movie: Movie, remotePoster: String?) {
        val id = movie.tmdbId ?: return
        viewModelScope.launch {
            dao.insertWatch(WatchItem(id, movie.title, movie.year, remotePoster, todayEpochDay()))
        }
    }

    fun removeFromWatchlist(tmdbId: Long) {
        viewModelScope.launch { dao.deleteWatch(tmdbId) }
    }

    /** Qué hizo el último guardado de cada película, para que "Deshacer" solo revierta eso. */
    private class SaveRecord(val createdMovie: Boolean, val viewingId: Long?, val watch: WatchItem?)

    private val saves = HashMap<Long, SaveRecord>()
    private val saveLock = Mutex()

    /**
     * Guarda la película y su primera visualización. Si la película de TMDB ya está registrada
     * no se duplica: solo se agrega la visualización (y un doble toque no repite nada).
     */
    fun saveMovie(movie: Movie, firstViewing: Viewing?, onSaved: (Long) -> Unit) {
        viewModelScope.launch {
            saveLock.withLock {
                var created = false
                var watchRemoved: WatchItem? = null
                val id = if (movie.id == 0L) {
                    val tmdb = movie.tmdbId
                    if (tmdb != null) {
                        watchRemoved = dao.getWatch().firstOrNull { it.tmdbId == tmdb }
                        dao.deleteWatch(tmdb) // ya la viste: sale de "Por ver"
                    }
                    val existing = tmdb?.let { t -> dao.getMovies().firstOrNull { it.tmdbId == t } }
                    if (existing != null) {
                        existing.id
                    } else {
                        created = true
                        dao.insertMovie(movie)
                    }
                } else {
                    dao.updateMovie(movie)
                    movie.id
                }
                var viewingId: Long? = null
                if (firstViewing != null) {
                    val repeated = !created && dao.getViewings().any {
                        it.movieId == id && it.dateEpochDay == firstViewing.dateEpochDay && it.medium == firstViewing.medium
                    }
                    if (!repeated) viewingId = dao.insertViewing(firstViewing.copy(movieId = id))
                }
                if (created || viewingId != null) saves[id] = SaveRecord(created, viewingId, watchRemoved)
                onSaved(id)
            }
        }
    }

    /** Deshace el último guardado: borra la película si se creó, o solo la visualización agregada. */
    fun undoSave(movieId: Long) {
        viewModelScope.launch {
            saveLock.withLock {
                val r = saves.remove(movieId) ?: return@withLock
                if (r.createdMovie) {
                    dao.getMovies().firstOrNull { it.id == movieId }?.let { dao.deleteMovie(it) }
                    r.watch?.let { dao.insertWatch(it) } // vuelve a "Por ver"
                } else {
                    r.viewingId?.let { vid -> dao.getViewings().firstOrNull { it.id == vid }?.let { dao.deleteViewing(it) } }
                }
            }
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

    private val _import = MutableStateFlow<ImportState?>(null)

    /** Avance de la importación desde MoviesFad (null = no hay ninguna). */
    val importState: StateFlow<ImportState?> = _import
    private var importJob: kotlinx.coroutines.Job? = null

    fun hideImport() {
        _import.value = _import.value?.copy(visible = false)
    }

    fun closeImport() {
        _import.value = null
    }

    fun cancelImport() {
        importJob?.cancel()
        _import.value = _import.value?.copy(running = false, visible = true, message = "Importación cancelada. Lo ya importado se conserva; puedes volver a importar y continuará donde quedó.")
    }

    /**
     * Importa el historial de `movies_reviews.csv` (MoviesFad): por cada película pide sus datos
     * completos a TMDB (géneros, director, reparto, duración, país, póster) y la guarda con su
     * calificación y reseña. Las que ya están registradas se omiten, así que se puede repetir.
     */
    fun importMoviesFad(uri: Uri) {
        if (_import.value?.running == true) return
        val key = _apiKey.value
        if (key.isBlank()) {
            _import.value = ImportState(running = false, message = "Primero pega tu clave de TMDB (Catálogo → ajustes).")
            return
        }
        _import.value = ImportState()
        importJob = viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) {
                try { FadImport.read(getApplication(), uri) } catch (e: Exception) { null }
            }
            if (rows.isNullOrEmpty()) {
                _import.value = ImportState(running = false, message = "El archivo no parece ser movies_reviews.csv de MoviesFad.")
                return@launch
            }
            val existing = dao.getMovies().mapNotNull { it.tmdbId }.toMutableSet()
            _import.value = ImportState(total = rows.size)

            val lock = Mutex()
            val permits = kotlinx.coroutines.sync.Semaphore(4)
            var abort: String? = null

            suspend fun finishOne(add: Int = 0, skip: Int = 0, fail: Int = 0) {
                _import.value = _import.value?.let {
                    it.copy(done = it.done + 1, added = it.added + add, skipped = it.skipped + skip, failed = it.failed + fail)
                }
            }

            suspend fun process(row: FadRow) {
                if (abort != null) return
                if (lock.withLock { row.tmdbId in existing }) {
                    finishOne(skip = 1)
                    return
                }
                var attempt = 0
                var details: TmdbDetails? = null
                while (details == null) {
                    try {
                        details = Tmdb.details(key, row.tmdbId)
                    } catch (e: TmdbException) {
                        val msg = e.message.orEmpty()
                        when {
                            msg.contains("(404)") -> { finishOne(fail = 1); return }
                            msg.contains("clave") || msg.contains("Sin conexión") -> { abort = msg; return }
                            attempt++ < 4 -> kotlinx.coroutines.delay(1500L * attempt) // 429 u otro error pasajero
                            else -> { finishOne(fail = 1); return }
                        }
                    }
                }
                val d = checkNotNull(details)
                val movie = d.movie.copy(
                    title = d.movie.title.ifBlank { row.name },
                    rating = FadImport.toRating(row.percent),
                    review = row.review,
                    posterPath = d.posterPath?.let { "${Tmdb.IMAGE_BASE}w500$it" },
                )
                lock.withLock {
                    if (row.tmdbId in existing) {
                        finishOne(skip = 1)
                    } else {
                        dao.deleteWatch(row.tmdbId)
                        val id = dao.insertMovie(movie)
                        dao.insertViewing(
                            Viewing(
                                movieId = id,
                                dateEpochDay = row.day ?: todayEpochDay(),
                                medium = "Otro",
                                notes = "Importada de MoviesFad",
                            ),
                        )
                        existing += row.tmdbId
                        finishOne(add = 1)
                    }
                }
            }

            kotlinx.coroutines.coroutineScope {
                rows.map { row -> async { permits.withPermit { process(row) } } }.awaitAll()
            }
            val s = _import.value ?: return@launch
            _import.value = s.copy(
                running = false,
                visible = true,
                message = abort?.let { "Se detuvo: $it Lo ya importado se conserva; vuelve a importar para continuar." },
            )
        }
    }

    fun exportBackup(uri: Uri, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    Backup.export(getApplication(), dao, uri)
                    true
                } catch (e: Exception) {
                    false
                }
            }
            onDone(ok)
        }
    }

    fun restoreBackup(uri: Uri, onDone: (RestoreResult?) -> Unit) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                try {
                    Backup.restore(getApplication(), dao, uri)
                } catch (e: Exception) {
                    null
                }
            }
            onDone(r)
        }
    }

    /**
     * Completa, una sola vez por película, los datos nuevos (país y reparto ampliado) de las
     * películas que se registraron antes de que la app los guardara. No toca nada más.
     */
    fun backfillDetails() {
        val key = _apiKey.value
        if (key.isBlank() || backfilling) return
        val done = prefs.getStringSet("backfilled_ids", emptySet()).orEmpty().toMutableSet()
        val todo = entries.value.orEmpty().map { it.movie }.filter { it.tmdbId != null && it.country.isBlank() && it.tmdbId.toString() !in done }
        if (todo.isEmpty()) return
        backfilling = true
        viewModelScope.launch {
            try {
                for (m in todo) {
                    try {
                        val d = Tmdb.details(key, m.tmdbId!!).movie
                        val current = dao.getMovies().firstOrNull { it.id == m.id } ?: continue
                        val have = current.actors.splitTags()
                        val extra = d.actors.splitTags().filter { n -> have.none { it.equals(n, ignoreCase = true) } }
                        dao.updateMovie(
                            current.copy(
                                country = d.country,
                                actors = (have + extra).joinToString(", "),
                            ),
                        )
                        done += m.tmdbId.toString()
                        prefs.edit().putStringSet("backfilled_ids", done).apply()
                    } catch (e: TmdbException) {
                        val msg = e.message.orEmpty()
                        if (msg.contains("(404)")) {
                            // La película ya no existe en TMDB: no volver a intentarlo.
                            done += m.tmdbId.toString()
                            prefs.edit().putStringSet("backfilled_ids", done).apply()
                        } else {
                            break // sin conexión, clave inválida o TMDB caído: se reintenta otro día
                        }
                    }
                }
            } finally {
                backfilling = false
            }
        }
    }

    private var backfilling = false

    private fun csvCell(s: String): String = "\"" + s.replace("\"", "\"\"") + "\""
}
