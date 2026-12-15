package com.movistat.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.MovieEntry
import com.movistat.app.MovistatViewModel
import com.movistat.app.Viewing
import com.movistat.app.castSplit
import com.movistat.app.companionSuggestions
import com.movistat.app.formatViewing
import com.movistat.app.placeSuggestions
import com.movistat.app.splitTags
import com.movistat.app.todayEpochDay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    id: Long,
    vm: MovistatViewModel,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onCollection: (Long) -> Unit = {},
) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val feedback = LocalFeedback.current
    val entry = entries?.firstOrNull { it.movie.id == id }
    var confirmDelete by remember { mutableStateOf(false) }
    var editReview by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun deleteMovie(e: MovieEntry) {
        vm.deleteMovie(e.movie)
        onBack()
        feedback.show("«${e.movie.title}» eliminada", "Deshacer") { vm.restoreMovie(e) }
    }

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
                        val m = entry.movie
                        IconButton(onClick = {
                            vm.updateMovie(m.copy(favorite = !m.favorite))
                            feedback.show(if (m.favorite) "Quitada de favoritas" else "Agregada a favoritas")
                        }) {
                            Icon(
                                if (m.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = if (m.favorite) "Quitar de favoritas" else "Marcar como favorita",
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                        }
                        IconButton(onClick = { scope.launch { runCatching { ShareCard.share(context, entry) } } }) {
                            Icon(Icons.Filled.Share, contentDescription = "Compartir película")
                        }
                        IconButton(onClick = { editReview = m.review }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Editar mi reseña")
                        }
                        IconButton(onClick = { if (entry.viewings.size > 1) confirmDelete = true else deleteMovie(entry) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Eliminar película")
                        }
                    }
                },
            )
        },
    ) { pad ->
        when {
            entries == null -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            entry == null -> Column(
                Modifier.padding(pad).fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Esta película ya no está en tu lista.", style = MaterialTheme.typography.bodyLarge)
                Button(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) { Text("Volver") }
            }
            else -> {
                DetailContent(entry, entries.orEmpty(), vm, Modifier.padding(pad), onCollection)
                editReview?.let { text ->
                    AlertDialog(
                        onDismissRequest = { editReview = null },
                        title = { Text("Mi reseña") },
                        text = {
                            OutlinedTextField(
                                value = text,
                                onValueChange = { editReview = it },
                                placeholder = { Text("Escribe tus comentarios…") },
                                minLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                vm.updateMovie(entry.movie.copy(review = text.trim()))
                                editReview = null
                            }) { Text("Guardar") }
                        },
                        dismissButton = { TextButton(onClick = { editReview = null }) { Text("Cancelar") } },
                    )
                }
                if (confirmDelete) {
                    AlertDialog(
                        onDismissRequest = { confirmDelete = false },
                        title = { Text("Eliminar película") },
                        text = { Text("Se eliminará \"${entry.movie.title}\" con sus ${entry.viewings.size} visualizaciones.") },
                        confirmButton = {
                            TextButton(onClick = { confirmDelete = false; deleteMovie(entry) }) { Text("Eliminar") }
                        },
                        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(
    entry: MovieEntry,
    all: List<MovieEntry>,
    vm: MovistatViewModel,
    modifier: Modifier,
    onCollection: (Long) -> Unit,
) {
    val movie = entry.movie
    val feedback = LocalFeedback.current
    var editing by remember { mutableStateOf<Viewing?>(null) }

    // Confirma "Calificación guardada" cuando el usuario termina de calificar.
    var lastRating by remember(movie.id) { mutableIntStateOf(movie.rating) }
    LaunchedEffect(movie.rating) {
        if (movie.rating != lastRating) {
            delay(700)
            lastRating = movie.rating
            feedback.show("Calificación guardada")
        }
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Poster(movie.posterPath, Modifier.width(110.dp).height(165.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(movie.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                val meta = listOfNotNull(movie.year?.toString(), movie.runtimeMin?.let { "$it min" }).joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (movie.director.isNotBlank()) {
                    Text("Dirige: ${movie.director}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        RatingInput(movie.rating, onChange = { vm.updateMovie(movie.copy(rating = it)) }, starSize = 40.dp)

        TmdbLinkButton(movie.tmdbId, Modifier.fillMaxWidth())

        val genres = movie.genres.splitTags()
        if (genres.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                genres.forEach { g ->
                    Text(
                        g,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        val (onScreen, voices) = movie.castSplit()
        if (onScreen.isNotEmpty()) {
            Text("Reparto: ${onScreen.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
        }
        if (voices.isNotEmpty()) {
            Text("Voces: ${voices.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
        }
        val colId = movie.collectionId
        if (colId != null && movie.collectionName.isNotBlank()) {
            val seen = all.count { it.movie.collectionId == colId }
            OutlinedButton(onClick = { onCollection(colId) }, modifier = Modifier.fillMaxWidth()) {
                Text("Parte de: ${movie.collectionName} · $seen vista${if (seen == 1) "" else "s"}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (movie.review.isNotBlank()) {
            SectionTitle("Mi reseña")
            Text(movie.review)
        }

        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Visualizaciones (${entry.viewings.size})", Modifier.weight(1f))
            Button(onClick = { editing = Viewing(movieId = movie.id, dateEpochDay = todayEpochDay()) }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("Agregar")
            }
        }
        if (entry.viewings.isEmpty()) {
            Text("Sin visualizaciones registradas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        entry.viewings.forEach { v ->
            val day = formatViewing(v)
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(day, fontWeight = FontWeight.SemiBold)
                        val where = listOf(v.place.trim(), v.medium).filter { it.isNotEmpty() }.joinToString(" · ")
                        Text(where, style = MaterialTheme.typography.bodyMedium)
                        if (v.companions.isNotBlank()) Text("Con: ${v.companions}", style = MaterialTheme.typography.bodySmall)
                        if (v.notes.isNotBlank()) {
                            Text(v.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = { editing = v }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Editar la visualización del $day")
                    }
                    IconButton(onClick = {
                        vm.deleteViewing(v)
                        feedback.show("Visualización del $day eliminada", "Deshacer") { vm.restoreViewing(v) }
                    }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Eliminar la visualización del $day")
                    }
                }
            }
        }
    }

    editing?.let { v ->
        ViewingSheet(
            initial = v,
            releaseYear = movie.year,
            places = all.placeSuggestions(),
            companions = all.companionSuggestions(),
            onSave = {
                vm.saveViewing(it)
                editing = null
                feedback.show("Visualización guardada")
            },
            onDismiss = { editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewingSheet(
    initial: Viewing,
    releaseYear: Int?,
    places: List<String>,
    companions: List<String>,
    onSave: (Viewing) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(initial.dateEpochDay) }
    var precision by remember { mutableStateOf(initial.datePrecision) }
    var minute by remember { mutableStateOf(initial.minuteOfDay) }
    var place by remember { mutableStateOf(initial.place) }
    var medium by remember { mutableStateOf(initial.medium) }
    var who by remember { mutableStateOf(initial.companions) }
    var notes by remember { mutableStateOf(initial.notes) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (initial.id == 0L) "Nueva visualización" else "Editar visualización",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            ViewDateInput(date, precision, { d, p -> date = d; precision = p }, label = "Fecha", releaseYear = releaseYear, minute = minute, onMinute = { minute = it })
            MediumChips(medium) { medium = it }
            PlatformChips(medium, place) { place = it }
            TagsField("Lugar (cine, casa de…)", place, { place = it }, places, single = true)
            TagsField("Acompañantes", who, { who = it }, companions)
            OutlinedTextField(
                notes, { notes = it },
                label = { Text("Notas") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancelar") }
                Button(
                    onClick = {
                        onSave(
                            initial.copy(
                                dateEpochDay = date,
                                datePrecision = precision,
                                minuteOfDay = if (precision == 0) minute else -1,
                                place = place.trim(),
                                medium = medium,
                                companions = who.splitTags().joinToString(", "),
                                notes = notes.trim(),
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Guardar") }
            }
        }
    }
}
