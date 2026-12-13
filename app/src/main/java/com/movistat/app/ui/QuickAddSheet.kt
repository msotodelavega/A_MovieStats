package com.movistat.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.movistat.app.Movie
import com.movistat.app.MovistatViewModel
import com.movistat.app.Viewing
import com.movistat.app.nowMinute
import com.movistat.app.todayEpochDay

/**
 * Registro rápido: solo lo que el usuario necesita decidir (calificación, fecha y medio).
 * Los demás datos ya vienen de TMDB y se pueden editar con "Editar todos los datos".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    movie: Movie,
    quick: MovistatViewModel.QuickState,
    onSave: (rating: Int, date: Long, precision: Int, medium: String, place: String, minute: Int) -> Unit,
    onFull: () -> Unit,
    onDismiss: () -> Unit,
    /** null = no aplica (película manual); true/false = está o no en "Por ver". */
    inWatchlist: Boolean? = null,
    onToggleWatch: () -> Unit = {},
    /** Contenido extra (p. ej. dónde verla), justo antes de los botones de abajo. */
    extra: @Composable () -> Unit = {},
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rating by quick::rating
    var date by quick::date
    var precision by quick::precision
    var minute by quick::minute
    var now by quick::now
    var medium by quick::medium
    var place by quick::place

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Poster(movie.posterPath, Modifier.width(64.dp).height(96.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(movie.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val meta = listOfNotNull(movie.year?.toString(), movie.director.takeIf { it.isNotBlank() }).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Marcar como vista", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            RatingInput(rating, onChange = { rating = it }, starSize = 36.dp)
            ViewDateInput(date, precision, { d, p -> date = d; precision = p }, releaseYear = movie.year, minute = minute, onMinute = { minute = it }, now = now, onNow = { now = it })
            MediumChips(medium) { medium = it; if (it != "Streaming") place = "" }
            PlatformChips(medium, place) { place = it }
            extra()
            Button(onClick = { if (now) onSave(rating, todayEpochDay(), 0, medium, place, nowMinute())
                else onSave(rating, date, precision, medium, place, if (precision == 0) minute else -1)
            }, modifier = Modifier.fillMaxWidth()) { Text(if (now) "Guardar como vista ahora" else "Guardar") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (inWatchlist != null) {
                    OutlinedButton(onClick = onToggleWatch, modifier = Modifier.weight(1f)) {
                        Text(if (inWatchlist) "Quitar de Por ver" else "A Por ver", maxLines = 1)
                    }
                }
                TmdbLinkButton(movie.tmdbId, Modifier.weight(1f), "Ficha en TMDB")
            }
            TextButton(onClick = onFull, modifier = Modifier.fillMaxWidth()) { Text("Editar todos los datos") }
        }
    }
}

/**
 * Registro rápido conectado a la app: guarda la visualización (y la saca de "Por ver"),
 * o guarda/quita la película de "Por ver". Lo usan el Catálogo y la pantalla "Por ver".
 */
@Composable
fun MovieQuickAdd(
    vm: MovistatViewModel,
    movie: Movie,
    onFull: () -> Unit,
    onClose: () -> Unit,
) {
    val feedback = LocalFeedback.current
    val watch by vm.watchlist.collectAsStateWithLifecycle()
    val tmdbId = movie.tmdbId
    val inList = tmdbId?.let { id -> watch.any { it.tmdbId == id } }
    QuickAddSheet(
        movie = movie,
        quick = vm.quickState(tmdbId ?: 0L),
        onSave = { rating, date, precision, medium, place, minute ->
            vm.clearQuickState(tmdbId ?: 0L)
            vm.saveMovie(
                movie.copy(rating = rating),
                Viewing(movieId = 0, dateEpochDay = date, datePrecision = precision, minuteOfDay = minute, medium = medium, place = place),
            ) { id ->
                feedback.show("«${movie.title}» agregada a Mis películas", "Deshacer") { vm.undoSave(id) }
            }
            onClose()
        },
        onFull = onFull,
        onDismiss = onClose,
        inWatchlist = inList,
        extra = { ProvidersInfo(vm, tmdbId) },
        onToggleWatch = {
            if (tmdbId != null) {
                if (inList == true) {
                    vm.removeFromWatchlist(tmdbId)
                    feedback.show("Quitada de Por ver")
                } else {
                    vm.addToWatchlist(movie, vm.draftRemotePoster)
                    feedback.show("«${movie.title}» guardada en Por ver")
                }
            }
            onClose()
        },
    )
}
