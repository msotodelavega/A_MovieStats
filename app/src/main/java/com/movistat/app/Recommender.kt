package com.movistat.app

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Una película recomendada, con su puntuación (0..1), el % de afinidad y el motivo principal. */
data class Rec(
    val item: TmdbItem,
    val score: Double,
    val match: Int,
    val reason: String,
    val genres: List<String>,
)

/**
 * Recomendador híbrido:
 *  1. Perfil de gustos: cada película vista pesa según cuánto se aparta tu nota de tu nota media
 *     (normalizada por tu desviación), más favoritas y revisionados. Con eso se calcula tu afinidad
 *     por género, década, director y reparto principal (con suavizado para no fiarse de 1 sola película).
 *  2. Candidatas: "recomendaciones" de TMDB a partir de tus películas mejor valoradas (filtrado
 *     colaborativo), filmografía de tus directores y actores afines, y lo mejor de tus géneros favoritos.
 *  3. Puntuación: señal colaborativa + afinidad de personas + encaje de géneros y década + calidad
 *     (nota y votos de TMDB). Se descartan las vistas, las de "Por ver" y las que marcaste "No me interesa".
 *  4. Diversidad: se reordena para no repetir siempre el mismo motivo.
 */
object Recommender {

    private val GENRE_IDS: Map<String, Int> = Tmdb.GENRES.associate { it.name.lowercase() to it.id } +
        mapOf("thriller" to 53, "película de tv" to 10770, "ciencia-ficción" to 878)
    private val GENRE_NAMES: Map<Int, String> = Tmdb.GENRES.associate { it.id to it.name } + (10770 to "Película de TV")

    private fun names(s: String) = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** Palabras clave de TMDB que no describen el argumento. */
    private val GENERIC_KEYWORDS = setOf(
        "duringcreditsstinger", "aftercreditsstinger", "woman director", "sequel", "remake",
        "based on novel or book", "short film", "independent film", "anthology",
    )

    /** Temas de las candidatas ya consultados (sobreviven entre "Actualizar"). */
    private val kwCache = java.util.concurrent.ConcurrentHashMap<Long, List<Pair<Long, String>>>()

    class Profile(
        val prefs: Map<MovieEntry, Double>,
        val genreAff: Map<Int, Double>,
        val decadeAff: Map<Int, Double>,
        val directors: List<Pair<String, Int>>,
        val actors: List<Pair<String, Int>>,
        val seeds: List<Pair<MovieEntry, Double>>,
        val rated: Int,
        /** Afinidad por tema (id de palabra clave); solo temas con 2 o más películas tuyas. */
        val keywordAff: Map<Long, Double> = emptyMap(),
        val keywordNames: Map<Long, String> = emptyMap(),
        /** Temas favoritos, para buscar películas nuevas. */
        val topKeywords: List<Long> = emptyList(),
    ) {
        val topGenres: List<Int> get() = genreAff.entries.sortedByDescending { it.value }.map { it.key }
    }

