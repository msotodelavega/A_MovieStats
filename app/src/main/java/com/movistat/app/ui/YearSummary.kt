package com.movistat.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.movistat.app.MovieEntry
import com.movistat.app.Stats
import com.movistat.app.ratingText
import com.movistat.app.yearOf
import java.util.Locale

private class Summary(val title: String, val big: List<Pair<String, String>>, val lines: List<Pair<String, String>>)

private fun buildSummary(list: List<MovieEntry>, stats: Stats, year: Int?): Summary {
    val hours = stats.minutes / 60.0
    val big = listOf(
        stats.movies.toString() to if (stats.movies == 1) "película" else "películas",
        String.format(Locale.getDefault(), "%.0f", hours) to "horas",
        (stats.avgRating?.let { String.format(Locale.getDefault(), "%.1f ★", it) } ?: "–") to "nota media",
    )
    val lines = ArrayList<Pair<String, String>>()
    stats.genres.firstOrNull()?.let { lines += "Género favorito" to "${it.name} (${it.count})" }
    stats.directors.firstOrNull()?.let { lines += "Director más visto" to "${it.name} (${it.count})" }
    stats.actors.firstOrNull()?.let { lines += "Actor más visto" to "${it.name} (${it.count})" }
    stats.timeline.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.let {
        lines += (if (year == null) "Año con más películas" else "Mes con más películas") to "${it.first} (${it.second})"
    }
    stats.platforms.firstOrNull()?.let { lines += "Plataforma favorita" to "${it.name} (${it.count})" }
    val inPeriod = list.filter { e -> e.viewings.any { v -> year == null || yearOf(v.dateEpochDay) == year } }
    inPeriod.filter { it.movie.rating > 0 }
        .maxWithOrNull(compareBy<MovieEntry> { it.movie.rating }.thenBy { it.movie.favorite }.thenBy { it.lastDay })
        ?.let { lines += "Mejor calificada" to "${it.movie.title} (★ ${ratingText(it.movie.rating)})" }
    val favs = inPeriod.count { it.movie.favorite }
    if (favs > 0) lines += "Favoritas" to favs.toString()
    return Summary(if (year == null) "Tu historial en películas" else "Tu $year en películas", big, lines)
}

/** Resumen del periodo elegido (un año o todo el historial), con botón para compartirlo como texto. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YearSummarySheet(list: List<MovieEntry>, stats: Stats, year: Int?, onDismiss: () -> Unit) {
    val s = buildSummary(list, stats, year)
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(s.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    s.big.forEach { (value, label) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            s.lines.forEach { (label, value) ->
                Column {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.titleMedium)
                }
            }
            Button(
                onClick = {
                    val text = buildString {
                        append("🎬 ").append(s.title).append(" — MovieStats\n\n")
                        append(s.big.joinToString(" · ") { "${it.first} ${it.second}" }).append("\n")
                        s.lines.forEach { append("• ${it.first}: ${it.second}\n") }
                    }
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text.trim())
                    }
                    context.startActivity(Intent.createChooser(send, "Compartir resumen"))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Compartir") }
        }
    }
}
