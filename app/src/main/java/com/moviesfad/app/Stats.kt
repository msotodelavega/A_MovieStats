package com.moviesfad.app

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
    val places: List<RankItem>,
    val mediums: List<RankItem>,
    /** Etiqueta -> cantidad de visualizaciones (meses del año elegido, o años si es "Todos"). */
    val timeline: List<Pair<String, Int>>,
    /** Índice 0..9 = calificación 0.5..5 estrellas -> cantidad de películas. */
    val ratingBuckets: List<Int>,
)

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

    val rated = distinctMovies.filter { it.rating > 0 }
    val buckets = MutableList(10) { 0 }
    rated.forEach { buckets[it.rating - 1]++ }

    val timeline: List<Pair<String, Int>> = if (year != null) {
        val perMonth = pairs.groupingBy { monthOf(it.second.dateEpochDay) }.eachCount()
        MONTHS.mapIndexed { i, label -> label to (perMonth[i + 1] ?: 0) }
    } else {
        pairs.groupingBy { yearOf(it.second.dateEpochDay) }
            .eachCount()
            .toSortedMap()
            .map { (y, c) -> y.toString() to c }
    }

    return Stats(
        movies = distinctMovies.size,
        viewings = pairs.size,
        minutes = pairs.sumOf { (m, _) -> (m.runtimeMin ?: 0).toLong() },
        avgRating = rated.takeIf { it.isNotEmpty() }?.map { it.rating }?.average()?.div(2.0),
        genres = rank { it.genres.splitTags() },
        directors = rank { m -> m.director.splitTags() },
        actors = rank { it.actors.splitTags() },
        places = rankViewings { it.place.trim() },
        mediums = rankViewings { it.medium },
        timeline = timeline,
        ratingBuckets = buckets,
    )
}
