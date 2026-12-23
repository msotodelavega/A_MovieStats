package com.movistat.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.MEDIUMS
import com.movistat.app.MovieEntry
import com.movistat.app.MovistatViewModel
import com.movistat.app.formatViewing
import com.movistat.app.splitTags
import com.movistat.app.ratingText
import com.movistat.app.yearOf
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Opciones del filtro de nota (en medias estrellas: 9 = 4.5★). */
private val RATING_FILTERS = listOf("Todas" to 0, "★ 4.5 o más" to 9, "★ 4 o más" to 8, "★ 3 o más" to 6, "Sin calificar" to -1)
private val SORTS = listOf("Recientes", "Mejor calificadas", "Título", "Año", "Agregadas")
private val MONTH_FORMAT = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("es"))

private sealed interface FeedRow {
    data class Header(val text: String) : FeedRow
    data class Item(val entry: MovieEntry) : FeedRow
}

private fun monthLabel(epochDay: Long): String =
    if (epochDay == 0L) {
        "Sin fecha"
    } else {
        LocalDate.ofEpochDay(epochDay).format(MONTH_FORMAT).replaceFirstChar { it.uppercase() }
    }

/** Encabezado de la lista cronológica según la última visualización de la película. */
private fun feedLabel(e: MovieEntry): String {
    val v = e.viewings.maxByOrNull { it.dateEpochDay } ?: return "Sin fecha"
    return when {
        v.dateEpochDay == 0L -> "Sin fecha"
        v.datePrecision == 2 -> "${LocalDate.ofEpochDay(v.dateEpochDay).year} (sin mes)"
        else -> monthLabel(v.dateEpochDay)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: MovistatViewModel,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onSearchCatalog: (String) -> Unit,
    onCollections: () -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var onlyFav by rememberSaveable { mutableStateOf(false) }
    var onlyThisYear by rememberSaveable { mutableStateOf(false) }
    var medium by rememberSaveable { mutableIntStateOf(0) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var decade by rememberSaveable { mutableStateOf<Int?>(null) }
    var minRating by rememberSaveable { mutableIntStateOf(0) }

    val genreOptions = remember(entries) {
        entries.orEmpty().flatMap { it.movie.genres.splitTags() }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
    }
    val decadeOptions = remember(entries) {
        entries.orEmpty().mapNotNull { it.movie.year?.let { y -> y / 10 * 10 } }.distinct().sortedDescending()
    }

    val rows = remember(entries, query, sort, onlyFav, onlyThisYear, medium, genre, decade, minRating) {
        val q = query.trim()
        val thisYear = LocalDate.now().year
        val filtered = entries.orEmpty()
            .filter { q.isEmpty() || it.searchText.contains(q, ignoreCase = true) }
            .filter { !onlyFav || it.movie.favorite }
            .filter { !onlyThisYear || it.viewings.any { v -> yearOf(v.dateEpochDay) == thisYear } }
            .filter {
                medium == 0 || it.viewings.any { v ->
                    if (medium > MEDIUMS.size) v.medium.isBlank() else v.medium == MEDIUMS[medium - 1]
                }
            }
            .filter { genre == null || it.movie.genres.splitTags().contains(genre) }
            .filter { decade == null || it.movie.year?.let { y -> y / 10 * 10 } == decade }
            .filter {
                when (minRating) {
                    0 -> true
                    -1 -> it.movie.rating == 0
                    else -> it.movie.rating >= minRating
                }
            }
        val sorted = when (sort) {
            0 -> filtered.sortedByDescending { it.lastDay }
            1 -> filtered.sortedWith(
                compareByDescending<MovieEntry> { it.movie.rating }.thenByDescending { it.lastDay },
            )
            2 -> filtered.sortedBy { it.movie.title.lowercase() }
            3 -> filtered.sortedByDescending { it.movie.year ?: 0 }
            else -> filtered.sortedWith(compareByDescending<MovieEntry> { it.movie.addedAt }.thenByDescending { it.movie.id })
        }
        if (sort == 1) {
            val out = mutableListOf<FeedRow>()
            var last = -1
            sorted.forEach { e ->
                if (e.movie.rating != last) {
                    out += FeedRow.Header(if (e.movie.rating == 0) "Sin calificar" else "★ ${ratingText(e.movie.rating)}")
                    last = e.movie.rating
                }
                out += FeedRow.Item(e)
            }
            out
        } else if (sort != 0) {
            sorted.map { FeedRow.Item(it) }
        } else {
            val out = mutableListOf<FeedRow>()
            var last = ""
            sorted.forEach { e ->
                val label = feedLabel(e)
                if (label != last) {
                    out += FeedRow.Header(label)
                    last = label
                }
                out += FeedRow.Item(e)
            }
            out
        }
    }
    val count = rows.count { it is FeedRow.Item }
    val selectedIds = remember { mutableStateListOf<Long>() }
    val selecting = selectedIds.isNotEmpty()
    var galleryDialog by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(enabled = selecting) { selectedIds.clear() }
    fun toggle(id: Long) { if (id in selectedIds) selectedIds.remove(id) else selectedIds.add(id) }

    if (galleryDialog) {
        var title by remember { mutableStateOf("Mis películas") }
        var grid by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { galleryDialog = false },
            title = { Text("Galería para estado de WhatsApp") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${selectedIds.size} películas seleccionadas", style = MaterialTheme.typography.bodyMedium)
                    FilterChip(selected = grid, onClick = { grid = true }, label = { Text("Cuadrícula: 9 pósters por imagen") })
                    FilterChip(selected = !grid, onClick = { grid = false }, label = { Text("Una imagen por película") })
                    if (grid) {
                        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título de la galería") }, singleLine = true)
                    }
                    Text(
                        "Se abrirá el menú de compartir con todas las imágenes: elige WhatsApp y luego «Mi estado». " +
                            "WhatsApp admite hasta 30 imágenes a la vez.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    galleryDialog = false
                    val chosen = rows.filterIsInstance<FeedRow.Item>().map { it.entry }.filter { it.movie.id in selectedIds }
                    scope.launch {
                        creating = true
                        runCatching { ShareCard.shareGallery(context, chosen, title.trim().ifBlank { "Mis películas" }, grid) }
                        creating = false
                        selectedIds.clear()
                    }
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { galleryDialog = false }) { Text("Cancelar") } },
        )
    }
    if (creating) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Creando imágenes…") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        )
    }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val activeCount = listOf(onlyFav, onlyThisYear, medium != 0, genre != null, decade != null, minRating != 0).count { it }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Filtros", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = onlyFav, onClick = { onlyFav = !onlyFav }, label = { Text("Favoritas") })
                    FilterChip(selected = onlyThisYear, onClick = { onlyThisYear = !onlyThisYear }, label = { Text("Este año") })
                }
                DropdownChip(
                    label = if (medium == 0) "Medio: todos" else "Medio: ${(MEDIUMS + "Sin especificar")[medium - 1]}",
                    options = listOf("Todos") + MEDIUMS + "Sin especificar",
                ) { medium = it }
                DropdownChip(
                    label = genre?.let { "Género: $it" } ?: "Género: todos",
                    options = listOf("Todos") + genreOptions,
                ) { genre = if (it == 0) null else genreOptions[it - 1] }
                DropdownChip(
                    label = decade?.let { "Década: ${it}s" } ?: "Década: todas",
                    options = listOf("Todas") + decadeOptions.map { "${it}s" },
                ) { decade = if (it == 0) null else decadeOptions[it - 1] }
                DropdownChip(
                    label = when (minRating) {
                        0 -> "Nota: todas"
                        -1 -> "Sin calificar"
                        else -> "Nota: ★ ${ratingText(minRating)}+"
                    },
                    options = RATING_FILTERS.map { it.first },
                ) { minRating = RATING_FILTERS[it].second }
                if (activeCount > 0) {
                    TextButton(onClick = {
                        onlyFav = false; onlyThisYear = false; medium = 0; genre = null; decade = null; minRating = 0
                    }) { Text("Limpiar filtros") }
                }
                Button(onClick = { showFilters = false }, modifier = Modifier.fillMaxWidth()) { Text("Ver $count películas") }
            }
        }
    }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("${selectedIds.size} seleccionadas", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { selectedIds.clear() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancelar la selección")
                        }
                    },
                    actions = {
                        IconButton(onClick = { galleryDialog = true }) {
                            Icon(Icons.Filled.Share, contentDescription = "Crear galería para estado de WhatsApp")
                        }
                    },
                )
            } else {
                TopAppBar(title = { Text("Películas vistas", fontWeight = FontWeight.Bold) })
            }
        },
        bottomBar = bottomBar,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Filled.Search, contentDescription = null) },
                text = { Text("Buscar película") },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Borrar el texto") }
                    }
                },
                placeholder = { Text("Buscar en tus películas vistas…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DropdownChip(label = SORTS[sort], options = SORTS) { sort = it }
                FilterChip(
                    selected = activeCount > 0,
                    onClick = { showFilters = true },
                    label = { Text(if (activeCount > 0) "Filtros ($activeCount)" else "Filtros", maxLines = 1, softWrap = false) },
                )
                FilterChip(selected = false, onClick = onCollections, label = { Text("Colecciones", maxLines = 1, softWrap = false) })
            }
            if (activeCount > 0) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    fun chip(text: String, clear: () -> Unit) = item {
                        FilterChip(
                            selected = true,
                            onClick = clear,
                            label = { Text(text) },
                            trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Quitar filtro $text", Modifier.size(16.dp)) },
                        )
                    }
                    if (onlyFav) chip("Favoritas") { onlyFav = false }
                    if (onlyThisYear) chip("Este año") { onlyThisYear = false }
                    if (medium != 0) chip((MEDIUMS + "Sin especificar")[medium - 1]) { medium = 0 }
                    genre?.let { g -> chip(g) { genre = null } }
                    decade?.let { d -> chip("${d}s") { decade = null } }
                    if (minRating != 0) chip(if (minRating == -1) "Sin calificar" else "★ ${ratingText(minRating)}+") { minRating = 0 }
                }
            }
            when {
                entries == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                count == 0 -> Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        if (entries.orEmpty().isEmpty()) {
                            "Aún no has marcado películas como vistas.\nVe al Catálogo, elige una y agrégala."
                        } else {
                            "Ninguna de tus películas coincide con la búsqueda o los filtros."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (query.isNotBlank()) {
                        Button(onClick = { onSearchCatalog(query.trim()) }, modifier = Modifier.padding(top = 16.dp)) {
                            Text("Buscar \"${query.trim()}\" en el catálogo")
                        }
                    } else if (entries.orEmpty().isEmpty()) {
                        Button(onClick = onAdd, modifier = Modifier.padding(top = 16.dp)) { Text("Ir al catálogo") }
                    }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        rows,
                        key = {
                            when (it) {
                                is FeedRow.Header -> "h${it.text}"
                                is FeedRow.Item -> "m${it.entry.movie.id}"
                            }
                        },
                        span = { if (it is FeedRow.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                    ) { row ->
                        when (row) {
                            is FeedRow.Header -> Text(
                                row.text,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            is FeedRow.Item -> MovieTile(
                                entry = row.entry,
                                selected = row.entry.movie.id in selectedIds,
                                onLongClick = { toggle(row.entry.movie.id) },
                                onClick = { if (selecting) toggle(row.entry.movie.id) else onOpen(row.entry.movie.id) },
                                onToggleFavorite = { vm.updateMovie(row.entry.movie.copy(favorite = !row.entry.movie.favorite)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Igual que en el Catálogo: póster grande, título y año; encima la nota y el corazón de favorita. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MovieTile(entry: MovieEntry, selected: Boolean, onLongClick: () -> Unit, onClick: () -> Unit, onToggleFavorite: () -> Unit) {
    val m = entry.movie
    Column(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box {
            Poster(m.posterPath, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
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
            if (m.rating > 0) {
                Text(
                    "★ ${ratingText(m.rating)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            // El área táctil mide 48 dp aunque el círculo se vea de 28 dp.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (m.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (m.favorite) "Quitar de favoritas" else "Marcar como favorita",
                    tint = if (m.favorite) Color(0xFFE53935) else Color.White,
                    modifier = Modifier
                        .size(28.dp)
                        .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                        .padding(4.dp),
                )
            }
        }
        Text(
            m.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = entry.viewings.firstOrNull()?.let { v ->
            listOfNotNull(formatViewing(v), (v.place.takeIf { it.isNotBlank() } ?: v.medium).takeIf { it.isNotBlank() })
                .joinToString(" · ")
        } ?: m.year?.toString()
        if (sub != null) {
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
