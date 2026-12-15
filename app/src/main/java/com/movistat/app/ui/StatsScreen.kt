package com.movistat.app.ui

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.FilterSeed
import com.movistat.app.MovistatViewModel
import com.movistat.app.Tmdb
import com.movistat.app.RankItem
import com.movistat.app.Stats
import com.movistat.app.computeStats
import com.movistat.app.ratingText
import com.movistat.app.yearOf

private data class BarItem(
    val label: String,
    val value: Double,
    val valueText: String,
    val sub: String? = null,
    val onClick: (() -> Unit)? = null,
)

private fun f1(x: Double) = String.format(java.util.Locale.getDefault(), "%.1f", x)

private fun countItem(r: RankItem) = BarItem(
    label = r.name,
    value = r.count.toDouble(),
    valueText = r.count.toString(),
    sub = r.avgRating?.let { "Calificación media ${f1(it)} ★" },
)

private fun bestRated(items: List<RankItem>, minCount: Int = 1): List<BarItem> =
    items.filter { it.count >= minCount }.mapNotNull { r -> r.avgRating?.let { avg -> r to avg } }
        .sortedWith(compareByDescending<Pair<RankItem, Double>> { it.second }.thenByDescending { it.first.count })
        .map { (r, avg) -> BarItem(r.name, avg, "${f1(avg)} ★", "${r.count} vistas") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(vm: MovistatViewModel, bottomBar: @Composable () -> Unit, onPerson: (name: String, mode: Int) -> Unit = { _, _ -> }, onFilter: (FilterSeed) -> Unit = {}) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    var withVoices by rememberSaveable { mutableStateOf(false) }
    var showSummary by rememberSaveable { mutableStateOf(false) }
    val feedback = LocalFeedback.current

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            vm.exportCsv(uri) { ok ->
                feedback.show(if (ok) "Exportado correctamente" else "No se pudo exportar")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Estadísticas", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { showSummary = true }) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = "Resumen para compartir")
                    }
                    IconButton(onClick = { exporter.launch("movistat.csv") }) {
                        Icon(Icons.Filled.Share, contentDescription = "Exportar a CSV")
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
            list.flatMap { e -> e.viewings.filter { it.dateEpochDay != 0L }.map { yearOf(it.dateEpochDay) } }.distinct().sortedDescending()
        }
        // Se calcula fuera del hilo principal y tras una breve pausa, para que los cambios en segundo plano
        // (actualización de títulos, etc.) no la recalculen una y otra vez. Mientras tanto se ve el último resultado.
        val computed by produceState<Stats?>(null, list, year, withVoices) {
            delay(200)
            value = withContext(Dispatchers.Default) { computeStats(list, year, withVoices) }
        }
        val stats = computed
        if (stats == null) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }

        if (showSummary) YearSummarySheet(list, stats, year) { showSummary = false }

        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                DropdownChip(
                    label = if (year == null) "Año: todos" else "Año: $year",
                    options = listOf("Todos los años") + years.map { it.toString() },
                    onSelect = { i -> year = if (i == 0) null else years[i - 1] },
                )
            }
            if (stats.viewings == 0) {
                item {
                    Text(
                        "Todavía no hay datos para mostrar. Marca películas como vistas desde el Catálogo.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return@LazyColumn
            }
            item { Highlights(stats, year) }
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
                    initialCount = 12,
                )
            }
            if (year == null) {
                item {
                    BarSection(
                        "Meses del año (todos los años)",
                        stats.monthOfYear.map { (label, count) -> BarItem(label, count.toDouble(), count.toString()) },
                        initialCount = 12,
                    )
                }
            }
            item {
                BarSection(
                    "Días de la semana",
                    stats.dayOfWeek.map { (label, count) -> BarItem(label, count.toDouble(), count.toString()) },
                    initialCount = 7,
                )
            }
            if (stats.timeOfDay.any { it.second > 0 }) {
                item {
                    BarSection(
                        "Hora del día (${stats.timeOfDay.sumOf { it.second }} con hora)",
                        stats.timeOfDay.map { (label, count) -> BarItem(label, count.toDouble(), count.toString()) },
                        initialCount = 24,
                    )
                }
            }
            item { HistogramCard(stats.ratingBuckets) }
            item {
                ToggleBarSection(
                    "Géneros",
                    "Más vistos" to stats.genres.map(::countItem).linkedBy { n -> Tmdb.genreIdByName(n)?.let { g -> { onFilter(FilterSeed(genre = g)) } } },
                    "Mejor calificados" to bestRated(stats.genres).linkedBy { n -> Tmdb.genreIdByName(n)?.let { g -> { onFilter(FilterSeed(genre = g)) } } },
                )
            }
            item {
                ToggleBarSection(
                    "Directores",
                    "Más vistos" to stats.directors.map(::countItem).linked(2, onPerson),
                    "Mejor calificados (2+)" to bestRated(stats.directors, minCount = 2).linked(2, onPerson),
                )
            }
            item {
                // Con ~30 actores por película, uno con una sola película daría un 5 ★ engañoso: se piden 3 o más.
                ToggleBarSection(
                    "Actores",
                    "Más vistos" to stats.actors.map(::countItem).linked(1, onPerson),
                    "Mejor calificados (3+)" to bestRated(stats.actors, minCount = 3).linked(1, onPerson),
                    extra = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Incluir actores de voz")
                                Text(
                                    "Los que TMDB marca como voz, sobre todo en animación.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            androidx.compose.material3.Switch(checked = withVoices, onCheckedChange = { withVoices = it })
                        }
                    },
                )
            }
            item { BarSection(
                    "Por década de estreno",
                    stats.decades.map(::countItem).linkedBy { n -> n.dropLast(1).toIntOrNull()?.let { d -> { onFilter(FilterSeed(decade = d)) } } },
                    initialCount = 8,
                ) }
            item { BarSection(
                    "Países de producción",
                    stats.countries.map(::countItem).linkedBy { n -> Tmdb.countryCode(n)?.let { c -> { onFilter(FilterSeed(country = c)) } } },
                ) }
            if (stats.releaseYears.isNotEmpty()) item { ReleaseYearsCard(stats.releaseYears) }
            if (stats.platforms.isNotEmpty()) item { BarSection("Plataformas de streaming", stats.platforms.map(::countItem)) }
            if (stats.places.isNotEmpty()) item { BarSection("Lugares", stats.places.map(::countItem)) }
            item { BarSection("Dónde la veo", stats.mediums.map(::countItem)) }
        }
    }
}

