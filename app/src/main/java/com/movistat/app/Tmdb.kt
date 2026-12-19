package com.movistat.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

class TmdbException(message: String, val code: Int = 0, val retryAfterSec: Int = 0) : Exception(message) {
    val notFound get() = code == 404
}

data class TmdbItem(
    val id: Long,
    val title: String,
    val year: Int?,
    val posterPath: String?,
    val overview: String,
    val date: String = "",
    val genreIds: List<Int> = emptyList(),
    val popularity: Double = 0.0,
    val rating: Double = 0.0,
    val votes: Int = 0,
    val originalTitle: String = "",
    val originalLanguage: String = "",
)

/** Colección (saga) de TMDB; [released] cuenta solo las películas ya estrenadas. */
data class TmdbCollection(val id: Long, val name: String, val parts: List<TmdbItem>) {
    val released: Int get() = parts.count { it.date.isNotBlank() && it.date <= LocalDate.now().toString() }
}

data class TmdbPerson(val id: Long, val name: String, val department: String, val profilePath: String?)

data class TmdbGenre(val id: Int, val name: String)

/** Dónde ver una película en un país (datos de JustWatch vía TMDB). */
data class Providers(
    val country: String,
    val subscription: List<String>,
    val free: List<String>,
    val rent: List<String>,
    val buy: List<String>,
) {
    val any: Boolean get() = subscription.isNotEmpty() || free.isNotEmpty() || rent.isNotEmpty() || buy.isNotEmpty()
}

data class TmdbDetails(val movie: Movie, val posterPath: String?)

/**
 * Cliente mínimo de la API de TMDB (https://developer.themoviedb.org).
 * Acepta tanto la "API Key" (v3) como el "API Read Access Token" (empieza con "eyJ").
 */
object Tmdb {
    const val IMAGE_BASE = "https://image.tmdb.org/t/p/"

    /** Identificador de TMDB -> etiqueta. */
    val LISTS = listOf(
        "recent" to "Más recientes",
        "popular" to "Más populares",
        "upcoming" to "Próximos estrenos",
        "all" to "Todas",
    )

    /** Géneros de TMDB (los identificadores son fijos). */
    val GENRES = listOf(
        TmdbGenre(28, "Acción"), TmdbGenre(12, "Aventura"), TmdbGenre(16, "Animación"),
        TmdbGenre(35, "Comedia"), TmdbGenre(80, "Crimen"), TmdbGenre(99, "Documental"),
        TmdbGenre(18, "Drama"), TmdbGenre(10751, "Familia"), TmdbGenre(14, "Fantasía"),
        TmdbGenre(36, "Historia"), TmdbGenre(27, "Terror"), TmdbGenre(10402, "Música"),
        TmdbGenre(9648, "Misterio"), TmdbGenre(10749, "Romance"), TmdbGenre(878, "Ciencia ficción"),
        TmdbGenre(53, "Suspense"), TmdbGenre(10752, "Bélica"), TmdbGenre(37, "Western"),
    )

    /** Id de género a partir de su nombre en español (con los alias que usa TMDB en las fichas). */
    fun genreIdByName(name: String): Int? {
        val n = name.trim().lowercase()
        return GENRES.firstOrNull { it.name.lowercase() == n }?.id
            ?: mapOf("thriller" to 53, "ciencia-ficción" to 878, "película de tv" to 10770)[n]
    }

