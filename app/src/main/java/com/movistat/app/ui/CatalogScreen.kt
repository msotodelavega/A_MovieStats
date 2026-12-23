package com.movistat.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.navigationBarsPadding
import com.movistat.app.MEDIUMS
import com.movistat.app.todayEpochDay
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.CatalogState
import com.movistat.app.Movie
import com.movistat.app.MovistatViewModel
import com.movistat.app.Tmdb
import com.movistat.app.TmdbException
import com.movistat.app.TmdbItem
import com.movistat.app.TmdbPerson
import com.movistat.app.Viewing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.LocalDate

private val SORTS = listOf(
    "popularity.desc" to "Más populares",
    "vote_average.desc" to "Mejor calificadas",
    "primary_release_date.desc" to "Más recientes",
    "title.asc" to "A → Z",
    "title.desc" to "Z → A",
)

/** TMDB solo permite recorrer 500 páginas (10 000 resultados) por consulta. */
private const val MAX_PAGES = 500
private val MODES = listOf("Película", "Actor / actriz", "Director")

/** Nombres cortos de las listas para que quepan juntas en pantalla. */
private val TAB_LABELS = listOf("Recientes", "Populares", "Próximos", "Todas")

private val FULL_WIDTH: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

private const val TMDB_API_URL = "https://www.themoviedb.org/settings/api"

/** Orden local para las filmografías (TMDB las devuelve sin ordenar). */
private fun sortLocal(items: List<TmdbItem>, idx: Int): List<TmdbItem> = when (idx) {
    1 -> items.filter { it.votes >= 50 }.sortedByDescending { it.rating }
    2 -> {
        val today = LocalDate.now().toString()
        items.filter { it.date.isNotBlank() && it.date <= today }.sortedByDescending { it.date }
    }
    3 -> items.sortedBy { it.title.lowercase() }
    4 -> items.sortedByDescending { it.title.lowercase() }
    else -> items.sortedByDescending { it.popularity }
}

