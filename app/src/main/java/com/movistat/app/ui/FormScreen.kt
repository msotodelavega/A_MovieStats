package com.movistat.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.ALL_GENRES
import com.movistat.app.Movie
import com.movistat.app.MovistatViewModel
import com.movistat.app.Viewing
import com.movistat.app.actorSuggestions
import com.movistat.app.directorSuggestions
import com.movistat.app.splitTags
import com.movistat.app.nowMinute
import com.movistat.app.todayEpochDay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormScreen(id: Long, vm: MovistatViewModel, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val existing = entries?.firstOrNull { it.movie.id == id }?.movie

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (id == 0L) "Nueva película" else "Editar película") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { pad ->
        when {
            id == 0L -> MovieForm(draft ?: Movie(title = ""), true, vm, entries.orEmpty(), onSaved, Modifier.padding(pad))
            existing != null -> MovieForm(existing, false, vm, entries.orEmpty(), onSaved, Modifier.padding(pad))
            else -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovieForm(
    initial: Movie,
    isNew: Boolean,
    vm: MovistatViewModel,
    entries: List<com.movistat.app.MovieEntry>,
    onDone: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()

    var title by rememberSaveable { mutableStateOf(initial.title) }
    var year by rememberSaveable { mutableStateOf(initial.year?.toString().orEmpty()) }
    var director by rememberSaveable { mutableStateOf(initial.director) }
    var genres by rememberSaveable(stateSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })) { mutableStateOf(initial.genres.splitTags().toSet()) }
    var customGenre by rememberSaveable { mutableStateOf("") }
    var actors by rememberSaveable { mutableStateOf(initial.actors) }
    var runtime by rememberSaveable { mutableStateOf(initial.runtimeMin?.toString().orEmpty()) }
    var rating by rememberSaveable { mutableStateOf(initial.rating) }
    var review by rememberSaveable { mutableStateOf(initial.review) }
    var posterPath by rememberSaveable { mutableStateOf(initial.posterPath) }

    var addViewing by rememberSaveable { mutableStateOf(true) }
    var date by rememberSaveable { mutableStateOf(todayEpochDay()) }
    var datePrecision by rememberSaveable { mutableStateOf(0) }
    var minute by rememberSaveable { mutableStateOf(-1) }
    var now by rememberSaveable { mutableStateOf(true) }
    var medium by rememberSaveable { mutableStateOf("Cine") }
    var place by rememberSaveable { mutableStateOf("") }

    var titleError by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { vm.importPoster(uri)?.let { posterPath = it } }
    }

    fun save() {
        if (saving) return
        if (title.isBlank()) {
            titleError = true
            return
        }
        saving = true
        val movie = initial.copy(
            title = title.trim(),
            year = year.toIntOrNull(),
            director = director.trim(),
            genres = genres.joinToString(", "),
            actors = actors.splitTags().joinToString(", "),
            runtimeMin = runtime.toIntOrNull(),
            posterPath = posterPath,
            rating = rating,
            review = review.trim(),
        )
        val viewing = if (isNew && addViewing) {
            Viewing(
                movieId = 0,
                dateEpochDay = if (now) todayEpochDay() else date,
                datePrecision = if (now) 0 else datePrecision,
                minuteOfDay = if (now) nowMinute() else if (datePrecision == 0) minute else -1,
                medium = medium,
                place = place,
            )
        } else {
            null
        }
        vm.saveMovie(movie, viewing) { onDone(it) }
    }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Poster(
                posterPath,
                Modifier.width(90.dp).height(135.dp).clickable {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(if (posterPath == null) "Agregar póster" else "Cambiar póster") }
                if (posterPath != null) TextButton(onClick = { posterPath = null }) { Text("Quitar póster") }
            }
        }

        OutlinedTextField(
            title, { title = it; titleError = false },
            label = { Text("Título *") },
            isError = titleError,
            supportingText = if (titleError) ({ Text("El título es obligatorio") }) else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                year, { year = it.filter(Char::isDigit).take(4) },
                label = { Text("Año") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                runtime, { runtime = it.filter(Char::isDigit).take(3) },
                label = { Text("Duración (min)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        TagsField("Director", director, { director = it }, entries.directorSuggestions(), single = true)

        SectionTitle("Géneros")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (ALL_GENRES + genres.filter { it !in ALL_GENRES }).forEach { g ->
                FilterChip(
                    selected = g in genres,
                    onClick = { genres = if (g in genres) genres - g else genres + g },
                    label = { Text(g) },
                )
            }
        }
        OutlinedTextField(
            customGenre, { customGenre = it },
            label = { Text("Otro género (Enter para agregar)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (customGenre.isNotBlank()) {
                    genres = genres + customGenre.trim()
                    customGenre = ""
                }
            }),
            modifier = Modifier.fillMaxWidth(),
        )

        TagsField("Actores (separados por coma)", actors, { actors = it }, entries.actorSuggestions())

        SectionTitle("Mi calificación")
        RatingInput(rating, onChange = { rating = it })
        OutlinedTextField(
            review, { review = it },
            label = { Text("Reseña / comentarios") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )

        if (isNew) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Registrar visualización", Modifier.weight(1f))
                Switch(checked = addViewing, onCheckedChange = { addViewing = it })
            }
            if (addViewing) {
                ViewDateInput(date, datePrecision, { d, p -> date = d; datePrecision = p }, releaseYear = year.toIntOrNull(), minute = minute, onMinute = { minute = it }, now = now, onNow = { now = it })
                MediumChips(medium) { medium = it; if (it != "Streaming") place = "" }
                PlatformChips(medium, place) { place = it }
            }
        }

        Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Guardar") }
    }
}
