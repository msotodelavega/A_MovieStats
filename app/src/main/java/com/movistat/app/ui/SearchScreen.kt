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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.MovistatViewModel
import com.movistat.app.Tmdb
import com.movistat.app.TmdbException
import com.movistat.app.TmdbItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pantalla para agregar una película: se busca en TMDB (o se exploran cartelera, estrenos
 * y populares, que TMDB mantiene al día) y se elige la que se vio.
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

    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editKey by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<TmdbItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.clearDraft() }

    LaunchedEffect(query, tab, key) {
        if (key.isBlank()) return@LaunchedEffect
        if (query.isNotBlank()) delay(400)
        loading = true
        error = null
        try {
            results = if (query.isBlank()) {
                Tmdb.list(key, Tmdb.LISTS[tab].first)
            } else {
                Tmdb.search(key, query.trim())
            }
        } catch (e: TmdbException) {
            results = emptyList()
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
                title = { Text("Agregar película") },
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
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        placeholder = { Text("Buscar película por título…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isBlank()) {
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
                if (!loading && error == null && results.isEmpty()) {
                    item {
                        Text(
                            if (query.isBlank()) "Sin resultados." else "No se encontró \"$query\" en TMDB.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(results, key = { it.id }) { item ->
                    val seen = entries.orEmpty().any { it.movie.tmdbId == item.id }
                    ResultCard(item, seen) { pick(item) }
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