/**
 * Catálogo (TMDB, siempre al día): cartelera, populares, estrenos y mejor calificadas en
 * cuadrícula de pósters; búsqueda por título, actor o director; filtros por año y género.
 * Al tocar una película se abre el registro rápido ("Marcar como vista").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(
    vm: MovistatViewModel,
    onPicked: () -> Unit,
    onManual: () -> Unit,
    onOpenExisting: (Long) -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val s = vm.catalog
    val key by vm.apiKey.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val watch by vm.watchlist.collectAsStateWithLifecycle()
    val feedback = LocalFeedback.current
    val scope = rememberCoroutineScope()

    var showKeyDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var sheetMovie by remember { mutableStateOf<Movie?>(if (vm.quickOpen) vm.draft.value else null) }

    val year = s.yearText.takeIf { it.length == 4 }?.toIntOrNull()
    val genres = s.genres
    val region by vm.region.collectAsStateWithLifecycle()
    val minVotes by vm.minVotes.collectAsStateWithLifecycle()
    val filtersActive = year != null || genres.isNotEmpty() || s.providers.isNotEmpty() || s.decade != null || s.country != null || s.length != 0
    val activeCount = listOf(year != null, genres.isNotEmpty(), s.providers.isNotEmpty(), s.decade != null, s.country != null, s.length != 0, s.hideSeen, s.mode != 0).count { it }
    val browsing = s.mode == 0 && s.query.isBlank() && !filtersActive
    val seenIds = remember(entries) { entries.orEmpty().mapNotNull { it.movie.tmdbId }.toHashSet() }
    val shown = if (s.hideSeen) s.results.filter { it.id !in seenIds } else s.results

    /** Resultado de pedir una "página lógica": ítems, última página de TMDB consumida y si quedan más. */
    class Fetched(val items: List<TmdbItem>, val page: Int, val more: Boolean)

    suspend fun fetchMovies(p: Int): Fetched {
        // Se leen los filtros actuales del estado (no los capturados al componer).
        val year = s.yearText.takeIf { it.length == 4 }?.toIntOrNull()
        val genres = s.genres
        val filtersActive = year != null || genres.isNotEmpty() || s.providers.isNotEmpty() || s.decade != null || s.country != null || s.length != 0
        if (s.query.isNotBlank()) {
            // La búsqueda de TMDB no filtra por género: se filtra aquí y se piden
            // más páginas hasta reunir resultados suficientes.
            val acc = mutableListOf<TmdbItem>()
            var page = p
            var more = true
            while (true) {
                val raw = Tmdb.search(key, s.query.trim(), year, page)
                acc += raw.filter { it.genreIds.containsAll(genres) }
                more = raw.size >= 20 && page < MAX_PAGES
                if (!more || acc.size >= 12 || page - p >= 5) break
                page++
            }
            return Fetched(acc, page, more)
        }
        val raw = when {
            filtersActive -> Tmdb.discover(key, year, genres, SORTS[s.sortIdx].first, p, s.providers, vm.region.value, s.decade, s.country, vm.minVotes.value, s.length)
            else -> when (val kind = Tmdb.LISTS[s.tab].first) {
                "all" -> Tmdb.discover(key, null, emptySet(), SORTS[s.sortIdx].first, p)
                "recent" -> Tmdb.recent(key, p)
                else -> Tmdb.list(key, kind, p)
            }
        }
        return Fetched(raw, p, raw.isNotEmpty() && p < MAX_PAGES)
    }

    // Texto que viene del buscador de "Vistas" ("Buscar en el catálogo").
    LaunchedEffect(Unit) {
        vm.clearDraft()
        vm.filterSeed?.let { f ->
            vm.filterSeed = null
            s.changeMode(0)
            s.query = ""
            s.yearText = ""
            s.providers = emptySet()
            s.genres = f.genre?.let { setOf(it) } ?: emptySet()
            s.decade = f.decade
            s.country = f.country
        }
        val seedMode = vm.searchSeedMode
        vm.searchSeedMode = 0
        val seed = vm.consumeSeed()
        if (seed.isNotBlank()) {
            s.changeMode(seedMode)
            s.query = seed
            if (seedMode != 0) {
                // Desde Estadísticas: sin filtros previos y abriendo a la persona elegida.
                s.yearText = ""
                s.genres = emptySet()
                s.providers = emptySet()
                s.autoPick = true
            }
        }
    }

    LaunchedEffect(s.people) {
        if (s.autoPick && s.people.isNotEmpty() && s.person == null) {
            s.autoPick = false
            val name = s.query.trim()
            s.person = s.people.firstOrNull { it.name.equals(name, ignoreCase = true) && (s.mode != 2 || it.department == "Directing") }
                ?: s.people.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: s.people.first()
        }
    }

    // Carga de la primera página cuando cambia la búsqueda o los filtros.
    LaunchedEffect(key, s.mode, s.query, s.yearText, s.genres, s.providers, s.decade, s.country, s.length, region, minVotes, s.sortIdx, s.tab, s.person, s.retryTick) {
        if (key.isBlank()) return@LaunchedEffect
        val sig = listOf(key, s.mode, s.query, s.yearText, s.genres, s.providers, s.decade, s.country, s.length, region, minVotes, s.sortIdx, s.tab, s.person?.id, s.retryTick)
        if (sig == s.loadedSig) return@LaunchedEffect
        if (s.query.isNotBlank() || s.yearText.isNotEmpty()) delay(400)
        s.generation++ // invalida cualquier "cargar más" en curso de la búsqueda anterior
        s.loading = true
        s.error = null
        s.page = 1
        try {
            if (s.mode == 0) {
                val r = fetchMovies(1)
                s.results = r.items
                s.page = r.page
                s.canMore = r.more
            } else {
                s.canMore = false
                val p = s.person
                if (p == null) {
                    s.results = emptyList()
                    s.people = if (s.query.isBlank()) emptyList() else Tmdb.searchPeople(key, s.query.trim())
                    if (s.people.isEmpty()) s.autoPick = false
                } else {
                    s.people = emptyList()
                    s.results = sortLocal(
                        Tmdb.personMovies(key, p.id, s.mode == 2)
                            .filter { (year == null || it.year == year) && it.genreIds.containsAll(genres) &&
                                (s.decade == null || (it.year ?: 0) / 10 * 10 == s.decade) },
                        s.sortIdx,
                    )
                }
            }
            s.loadedSig = sig
            s.grid.scrollToItem(0)
        } catch (e: TmdbException) {
            s.results = emptyList()
            s.people = emptyList()
            s.error = e.message
        } finally {
            s.loading = false
        }
    }

    // Carga automática de la siguiente página al acercarse al final.
    // Se usa snapshotFlow: si "loading" fuera clave de un LaunchedEffect, al ponerlo en true
    // el efecto se reiniciaba y cancelaba su propia petición, y nunca cargaba más.
    val nearEnd by remember {
        derivedStateOf {
            val info = s.grid.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 9
        }
    }
    LaunchedEffect(key) {
        if (key.isBlank()) return@LaunchedEffect
        snapshotFlow { nearEnd && s.canMore && !s.loading && s.mode == 0 }
            .filter { it }
            .collect {
                val gen = s.generation
                s.loading = true
                try {
                    val more = fetchMovies(s.page + 1)
                    if (gen == s.generation) {
                        s.page = more.page
                        s.results = (s.results + more.items).distinctBy { it.id }
                        s.canMore = more.more
                    }
                } catch (e: TmdbException) {
                    if (gen == s.generation) {
                        s.error = e.message
                        s.canMore = false
                    }
                } finally {
                    if (gen == s.generation) s.loading = false
                }
            }
    }

    val selecting = s.selected.isNotEmpty()
    var batchDialog by remember { mutableStateOf(false) }
    var galleryDialog by remember { mutableStateOf(false) }
    var creatingGallery by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var batchProgress by remember { mutableStateOf<Int?>(null) }
    BackHandler(enabled = selecting) { s.selected.clear() }

    fun toggleSelect(item: TmdbItem) {
        if (item.id in s.selected) s.selected.remove(item.id) else s.selected[item.id] = item
    }

    fun runBatch(asSeen: Boolean, date: Long, precision: Int, medium: String) {
        val items = s.selected.values.toList()
        scope.launch {
            batchProgress = 0
            val r = vm.addBatch(items, asSeen, date, precision, medium) { batchProgress = it }
            batchProgress = null
            s.selected.clear()
            val what = if (asSeen) "a Vistas" else "a Por ver"
            val msg = buildString {
                append("${r.added} agregadas $what")
                if (r.skipped > 0) append(" · ${r.skipped} ya estaban")
                if (r.failed > 0) append(" · ${r.failed} fallaron")
            }
            if (asSeen && r.createdIds.isNotEmpty()) feedback.show(msg, "Deshacer") { vm.undoBatch(r.createdIds) } else feedback.show(msg)
        }
    }

    fun pick(item: TmdbItem) {
        if (picking) return
        val existing = entries.orEmpty().firstOrNull { it.movie.tmdbId == item.id }
        if (existing != null) {
            onOpenExisting(existing.movie.id)
            return
        }
        scope.launch {
            picking = true
            try {
                vm.buildDraft(item.id)
                sheetMovie = vm.draft.value
                vm.quickOpen = sheetMovie != null
            } catch (e: TmdbException) {
                feedback.show(e.message ?: "No se pudo cargar la película.")
            }
            picking = false
        }
    }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("${s.selected.size} seleccionadas", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { s.selected.clear() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancelar la selección")
                        }
                    },
                    actions = {
                        IconButton(onClick = { galleryDialog = true }) {
                            Icon(Icons.Filled.Share, contentDescription = "Crear galería para estados de WhatsApp o Instagram")
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text("Catálogo", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Ajustes")
                        }
                    },
                )
            }
        },
        bottomBar = if (selecting) {
            {
                androidx.compose.material3.Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(onClick = { batchDialog = true }, modifier = Modifier.weight(1f)) { Text("Agregar a Vistas") }
                        OutlinedButton(
                            onClick = { runBatch(false, 0L, 0, "") },
                            modifier = Modifier.weight(1f),
                        ) { Text("A Por ver") }
                    }
                }
            }
        } else bottomBar,
    ) { pad ->
        if (key.isBlank()) {
            Column(
                Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KeyCard { vm.saveApiKey(it) }
                OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
                    Text("Agregar una película manualmente")
                }
                Attribution()
            }
        } else {
            Column(Modifier.padding(pad).fillMaxSize()) {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = s.query,
                        onValueChange = { s.query = it; if (s.mode != 0) s.person = null },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (s.query.isNotEmpty()) {
                                    IconButton(onClick = { s.query = ""; if (s.mode != 0) s.person = null }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Borrar el texto")
                                    }
                                }
                                BadgedBox(badge = { if (activeCount > 0) Badge { Text(activeCount.toString()) } }) {
                                    IconButton(onClick = { showFilters = true }) {
                                        Icon(Icons.Filled.FilterList, contentDescription = "Filtros")
                                    }
                                }
                            }
                        },
                        placeholder = {
                            Text(
                                when (s.mode) {
                                    0 -> "Buscar película por título…"
                                    1 -> "Nombre del actor o actriz…"
                                    else -> "Nombre del director…"
                                },
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (browsing) {
                        // Las cuatro listas caben siempre en una sola fila.
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            Tmdb.LISTS.forEachIndexed { i, list ->
                                FilterChip(
                                    selected = s.tab == i,
                                    onClick = { s.tab = i },
                                    label = {
                                        Text(
                                            TAB_LABELS.getOrElse(i) { list.second },
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.fillMaxWidth(),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (s.hideSeen) ClosableChip("Ocultando vistas") { vm.setHideSeen(false) }
                        // Con "Todas" se elige el orden en una fila aparte.
                        if (Tmdb.LISTS[s.tab].first == "all") {
                            DropdownChip(
                                label = "Orden: " + SORTS[s.sortIdx].second,
                                options = SORTS.map { it.second },
                            ) { s.sortIdx = it }
                        }
                    } else LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s.mode != 0) {
                            item { ClosableChip("Buscar por: ${MODES[s.mode]}") { s.changeMode(0) } }
                        }
                        if (s.hideSeen) item { ClosableChip("Ocultando vistas") { vm.setHideSeen(false) } }
                        if (year != null) item { ClosableChip("Año $year") { s.yearText = "" } }
                        genres.forEach { g ->
                            item {
                                val name = Tmdb.GENRES.firstOrNull { it.id == g }?.name ?: "Género"
                                ClosableChip(name) { s.genres = s.genres - g }
                            }
                        }
                        s.providers.forEach { id ->
                            item { ClosableChip(s.providerNames[id] ?: "Plataforma") { s.providers = s.providers - id } }
                        }
                        s.decade?.let { d -> item { ClosableChip("Década ${d}s") { s.decade = null } } }
                        if (s.length != 0) item { ClosableChip(if (s.length == 1) "Largometrajes" else "Cortometrajes") { s.length = 0 } }
                        s.country?.let { c ->
                            item {
                                val name = remember(c) { java.util.Locale("", c).getDisplayCountry(java.util.Locale("es")) }
                                ClosableChip("País: $name") { s.country = null }
                            }
                        }
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = s.grid,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (s.loading || picking) item(span = FULL_WIDTH) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    s.error?.let { msg ->
                        item(span = FULL_WIDTH) {
                            androidx.compose.material3.Card(
                                colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(msg, color = MaterialTheme.colorScheme.onErrorContainer)
                                    Button(onClick = { s.retryTick++ }) { Text("Reintentar") }
                                }
                            }
                        }
                    }

                    val chosen = s.person
                    if (s.mode != 0 && chosen != null) {
                        item(span = FULL_WIDTH) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    (if (s.mode == 2) "Dirigidas por " else "Películas de ") + chosen.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { s.person = null }) { Text("Cambiar") }
                            }
                        }
                    }
                    if (s.mode != 0 && chosen == null) {
                        if (s.query.isBlank()) {
                            item(span = FULL_WIDTH) {
                                Text(
                                    "Escribe el nombre y elige a la persona para ver todas sus películas.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(s.people, key = { "p${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { p ->
                            PersonCard(p) { s.person = p }
                        }
                        if (!s.loading && s.error == null && s.query.isNotBlank() && s.people.isEmpty()) {
                            item(span = FULL_WIDTH) {
                                Text("No se encontró a \"${s.query}\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        if (!s.loading && s.error == null && shown.isEmpty() && !s.canMore) {
                            item(span = FULL_WIDTH) {
                                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Sin resultados.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (filtersActive || s.hideSeen) {
                                            OutlinedButton(onClick = { s.clearFilters(); vm.setHideSeen(false) }) { Text("Quitar filtros") }
                                        }
                                        OutlinedButton(onClick = onManual) { Text("Agregar manualmente") }
                                    }
                                }
                            }
                        }
                        items(shown, key = { it.id }) { movie ->
                            val seen = movie.id in seenIds
                            MovieTile(
                                movie, seen, watch.any { it.tmdbId == movie.id },
                                selected = movie.id in s.selected,
                                onLongClick = { toggleSelect(movie) },
                            ) { if (selecting) toggleSelect(movie) else pick(movie) }
                        }
                    }
                    if (s.page >= MAX_PAGES && !s.canMore) {
                        item(span = FULL_WIDTH) {
                            Text(
                                "Llegaste al límite de TMDB (10 000 películas por lista). " +
                                    "Para ver más, filtra por año o género, o busca por título, actor o director.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item(span = FULL_WIDTH) {
                        OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
                            Text("No la encuentro: agregar manualmente")
                        }
                    }
                    item(span = FULL_WIDTH) { Attribution() }
                }
            }
        }
    }

    if (galleryDialog) {
        GalleryDialog(
            count = s.selected.size,
            defaultTitle = "Quiero ver",
            onDismiss = { galleryDialog = false },
            onCreate = { title, grid ->
                galleryDialog = false
                // Películas del catálogo (aún sin registrar): se muestran con su póster, título y año.
                // Si ya la tienes registrada se usa tu registro (con tu nota y reseña).
                val chosen = s.selected.values.map { t ->
                    entries.orEmpty().firstOrNull { it.movie.tmdbId == t.id } ?: com.movistat.app.MovieEntry(
                        Movie(
                            title = t.title, year = t.year,
                            posterPath = t.posterPath?.let { p -> "${Tmdb.IMAGE_BASE}w500$p" },
                        ),
                        emptyList(),
                    )
                }
                scope.launch {
                    creatingGallery = true
                    runCatching { ShareCard.shareGallery(context, chosen, title, grid) }
                    creatingGallery = false
                    s.selected.clear()
                }
            },
        )
    }
    if (batchDialog) {
        BatchSeenDialog(
            count = s.selected.size,
            onConfirm = { date, precision, medium -> batchDialog = false; runBatch(true, date, precision, medium) },
            onDismiss = { batchDialog = false },
        )
    }
    if (creatingGallery) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Creando imágenes…") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        )
    }
    batchProgress?.let { done ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Agregando películas…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(progress = { done.toFloat() / maxOf(1, s.selected.size) }, modifier = Modifier.fillMaxWidth())
                    Text("$done de ${s.selected.size}")
                }
            },
        )
    }
    if (showKeyDialog) {
        KeyDialog(current = key, onSave = { vm.saveApiKey(it) }, onDismiss = { showKeyDialog = false })
    }
    if (showSettings) {
        SettingsSheet(vm, onKey = { showKeyDialog = true }, onDismiss = { showSettings = false })
    }
    if (showFilters) {
        FiltersSheet(s, key, region, vm.regionLabel(region), vm::setHideSeen) { showFilters = false }
    }
    sheetMovie?.let { m ->
        MovieQuickAdd(
            vm = vm,
            movie = m,
            onFull = {
                sheetMovie = null
                vm.quickOpen = false
                onPicked()
            },
            onClose = {
                sheetMovie = null
                vm.quickOpen = false
                vm.clearDraft()
            },
        )
    }
}

