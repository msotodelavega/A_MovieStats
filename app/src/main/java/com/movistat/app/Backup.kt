package com.movistat.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Lo que hay dentro de una copia y lo que pasaría al restaurarla (sin tocar nada). */
data class BackupPreview(
    val movies: Int,
    val viewings: Int,
    val watch: Int,
    val currentMovies: Int,
    val currentViewings: Int,
    val currentWatch: Int,
    /** Películas que se agregarían al fusionar. */
    val newMovies: Int,
    val newWatch: Int,
)

/** Resultado de restaurar una copia de seguridad. */
data class RestoreResult(val added: Int, val skipped: Int, val watchAdded: Int)

/**
 * Copia de seguridad en un único archivo .zip: `data.json` con películas, visualizaciones y
 * "Por ver", más la carpeta `posters/` con las imágenes. Al restaurar se FUSIONA: se agregan
 * las películas que no están y no se modifica ni se borra nada de lo que ya hay.
 */
object Backup {
    private const val FORMAT = 1

    suspend fun export(context: Context, dao: MovieDao, uri: Uri) {
        val movies = dao.getMovies()
        val viewings = dao.getViewings().groupBy { it.movieId }
        val watch = dao.getWatch()

        val root = JSONObject()
        root.put("app", "MoviStat")
        root.put("format", FORMAT)
        root.put("exportedAt", System.currentTimeMillis())
        val arr = JSONArray()
        val posterFiles = LinkedHashMap<String, File>()
        movies.forEach { m ->
            val o = JSONObject()
            o.put("title", m.title)
            m.year?.let { o.put("year", it) }
            o.put("director", m.director)
            o.put("genres", m.genres)
            o.put("actors", m.actors)
            m.runtimeMin?.let { o.put("runtimeMin", it) }
            o.put("rating", m.rating)
            o.put("review", m.review)
            o.put("favorite", m.favorite)
            m.tmdbId?.let { o.put("tmdbId", it) }
            o.put("country", m.country)
            o.put("altTitle", m.altTitle)
            m.collectionId?.let { o.put("collectionId", it) }
            o.put("collectionName", m.collectionName)
            o.put("keywords", m.keywords)
            o.put("voiceActors", m.voiceActors)
            o.put("addedAt", m.addedAt)
            m.posterPath?.let { p ->
                if (p.startsWith("http")) {
                    o.put("posterUrl", p)
                    return@let
                }
                val f = File(p)
                if (f.exists()) {
                    posterFiles[f.name] = f
                    o.put("poster", f.name)
                }
            }
            val vs = JSONArray()
            viewings[m.id].orEmpty().forEach { v ->
                vs.put(
                    JSONObject()
                        .put("dateEpochDay", v.dateEpochDay)
                        .put("place", v.place)
                        .put("medium", v.medium)
                        .put("companions", v.companions)
                        .put("notes", v.notes)
                        .put("datePrecision", v.datePrecision)
                        .put("minuteOfDay", v.minuteOfDay),
                )
            }
            o.put("viewings", vs)
            arr.put(o)
        }
        root.put("movies", arr)
        val wl = JSONArray()
        watch.forEach { w ->
            wl.put(
                JSONObject()
                    .put("tmdbId", w.tmdbId)
                    .put("title", w.title)
                    .put("year", w.year ?: JSONObject.NULL)
                    .put("posterPath", w.posterPath ?: JSONObject.NULL)
                    .put("addedDay", w.addedDay),
            )
        }
        root.put("watchlist", wl)

        val out = context.contentResolver.openOutputStream(uri) ?: error("No se pudo abrir el archivo")
        ZipOutputStream(out.buffered()).use { zip ->
            posterFiles.forEach { (name, file) ->
                zip.putNextEntry(ZipEntry("posters/$name"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write(root.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    private fun readJson(context: Context, uri: Uri, postersDir: File?, restoredPosters: MutableMap<String, String>?): String? {
        var json: String? = null
        val input = context.contentResolver.openInputStream(uri) ?: error("No se pudo abrir el archivo")
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                when {
                    name == "data.json" -> json = zip.readBytes().toString(Charsets.UTF_8)
                    postersDir != null && restoredPosters != null && name.startsWith("posters/") && !e.isDirectory -> {
                        val base = name.removePrefix("posters/").substringAfterLast('/')
                        if (base.isNotEmpty()) {
                            val dest = File(postersDir, "${UUID.randomUUID()}.jpg")
                            FileOutputStream(dest).use { zip.copyTo(it) }
                            restoredPosters[base] = dest.absolutePath
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        return json
    }

    private fun parse(json: String?): JSONObject {
        val root = JSONObject(json ?: error("El archivo no es una copia de MovieStats"))
        if (root.optString("app") !in listOf("MoviStat", "MoviStats", "MovieStats")) error("El archivo no es una copia de MovieStats")
        return root
    }

    /** Lee la copia sin cambiar nada: cuántas películas trae y cuántas se agregarían al fusionar. */
    suspend fun preview(context: Context, dao: MovieDao, uri: Uri): BackupPreview {
        val root = parse(readJson(context, uri, null, null))
        val existing = dao.getMovies()
        val seenTmdb = existing.mapNotNull { it.tmdbId }.toMutableSet()
        val seenKeys = existing.map { it.title.trim().lowercase() to it.year }.toMutableSet()
        val movies = root.optJSONArray("movies") ?: JSONArray()
        var newMovies = 0
        var viewings = 0
        for (i in 0 until movies.length()) {
            val o = movies.getJSONObject(i)
            viewings += o.optJSONArray("viewings")?.length() ?: 0
            val year = if (o.has("year")) o.optInt("year") else null
            val tmdb = if (o.has("tmdbId")) o.optLong("tmdbId") else null
            val key = o.optString("title").trim().lowercase() to year
            val duplicate = (tmdb != null && tmdb in seenTmdb) || (tmdb == null && key in seenKeys)
            if (!duplicate) {
                newMovies++
                tmdb?.let { seenTmdb += it }
                seenKeys += key
            }
        }
        val wl = root.optJSONArray("watchlist") ?: JSONArray()
        val inList = dao.getWatch().map { it.tmdbId }.toMutableSet()
        var newWatch = 0
        for (i in 0 until wl.length()) {
            val t = wl.getJSONObject(i).optLong("tmdbId")
            if (t != 0L && t !in seenTmdb && t !in inList) {
                newWatch++
                inList += t
            }
        }
        return BackupPreview(
            movies = movies.length(), viewings = viewings, watch = wl.length(),
            currentMovies = existing.size, currentViewings = dao.getViewings().size, currentWatch = dao.getWatch().size,
            newMovies = newMovies, newWatch = newWatch,
        )
    }

    /** [replace] = true borra antes lo que hay y deja exactamente lo de la copia. */
    suspend fun restore(context: Context, dao: MovieDao, uri: Uri, replace: Boolean = false): RestoreResult {
        val postersDir = File(context.filesDir, "posters").apply { mkdirs() }
        val restoredPosters = HashMap<String, String>() // nombre original -> ruta nueva
        val root = parse(readJson(context, uri, postersDir, restoredPosters))

        // Reemplazar: ya validada la copia, se vacía lo actual (los pósters viejos se borran al terminar).
        val oldPosters = if (replace) dao.getMovies().mapNotNull { it.posterPath }.filter { !it.startsWith("http") } else emptyList()
        if (replace) {
            dao.deleteAllViewings()
            dao.deleteAllMovies()
            dao.deleteAllWatch()
        }
        val existing = dao.getMovies()
        val seenTmdb = existing.mapNotNull { it.tmdbId }.toMutableSet()
        val seenKeys = existing.map { it.title.trim().lowercase() to it.year }.toMutableSet()

        val usedPosters = HashSet<String>()
        var added = 0
        var skipped = 0
        val movies = root.optJSONArray("movies") ?: JSONArray()
        for (i in 0 until movies.length()) {
            val o = movies.getJSONObject(i)
            val title = o.optString("title")
            val year = if (o.has("year")) o.optInt("year") else null
            val tmdb = if (o.has("tmdbId")) o.optLong("tmdbId") else null
            val key = title.trim().lowercase() to year
            val duplicate = (tmdb != null && tmdb in seenTmdb) || (tmdb == null && key in seenKeys)
            if (duplicate) {
                skipped++
                continue
            }
            val movie = Movie(
                title = title,
                year = year,
                director = o.optString("director"),
                genres = o.optString("genres"),
                actors = o.optString("actors"),
                runtimeMin = if (o.has("runtimeMin")) o.optInt("runtimeMin").takeIf { it > 0 } else null,
                posterPath = o.optString("poster").takeIf { it.isNotEmpty() }?.let { restoredPosters[it] }
                    ?: o.optString("posterUrl").takeIf { it.isNotEmpty() },
                rating = o.optInt("rating").coerceIn(0, 10),
                review = o.optString("review"),
                favorite = o.optBoolean("favorite"),
                tmdbId = tmdb,
                country = o.optString("country"),
                altTitle = o.optString("altTitle"),
                collectionId = if (o.has("collectionId")) o.optLong("collectionId") else null,
                collectionName = o.optString("collectionName"),
                keywords = o.optString("keywords"),
                voiceActors = o.optString("voiceActors"),
                addedAt = o.optLong("addedAt", 0L),
            )
            movie.posterPath?.let { usedPosters += it }
            val id = dao.insertMovie(movie)
            val vs = o.optJSONArray("viewings") ?: JSONArray()
            for (j in 0 until vs.length()) {
                val v = vs.getJSONObject(j)
                dao.insertViewing(
                    Viewing(
                        movieId = id,
                        dateEpochDay = v.optLong("dateEpochDay"),
                        place = v.optString("place"),
                        medium = v.optString("medium", ""),
                        companions = v.optString("companions"),
                        notes = v.optString("notes"),
                        datePrecision = v.optInt("datePrecision", 0).coerceIn(0, 2),
                        minuteOfDay = v.optInt("minuteOfDay", -1).takeIf { it in 0..1439 } ?: -1,
                    ),
                )
            }
            tmdb?.let { seenTmdb += it }
            seenKeys += key
            added++
        }

        oldPosters.forEach { File(it).delete() }

        // Pósters de películas que ya existían (se omitieron): no dejar archivos sueltos.
        restoredPosters.values.filter { it !in usedPosters }.forEach { File(it).delete() }

        var watchAdded = 0
        val wl = root.optJSONArray("watchlist") ?: JSONArray()
        val seenNow = dao.getMovies().mapNotNull { it.tmdbId }.toSet()
        val inList = dao.getWatch().map { it.tmdbId }.toSet()
        for (i in 0 until wl.length()) {
            val w = wl.getJSONObject(i)
            val tmdb = w.optLong("tmdbId")
            if (tmdb == 0L || tmdb in seenNow || tmdb in inList) continue
            dao.insertWatchIfMissing(
                WatchItem(
                    tmdbId = tmdb,
                    title = w.optString("title"),
                    year = if (w.isNull("year")) null else w.optInt("year"),
                    posterPath = if (w.isNull("posterPath")) null else w.optString("posterPath"),
                    addedDay = w.optLong("addedDay"),
                ),
            )
            watchAdded++
        }
        return RestoreResult(added, skipped, watchAdded)
    }
}
