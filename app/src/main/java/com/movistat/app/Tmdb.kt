package com.movistat.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class TmdbException(message: String) : Exception(message)

data class TmdbItem(
    val id: Long,
    val title: String,
    val year: Int?,
    val posterPath: String?,
    val overview: String,
)

data class TmdbDetails(val movie: Movie, val posterPath: String?)

/**
 * Cliente mínimo de la API de TMDB (https://developer.themoviedb.org).
 * Acepta tanto la "API Key" (v3) como el "API Read Access Token" (empieza con "eyJ").
 */
object Tmdb {
    const val IMAGE_BASE = "https://image.tmdb.org/t/p/"

    /** Identificador de TMDB -> etiqueta. */
    val LISTS = listOf(
        "now_playing" to "En cartelera",
        "upcoming" to "Próximos estrenos",
        "popular" to "Populares",
    )

    suspend fun search(key: String, query: String): List<TmdbItem> =
        items(get(key, "/search/movie", mapOf("query" to query, "include_adult" to "false")))

    suspend fun list(key: String, kind: String): List<TmdbItem> =
        items(get(key, "/movie/$kind", emptyMap()))

    suspend fun details(key: String, id: Long): TmdbDetails {
        val j = get(key, "/movie/$id", mapOf("append_to_response" to "credits"))
        val credits = j.optJSONObject("credits")

        val actors = buildList {
            val cast = credits?.optJSONArray("cast")
            if (cast != null) for (i in 0 until minOf(cast.length(), 8)) add(cast.getJSONObject(i).optString("name"))
        }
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

        val movie = Movie(
            title = j.optString("title"),
            year = j.optString("release_date").take(4).toIntOrNull(),
            director = directors.joinToString(", "),
            genres = genres.filter { it.isNotBlank() }.joinToString(", "),
            actors = actors.filter { it.isNotBlank() }.joinToString(", "),
            runtimeMin = j.optInt("runtime").takeIf { it > 0 },
            tmdbId = id,
        )
        val poster = if (j.isNull("poster_path")) null else j.optString("poster_path")
        return TmdbDetails(movie, poster)
    }

    private fun items(j: JSONObject): List<TmdbItem> {
        val arr = j.optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
            TmdbItem(
                id = o.getLong("id"),
                title = o.optString("title"),
                year = o.optString("release_date").take(4).toIntOrNull(),
                posterPath = if (o.isNull("poster_path")) null else o.optString("poster_path"),
                overview = o.optString("overview"),
            )
        }
    }

    private suspend fun get(key: String, path: String, params: Map<String, String>): JSONObject =
        withContext(Dispatchers.IO) {
            val bearer = key.startsWith("eyJ")
            val all = params + ("language" to "es-ES") + if (bearer) emptyMap<String, String>() else mapOf("api_key" to key)
            val query = all.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
            val conn = URL("https://api.themoviedb.org/3$path?$query").openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 10_000
                conn.readTimeout = 15_000
                conn.setRequestProperty("Accept", "application/json")
                if (bearer) conn.setRequestProperty("Authorization", "Bearer $key")
                val code = conn.responseCode
                if (code == 401) throw TmdbException("La clave de TMDB no es válida.")
                if (code !in 200..299) throw TmdbException("TMDB respondió con error ($code).")
                JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            } catch (e: IOException) {
                throw TmdbException("Sin conexión a internet o TMDB no responde.")
            } finally {
                conn.disconnect()
            }
        }
}