    fun profile(entries: List<MovieEntry>, round: Int): Profile {
        val ratings = entries.map { it.movie.rating }.filter { it > 0 }
        val mean = if (ratings.isEmpty()) 6.0 else ratings.average()
        val sd = if (ratings.size < 2) 1.5 else max(1.0, sqrt(ratings.sumOf { (it - mean) * (it - mean) } / ratings.size))

        val prefs = entries.associateWith { e ->
            val m = e.movie
            var p = if (m.rating > 0) (m.rating - mean) / sd else 0.1
            if (m.favorite) p += 0.8
            p += min(0.45, 0.15 * (e.viewings.size - 1).coerceAtLeast(0))
            p
        }

        // Afinidad = media suavizada de preferencia + un pequeño plus por frecuencia (si ves mucho un género, te interesa).
        fun <K> affinity(keysOf: (MovieEntry) -> List<K>, prior: Double): Map<K, Pair<Double, Int>> {
            val sum = HashMap<K, Double>()
            val cnt = HashMap<K, Int>()
            prefs.forEach { (e, p) ->
                keysOf(e).distinct().forEach { k ->
                    sum[k] = (sum[k] ?: 0.0) + p
                    cnt[k] = (cnt[k] ?: 0) + 1
                }
            }
            val maxN = cnt.values.maxOrNull() ?: 1
            return sum.mapValues { (k, s) ->
                val n = cnt.getValue(k)
                (s / (n + prior) + 0.35 * sqrt(n.toDouble() / maxN)) to n
            }
        }

        val genreAff = affinity({ e -> names(e.movie.genres).mapNotNull { GENRE_IDS[it.lowercase()] } }, 2.0)
            .mapValues { it.value.first }
        val decadeAff = affinity({ e -> listOfNotNull(e.movie.year?.let { it / 10 * 10 }) }, 3.0)
            .mapValues { it.value.first }
        val directors = affinity({ e -> names(e.movie.director) }, 1.0)
            .filter { it.value.second >= 2 && it.value.first > 0.15 }
            .entries.sortedByDescending { it.value.first }.take(4)
            .map { it.key to it.value.second }
        val actors = affinity({ e -> names(e.movie.actors).take(5) }, 2.0)
            .filter { it.value.second >= 3 && it.value.first > 0.15 }
            .entries.sortedByDescending { it.value.first }.take(4)
            .map { it.key to it.value.second }

        // Temas (palabras clave de TMDB), sin las genéricas que no dicen nada del argumento.
        val kwNames = HashMap<Long, String>()
        entries.forEach { e -> e.movie.keywordList().forEach { (id, n) -> kwNames[id] = n } }
        val kwStats = affinity(
            { e -> e.movie.keywordList().filter { it.second.lowercase() !in GENERIC_KEYWORDS }.map { it.first } },
            2.0,
        ).filter { it.value.second >= 2 }
        val keywordAff = kwStats.mapValues { it.value.first }
        val topKeywords = kwStats.entries.filter { it.value.second >= 3 && it.value.first > 0.3 }
            .sortedByDescending { it.value.first }.take(4).map { it.key }

        // Semillas: tus películas mejor valoradas (con un empujón a las vistas hace poco). Las 8 primeras fijas
        // y 6 más que rotan en cada "Actualizar", para descubrir cosas distintas.
        val today = LocalDate.now().toEpochDay()
        val ranked = prefs.entries
            .filter { it.key.movie.tmdbId != null && it.value > 0.2 }
            .map { (e, p) ->
                val days = if (e.lastDay > 0) today - e.lastDay else 3650
                e to p + 0.4 * max(0.0, 1.0 - days / 1095.0)
            }
            .sortedByDescending { it.second }
        val fixed = ranked.take(8)
        val pool = ranked.drop(8).take(60).shuffled(kotlin.random.Random(round))
        val seeds = fixed + pool.take(6)

        return Profile(prefs, genreAff, decadeAff, directors, actors, seeds, ratings.size, keywordAff, kwNames, topKeywords)
    }

    private class Cand(val item: TmdbItem) {
        var collab = 0.0
        var person = 0.0
        var genreBoost = 0.0
        var kwBoost = 0.0
        val reasons = HashMap<String, Double>()
        fun reason(r: String, w: Double) { reasons[r] = (reasons[r] ?: 0.0) + w }
    }

