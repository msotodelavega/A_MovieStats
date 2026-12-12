package com.movistat.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

private val FULL_WIDTH: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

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
 * Catálogo de películas (TMDB, siempre al día): cartelera, populares, estrenos y mejor
 * calificadas en cuadrícula de pósters; búsqueda por título, actor o director; filtros por
 * año y género. Al tocar una película se agrega a "Mis películas".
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
    val key by vm.apiKey.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var mode by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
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

    // Texto que viene del buscador de "Mis películas" ("Buscar en el catálogo").
    LaunchedEffect(Unit) {
        vm.clearDraft()
        val seed = vm.consumeSeed()
        if (seed.isNotBlank()) {
            mode = 0
            person = null
            query = seed
        }
    }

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
                title = { Text("Catálogo", fontWeight = FontWeight.Bold) },
                actions = {
                    if (key.isNotBlank()) {
                        IconButton(onClick = { editKey = !editKey }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Clave de TMDB")
                        }
                    }
                },
            )
        },
        bottomBar = bottomBar,
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (key.isBlank() || editKey) {
                item(span = FULL_WIDTH) { KeyCard(key) { vm.saveApiKey(it); editKey = false } }
            }
            if (key.isNotBlank()) {
                item(span = FULL_WIDTH) {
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
                item(span = FULL_WIDTH) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; if (mode != 0) person = null },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        placeholder = {
                            Text(
                                when (mode) {
                                    0 -> "Buscar película por título…"
                                    1 -> "Nombre del actor o actriz…"
                                    else -> "Nombre del director…"
                                },
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(span = FULL_WIDTH) {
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
                    item(span = FULL_WIDTH) {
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
                if (loading || picking) item(span = FULL_WIDTH) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                error?.let { msg ->
                    item(span = FULL_WIDTH) { Text(msg, color = MaterialTheme.colorScheme.error) }
                }

                val chosen = person
                if (mode != 0 && chosen != null) {
                    item(span = FULL_WIDTH) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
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
                        item(span = FULL_WIDTH) {
                            Text(
                                "Escribe el nombre y elige a la persona para ver todas sus películas.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(people, key = { "p${it.id}" }, span = { FULL_WIDTH() }) { p ->
                        PersonCard(p) { person = p }
                    }
                    if (!loading && error == null && query.isNotBlank() && people.isEmpty()) {
                        item(span = FULL_WIDTH) {
                            Text("No se encontró a \"$query\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    if (!loading && error == null && results.isEmpty()) {
                        item(span = FULL_WIDTH) {
                            Text("Sin resultados.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(results, key = { it.id }) { movie ->
                        val seen = entries.orEmpty().any { it.movie.tmdbId == movie.id }
                        MovieTile(movie, seen) { pick(movie) }
                    }
                    if (canMore && !loading) {
                        item(span = FULL_WIDTH) {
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
                item(span = FULL_WIDTH) {
                    OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) {
                        Text("No la encuentro: agregar manualmente")
                    }
                }
            }
            item(span = FULL_WIDTH) {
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
private fun MovieTile(item: TmdbItem, seen: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box {
            Poster(
                item.posterPath?.let { "${Tmdb.IMAGE_BASE}w342$it" },
                Modifier.fillMaxWidth().aspectRatio(2f / 3f),
            )
            if (seen) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Ya la viste",
                    tint = Color(0xFF4CAF50),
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
private fun KeyCard(current: String, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(current) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("Conectar con TMDB")
            Text(
                "Para ver el catálogo de películas siempre actualizado necesitas una clave gratuita de TMDB:\n" +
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
