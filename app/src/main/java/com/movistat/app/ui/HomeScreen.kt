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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import com.movistat.app.MovieEntry
import com.movistat.app.MovistatViewModel
import com.movistat.app.formatDay
import com.movistat.app.ratingText

private val SORTS = listOf("Recientes", "Mejor calificadas", "Título", "Año")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: MovistatViewModel,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onSearchCatalog: (String) -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }

    val list = remember(entries, query, sort) {
        val q = query.trim()
        val filtered = entries.orEmpty().filter { q.isEmpty() || it.searchText.contains(q, ignoreCase = true) }
        when (sort) {
            0 -> filtered.sortedByDescending { it.lastDay }
            1 -> filtered.sortedWith(
                compareByDescending<MovieEntry> { it.movie.rating }.thenByDescending { it.lastDay },
            )
            2 -> filtered.sortedBy { it.movie.title.lowercase() }
            else -> filtered.sortedByDescending { it.movie.year ?: 0 }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("MoviStat", fontWeight = FontWeight.Bold) }) },
        bottomBar = bottomBar,
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) { Icon(Icons.Filled.Add, contentDescription = "Agregar película") }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Buscar en mis películas vistas…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(SORTS.size) { i ->
                    FilterChip(selected = sort == i, onClick = { sort = i }, label = { Text(SORTS[i]) })
                }
            }
            when {
                entries == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                list.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        if (entries.orEmpty().isEmpty()) {
                            "Aún no has registrado películas.\nToca + para buscar en el catálogo y agregar la primera."
                        } else {
                            "No tienes ninguna película vista que coincida con \"$query\"."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (query.isNotBlank()) {
                        Button(onClick = { onSearchCatalog(query.trim()) }, modifier = Modifier.padding(top = 16.dp)) {
                            Text("Buscar \"${query.trim()}\" en el catálogo")
                        }
                    }
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.movie.id }) { entry ->
                        MovieCard(entry, onClick = { onOpen(entry.movie.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieCard(entry: MovieEntry, onClick: () -> Unit) {
    val m = entry.movie
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Poster(m.posterPath, Modifier.width(64.dp).height(96.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    m.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(m.year?.toString(), m.director.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RatingBar(m.rating, starSize = 16.dp)
                    if (m.rating > 0) {
                        Text(
                            "  ${ratingText(m.rating)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                entry.viewings.firstOrNull()?.let { v ->
                    val where = v.place.takeIf { it.isNotBlank() } ?: v.medium
                    val times = if (entry.viewings.size > 1) " · ${entry.viewings.size} veces" else ""
                    Text(
                        "${formatDay(v.dateEpochDay)} · $where$times",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (m.favorite) {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = "Favorita",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
