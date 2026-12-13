package com.movistat.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.Movie
import com.movistat.app.MovistatViewModel
import com.movistat.app.Rec
import com.movistat.app.Tmdb
import com.movistat.app.TmdbException
import kotlinx.coroutines.launch
import java.util.Locale

/** "Para ti": películas que no has visto, elegidas a partir de tu historial y tus calificaciones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecsScreen(
    vm: MovistatViewModel,
    onFull: () -> Unit,
    onOpenExisting: (Long) -> Unit,
    onGoCatalog: () -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val state by vm.recs.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val watch by vm.watchlist.collectAsStateWithLifecycle()
    val hidden by vm.hiddenRecs.collectAsStateWithLifecycle()
    val key by vm.apiKey.collectAsStateWithLifecycle()
    val feedback = LocalFeedback.current
    val scope = rememberCoroutineScope()
    var opening by remember { mutableStateOf(false) }
    var sheetMovie by remember { mutableStateOf<Movie?>(if (vm.quickOpen) vm.draft.value else null) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }

    val list = entries
    val rated = list.orEmpty().count { it.movie.rating > 0 }
    val enough = list != null && list.size >= 5

    LaunchedEffect(enough, key) { if (enough && key.isNotBlank()) vm.loadRecs() }

    val seen = remember(list) { list.orEmpty().mapNotNull { it.movie.tmdbId }.toSet() }
    val saved = remember(watch) { watch.map { it.tmdbId }.toSet() }
    val visible = state.items.filter { it.item.id !in seen && it.item.id !in hidden }
    val genres = remember(visible) {
        visible.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(10)
    }
    val shown = if (genre == null) visible else visible.filter { genre in it.genres }

    fun open(r: Rec) {
        if (opening) return
        val existing = list.orEmpty().firstOrNull { it.movie.tmdbId == r.item.id }
        if (existing != null) {
            onOpenExisting(existing.movie.id)
            return
        }
        scope.launch {
            opening = true
            try {
                vm.buildDraft(r.item.id)
                sheetMovie = vm.draft.value
                vm.quickOpen = sheetMovie != null
            } catch (e: TmdbException) {
                feedback.show(e.message ?: "No se pudo cargar la película.")
            }
            opening = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Para ti", fontWeight = FontWeight.Bold) },
                actions = {
                    if (enough && key.isNotBlank()) {
                        IconButton(onClick = { genre = null; vm.loadRecs(force = true) }, enabled = !state.loading) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Otras recomendaciones")
                        }
                    }
                },
            )
        },
        bottomBar = bottomBar,
    ) { pad ->
        when {
            key.isBlank() -> Message(
                Modifier.padding(pad),
                "Falta la clave de TMDB",
                "Configúrala en Catálogo → ⚙ para poder recomendarte películas.",
                "Ir al Catálogo",
                onGoCatalog,
            )
            list != null && !enough -> Message(
                Modifier.padding(pad),
                "Aún no te conozco lo suficiente",
                "Registra y califica al menos 5 películas y aquí aparecerán recomendaciones hechas a tu medida.",
                "Ir al Catálogo",
                onGoCatalog,
            )
            state.loading && visible.isEmpty() -> Column(
                Modifier.padding(pad).fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(state.progress, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.error != null && visible.isEmpty() -> Message(
                Modifier.padding(pad),
                "No se pudieron cargar",
                state.error.orEmpty(),
                "Reintentar",
            ) { vm.loadRecs(force = true) }
            else -> LazyColumn(
                Modifier.padding(pad).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (state.loading || opening) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                item {
                    Text(
                        "Según tus ${list?.size ?: 0} películas vistas y $rated calificaciones. " +
                            "Toca una para registrarla o guardarla en Por ver.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (genres.size > 1) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FilterChip(selected = genre == null, onClick = { genre = null }, label = { Text("Todas") }) }
                            items(genres) { g ->
                                FilterChip(selected = genre == g, onClick = { genre = if (genre == g) null else g }, label = { Text(g) })
                            }
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            "No hay recomendaciones aquí. Toca ↻ arriba para buscar otras.",
                            Modifier.padding(vertical = 24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(shown, key = { it.item.id }) { r ->
                    RecCard(
                        vm,
                        r,
                        inWatchlist = r.item.id in saved,
                        onClick = { open(r) },
                        onHide = {
                            vm.hideRec(r.item.id)
                            feedback.show("No te la volveré a recomendar")
                        },
                    )
                }
                if (hidden.isNotEmpty()) {
                    item {
                        TextButton(onClick = { vm.clearHiddenRecs() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Volver a mostrar las ${hidden.size} descartadas")
                        }
                    }
                }
            }
        }
    }

    sheetMovie?.let { m ->
        MovieQuickAdd(
            vm = vm,
            movie = m,
            onFull = {
                sheetMovie = null
                vm.quickOpen = false
                onFull()
            },
            onClose = {
                sheetMovie = null
                vm.quickOpen = false
                vm.clearDraft()
            },
        )
    }
}

@Composable
private fun Message(modifier: Modifier, title: String, body: String, action: String, onAction: () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
        Button(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun RecCard(vm: MovistatViewModel, r: Rec, inWatchlist: Boolean, onClick: () -> Unit, onHide: () -> Unit) {
    val it = r.item
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Poster(it.posterPath?.let { p -> "${Tmdb.IMAGE_BASE}w185$p" }, Modifier.width(56.dp).height(84.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        it.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (inWatchlist) {
                        Icon(
                            Icons.Filled.Bookmark,
                            contentDescription = "En Por ver",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp).size(14.dp),
                        )
                    }
                }
                val meta = listOfNotNull(
                    it.year?.toString(),
                    if (it.rating > 0) "TMDB ★ " + String.format(Locale.US, "%.1f", it.rating / 2.0) else null,
                    r.genres.take(2).joinToString(", ").ifEmpty { null },
                ).joinToString(" · ")
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${r.match} % para ti · ${r.reason}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                ProvidersInfo(vm, it.id, compact = true)
                if (it.overview.isNotBlank()) {
                    Text(
                        it.overview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onHide, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "No me interesa", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
