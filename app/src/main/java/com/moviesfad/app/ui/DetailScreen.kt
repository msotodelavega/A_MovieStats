package com.moviesfad.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moviesfad.app.MEDIUMS
import com.moviesfad.app.MoviesViewModel
import com.moviesfad.app.Viewing
import com.moviesfad.app.companionSuggestions
import com.moviesfad.app.formatDay
import com.moviesfad.app.placeSuggestions
import com.moviesfad.app.ratingText
import com.moviesfad.app.splitTags
import com.moviesfad.app.todayEpochDay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    id: Long,
    vm: MoviesViewModel,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val entry = entries?.firstOrNull { it.movie.id == id }
    var editing by remember { mutableStateOf<Viewing?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var viewingToDelete by remember { mutableStateOf<Viewing?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(entry?.movie?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    if (entry != null) {
                        IconButton(onClick = { onEdit(id) }) { Icon(Icons.Filled.Edit, contentDescription = "Editar") }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Eliminar")
                        }
                    }
                },
            )
        },
    ) { pad ->
        if (entry == null) return@Scaffold
        val movie = entry.movie
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Poster(movie.posterPath, Modifier.width(110.dp).height(165.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(movie.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    val meta = listOfNotNull(
                        movie.year?.toString(),
                        movie.runtimeMin?.let { "$it min" },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (movie.director.isNotBlank()) {
                        Text("Dirige: ${movie.director}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RatingBar(movie.rating, onChange = { vm.updateMovie(movie.copy(rating = it)) })
                    Text(
                        if (movie.rating > 0) "${ratingText(movie.rating)} / 5" else "Toca las estrellas para calificar",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { vm.updateMovie(movie.copy(favorite = !movie.favorite)) }) {
                        Icon(
                            if (movie.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = "Favorita",
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            val genres = movie.genres.splitTags()
            if (genres.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    genres.forEach { g -> AssistChip(onClick = {}, label = { Text(g) }) }
                }
            }
            if (movie.actors.isNotBlank()) {
                Text("Reparto: ${movie.actors}", style = MaterialTheme.typography.bodyMedium)
            }
            if (movie.review.isNotBlank()) {
                SectionTitle("Mi reseña")
                Text(movie.review)
            }

            HorizontalDivider()
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                SectionTitle("Visualizaciones (${entry.viewings.size})", Modifier.weight(1f))
                Button(onClick = { editing = Viewing(movieId = id, dateEpochDay = todayEpochDay()) }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("Agregar")
                }
            }
            if (entry.viewings.isEmpty()) {
                Text("Sin visualizaciones registradas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            entry.viewings.forEach { v ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(formatDay(v.dateEpochDay), fontWeight = FontWeight.SemiBold)
                            val where = listOf(v.place.trim(), v.medium).filter { it.isNotEmpty() }.joinToString(" · ")
                            Text(where, style = MaterialTheme.typography.bodyMedium)
                            if (v.companions.isNotBlank()) Text("Con: ${v.companions}", style = MaterialTheme.typography.bodySmall)
                            if (v.notes.isNotBlank()) {
                                Text(v.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { editing = v }) { Icon(Icons.Filled.Edit, contentDescription = "Editar") }
                        IconButton(onClick = { viewingToDelete = v }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Eliminar")
                        }
                    }
                }
            }
        }

        editing?.let { v ->
            ViewingDialog(
                initial = v,
                places = entries.orEmpty().placeSuggestions(),
                companions = entries.orEmpty().companionSuggestions(),
                onSave = { vm.saveViewing(it); editing = null },
                onDismiss = { editing = null },
            )
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("Eliminar película") },
                text = { Text("Se eliminará \"${movie.title}\" con todas sus visualizaciones.") },
                confirmButton = {
                    TextButton(onClick = { confirmDelete = false; vm.deleteMovie(movie); onBack() }) { Text("Eliminar") }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
            )
        }
        viewingToDelete?.let { v ->
            AlertDialog(
                onDismissRequest = { viewingToDelete = null },
                title = { Text("Eliminar visualización") },
                text = { Text("¿Eliminar la visualización del ${formatDay(v.dateEpochDay)}?") },
                confirmButton = {
                    TextButton(onClick = { vm.deleteViewing(v); viewingToDelete = null }) { Text("Eliminar") }
                },
                dismissButton = { TextButton(onClick = { viewingToDelete = null }) { Text("Cancelar") } },
            )
        }
    }
}

@Composable
private fun ViewingDialog(
    initial: Viewing,
    places: List<String>,
    companions: List<String>,
    onSave: (Viewing) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(initial.dateEpochDay) }
    var place by remember { mutableStateOf(initial.place) }
    var medium by remember { mutableStateOf(initial.medium) }
    var who by remember { mutableStateOf(initial.companions) }
    var notes by remember { mutableStateOf(initial.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Nueva visualización" else "Editar visualización") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Fecha", date, { date = it })
                TagsField("Lugar (cine, casa de…)", place, { place = it }, places, single = true)
                MediumChips(medium) { medium = it }
                TagsField("Acompañantes", who, { who = it }, companions)
                OutlinedTextField(
                    notes, { notes = it },
                    label = { Text("Notas") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    initial.copy(
                        dateEpochDay = date,
                        place = place.trim(),
                        medium = medium,
                        companions = who.splitTags().joinToString(", "),
                        notes = notes.trim(),
                    ),
                )
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediumChips(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MEDIUMS.forEach { m ->
            FilterChip(selected = selected == m, onClick = { onSelect(m) }, label = { Text(m) })
        }
    }
}
