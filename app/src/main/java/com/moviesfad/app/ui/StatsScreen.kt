package com.moviesfad.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moviesfad.app.MoviesViewModel
import com.moviesfad.app.RankItem
import com.moviesfad.app.computeStats
import com.moviesfad.app.yearOf

private data class BarItem(val label: String, val value: Double, val valueText: String, val sub: String? = null)

private fun f1(x: Double) = String.format(java.util.Locale.getDefault(), "%.1f", x)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(vm: MoviesViewModel, bottomBar: @Composable () -> Unit) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    val context = LocalContext.current

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            vm.exportCsv(uri) { ok ->
                Toast.makeText(context, if (ok) "Exportado correctamente" else "No se pudo exportar", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Estadísticas", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { exporter.launch("movies-fad.csv") }) {
                        Icon(Icons.Filled.Share, contentDescription = "Exportar CSV")
                    }
                },
            )
        },
        bottomBar = bottomBar,
    ) { pad ->
        val list = entries
        if (list == null) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val years = remember(list) {
            list.flatMap { e -> e.viewings.map { yearOf(it.dateEpochDay) } }.distinct().sortedDescending()
        }
        val stats = remember(list, year) { computeStats(list, year) }

        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = year == null, onClick = { year = null }, label = { Text("Todos") }) }
                    items(years) { y ->
                        FilterChip(selected = year == y, onClick = { year = y }, label = { Text(y.toString()) })
                    }
                }
            }
            if (stats.viewings == 0) {
                item {
                    Text(
                        "Todavía no hay datos para mostrar. Registra películas y sus visualizaciones.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@LazyColumn
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryCard("Películas", stats.movies.toString(), Modifier.weight(1f))
                        SummaryCard("Visualizaciones", stats.viewings.toString(), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryCard("Horas vistas", if (stats.minutes > 0) f1(stats.minutes / 60.0) else "—", Modifier.weight(1f))
                        SummaryCard("Nota media", stats.avgRating?.let { "${f1(it)} ★" } ?: "—", Modifier.weight(1f))
                    }
                }
            }
            item {
                BarSection(
                    if (year == null) "Visualizaciones por año" else "Visualizaciones por mes ($year)",
                    stats.timeline.map { (label, count) -> BarItem(label, count.toDouble(), count.toString()) },
                )
            }
            item { BarSection("Géneros más vistos", stats.genres.take(8).map(::countItem)) }
            item {
BarSection("Géneros que más me gustan", bestRated(stats.genres))
            }
            item { BarSection("Directores más vistos", stats.directors.take(8).map(::countItem)) }
            item {
BarSection("Directores mejor calificados", bestRated(stats.directors))
            }
            item { BarSection("Actores más vistos", stats.actors.take(10).map(::countItem)) }
            item { BarSection("Lugares", stats.places.take(8).map(::countItem)) }
            item { BarSection("Dónde la veo", stats.mediums.map(::countItem)) }
            item {
                BarSection(
                    "Distribución de calificaciones",
                    stats.ratingBuckets.mapIndexed { i, c ->
                        BarItem("★ ${f1((i + 1) / 2.0)}", c.toDouble(), c.toString())
                    }.reversed(),
                )
            }
        }
    }
}

private fun bestRated(items: List<RankItem>): List<BarItem> =
    items.mapNotNull { r -> r.avgRating?.let { avg -> r to avg } }
        .sortedWith(compareByDescending<Pair<RankItem, Double>> { it.second }.thenByDescending { it.first.count })
        .take(8)
        .map { (r, avg) -> BarItem(r.name, avg, "${f1(avg)} ★", "${r.count} vistas") }

private fun countItem(r: RankItem) = BarItem(
    label = r.name,
    value = r.count.toDouble(),
    valueText = r.count.toString(),
    sub = r.avgRating?.let { "Calificación media ${f1(it)} ★" },
)

@Composable
private fun SummaryCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BarSection(title: String, items: List<BarItem>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(title)
            if (items.isEmpty()) {
                Text("Sin datos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            val max = items.maxOf { it.value }.takeIf { it > 0 } ?: 1.0
            items.forEach { item ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.valueText, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Box(
                        Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Box(
                            Modifier.fillMaxWidth((item.value / max).toFloat().coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    item.sub?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
