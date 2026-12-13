package com.movistat.app

/** Elemento de un ranking (género, director, actor, lugar…). [avgRating] en escala 0..5. */
data class RankItem(val name: String, val count: Int, val avgRating: Double?)

data class Stats(
    val movies: Int,
    val viewings: Int,
    val minutes: Long,
    val avgRating: Double?,
    val genres: List<RankItem>,
    val directors: List<RankItem>,
    val actors: List<RankItem>,
    /** Plataformas de streaming (Netflix, HBO Max…). */
    val platforms: List<RankItem>,
    /** Lugares físicos (cines, casas…): vistas que no son de streaming. */
    val places: List<RankItem>,
    val mediums: List<RankItem>,
    val countries: List<RankItem>,
    /** Década de estreno ("1990s") -> visualizaciones. */
    val decades: List<RankItem>,
    /** Rangos de duración -> visualizaciones. */
    val durations: List<RankItem>,
    /** Año de estreno -> películas calificadas y nota media (0..5). Solo años con datos. */
    val releaseYears: List<RankItem>,
    /** Etiqueta -> cantidad de visualizaciones (meses del año elegido, o años si es "Todos"). */
    val timeline: List<Pair<String, Int>>,
    /** Visualizaciones por mes del año (Ene..Dic), sumando todos los años considerados. */
    /** Visualizaciones sin fecha (no entran en los gráficos por tiempo). */
    val undated: Int,
    /** Visualizaciones con solo año o mes: cuentan por año, pero no por día de la semana ni (solo año) por mes. */
    val approximate: Int,
    val monthOfYear: List<Pair<String, Int>>,
    /** Visualizaciones por día de la semana (Lun..Dom). */
    val dayOfWeek: List<Pair<String, Int>>,
    /** Visualizaciones con hora: Madrugada, Mañana, Tarde y Noche. */
    val timeOfDay: List<Pair<String, Int>>,
    /** Índice 0..9 = calificación 0.5..5 estrellas -> cantidad de películas. */
    val ratingBuckets: List<Int>,
)

private val WEEKDAYS = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

private val MONTHS = listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")

/**
 * Calcula las estadísticas. Cada visualización cuenta (las revisiones suman),
 * pero la calificación media se calcula una sola vez por película.
 * Si [year] no es null solo se consideran las visualizaciones de ese año.
 */
