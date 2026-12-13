package com.movistat.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.Movie
import com.movistat.app.MovistatViewModel
import com.movistat.app.Tmdb
import com.movistat.app.TmdbException
import com.movistat.app.TmdbItem
import com.movistat.app.ratingText
import kotlinx.coroutines.launch

/** Sagas (colecciones de TMDB) en las que ya viste al menos una película, con tu progreso. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsScreen(vm: MovistatViewModel, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val rows = remember(entries) {
        entries.orEmpty().filter { it.movie.collectionId != null }
            .groupBy { it.movie.collectionId!! }
            .map { (id, list) -> Triple(id, list.first().movie.collectionName, list.size) }
            .sortedWith(compareByDescending<Triple<Long, String, Int>> { it.third }.thenBy { it.second })
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Colecciones") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
                },
            )
        },
    ) { pad ->
        if (rows.isEmpty()) {
            Box(Modifier.padding(pad).fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Aún no hay colecciones. Se detectan solas, en segundo plano, a partir de las películas que registraste.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            LazyColumn(
                Modifier.padding(pad).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(rows, key = { it.first }) { (id, name, seen) ->
                    var total by remember(id) { mutableIntStateOf(vm.collectionSize(id)) }
                    LaunchedEffect(id) {
                        if (total == 0) vm.collection(id)?.let { total = it.released }
                    }
                    Card(Modifier.fillMaxWidth().clickable { onOpen(id) }) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (total > 0) {
                                val shown = minOf(seen, total)
                                Text("$shown de $total vistas", style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(progress = { shown.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                            } else {
                                Text("$seen vista${if (seen == 1) "" else "s"}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Todas las películas de una saga; las que ya viste llevan una marca y tu nota. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(id: Long, vm: MovistatViewModel, onBack: () -> Unit, onOpenExisting: (Long) -> Unit) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val feedback = LocalFeedback.current
    val scope = rememberCoroutineScope()
    val col by produceState<com.movistat.app.TmdbCollection?>(null, id) { value = vm.collection(id) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(col) { if (col == null) { kotlinx.coroutines.delay(8000); failed = col == null } }
    var sheetMovie by remember { mutableStateOf<Movie?>(null) }
    var picking by remember { mutableStateOf(false) }
    val seenByTmdb = remember(entries) { entries.orEmpty().filter { it.movie.tmdbId != null }.associateBy { it.movie.tmdbId!! } }

    fun pick(item: TmdbItem) {
        val existing = seenByTmdb[item.id]
        if (existing != null) {
            onOpenExisting(existing.movie.id)
            return
        }
        if (picking) return
        scope.launch {
            picking = true
            try {
                vm.buildDraft(item.id)
                sheetMovie = vm.draft.value
            } catch (e: TmdbException) {
                feedback.show(e.message ?: "No se pudo cargar la película.")
            }
            picking = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(col?.name ?: "Colección", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
                },
            )
        },
    ) { pad ->
        val c = col
        if (c == null) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) {
                if (failed) Text("No se pudo cargar la colección. Revisa tu conexión.", Modifier.padding(32.dp)) else CircularProgressIndicator()
            }
        } else {
            val seenCount = c.parts.count { seenByTmdb.containsKey(it.id) }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.padding(pad).fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("$seenCount de ${c.parts.size} vistas", style = MaterialTheme.typography.titleMedium)
                        LinearProgressIndicator(
                            progress = { if (c.parts.isEmpty()) 0f else seenCount.toFloat() / c.parts.size },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                items(c.parts, key = { it.id }) { p ->
                    val mine = seenByTmdb[p.id]
                    Column(Modifier.clickable { pick(p) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box {
                            Poster(
                                p.posterPath?.let { "${Tmdb.IMAGE_BASE}w342$it" },
                                Modifier.fillMaxWidth().aspectRatio(2f / 3f).alpha(if (mine == null) 0.55f else 1f),
                            )
                            if (mine != null) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Vista",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                                )
                            }
                        }
                        Text(p.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val meta = listOfNotNull(
                            p.year?.toString(),
                            mine?.movie?.rating?.takeIf { it > 0 }?.let { "★ ${ratingText(it)}" },
                        ).joinToString(" · ")
                        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    sheetMovie?.let { m ->
        MovieQuickAdd(vm = vm, movie = m, onFull = {}, onClose = { sheetMovie = null; vm.clearDraft() })
    }
}