    suspend fun recommend(
        key: String,
        entries: List<MovieEntry>,
        exclude: Set<Long>,
        round: Int,
        onProgress: (String) -> Unit,
    ): List<Rec> = coroutineScope {
        val prof = profile(entries, round)
        val cands = HashMap<Long, Cand>()
        val lock = Any()
        val permits = Semaphore(4)
        var lastError: TmdbException? = null
        var okCalls = 0

        suspend fun <T> call(block: suspend () -> T): T? = permits.withPermit {
            try {
                block().also { synchronized(lock) { okCalls++ } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: TmdbException) {
                synchronized(lock) { lastError = e }
                null
            } catch (e: Exception) {
                null
            }
        }

        fun add(item: TmdbItem, f: (Cand) -> Unit) = synchronized(lock) {
            if (item.id in exclude) return@synchronized
            f(cands.getOrPut(item.id) { Cand(item) })
        }

        onProgress("Analizando tus gustos…")
        val jobs = ArrayList<kotlinx.coroutines.Deferred<Unit>>()

        // 1. Colaborativo: "a quien le gustó X también le gustó…"
        prof.seeds.forEach { (e, p) ->
            jobs += async {
                val list = call { Tmdb.recommendations(key, e.movie.tmdbId!!) } ?: return@async
                val w = max(p, 0.2)
                list.forEachIndexed { rank, it ->
                    val c = w * (1.0 - rank / 25.0)
                    add(it) { cand -> cand.collab += c; cand.reason("Porque te gustó «${e.movie.title}»", c) }
                }
            }
        }

        // 2. Personas afines: directores y actores que más disfrutas.
        prof.directors.forEach { (name, n) ->
            jobs += async {
                val person = call { Tmdb.searchPeople(key, name) }?.firstOrNull() ?: return@async
                val movies = call { Tmdb.personMovies(key, person.id, directing = true) } ?: return@async
                movies.filter { it.votes >= 50 }.forEach {
                    add(it) { c -> c.person += 1.0; c.reason("De $name, de quien has visto $n", 1.0) }
                }
            }
        }
        prof.actors.forEach { (name, n) ->
            jobs += async {
                val person = call { Tmdb.searchPeople(key, name) }?.firstOrNull() ?: return@async
                val movies = call { Tmdb.personMovies(key, person.id, directing = false) } ?: return@async
                movies.filter { it.votes >= 200 }.sortedByDescending { it.votes }.take(30).forEach {
                    add(it) { c -> c.person += 0.6; c.reason("Con $name ($n películas tuyas)", 0.6) }
                }
            }
        }

        // 3. Lo mejor de tus géneros favoritos (combinaciones de 2).
        val g = prof.topGenres.take(4)
        val pairs = listOfNotNull(
            g.getOrNull(0)?.let { a -> g.getOrNull(1)?.let { b -> a to b } },
            g.getOrNull(0)?.let { a -> g.getOrNull(2)?.let { b -> a to b } },
            g.getOrNull(1)?.let { a -> g.getOrNull(2)?.let { b -> a to b } },
            g.getOrNull(0)?.let { a -> g.getOrNull(3)?.let { b -> a to b } },
        )
        pairs.forEach { (a, b) ->
            jobs += async {
                val list = call { Tmdb.topRated(key, "$a,$b", page = 1 + round % 3) } ?: return@async
                val label = "Lo mejor de ${GENRE_NAMES[a]} y ${GENRE_NAMES[b]}"
                list.forEach { add(it) { c -> c.genreBoost += 0.5; c.reason(label, 0.35) } }
            }
        }

        // 4. Lo mejor de tus temas favoritos (palabras clave).
        prof.topKeywords.take(3).forEach { kw ->
            jobs += async {
                val list = call { Tmdb.byKeyword(key, kw, page = 1 + round % 2) } ?: return@async
                val label = "Tema: ${prof.keywordNames[kw] ?: "afín"}"
                list.forEach { add(it) { c -> c.kwBoost += 0.5; c.reason(label, 0.4) } }
            }
        }

        onProgress("Buscando películas para ti…")
        jobs.awaitAll()
        if (okCalls == 0) lastError?.let { throw it }

        // Temas de las mejores candidatas (una consulta por película, en caché).
        onProgress("Analizando temas…")
        val pre = rank(prof, cands.values.toList(), kwCache).take(90)
        if (prof.keywordAff.isNotEmpty()) {
            pre.map { it.first.item.id }.filter { !kwCache.containsKey(it) }.map { id ->
                async { call { Tmdb.keywords(key, id) }?.let { kwCache[id] = it } }
            }.awaitAll()
        }

        onProgress("Ordenando…")
        diversify(rank(prof, cands.values.toList(), kwCache))
    }

    private fun rank(prof: Profile, cands: List<Cand>, kw: Map<Long, List<Pair<Long, String>>>): List<Pair<Cand, Double>> {
        val today = LocalDate.now().toString()
        val valid = cands.filter { c ->
            val it = c.item
            it.votes >= 30 && it.date.isNotBlank() && it.date <= today && it.posterPath != null && 10770 !in it.genreIds
        }
        if (valid.isEmpty()) return emptyList()
        val kMin = prof.keywordAff.values.minOrNull() ?: 0.0
        val kMax = prof.keywordAff.values.maxOrNull() ?: 1.0

        val maxCollab = valid.maxOf { it.collab }.coerceAtLeast(1e-6)
        val maxPerson = valid.maxOf { it.person }.coerceAtLeast(1e-6)
        val gMin = prof.genreAff.values.minOrNull() ?: 0.0
        val gMax = prof.genreAff.values.maxOrNull() ?: 1.0
        val dMin = prof.decadeAff.values.minOrNull() ?: 0.0
        val dMax = prof.decadeAff.values.maxOrNull() ?: 1.0
        fun norm(v: Double, lo: Double, hi: Double) = if (hi - lo < 1e-6) 0.5 else ((v - lo) / (hi - lo)).coerceIn(0.0, 1.0)

        val scored = valid.map { c ->
            val it = c.item
            val gs = it.genreIds.mapNotNull { id -> prof.genreAff[id] }
            // Media de los géneros, pero tirando hacia el peor: un género que no te gusta resta.
            val genreFit = if (gs.isEmpty()) 0.3 else norm(0.6 * gs.average() + 0.4 * gs.min(), gMin, gMax)
            val decadeFit = it.year?.let { y -> prof.decadeAff[y / 10 * 10]?.let { v -> norm(v, dMin, dMax) } } ?: 0.3
            val quality = ((it.rating - 5.5) / 3.0).coerceIn(0.0, 1.0) * min(1.0, log10(it.votes + 1.0) / 3.5)
            val sources = listOf(c.collab > 0, c.person > 0, c.genreBoost > 0, c.kwBoost > 0).count { s -> s }
            // Tema: media de tus 3 temas más afines que comparte la película (neutral si no hay datos).
            val matched = (kw[it.id] ?: emptyList()).mapNotNull { (id, _) -> prof.keywordAff[id]?.let { a -> id to a } }
                .sortedByDescending { p -> p.second }.take(3)
            val kwFit = if (matched.isEmpty()) 0.3 else norm(matched.map { p -> p.second }.average(), kMin, kMax)
            if (matched.isNotEmpty() && kwFit > 0.55) {
                val name = kw[it.id]?.firstOrNull { p -> p.first == matched.first().first }?.second
                if (name != null) c.reasons["Tema: $name"] = 0.5 * kwFit
            }
            val score = 0.33 * sqrt(c.collab / maxCollab) +
                0.15 * (c.person / maxPerson) +
                0.17 * genreFit +
                0.06 * decadeFit +
                0.11 * quality +
                0.12 * kwFit +
                0.05 * (sources - 1) +
                0.03 * min(1.0, ln(1.0 + c.genreBoost)) +
                0.03 * min(1.0, ln(1.0 + c.kwBoost))
            c to score
        }.sortedByDescending { it.second }
        return scored
    }

    private fun diversify(scored: List<Pair<Cand, Double>>): List<Rec> {
        if (scored.isEmpty()) return emptyList()

        // Reordenado con diversidad: penaliza repetir el mismo motivo.
        val used = HashMap<String, Int>()
        val pool = scored.take(150).toMutableList()
        val out = ArrayList<Rec>()
        val top = scored.first().second
        while (pool.isNotEmpty() && out.size < 60) {
            val best = pool.maxBy { (c, s) -> s - 0.05 * (used[mainReason(c)] ?: 0) }
            pool.remove(best)
            val (c, s) = best
            val r = mainReason(c)
            used[r] = (used[r] ?: 0) + 1
            out += Rec(
                item = c.item,
                score = s,
                match = (55 + 44 * (s / top)).toInt().coerceIn(50, 99),
                reason = r,
                genres = c.item.genreIds.mapNotNull { GENRE_NAMES[it] },
            )
        }
        // La diversidad decide cuáles entran; se muestran de mayor a menor afinidad.
        return out.sortedByDescending { it.score }
    }

    private fun mainReason(c: Cand): String =
        c.reasons.maxByOrNull { it.value }?.key ?: "Encaja con tus gustos"
}