@Composable
private fun Highlights(stats: Stats, year: Int?) {
    val topGenre = stats.genres.firstOrNull()
    val topDirector = stats.directors.firstOrNull()
    val topActor = stats.actors.firstOrNull()
    val topPeriod = stats.timeline.maxByOrNull { it.second }?.takeIf { it.second > 0 }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("Lo más destacado")
            topGenre?.let { HighlightLine("Género más visto", "${it.name} (${it.count})") }
            topDirector?.let { HighlightLine("Director más visto", "${it.name} (${it.count})") }
            topActor?.let { HighlightLine("Actor más visto", "${it.name} (${it.count})") }
            topPeriod?.let {
                HighlightLine(if (year == null) "Año con más películas" else "Mejor mes", "${it.first} (${it.second})")
            }
            stats.dayOfWeek.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.let {
                HighlightLine("Día favorito para ver cine", "${it.first} (${it.second})")
            }
            if (year == null) {
                stats.monthOfYear.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.let {
                    HighlightLine("Mes en que más ves", "${it.first} (${it.second})")
                }
            }
            val weekend = stats.dayOfWeek.filter { it.first == "Sábado" || it.first == "Domingo" }.sumOf { it.second }
            val total = stats.dayOfWeek.sumOf { it.second }
            if (total > 0) {
                HighlightLine("Fin de semana", "${weekend * 100 / total} % de tus visualizaciones")
            }
        }
    }
}

