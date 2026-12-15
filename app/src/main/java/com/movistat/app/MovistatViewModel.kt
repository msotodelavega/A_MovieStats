package com.movistat.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import androidx.room.withTransaction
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

    // "Ocultar vistas" arranca siempre apagado: no se recuerda entre aperturas de la app.
    val catalog = CatalogState().also { prefs.edit().remove("hide_seen").apply() }

    fun setHideSeen(v: Boolean) {
        catalog.hideSeen = v
    }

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

    /** Con qué se busca el texto anterior: 0 = película, 1 = actor, 2 = director. */
    var searchSeedMode: Int = 0

    /** Género, década o país con el que se abre el catálogo (viene de Estadísticas). */
    var filterSeed: FilterSeed? = null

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
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // ---- Registro rápido: lo escrito sobrevive a cerrar la hoja o girar la pantalla ----

    class QuickState {
        var rating by androidx.compose.runtime.mutableIntStateOf(0)
        var date by androidx.compose.runtime.mutableLongStateOf(todayEpochDay())
        var precision by androidx.compose.runtime.mutableIntStateOf(0)
        var minute by androidx.compose.runtime.mutableIntStateOf(-1)
        var now by androidx.compose.runtime.mutableStateOf(true)
        var medium by androidx.compose.runtime.mutableStateOf("Cine")
        var place by androidx.compose.runtime.mutableStateOf("")
    }

    private val quickStates = HashMap<Long, QuickState>()
    fun quickState(tmdbId: Long): QuickState = quickStates.getOrPut(tmdbId) { QuickState() }
    fun clearQuickState(tmdbId: Long) { quickStates.remove(tmdbId) }

    /** true mientras la hoja de registro rápido está abierta: si la pantalla se recrea, se vuelve a abrir. */
    var quickOpen: Boolean = false

    // ---- Mínimo de votos al ordenar por nota ----

    val minVotesOptions = listOf(0, 10, 25, 50, 100, 300)
    private val _minVotes = MutableStateFlow(prefs.getInt("min_votes", 0))
    val minVotes: StateFlow<Int> = _minVotes

    fun setMinVotes(v: Int) {
        prefs.edit().putInt("min_votes", v).apply()
        _minVotes.value = v
    }

    // ---- Dónde verla ----

    /** País para las plataformas: el de la región del teléfono (por defecto Colombia). */
    val regions = listOf("CO", "MX", "AR", "CL", "PE", "EC", "VE", "UY", "BO", "PY", "CR", "PA", "DO", "GT", "ES", "US")
    fun regionLabel(code: String): String = java.util.Locale("", code).getDisplayCountry(java.util.Locale("es")).replaceFirstChar { it.uppercase() }

    private val _region = MutableStateFlow(prefs.getString("region", "CO").orEmpty().ifBlank { "CO" })
    val region: StateFlow<String> = _region
    private val providerCache = java.util.concurrent.ConcurrentHashMap<Pair<String, Long>, Providers>()

    fun setRegion(code: String) {
        prefs.edit().putString("region", code).apply()
        _region.value = code
    }

    /** Plataformas de una película en tu país (con caché en memoria). null si no se pudo consultar. */
    suspend fun providersFor(tmdbId: Long): Providers? {
        val country = _region.value
        providerCache[country to tmdbId]?.let { return it }
        val key = _apiKey.value
        if (key.isBlank()) return null
        return try {
            (Tmdb.providers(key, tmdbId, country) ?: Providers(country, emptyList(), emptyList(), emptyList(), emptyList()))
                .also { providerCache[country to tmdbId] = it }
        } catch (e: TmdbException) {
            null
        }
    }

    // ---- Copia automática semanal ----

    data class AutoBackup(val folder: String? = null, val lastMillis: Long = 0, val error: String? = null, val running: Boolean = false)

    private fun loadAutoBackup() = AutoBackup(
        folder = prefs.getString("auto_backup_name", null),
        lastMillis = prefs.getLong("auto_backup_last", 0),
        error = prefs.getString("auto_backup_error", null),
    )

    private val _autoBackup = MutableStateFlow(loadAutoBackup())
    val autoBackup: StateFlow<AutoBackup> = _autoBackup

    /** Elige (o cambia) la carpeta de las copias automáticas y hace una copia de inmediato. */
    fun setAutoBackupFolder(tree: Uri) {
        val ctx = getApplication<Application>()
        try {
            ctx.contentResolver.takePersistableUriPermission(
                tree,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) {
            _autoBackup.value = _autoBackup.value.copy(error = "No se pudo usar esa carpeta.")
            return
        }
        val name = android.net.Uri.decode(tree.lastPathSegment.orEmpty()).substringAfterLast(':').ifBlank { "Carpeta elegida" }
        prefs.edit().putString("auto_backup_tree", tree.toString()).putString("auto_backup_name", name)
            .putLong("auto_backup_last", 0).remove("auto_backup_error").apply()
        _autoBackup.value = loadAutoBackup()
        runAutoBackup(force = true)
    }

    fun disableAutoBackup() {
        val tree = prefs.getString("auto_backup_tree", null)
        if (tree != null) {
            try {
                getApplication<Application>().contentResolver.releasePersistableUriPermission(
                    Uri.parse(tree),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (e: Exception) {
            }
        }
        prefs.edit().remove("auto_backup_tree").remove("auto_backup_name").remove("auto_backup_last").remove("auto_backup_error").apply()
        _autoBackup.value = AutoBackup()
    }

    /** Hace la copia si hay carpeta elegida y pasaron 7 días desde la última (o si se fuerza). */
    fun runAutoBackup(force: Boolean = false) {
        val treeStr = prefs.getString("auto_backup_tree", null) ?: return
        if (_autoBackup.value.running) return
        val last = prefs.getLong("auto_backup_last", 0)
        val weekMs = 7L * 24 * 60 * 60 * 1000
        if (!force && System.currentTimeMillis() - last < weekMs) return
        if (entries.value.isNullOrEmpty()) return
        _autoBackup.value = _autoBackup.value.copy(running = true, error = null)
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) {
                try {
                    val ctx = getApplication<Application>()
                    val cr = ctx.contentResolver
                    val tree = Uri.parse(treeStr)
                    val treeDoc = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        tree, android.provider.DocumentsContract.getTreeDocumentId(tree),
                    )
                    val name = "MovieStats-auto-${java.time.LocalDate.now()}-${System.currentTimeMillis() % 100000}.zip"
                    val doc = android.provider.DocumentsContract.createDocument(cr, treeDoc, "application/zip", name)
                        ?: error("No se pudo crear el archivo")
                    Backup.export(ctx, dao, doc)
                    // Conserva solo las 4 copias automáticas más recientes.
                    val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                        tree, android.provider.DocumentsContract.getTreeDocumentId(tree),
                    )
                    val found = ArrayList<Pair<String, Uri>>()
                    cr.query(
                        children,
                        arrayOf(
                            android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        ),
                        null, null, null,
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val n = c.getString(1).orEmpty()
                            if ((n.startsWith("MovieStats-auto-") || n.startsWith("MoviStats-auto-")) && n.endsWith(".zip")) {
                                found += n to android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                            }
                        }
                    }
                    found.sortedByDescending { it.first }.drop(4).forEach { (_, u) ->
                        try { android.provider.DocumentsContract.deleteDocument(cr, u) } catch (e: Exception) { }
                    }
                    null
                } catch (e: Exception) {
                    "No se pudo guardar la copia automática. Vuelve a elegir la carpeta."
                }
            }
            if (err == null) {
                prefs.edit().putLong("auto_backup_last", System.currentTimeMillis()).remove("auto_backup_error").apply()
            } else {
                prefs.edit().putString("auto_backup_error", err).apply()
            }
            _autoBackup.value = loadAutoBackup()
        }
    }

    // ---- Recomendaciones ("Para ti") ----

    data class RecsState(
        val loading: Boolean = false,
        val progress: String = "",
        val items: List<Rec> = emptyList(),
        val error: String? = null,
        val loaded: Boolean = false,
    )

    private val _recs = MutableStateFlow(RecsState())
    val recs: StateFlow<RecsState> = _recs
    private var recsJob: kotlinx.coroutines.Job? = null
    private var recRound = 0

    private val _hiddenRecs = MutableStateFlow(
        prefs.getStringSet("rec_hidden", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
    )
    val hiddenRecs: StateFlow<Set<Long>> = _hiddenRecs

    /** Calcula las recomendaciones. Sin [force], solo la primera vez. */
    fun loadRecs(force: Boolean = false) {
        val list = entries.value ?: return
        if (_apiKey.value.isBlank()) return
        if (!force && (_recs.value.loaded || _recs.value.loading)) return
        if (force) recRound++
        recsJob?.cancel()
        recsJob = viewModelScope.launch {
            _recs.value = _recs.value.copy(loading = true, error = null, progress = "Analizando tus gustos…")
            try {
                val exclude = list.mapNotNull { it.movie.tmdbId }.toSet() +
                    watchlist.value.map { it.tmdbId } + _hiddenRecs.value
                val items = withContext(Dispatchers.Default) {
                    Recommender.recommend(_apiKey.value, list, exclude, recRound) { p ->
                        _recs.value = _recs.value.copy(progress = p)
                    }
                }
                _recs.value = RecsState(items = items, loaded = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: TmdbException) {
                _recs.value = _recs.value.copy(loading = false, error = e.message, loaded = true)
            } catch (e: Exception) {
                _recs.value = _recs.value.copy(loading = false, error = "No se pudieron calcular las recomendaciones.", loaded = true)
            }
        }
    }

    /** "No me interesa": no vuelve a recomendarse. */
    fun hideRec(tmdbId: Long) {
        val s = _hiddenRecs.value + tmdbId
        _hiddenRecs.value = s
        prefs.edit().putStringSet("rec_hidden", s.map { it.toString() }.toSet()).apply()
    }

    fun clearHiddenRecs() {
        _hiddenRecs.value = emptySet()
        prefs.edit().remove("rec_hidden").apply()
    }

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
                        dao.insertMovie(movie.copy(addedAt = System.currentTimeMillis()))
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
                                    v?.let { formatViewing(it) }.orEmpty(),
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
     * Importa el historial de MoviesFad (`movies_watched.csv` y/o `movies_reviews.csv`, juntos o por
     * separado). Cada película nueva se completa con TMDB (géneros, director, reparto, duración,
     * país, póster). Si ya la importaste antes, solo se refrescan su fecha, medio, calificación y
     * reseña. Las películas que registraste tú a mano no se tocan.
     */
    fun importMoviesFad(uris: List<Uri>) {
        if (_import.value?.running == true || uris.isEmpty()) return
        val key = _apiKey.value
        if (key.isBlank()) {
            _import.value = ImportState(running = false, message = "Primero pega tu clave de TMDB (Catálogo → ajustes).")
            return
        }
        _import.value = ImportState()
        importJob = viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                try { FadImport.read(getApplication(), uris) } catch (e: Exception) { null }
            }
            if (items.isNullOrEmpty()) {
                _import.value = ImportState(running = false, message = "Los archivos no parecen ser movies_watched.csv ni movies_reviews.csv de MoviesFad.")
                return@launch
            }
            val byTmdb = dao.getMovies().filter { it.tmdbId != null }.associateBy { it.tmdbId!! }.toMutableMap()
            val viewingsOf = dao.getViewings().groupBy { it.movieId }.toMutableMap()
            _import.value = ImportState(total = items.size, undated = items.count { it.day == 0L })

            val lock = Mutex()
            val permits = kotlinx.coroutines.sync.Semaphore(4)
            var abort: String? = null


            suspend fun finishOne(add: Int = 0, upd: Int = 0, skip: Int = 0, fail: Int = 0) {
                _import.value = _import.value?.let {
                    it.copy(
                        done = it.done + 1, added = it.added + add, updated = it.updated + upd,
                        skipped = it.skipped + skip, failed = it.failed + fail,
                    )
                }
            }

            /** Película ya registrada: solo se refresca si vino de una importación anterior. */
            suspend fun refresh(item: FadItem, movie: Movie) {
                val mine = viewingsOf[movie.id].orEmpty().firstOrNull { it.notes.startsWith(FAD_MARK) }
                if (mine == null) {
                    finishOne(skip = 1)
                    return
                }
                var changed = false
                val newView = mine.copy(dateEpochDay = item.day, datePrecision = item.precision, minuteOfDay = item.minute, medium = item.medium, place = item.place, notes = FAD_MARK)
                if (newView != mine) {
                    dao.updateViewing(newView)
                    viewingsOf[movie.id] = viewingsOf[movie.id].orEmpty().map { if (it.id == mine.id) newView else it }
                    changed = true
                }
                val rating = FadImport.toRating(item.percent)
                val newMovie = movie.copy(
                    rating = if (movie.rating == 0 && rating > 0) rating else movie.rating,
                    review = if (movie.review.isBlank() && item.review.isNotBlank()) item.review else movie.review,
                    addedAt = if (movie.addedAt == 0L && item.createdAt > 0) item.createdAt else movie.addedAt,
                )
                if (newMovie != movie) {
                    dao.updateMovie(newMovie)
                    byTmdb[item.tmdbId] = newMovie
                    changed = true
                }
                if (changed) finishOne(upd = 1) else finishOne(skip = 1)
            }

            suspend fun process(item: FadItem) {
                if (abort != null) return
                lock.withLock { byTmdb[item.tmdbId] }?.let { existing ->
                    lock.withLock { refresh(item, existing) }
                    return
                }
                var attempt = 0
                var details: TmdbDetails? = null
                while (details == null) {
                    try {
                        details = Tmdb.details(key, item.tmdbId)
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
                    title = d.movie.title.ifBlank { item.name },
                    rating = FadImport.toRating(item.percent),
                    review = item.review,
                    posterPath = d.posterPath?.let { "${Tmdb.IMAGE_BASE}w500$it" },
                    addedAt = item.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                )
                lock.withLock {
                    val already = byTmdb[item.tmdbId]
                    if (already != null) {
                        refresh(item, already)
                    } else {
                        dao.deleteWatch(item.tmdbId)
                        val id = dao.insertMovie(movie)
                        val view = Viewing(
                            movieId = id, dateEpochDay = item.day, datePrecision = item.precision, minuteOfDay = item.minute,
                            medium = item.medium, place = item.place, notes = FAD_MARK,
                        )
                        view.copy(id = dao.insertViewing(view)).let { viewingsOf[id] = listOf(it) }
                        byTmdb[item.tmdbId] = movie.copy(id = id)
                        finishOne(add = 1)
                    }
                }
            }

            kotlinx.coroutines.coroutineScope {
                items.map { item -> async { permits.withPermit { process(item) } } }.awaitAll()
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

    suspend fun previewBackup(uri: Uri): BackupPreview? = withContext(Dispatchers.IO) {
        try {
            Backup.preview(getApplication(), dao, uri)
        } catch (e: Exception) {
            null
        }
    }

    private fun safetyFile() = java.io.File(getApplication<Application>().filesDir, "copia-antes-de-reemplazar.zip")

    /**
     * Restaura una copia: fusionando (agrega lo que falta) o reemplazando todo. Antes de reemplazar
     * se guarda una copia interna de lo actual, para poder deshacerlo.
     */
    fun restoreBackup(uri: Uri, replace: Boolean = false, onDone: (RestoreResult?) -> Unit) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                try {
                    val app = getApplication<Application>() as MovistatApp
                    if (replace) Backup.export(app, dao, Uri.fromFile(safetyFile()))
                    app.db.withTransaction { Backup.restore(app, dao, uri, replace) }
                } catch (e: Exception) {
                    null
                }
            }
            onDone(r)
        }
    }

    /** Vuelve a lo que había justo antes del último "Reemplazar todo". */
    fun undoReplace(onDone: (RestoreResult?) -> Unit) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                try {
                    val f = safetyFile()
                    if (!f.exists()) return@withContext null
                    val app = getApplication<Application>() as MovistatApp
                    app.db.withTransaction { Backup.restore(app, dao, Uri.fromFile(f), replace = true) }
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
    private var voiceBackfilling = false

    /** Marca qué actores de las películas registradas antes son solo voz; una consulta por película. */
    fun backfillVoices() {
        val key = _apiKey.value
        if (key.isBlank() || voiceBackfilling) return
        val done = prefs.getStringSet("voice_done", emptySet()).orEmpty().toMutableSet()
        val todo = entries.value.orEmpty().map { it.movie }.filter { it.tmdbId != null && it.tmdbId.toString() !in done }
        if (todo.isEmpty()) return
        voiceBackfilling = true
        viewModelScope.launch {
            var n = 0
            try {
                for (m in todo) {
                    try {
                        val voices = Tmdb.voiceActors(key, m.tmdbId!!)
                        val current = dao.getMovie(m.id) ?: continue
                        if (voices.isNotEmpty()) dao.updateMovie(current.copy(voiceActors = voices.joinToString(", ")))
                        done += m.tmdbId.toString()
                        if (++n % 20 == 0) prefs.edit().putStringSet("voice_done", done).apply()
                    } catch (e: TmdbException) {
                        if (e.message.orEmpty().contains("(404)")) done += m.tmdbId.toString() else break
                    }
                }
            } finally {
                prefs.edit().putStringSet("voice_done", done).apply()
                voiceBackfilling = false
            }
        }
    }

    private var kwBackfilling = false

    /** Rellena los temas (palabras clave de TMDB) de las películas registradas antes; una consulta por película. */
    fun backfillKeywords() {
        val key = _apiKey.value
        if (key.isBlank() || kwBackfilling) return
        val done = prefs.getStringSet("kw_done", emptySet()).orEmpty().toMutableSet()
        val todo = entries.value.orEmpty().map { it.movie }.filter { it.tmdbId != null && it.keywords.isBlank() && it.tmdbId.toString() !in done }
        if (todo.isEmpty()) return
        kwBackfilling = true
        viewModelScope.launch {
            var n = 0
            try {
                for (m in todo) {
                    try {
                        val kws = Tmdb.keywords(key, m.tmdbId!!)
                        val current = dao.getMovie(m.id) ?: continue
                        if (kws.isNotEmpty()) dao.updateMovie(current.copy(keywords = Tmdb.encodeKeywords(kws)))
                        done += m.tmdbId.toString()
                        if (++n % 20 == 0) prefs.edit().putStringSet("kw_done", done).apply()
                    } catch (e: TmdbException) {
                        if (e.message.orEmpty().contains("(404)")) done += m.tmdbId.toString() else break
                    }
                }
            } finally {
                prefs.edit().putStringSet("kw_done", done).apply()
                kwBackfilling = false
            }
        }
    }

    private val collectionCache = mutableMapOf<Long, TmdbCollection>()

    /** Colección de TMDB (en caché); guarda también cuántas películas estrenadas tiene. */
    suspend fun collection(id: Long): TmdbCollection? {
        collectionCache[id]?.let { return it }
        val key = _apiKey.value
        if (key.isBlank()) return null
        return try {
            Tmdb.collection(key, id).also {
                collectionCache[id] = it
                prefs.edit().putInt("colsize_$id", it.released).apply()
            }
        } catch (e: TmdbException) {
            null
        }
    }

    fun collectionSize(id: Long): Int = collectionCache[id]?.released ?: prefs.getInt("colsize_$id", 0)

    fun backfillDetails() {
        val key = _apiKey.value
        if (key.isBlank() || backfilling) return
        val done = prefs.getStringSet("backfilled_ids3", emptySet()).orEmpty().toMutableSet()
        val todo = entries.value.orEmpty().map { it.movie }.filter { it.tmdbId != null && it.tmdbId.toString() !in done }
        if (todo.isEmpty()) return
        backfilling = true
        viewModelScope.launch {
            try {
                for (m in todo) {
                    try {
                        val d = Tmdb.details(key, m.tmdbId!!).movie
                        val current = dao.getMovie(m.id) ?: continue
                        val have = current.actors.splitTags()
                        val extra = d.actors.splitTags().filter { n -> have.none { it.equals(n, ignoreCase = true) } }
                        dao.updateMovie(
                            current.copy(
                                country = d.country.ifBlank { current.country },
                                altTitle = d.altTitle.ifBlank { current.altTitle },
                                collectionId = d.collectionId,
                                collectionName = d.collectionName,
                                keywords = d.keywords.ifBlank { current.keywords },
                                voiceActors = d.voiceActors.ifBlank { current.voiceActors },
                                actors = (have + extra).joinToString(", "),
                            ),
                        )
                        done += m.tmdbId.toString()
                        prefs.edit().putStringSet("backfilled_ids3", done).apply()
                    } catch (e: TmdbException) {
                        val msg = e.message.orEmpty()
                        if (msg.contains("(404)")) {
                            // La película ya no existe en TMDB: no volver a intentarlo.
                            done += m.tmdbId.toString()
                            prefs.edit().putStringSet("backfilled_ids3", done).apply()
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
    private var retitling = false

    /**
     * Una sola vez por película: pone el título en español latinoamericano (es-MX), como lo trae TMDB ahora.
     * No toca nada más. Si la película no existe en TMDB, se omite.
     */
    fun retitleLatam() {
        val key = _apiKey.value
        if (key.isBlank() || retitling) return
        val done = prefs.getStringSet("titles_mx_ids", emptySet()).orEmpty().toMutableSet()
        val todo = entries.value.orEmpty().map { it.movie }.filter { it.tmdbId != null && it.tmdbId.toString() !in done }
        if (todo.isEmpty()) return
        retitling = true
        viewModelScope.launch {
            try {
                val byId = dao.getMovies().associateBy { it.id }
                val pending = ArrayList<Movie>()
                suspend fun flush() {
                    if (pending.isEmpty()) return
                    // Un solo guardado por lote: así la app no se recalcula por cada película.
                    (getApplication<Application>() as MovistatApp).db.withTransaction {
                        pending.forEach { dao.updateMovie(it) }
                    }
                    pending.clear()
                    prefs.edit().putStringSet("titles_mx_ids", done.toSet()).apply()
                }
                for (m in todo) {
                    try {
                        val title = Tmdb.details(key, m.tmdbId!!).movie.title
                        val current = byId[m.id]
                        if (current != null && title.isNotBlank() && title != current.title) pending += current.copy(title = title)
                        done += m.tmdbId.toString()
                        if (pending.size >= 50) flush()
                    } catch (e: TmdbException) {
                        if (e.message.orEmpty().contains("(404)")) done += m.tmdbId.toString() else break
                    }
                }
                flush()
                prefs.edit().putStringSet("titles_mx_ids", done.toSet()).apply()
            } finally {
                retitling = false
            }
        }
    }

    private fun csvCell(s: String): String = "\"" + s.replace("\"", "\"\"") + "\""
}
