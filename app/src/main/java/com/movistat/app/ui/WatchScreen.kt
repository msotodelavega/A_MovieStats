package com.movistat.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.Movie
import com.movistat.app.MovistatViewModel
import com.movistat.app.Tmdb
import com.movistat.app.TmdbException
import com.movistat.app.WatchItem
import kotlinx.coroutines.launch

/** "Por ver": películas guardadas para más adelante. Al tocar una se abre el registro rápido. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchScreen(
    vm: MovistatViewModel,
    onFull: () -> Unit,
    onOpenExisting: (Long) -> Unit,
    onGoCatalog: () -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val watch by vm.watchlist.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val key by vm.apiKey.collectAsStateWithLifecycle()
    val feedback = LocalFeedback.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var sheetMovie by remember { mutableStateOf<Movie?>(if (vm.quickOpen) vm.draft.value else null) }

    fun open(item: WatchItem) {
        if (loading) return
        val existing = entries.orEmpty().firstOrNull { it.movie.tmdbId == item.tmdbId }
        if (existing != null) {
            onOpenExisting(existing.movie.id)
            return
        }
        if (key.isBlank()) {
            feedback.show("Falta la clave de TMDB (Catálogo → ajustes)")
            return
        }
        scope.launch {
            loading = true
            try {
                vm.buildDraft(item.tmdbId)
                sheetMovie = vm.draft.value
                vm.quickOpen = sheetMovie != null
            } catch (e: TmdbException) {
                feedback.show(e.message ?: "No se pudo cargar la película.")
            }
            loading = false
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Por ver", fontWeight = FontWeight.Bold) }) },
        bottomBar = bottomBar,
    ) { pad ->
        if (watch.isEmpty()) {
            Column(
                Modifier.padding(pad).fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Aún no tienes películas por ver", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "En el Catálogo toca una película y elige «Guardar en Por ver». Aquí quedarán hasta que las veas.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                )
                Button(onClick = onGoCatalog) { Text("Ir al Catálogo") }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.padding(pad).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (loading) item(span = { GridItemSpan(maxLineSpan) }) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "${watch.size} " + if (watch.size == 1) "película guardada" else "películas guardadas",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(watch, key = { it.tmdbId }) { w ->
                    Column(Modifier.clickable { open(w) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Poster(
                            w.posterPath?.let { "${Tmdb.IMAGE_BASE}w342$it" },
                            Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                        )
                        Text(
                            w.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        w.year?.let {
                            Text(it.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        ProvidersInfo(vm, w.tmdbId, compact = true)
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