/** Años de estreno mejor y peor calificados (si hay suficientes años, solo con 2+ películas). */
@Composable
private fun ReleaseYearsCard(years: List<RankItem>) {
    val enough = years.filter { it.count >= 2 }
    val pool = if (enough.size >= 3) enough else years
    val sorted = pool.sortedWith(compareByDescending<RankItem> { it.avgRating ?: 0.0 }.thenByDescending { it.count })
    val best = sorted.take(5)
    val worst = sorted.reversed().take(3).filter { w -> best.none { it.name == w.name } }
    fun item(r: RankItem) = BarItem(
        r.name,
        r.avgRating ?: 0.0,
        "${f1(r.avgRating ?: 0.0)} ★",
        "${r.count} " + if (r.count == 1) "película calificada" else "películas calificadas",
    )
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Años de estreno mejor calificados")
            BarList(best.map(::item))
            if (worst.isNotEmpty()) {
                SectionTitle("Años de estreno peor calificados")
                BarList(worst.map(::item))
            }
        }
    }
}

@Composable
private fun HighlightLine(label: String, value: String) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SummaryCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp).semantics(mergeDescendants = true) {}) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HistogramCard(buckets: List<Int>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("Distribución de calificaciones")
            if (buckets.all { it == 0 }) {
                Text("Aún no has calificado películas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            val max = buckets.max().coerceAtLeast(1)
            Row(
                Modifier.fillMaxWidth().height(130.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                buckets.forEachIndexed { i, c ->
                    val barHeight = if (c == 0) 2.dp else (90f * c / max).dp.coerceAtLeast(4.dp)
                    Column(
                        Modifier.weight(1f).semantics(mergeDescendants = true) {
                            contentDescription = "${ratingText(i + 1)} estrellas: $c películas"
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Text(if (c > 0) c.toString() else "", style = MaterialTheme.typography.labelSmall)
                        Box(
                            Modifier.fillMaxWidth().height(barHeight)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (c == max) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                buckets.indices.forEach { i ->
                    Text(
                        ratingText(i + 1),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text("Estrellas", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToggleBarSection(
    title: String,
    first: Pair<String, List<BarItem>>,
    second: Pair<String, List<BarItem>>,
    extra: (@Composable () -> Unit)? = null,
) {
    var selected by remember { mutableIntStateOf(0) }
    val options = listOf(first, second)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(title)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEachIndexed { i, o ->
                    FilterChip(selected = selected == i, onClick = { selected = i }, label = { Text(o.first) })
                }
            }
            extra?.invoke()
            BarList(options[selected].second)
        }
    }
}

@Composable
private fun BarSection(title: String, items: List<BarItem>, initialCount: Int = 5) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(title)
            BarList(items, initialCount)
        }
    }
}

/** Hace tocables las filas: abren el catálogo con la filmografía de esa persona. */
private fun List<BarItem>.linkedBy(action: (String) -> (() -> Unit)?) =
    map { it.copy(onClick = action(it.label)) }

private fun List<BarItem>.linked(mode: Int, onPerson: (String, Int) -> Unit) =
    map { it.copy(onClick = { onPerson(it.label, mode) }) }

@Composable
private fun BarList(items: List<BarItem>, initialCount: Int = 5) {
    var expanded by remember { mutableStateOf(false) }
    if (items.isEmpty()) {
        Text("Sin datos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val capped = items.take(50)
    val shown = if (expanded) capped else capped.take(initialCount)
    val max = capped.maxOf { it.value }.takeIf { it > 0 } ?: 1.0
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        shown.forEach { item ->
            Column(
                Modifier.semantics(mergeDescendants = true) {}
                    .then(item.onClick?.let { c -> Modifier.clickable(onClickLabel = "Ver en el catálogo", onClick = c) } ?: Modifier),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.valueText, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    if (item.onClick != null) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Box(
                    Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        Modifier.fillMaxWidth((item.value / max).toFloat().coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(
                                if (item.value >= max) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                            ),
                    )
                }
                item.sub?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (capped.size > initialCount) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Ver menos" else "Ver más (${capped.size - initialCount})")
            }
        }
    }
}