/** Campo desplegable de un filtro: muestra el resumen y abre una lista (con casillas si [keepOpen]). */
@Composable
private fun SelectField(
    title: String,
    summary: String,
    options: List<Pair<Int, String>>,
    isSelected: (Int) -> Boolean,
    keepOpen: Boolean,
    onPick: (Int) -> Unit,
    onClear: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onClear != null) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Quitar selección") },
                    onClick = { onClear(); if (!keepOpen) open = false },
                )
            }
            options.forEach { (id, name) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(name) },
                    leadingIcon = if (keepOpen) {
                        { androidx.compose.material3.Checkbox(checked = isSelected(id), onCheckedChange = null) }
                    } else if (isSelected(id)) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = { onPick(id); if (!keepOpen) open = false },
                )
            }
        }
    }
}

@Composable
private fun ClosableChip(label: String, onClose: () -> Unit) {
    FilterChip(
        selected = true,
        onClick = onClose,
        label = { Text(label) },
        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Quitar filtro $label", modifier = Modifier.size(16.dp)) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FiltersSheet(s: CatalogState, key: String, region: String, regionName: String, onHideSeen: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var platforms by remember(region) { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    LaunchedEffect(key, region) {
        if (key.isBlank()) return@LaunchedEffect
        try {
            platforms = Tmdb.providerList(key, region)
            s.providerNames = s.providerNames + platforms.toMap()
        } catch (e: TmdbException) {
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Filtros", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            Text("Buscar por", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MODES.forEachIndexed { i, m ->
                    FilterChip(selected = s.mode == i, onClick = { s.changeMode(i) }, label = { Text(m) })
                }
            }

            val yearOptions = remember { (java.time.LocalDate.now().year + 1 downTo 1888).map { it to it.toString() } }
            SelectField(
                title = "Año",
                summary = if (s.yearText.isBlank()) "Todos" else s.yearText,
                options = yearOptions,
                isSelected = { it.toString() == s.yearText },
                keepOpen = false,
                onPick = { s.yearText = it.toString() },
                onClear = { s.yearText = "" },
            )

            SelectField(
                title = "Género (se piden todos los que elijas)",
                summary = if (s.genres.isEmpty()) "Todos" else Tmdb.GENRES.filter { it.id in s.genres }.joinToString(", ") { it.name },
                options = Tmdb.GENRES.map { it.id to it.name },
                isSelected = { it in s.genres },
                keepOpen = true,
                onPick = { s.genres = if (it in s.genres) s.genres - it else s.genres + it },
                onClear = { s.genres = emptySet() },
            )

            val decadeOptions = remember { (2020 downTo 1880 step 10).map { it to "${it}s" } }
            SelectField(
                title = "Década",
                summary = s.decade?.let { "${it}s" } ?: "Todas",
                options = decadeOptions,
                isSelected = { it == s.decade },
                keepOpen = false,
                onPick = { s.decade = it },
                onClear = { s.decade = null },
            )

            val lengthNames = listOf("Todas", "Largometrajes (más de 40 min)", "Cortometrajes (40 min o menos)")
            SelectField(
                title = "Duración",
                summary = lengthNames[s.length],
                options = lengthNames.mapIndexed { i, n -> i to n },
                isSelected = { it == s.length },
                keepOpen = false,
                onPick = { s.length = it },
                onClear = { s.length = 0 },
            )

            val countryOptions = remember { Tmdb.countryList() }
            SelectField(
                title = "País de origen",
                summary = countryOptions.firstOrNull { it.first == s.country }?.second ?: "Todos",
                options = countryOptions.mapIndexed { i, c -> i to c.second },
                isSelected = { countryOptions[it].first == s.country },
                keepOpen = false,
                onPick = { s.country = countryOptions[it].first },
                onClear = { s.country = null },
            )

            SelectField(
                title = "Plataforma en $regionName (cualquiera de las que elijas)",
                summary = when {
                    s.providers.isNotEmpty() -> s.providers.joinToString(", ") { s.providerNames[it] ?: "…" }
                    platforms.isEmpty() -> "Cargando…"
                    else -> "Todas"
                },
                options = platforms,
                isSelected = { it in s.providers },
                keepOpen = true,
                onPick = { s.providers = if (it in s.providers) s.providers - it else s.providers + it },
                onClear = { s.providers = emptySet() },
            )
            Text(
                "Plataforma: solo lo incluido en la suscripción o gratis; no se aplica al buscar por texto. El país se cambia en Ajustes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SelectField(
                title = "Orden (al explorar por filtros o por persona)",
                summary = SORTS[s.sortIdx].second,
                options = SORTS.mapIndexed { i, o -> i to o.second },
                isSelected = { it == s.sortIdx },
                keepOpen = false,
                onPick = { s.sortIdx = it },
                onClear = null,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ocultar las películas que ya vi", modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(checked = s.hideSeen, onCheckedChange = { onHideSeen(it) })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { s.clearFilters(); onHideSeen(false) },
                    modifier = Modifier.weight(1f),
                ) { Text("Limpiar") }
                Button(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Listo") }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun MovieTile(item: TmdbItem, seen: Boolean, watching: Boolean, selected: Boolean = false, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    Column(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box {
            Poster(
                item.posterPath?.let { "${Tmdb.IMAGE_BASE}w342$it" },
                Modifier.fillMaxWidth().aspectRatio(2f / 3f),
            )
            if (selected) {
                Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)))
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Seleccionada",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(6.dp),
                )
            }
            if (item.rating > 0 && item.votes > 0) {
                Text(
                    "★ " + String.format(java.util.Locale.US, "%.1f", item.rating / 2.0),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .background(Color.Black.copy(alpha = 0.65f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            if (watching && !seen) {
                Icon(
                    Icons.Filled.Bookmark,
                    contentDescription = "En Por ver",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .background(Color.White, CircleShape)
                        .padding(2.dp),
                )
            }
            if (seen) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Ya la viste",
                    tint = Color(0xFF2E7D32),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .background(Color.White, CircleShape),
                )
            }
        }
        Text(
            item.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        item.year?.let {
            Text(it.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PersonCard(person: TmdbPerson, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Poster(
                person.profilePath?.let { "${Tmdb.IMAGE_BASE}w185$it" },
                Modifier.width(56.dp).height(72.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(person.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (person.department.isNotBlank()) {
                    Text(
                        person.department,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Attribution() {
    Text(
        "Datos de películas proporcionados por TMDB. Esta app usa la API de TMDB pero no está avalada ni certificada por TMDB.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Primer uso: guía paso a paso con atajos para abrir TMDB y pegar la clave. */
@Composable
private fun KeyCard(onSave: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("Conecta el catálogo (una sola vez)")
            Text(
                "Para ver las películas siempre actualizadas necesitas una clave gratuita de TMDB:\n" +
                    "1. Entra en TMDB y crea una cuenta.\n" +
                    "2. Solicita una clave de API (uso personal).\n" +
                    "3. Cópiala y pégala aquí.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(
                onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TMDB_API_URL))) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Abrir themoviedb.org") }
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("Clave de TMDB") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { clipboard.getText()?.text?.let { value = it.trim() } }) { Text("Pegar") }
                Button(onClick = { onSave(value.trim()) }, enabled = value.isNotBlank()) { Text("Guardar clave") }
            }
        }
    }
}

@Composable
private fun KeyDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(current) }
    var visible by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clave de TMDB") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("API Key o token de lectura") },
                    singleLine = true,
                    visualTransformation = if (visible) androidx.compose.ui.text.input.VisualTransformation.None
                        else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { visible = !visible }) { Text(if (visible) "Ocultar" else "Ver") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { clipboard.getText()?.text?.let { value = it.trim() } }) {
                    Text("Pegar del portapapeles")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value.trim()); onDismiss() }, enabled = value.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Pregunta la fecha y el medio comunes para agregar varias películas a Vistas a la vez. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchSeenDialog(count: Int, onConfirm: (Long, Int, String) -> Unit, onDismiss: () -> Unit) {
    var today by remember { mutableStateOf(true) }
    var medium by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agregar $count películas a Vistas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Fecha en que las viste", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = today, onClick = { today = true }, label = { Text("Hoy") })
                    FilterChip(selected = !today, onClick = { today = false }, label = { Text("Sin fecha") })
                }
                Text("Medio", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = medium.isEmpty(), onClick = { medium = "" }, label = { Text("Sin especificar") })
                    MEDIUMS.forEach { m -> FilterChip(selected = medium == m, onClick = { medium = m }, label = { Text(m) }) }
                }
                Text(
                    "Las que ya tengas registradas se omiten. Después puedes calificarlas una por una.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(if (today) todayEpochDay() else 0L, 0, medium) }) { Text("Agregar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