    private val COUNTRY_CODES: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        java.util.Locale.getISOCountries().forEach { c ->
            m.putIfAbsent(java.util.Locale("", c).getDisplayCountry(java.util.Locale("es")).replace(",", "").lowercase(), c)
        }
        java.util.Locale.getISOCountries().forEach { c ->
            m.putIfAbsent(java.util.Locale("", c).getDisplayCountry(java.util.Locale.ENGLISH).replace(",", "").lowercase(), c)
        }
        m
    }

    /** Código ISO de un país a partir de su nombre (en español o inglés), o null. */
    fun countryCode(name: String): String? = COUNTRY_CODES[name.trim().lowercase()]

    /** Todos los países (código, nombre en español), ordenados por nombre. */
    fun countryList(): List<Pair<String, String>> =
        java.util.Locale.getISOCountries()
            .map { it to java.util.Locale("", it).getDisplayCountry(java.util.Locale("es")) }
            .filter { it.second.isNotBlank() }
            .sortedBy { it.second }

    suspend fun search(key: String, query: String, year: Int?, page: Int): List<TmdbItem> {
        val p = mutableMapOf("query" to query, "include_adult" to "false", "page" to page.toString())
        if (year != null) p["primary_release_year"] = year.toString()
        return fetchItems(key, "/search/movie", p)
    }

    suspend fun list(key: String, kind: String, page: Int): List<TmdbItem> =
        fetchItems(key, "/movie/$kind", mapOf("page" to page.toString()))

    /** Estrenos ya publicados, del más nuevo al más antiguo (sin cortos). */
    suspend fun recent(key: String, page: Int): List<TmdbItem> =
        fetchItems(
            key,
            "/discover/movie",
            mapOf(
                "sort_by" to "primary_release_date.desc",
                "primary_release_date.lte" to LocalDate.now().toString(),
                "with_runtime.gte" to "60",
                "vote_count.gte" to "3",
                "include_adult" to "false",
                "page" to page.toString(),
            ),
        )

    /** Explorar el catálogo por año y/o género. [sort] es un valor de sort_by de TMDB. */
    suspend fun discover(
        key: String, year: Int?, genres: Set<Int>, sort: String, page: Int,
        providers: Set<Int> = emptySet(), region: String = "CO",
        decade: Int? = null, country: String? = null, minVotes: Int = 0, length: Int = 0,
    ): List<TmdbItem> {
        val p = mutableMapOf("sort_by" to sort, "include_adult" to "false", "page" to page.toString())
        if (providers.isNotEmpty()) {
            p["with_watch_providers"] = providers.joinToString("|")
            p["watch_region"] = region
            p["with_watch_monetization_types"] = "flatrate|free|ads"
        }
        if (year != null) p["primary_release_year"] = year.toString()
        if (genres.isNotEmpty()) p["with_genres"] = genres.joinToString(",")
        // Al ordenar por nota se puede exigir un mínimo de votos (se cambia en Ajustes; por defecto, sin mínimo).
        if (sort.startsWith("vote_average") && minVotes > 0) p["vote_count.gte"] = minVotes.toString()
        if (sort.startsWith("title")) p["vote_count.gte"] = "1"
        if (sort.startsWith("primary_release_date")) {
            p["vote_count.gte"] = "10"
            p["primary_release_date.lte"] = LocalDate.now().toString()
        }
        if (decade != null) {
            p["primary_release_date.gte"] = "$decade-01-01"
            val end = "${decade + 9}-12-31"
            p["primary_release_date.lte"] = p["primary_release_date.lte"]?.let { minOf(it, end) } ?: end
        }
        if (country != null) p["with_origin_country"] = country
        if (length == 1) p["with_runtime.gte"] = "41"
        if (length == 2) p["with_runtime.lte"] = "40"
        return fetchItems(key, "/discover/movie", p)
    }

    /** Películas que TMDB recomienda a partir de otra (lo que vieron y valoraron quienes la vieron). */
    suspend fun recommendations(key: String, id: Long): List<TmdbItem> =
        fetchItems(key, "/movie/$id/recommendations", mapOf("page" to "1"))

    /** Mejor valoradas que tengan todos estos géneros ([genres] separados por coma). */
    suspend fun topRated(key: String, genres: String, page: Int): List<TmdbItem> =
        fetchItems(
            key,
            "/discover/movie",
            mapOf(
                "with_genres" to genres,
                "sort_by" to "vote_average.desc",
                "vote_count.gte" to "500",
                "include_adult" to "false",
                "page" to page.toString(),
            ),
        )

    /** Plataformas donde está disponible [id] en [country] (código ISO, p. ej. "CO"); null si no hay datos del país. */
    suspend fun providers(key: String, id: Long, country: String): Providers? {
        val r = get(key, "/movie/$id/watch/providers", emptyMap()).optJSONObject("results")?.optJSONObject(country)
            ?: return null
        fun names(k: String): List<String> {
            val a = r.optJSONArray(k) ?: return emptyList()
            return (0 until a.length()).map { a.getJSONObject(it).optString("provider_name") }.filter { it.isNotBlank() }
        }
        return Providers(country, names("flatrate"), names("free") + names("ads"), names("rent"), names("buy"))
    }

    /** Películas de una colección, de la más antigua a la más reciente. */
    suspend fun collection(key: String, id: Long): TmdbCollection {
        val j = get(key, "/collection/$id", emptyMap())
        val arr = j.optJSONArray("parts")
        var parts = if (arr == null) emptyList() else (0 until arr.length()).map { parseItem(arr.getJSONObject(it)) }
        val untranslated = parts.filter { it.title == it.originalTitle && it.originalLanguage !in setOf("es", "en") && it.originalLanguage.isNotBlank() }
        if (untranslated.isNotEmpty()) {
            try {
                val ja = get(key, "/collection/$id", emptyMap(), language = "en-US").optJSONArray("parts")
                if (ja != null) {
                    val en = (0 until ja.length()).map { parseItem(ja.getJSONObject(it)) }.associate { it.id to it.title }
                    parts = parts.map { p -> if (p in untranslated && !en[p.id].isNullOrBlank()) p.copy(title = en.getValue(p.id)) else p }
                }
            } catch (e: TmdbException) {
            }
        }
        return TmdbCollection(id, j.optString("name"), parts.sortedBy { it.date.ifBlank { "9999" } })
    }

    private val VOICE_MARK = Regex("\\([^)]*(voice|voz)[^)]*\\)", RegexOption.IGNORE_CASE)

    /** Entre los 30 primeros del reparto, quienes figuran como voz (p. ej. "Woody (voice)"). */
    private fun voiceNames(credits: JSONObject?): List<String> {
        val cast = credits?.optJSONArray("cast") ?: return emptyList()
        return (0 until minOf(cast.length(), 30)).map { cast.getJSONObject(it) }
            .filter { VOICE_MARK.containsMatchIn(it.optString("character")) }
            .map { it.optString("name") }.filter { it.isNotBlank() }
    }

    /** Actores de voz de una película (una consulta al reparto). */
    suspend fun voiceActors(key: String, id: Long): List<String> =
        voiceNames(get(key, "/movie/$id/credits", emptyMap()))

    private fun parseKeywords(o: JSONObject?): List<Pair<Long, String>> {
        val a = o?.optJSONArray("keywords") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { it.getLong("id") to it.optString("name") }.filter { it.second.isNotBlank() }
    }

    fun encodeKeywords(list: List<Pair<Long, String>>): String =
        list.take(20).joinToString(";") { "${it.first}:${it.second.replace(";", " ").replace(":", " ")}" }

    /** Palabras clave (temas) de una película. */
    suspend fun keywords(key: String, id: Long): List<Pair<Long, String>> =
        parseKeywords(get(key, "/movie/$id/keywords", emptyMap()))

    /** Lo mejor valorado de un tema (palabra clave). */
    suspend fun byKeyword(key: String, keywordId: Long, page: Int): List<TmdbItem> =
        fetchItems(
            key,
            "/discover/movie",
            mapOf(
                "with_keywords" to keywordId.toString(),
                "sort_by" to "vote_average.desc",
                "vote_count.gte" to "300",
                "include_adult" to "false",
                "page" to page.toString(),
            ),
        )

    /** Plataformas de streaming de un país, de la más popular a la menos. */
    suspend fun providerList(key: String, region: String): List<Pair<Int, String>> {
        val arr = get(key, "/watch/providers/movie", mapOf("watch_region" to region)).optJSONArray("results")
            ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }
            .sortedBy { it.optJSONObject("display_priorities")?.optInt(region, 999) ?: 999 }
            .take(30)
            .map { it.getInt("provider_id") to it.optString("provider_name") }
            .filter { it.second.isNotBlank() }
    }

    suspend fun searchPeople(key: String, query: String): List<TmdbPerson> {
        val arr = get(key, "/search/person", mapOf("query" to query, "include_adult" to "false"))
            .optJSONArray("results") ?: return emptyList()
        return (0 until minOf(arr.length(), 12)).map { arr.getJSONObject(it) }.map { o ->
            TmdbPerson(
                id = o.getLong("id"),
                name = o.optString("name"),
                department = o.optString("known_for_department"),
                profilePath = if (o.isNull("profile_path")) null else o.optString("profile_path"),
            )
        }
    }

    /** Todas las películas de una persona, como actor/actriz o como director. */
    suspend fun personMovies(key: String, personId: Long, directing: Boolean): List<TmdbItem> {
        val j = get(key, "/person/$personId/movie_credits", emptyMap())
        val arr = j.optJSONArray(if (directing) "crew" else "cast") ?: return emptyList()
        return (0 until arr.length())
            .map { arr.getJSONObject(it) }
            .filter { !directing || it.optString("job") == "Director" }
            .map { parseItem(it) }
            .distinctBy { it.id }
    }

    suspend fun details(key: String, id: Long): TmdbDetails {
        val j = get(key, "/movie/$id", mapOf("append_to_response" to "credits,keywords"))
        val credits = j.optJSONObject("credits")

        val actors = buildList {
            val cast = credits?.optJSONArray("cast")
            if (cast != null) for (i in 0 until minOf(cast.length(), 30)) add(cast.getJSONObject(i).optString("name"))
        }
        val voices = voiceNames(credits)
        val directors = buildList {
            val crew = credits?.optJSONArray("crew")
            if (crew != null) {
                for (i in 0 until crew.length()) {
                    val o = crew.getJSONObject(i)
                    if (o.optString("job") == "Director") add(o.optString("name"))
                }
            }
        }.distinct()
        val genres = buildList {
            val g = j.optJSONArray("genres")
            if (g != null) for (i in 0 until g.length()) add(g.getJSONObject(i).optString("name"))
        }

        val countries = buildList {
            val c = j.optJSONArray("production_countries")
            if (c != null) for (i in 0 until c.length()) {
                val iso = c.getJSONObject(i).optString("iso_3166_1")
                val name = if (iso.isNotBlank()) java.util.Locale("", iso).getDisplayCountry(java.util.Locale("es")) else ""
                add(name.ifBlank { c.getJSONObject(i).optString("name") }.replace(",", ""))
            }
        }

        var title = j.optString("title")
        // El título en inglés se pide una sola vez, aunque se use en dos sitios.
        var enCache: String? = null
        suspend fun enTitle(): String = enCache ?: (
            try { get(key, "/movie/$id", emptyMap(), language = "en-US").optString("title") } catch (e: TmdbException) { "" }
            ).also { enCache = it }
        val origLang = j.optString("original_language")
        if (title == j.optString("original_title") && origLang.isNotBlank() && origLang != "es" && origLang != "en") {
            // Sin traducción al español: el título en inglés, si existe.
            val en = enTitle()
            if (en.isNotBlank()) title = en
        }
        val orig = j.optString("original_title")
        val alt = listOf(orig, enTitle()).filter { it.isNotBlank() && !it.equals(title, ignoreCase = true) }.distinct().joinToString(" | ")
        val kws = parseKeywords(j.optJSONObject("keywords"))
        val col = j.optJSONObject("belongs_to_collection")
        val movie = Movie(
            title = title,
            altTitle = alt,
            collectionId = col?.optLong("id")?.takeIf { it > 0 },
            collectionName = col?.optString("name").orEmpty(),
            keywords = encodeKeywords(kws),
            voiceActors = voices.joinToString(", "),
            year = j.optString("release_date").take(4).toIntOrNull(),
            director = directors.joinToString(", "),
            genres = genres.filter { it.isNotBlank() }.joinToString(", "),
            actors = actors.filter { it.isNotBlank() }.joinToString(", "),
            runtimeMin = j.optInt("runtime").takeIf { it > 0 },
            tmdbId = id,
            country = countries.filter { it.isNotBlank() }.joinToString(", "),
        )
        val poster = if (j.isNull("poster_path")) null else j.optString("poster_path")
        return TmdbDetails(movie, poster)
    }

    /** Letras que no son latinas (hindi, malayalam, coreano, árabe…). */
    private fun nonLatin(t: String): Boolean = t.any { c ->
        c.isLetter() && Character.UnicodeScript.of(c.code) !in setOf(Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED)
    }

    /**
     * Lista de películas con título en español latino; si TMDB no tiene traducción al español
     * (el título queda igual al original, en otro idioma), usa el título en inglés si existe.
     */
    private suspend fun fetchItems(key: String, path: String, params: Map<String, String>): List<TmdbItem> {
        val j = get(key, path, params)
        val list = items(j)
        val untranslated = list.filter { it.title == it.originalTitle && it.originalLanguage !in setOf("es", "en") && it.originalLanguage.isNotBlank() }
        if (untranslated.isEmpty()) return list
        val en = try {
            items(get(key, path, params, language = "en-US")).associate { it.id to it.title }
        } catch (e: TmdbException) {
            return list
        }
        return list.map { it ->
            val t = if (it in untranslated) en[it.id] else null
            if (t != null && t.isNotBlank() && t != it.title) it.copy(title = t) else it
        }
    }

    private fun parseItem(o: JSONObject): TmdbItem {
        val date = o.optString("release_date")
        val genres = buildList {
            val g = o.optJSONArray("genre_ids")
            if (g != null) for (i in 0 until g.length()) add(g.getInt(i))
        }
        return TmdbItem(
            id = o.getLong("id"),
            title = o.optString("title"),
            year = date.take(4).toIntOrNull(),
            posterPath = if (o.isNull("poster_path")) null else o.optString("poster_path"),
            overview = o.optString("overview"),
            date = date,
            genreIds = genres,
            popularity = o.optDouble("popularity", 0.0),
            rating = o.optDouble("vote_average", 0.0),
            votes = o.optInt("vote_count", 0),
            originalTitle = o.optString("original_title"),
            originalLanguage = o.optString("original_language"),
        )
    }

    private fun items(j: JSONObject): List<TmdbItem> {
        val arr = j.optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).map { parseItem(arr.getJSONObject(it)) }
    }

    /** Pide a TMDB; ante 429 o error del servidor reintenta hasta 2 veces respetando Retry-After. */
    private suspend fun get(key: String, path: String, params: Map<String, String>, language: String = "es-MX"): JSONObject {
        var tries = 0
        while (true) {
            try {
                return getOnce(key, path, params, language)
            } catch (e: TmdbException) {
                if ((e.code == 429 || e.code >= 500) && tries++ < 2) {
                    kotlinx.coroutines.delay((e.retryAfterSec.takeIf { it > 0 } ?: 2).coerceAtMost(10) * 1000L)
                } else {
                    throw e
                }
            }
        }
    }

    private suspend fun getOnce(key: String, path: String, params: Map<String, String>, language: String): JSONObject =
        withContext(Dispatchers.IO) {
            val bearer = key.startsWith("eyJ")
            val all = params + ("language" to language) + if (bearer) emptyMap<String, String>() else mapOf("api_key" to key)
            val query = all.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
            val conn = URL("https://api.themoviedb.org/3$path?$query").openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 10_000
                conn.readTimeout = 15_000
                conn.setRequestProperty("Accept", "application/json")
                if (bearer) conn.setRequestProperty("Authorization", "Bearer $key")
                val code = conn.responseCode
                if (code == 401) throw TmdbException("La clave de TMDB no es válida.")
                if (code !in 200..299) {
                    throw TmdbException("TMDB respondió con error ($code).", code, conn.getHeaderField("Retry-After")?.toIntOrNull() ?: 0)
                }
                JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            } catch (e: IOException) {
                throw TmdbException("Sin conexión a internet o TMDB no responde.")
            } finally {
                conn.disconnect()
            }
        }
}
