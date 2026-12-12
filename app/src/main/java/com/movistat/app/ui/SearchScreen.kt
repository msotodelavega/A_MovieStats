package com.movistat.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.MovistatViewModel
import com.movistat.app.Tmdb
import com.movistat.app.TmdbException
import com.movistat.app.TmdbItem
import com.movistat.app.TmdbPerson
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

private val SORTS = listOf(
    "popularity.desc" to "Más populares",
    "vote_average.desc" to "Mejor calificadas",
    "primary_release_date.desc" to "Más recientes",
)
private val MODES = listOf("Películas", "Actor / actriz", "Director")

/** Orden local para las filmografías (TMDB las devuelve sin ordenar). */
private fun sortLocal(items: List<TmdbItem>, idx: Int): List<TmdbItem> = when (idx) {
    1 -> items.filter { it.votes >= 50 }.sortedByDescending { it.rating }
    2 -> {
        val today = LocalDate.now().toString()
        items.filter { it.date.isNotBlank() && it.date <= today }.sortedByDescending { it.date }
    }
    else -> items.sortedByDescending { it.popularity }
}

/**
 * Catálogo de TMDB (siempre al día): buscar por título, por actor o por director,
 * filtrar por año y género, o explorar cartelera, estrenos y populares.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    vm: MovistatViewModel,
    onBack: () -> Unit,
    onPicked: () -> Unit,
    onManual: () -> Unit,
    onOpenExisting: (Long) -> Unit,
) {
    val key by vm.apiKey.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var mode by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf(vm.consumeSeed()) }
    var yearText by rememberSaveable { mutableStateOf("") }
    var genreIdState by rememberSaveable { mutableStateOf<Int?>(null) }
    var sortIdx by rememberSaveable { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editKey by remember { mutableStateOf(false) }

    var people by remember { mutableStateOf<List<TmdbPerson>>(emptyList()) }
    var person by remember { mutableStateOf<TmdbPerson?>(null) }
    var results by remember { mutableStateOf<List<TmdbItem>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var canMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }

    val year = yearText.takeIf { it.length == 4 }?.toIntOrNull()
    val genre = genreIdState
    val filtersActive = year != null || genre != null

    suspend fun fetchMovies(p: Int): List<TmdbItem> = when {
        query.isNotBlank() ->
            Tmdb.search(key, query.trim(), year, p).filter { genre == null || it.genreIds.contains(genre) }
        filtersActive -> Tmdb.discover(key, year, genre, SORTS[sortIdx].first, p)
        else -> Tmdb.list(key, Tmdb.LISTS[tab].first, p)
    }

    fun hasMore(r: List<TmdbItem>) = r.size >= 20 || (genre != null && query.isNotBlank() && r.isNotEmpty())

    LaunchedEffect(Unit) { vm.clearDraft() }

    LaunchedEffect(key, mode, query, yearText, genreIdState, sortIdx, tab, person) {
        if (key.isBlank()) return@LaunchedEffect
        if (query.isNotBlank() || yearText.isNotEmpty()) delay(400)
        loading = true
        error = null
        page = 1
        try {
            if (mode == 0) {
                val r = fetchMovies(1)
                results = r
                canMore = hasMore(r)
            } else {
                canMore = false
                val p = person
                if (p == null) {
                    results = emptyList()
                    people = if (query.isBlank()) emptyList() else Tmdb.searchPeople(key, query.trim())
                } else {
                    people = emptyList()
                    results = sortLocal(
                        Tmdb.personMovies(key, p.id, mode == 2)
                            .filter { (year == null || it.year == year) && (genre == null || it.genreIds.contains(genre)) },
                        sortIdx,
                    )
                }
            }
        } catch (e: TmdbException) {
            results = emptyList()
            people = emptyList()
            error = e.message
        }
        loading = false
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
            error = null
            try {
                vm.buildDraft(item.id)
                onPicked()
            } catch (e: TmdbException) {
                error = e.message
            }
            picking = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Catálogo de películas") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    if (key.isNotBlank()) {
                        IconButton(onClick = { editKey = !editKey }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Clave de TMDB")
                        }
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (key.isBlank() || editKey) {
                item { KeyCard(key) { vm.saveApiKey(it); editKey = false } }
            }
            if (key.isNotBlank()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MODES.size) { i ->
                            FilterChip(
                                selected = mode == i,
                                onClick = {
                                    mode = i
                                    person = null
                                    people = emptyList()
                                    results = emptyList()
                                },
                                label = { Text(MODES[i]) },
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; if (mode != 0) person = null },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        placeholder = {
                            Text(
                                when (mode) {
                                    0 -> "Título de la película…"
                                    1 -> "Nombre del actor o actriz…"
                                    else -> "Nombre del director…"
                                },
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            OutlinedTextField(
                                value = yearText,
                                onValueChange = { yearText = it.filter(Char::isDigit).take(4) },
                                label = { Text("Año") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(100.dp),
                            )
                        }
                        item {
                            val genreNames = listOf("Todos los géneros") + Tmdb.GENRES.map { it.name }
                            DropdownChip(
                                label = genre?.let { g -> Tmdb.GENRES.firstOrNull { it.id == g }?.name } ?: "Género",
                                options = genreNames,
                            ) { i -> genreIdState = if (i == 0) null else Tmdb.GENRES[i - 1].id }
                        }
                        if (mode != 0 || (query.isBlank() && filtersActive)) {
                            item {
                                DropdownChip(
                                    label = SORTS[sortIdx].second,
                                    options = SORTS.map { it.second },
                                ) { sortIdx = it }
                            }
                        }
                    }
                }
                if (mode == 0 && query.isBlank() && !filtersActive) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(Tmdb.LISTS.size) { i ->
                                FilterChip(
                                    selected = tab == i,
                                    onClick = { tab = i },
                                    label = { Text(Tmdb.LISTS[i].second) },
                                )
                            }
                        }
                    }
                }
                if (loading || picking) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                error?.let { msg ->
                    item { Text(msg, color = MaterialTheme.colorScheme.error) }
                }

                val chosen = person
                if (mode != 0 && chosen != null) {
                    item {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(
                                (if (mode == 2) "Dirigidas por " else "Películas de ") + chosen.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { person = null }) { Text("Cambiar") }
                        }
                    }
                }
                if (mode != 0 && chosen == null) {
                    if (query.isBlank()) {
                        item {
                            Text(
                                "Escribe el nombre y elige a la persona para ver todas sus películas.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(people, key = { "p${it.id}" }) { p -> PersonCard(p) { person = p } }
                    if (!loading && error == null && query.isNotBlank() && people.isEmpty()) {
                        item { Text("No se encontró a \"$query\".", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                } else {
                    if (!loading && error == null && results.isEmpty()) {
                        item {
                            Text(
                                if (query.isBlank() && !filtersActive && chosen == null) "Sin resultados." else "Sin resultados con esos filtros.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(results, key = { it.id }) { movie ->
                        val seen = entries.orEmpty().any { it.movie.tmdbId == movie.id }
                        ResultCard(movie, seen) { pick(movie) }
                    }
                    if (canMore && !loading) {
                        item {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        loading = true
                                        try {
                                            val more = fetchMovies(page + 1)
                                            page += 1
                                            results = (results + more).distinctBy { it.id }
                                            canMore = hasMore(more)
                                        } catch (e: TmdbException) {
                                            error = e.message
                                        }
                                        loading = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Cargar más") }
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
                        Text("No la encuentro: agregar manualmente")
                    }
                }
            }
            item {
                Text(
                    "Datos de películas proporcionados por TMDB. Esta app usa la API de TMDB pero no está avalada ni certificada por TMDB.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DropdownChip(label: String, options: List<String>, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onSelect(i) })
            }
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
private fun ResultCard(item: TmdbItem, seen: Boolean, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Poster(
                item.posterPath?.let { "${Tmdb.IMAGE_BASE}w154$it" },
                Modifier.width(56.dp).height(84.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    listOfNotNull(item.title, item.year?.let { "($it)" }).joinToString(" "),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.overview.isNotBlank()) {
                    Text(
                        item.overview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (seen) {
                    Text("Ya registrada", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun KeyCard(current: String, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(current) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("Conectar con TMDB")
            Text(
                "Para que MoviStat tenga siempre las películas actualizadas necesita una clave gratuita de TMDB:\n" +
                    "1. Crea una cuenta en themoviedb.org.\n" +
                    "2. Ve a Ajustes → API y solicita una clave (uso personal).\n" +
                    "3. Pega aquí la \"API Key\" o el \"Token de acceso de lectura\".",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("Clave de TMDB") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Box(Modifier.fillMaxWidth()) {
                Button(onClick = { onSave(value) }, enabled = value.isNotBlank()) { Text("Guardar clave") }
            }
        }
    }
}
