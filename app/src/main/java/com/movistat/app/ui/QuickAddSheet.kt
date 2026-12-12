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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.movistat.app.Movie
import com.movistat.app.todayEpochDay

/**
 * Registro rápido: solo lo que el usuario necesita decidir (calificación, fecha y medio).
 * Los demás datos ya vienen de TMDB y se pueden editar con "Editar todos los datos".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    movie: Movie,
    onSave: (rating: Int, date: Long, medium: String) -> Unit,
    onFull: () -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rating by remember { mutableIntStateOf(0) }
    var date by remember { mutableLongStateOf(todayEpochDay()) }
    var medium by remember { mutableStateOf("Cine") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
            RatingInput(rating, onChange = { rating = it })
            DateField("Fecha en que la vi", date, { date = it })
            MediumChips(medium) { medium = it }
            Button(onClick = { onSave(rating, date, medium) }, modifier = Modifier.fillMaxWidth()) { Text("Guardar") }
            TmdbLinkButton(movie.tmdbId, Modifier.fillMaxWidth())
            TextButton(onClick = onFull, modifier = Modifier.fillMaxWidth()) { Text("Editar todos los datos") }
        }
    }
}