fun computeStats(entries: List<MovieEntry>, year: Int?): Stats {
    val pairs: List<Pair<Movie, Viewing>> = entries.flatMap { e ->
        e.viewings
            .filter { year == null || yearOf(it.dateEpochDay) == year }
            .map { v -> e.movie to v }
    }
    val distinctMovies = pairs.map { it.first }.distinctBy { it.id }

    fun rank(keys: (Movie) -> List<String>): List<RankItem> {
        val counts = HashMap<String, Int>()
        val ratings = HashMap<String, MutableList<Int>>()
        pairs.forEach { (movie, _) ->
            keys(movie).forEach { k -> counts[k] = (counts[k] ?: 0) + 1 }
        }
        distinctMovies.forEach { movie ->
            if (movie.rating > 0) {
                keys(movie).forEach { k -> ratings.getOrPut(k) { mutableListOf() }.add(movie.rating) }
            }
        }
        return counts.map { (name, count) ->
            RankItem(name, count, ratings[name]?.average()?.div(2.0))
        }.sortedWith(compareByDescending<RankItem> { it.count }.thenBy { it.name })
    }

    fun rankViewings(key: (Viewing) -> String): List<RankItem> =
        pairs.map { it.second }
            .map(key)
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .map { (name, count) -> RankItem(name, count, null) }
            .sortedWith(compareByDescending<RankItem> { it.count }.thenBy { it.name })

    fun isPlatform(v: Viewing): Boolean =
        v.medium == "Streaming" || PLATFORMS.any { it.equals(v.place.trim(), ignoreCase = true) }

    val decades = rank { m -> listOfNotNull(m.year?.let { "${it / 10 * 10}s" }) }
        .sortedBy { it.name }

    val durationBuckets = listOf("Menos de 90 min", "90 a 120 min", "120 a 150 min", "Más de 150 min")
    val durationCounts = IntArray(4)
    pairs.forEach { (m, _) ->
        val r = m.runtimeMin ?: return@forEach
        durationCounts[
            when {
                r < 90 -> 0
                r < 120 -> 1
                r <= 150 -> 2
                else -> 3
            },
        ]++
    }
    val durations = durationBuckets.mapIndexed { i, label -> RankItem(label, durationCounts[i], null) }
        .filter { it.count > 0 }

    val ratedByYear = distinctMovies.filter { it.rating > 0 && it.year != null }.groupBy { it.year!! }
    val releaseYears = ratedByYear.map { (y, ms) ->
        RankItem(y.toString(), ms.size, ms.map { it.rating }.average() / 2.0)
    }

    val rated = distinctMovies.filter { it.rating > 0 }
    val buckets = MutableList(10) { 0 }
    rated.forEach { buckets[it.rating - 1]++ }

    val timeline: List<Pair<String, Int>> = if (year != null) {
        val perMonth = pairs.filter { it.second.dateEpochDay != 0L && it.second.datePrecision <= 1 }
            .groupingBy { monthOf(it.second.dateEpochDay) }.eachCount()
        MONTHS.mapIndexed { i, label -> label to (perMonth[i + 1] ?: 0) }
    } else {
        pairs.filter { it.second.dateEpochDay != 0L }
            .groupingBy { yearOf(it.second.dateEpochDay) }
            .eachCount()
            .toSortedMap()
            .map { (y, c) -> y.toString() to c }
    }

    val dated = pairs.filter { it.second.dateEpochDay != 0L }
    val perMonthOfYear = dated.filter { it.second.datePrecision <= 1 }
        .groupingBy { monthOf(it.second.dateEpochDay) }.eachCount()
    val perWeekday = dated.filter { it.second.datePrecision == 0 }.groupingBy { java.time.LocalDate.ofEpochDay(it.second.dateEpochDay).dayOfWeek.value }.eachCount()

    val withTime = pairs.map { it.second }.filter { it.datePrecision == 0 && it.dateEpochDay != 0L && it.minuteOfDay >= 0 }
    fun inRange(from: Int, to: Int) = withTime.count { it.minuteOfDay in from until to }

    return Stats(
        movies = distinctMovies.size,
        viewings = pairs.size,
        minutes = pairs.sumOf { (m, _) -> (m.runtimeMin ?: 0).toLong() },
        avgRating = rated.takeIf { it.isNotEmpty() }?.map { it.rating }?.average()?.div(2.0),
        genres = rank { it.genres.splitTags() },
        directors = rank { m -> m.director.splitTags() },
        actors = rank { it.actors.splitTags() },
        platforms = rankViewings { if (isPlatform(it)) it.place.trim() else "" },
        places = rankViewings { if (isPlatform(it)) "" else it.place.trim() },
        mediums = rankViewings { it.medium.ifBlank { "Sin especificar" } },
        countries = rank { it.country.splitTags() },
        decades = decades,
        durations = durations,
        releaseYears = releaseYears,
        timeline = timeline,
        undated = pairs.size - dated.size,
        approximate = dated.count { it.second.datePrecision > 0 },
        monthOfYear = MONTHS.mapIndexed { i, label -> label to (perMonthOfYear[i + 1] ?: 0) },
        dayOfWeek = WEEKDAYS.mapIndexed { i, label -> label to (perWeekday[i + 1] ?: 0) },
        timeOfDay = listOf(
            "Madrugada (0–6 h)" to inRange(0, 360),
            "Mañana (6–12 h)" to inRange(360, 720),
            "Tarde (12–18 h)" to inRange(720, 1080),
            "Noche (18–24 h)" to inRange(1080, 1440),
        ),
        ratingBuckets = buckets,
    )
}
