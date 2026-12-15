package com.movistat.app

import android.content.Context
import android.net.Uri
import java.time.LocalDate

/** Película del historial de MoviesFad ya combinada (vistas + reseñas). */
data class FadItem(
    val tmdbId: Long,
    val name: String,
    /** Calificación 0..100 (porcentaje), si hay reseña. */
    val percent: Int?,
    val review: String,
    /** Día (epoch day) de la visualización; 0 = no se conoce. */
    val day: Long,
    /** 0 = día exacto o desconocido, 1 = solo mes, 2 = solo año. */
    val precision: Int,
    val medium: String,
    val place: String,
    /** Hora de la vista (minutos desde medianoche) si MoviesFad la trae; -1 = sin hora. */
    val minute: Int = -1,
    /** Cuándo se registró en MoviesFad (epoch millis); 0 = se desconoce. */
    val createdAt: Long = 0,
)

/** Progreso de una importación. [visible] = si se muestra el cuadro de avance. */
data class ImportState(
    val total: Int = 0,
    val done: Int = 0,
    val added: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val undated: Int = 0,
    val running: Boolean = true,
    val visible: Boolean = true,
    val message: String? = null,
)

/** Marca que llevan las visualizaciones creadas por la importación (para poder refrescarlas). */
const val FAD_MARK = "Importada de MoviesFad"

object FadImport {
    /**
     * Lee `movies_watched.csv` y/o `movies_reviews.csv` (se reconocen por sus columnas) y los
     * combina por id de TMDB. Devuelve null si ningún archivo tiene el formato esperado.
     */
    fun read(context: Context, uris: List<Uri>): List<FadItem>? {
        val watched = LinkedHashMap<Long, Map<String, String>>()
        val reviews = LinkedHashMap<Long, Map<String, String>>()
        for (uri in uris) {
            val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: continue
            val table = parseCsv(text.removePrefix("﻿"))
            if (table.isEmpty()) continue
            val header = table[0].map { it.trim() }
            val target = when {
                "movie.tmdbId" in header && "watchedDate" in header -> watched
                "movie.tmdbId" in header && "review.rating" in header -> reviews
                else -> continue
            }
            val iId = header.indexOf("movie.tmdbId")
            for (r in table.drop(1)) {
                val id = r.getOrNull(iId)?.trim()?.toLongOrNull() ?: continue
                target[id] = header.indices.associate { header[it] to r.getOrElse(it) { "" }.trim() }
            }
        }
        if (watched.isEmpty() && reviews.isEmpty()) return null

        return (watched.keys + reviews.keys).map { id ->
            val w = watched[id]
            val r = reviews[id]
            val (day, precision) = parseDate(w?.get("watchedDate").orEmpty())
            val (medium, place) = mediumOf(w?.get("videoSource").orEmpty())
            val raw = r?.get("review.rating")?.toDoubleOrNull()
            val isPercent = r?.get("review.ratingType").let { it == null || it.isEmpty() || it.equals("PERCENTAGE", true) }
            FadItem(
                tmdbId = id,
                name = w?.get("movie.name") ?: r?.get("movie.name").orEmpty(),
                percent = if (raw != null && isPercent) raw.toInt() else null,
                review = r?.get("review.review").orEmpty(),
                day = day,
                precision = precision,
                medium = medium,
                place = place,
                createdAt = runCatching { java.time.Instant.parse(w?.get("createTimestamp").orEmpty()).toEpochMilli() }.getOrDefault(0L),
                minute = if (precision == 0) parseMinute(w?.get("watchedDate").orEmpty()) else -1,
            )
        }
    }

    private val FULL = Regex("""^(\d{4})-(\d{2})-(\d{2})""")
    private val MONTH = Regex("""^(\d{4})-(\d{2})$""")
    private val YEAR = Regex("""^(\d{4})$""")

    /** "2019-10-10T04:00-05:00[America/Bogota]" -> día local; "2019-10" -> 1 oct (aprox. mes); "2006" -> 1 ene (aprox. año). */
    private val TIME = Regex("""T(\d{2}):(\d{2})""")

    /** "2020-11-02T19:21-05:00[America/Bogota]" -> 1161 (hora local tal como la guardó MoviesFad); -1 si no trae hora. */
    fun parseMinute(s: String): Int {
        val m = TIME.find(s.trim()) ?: return -1
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) h * 60 + min else -1
    }

    fun parseDate(s: String): Pair<Long, Int> {
        val t = s.trim()
        return runCatching {
            FULL.find(t)?.let { m ->
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()).toEpochDay() to 0
            } ?: MONTH.matchEntire(t)?.let { m ->
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), 1).toEpochDay() to 1
            } ?: YEAR.matchEntire(t)?.let { m ->
                LocalDate.of(m.groupValues[1].toInt(), 1, 1).toEpochDay() to 2
            } ?: (0L to 0)
        }.getOrDefault(0L to 0)
    }

    /** Fuente de MoviesFad -> (medio de MovieStats, lugar). */
    fun mediumOf(source: String): Pair<String, String> = when {
        source == "cinema" -> "Cine" to ""
        source == "tv" -> "Televisión" to ""
        source == "physical" -> "Disco" to ""
        source == "digital" -> "Digital" to ""
        source == "streaming" -> "Streaming" to ""
        source.startsWith("streaming/") -> "Streaming" to when (val s = source.removePrefix("streaming/")) {
            "netflix" -> "Netflix"
            "hbo_max", "hbo" -> "HBO Max"
            "amazon_video" -> "Prime Video"
            "youtube" -> "YouTube"
            "disney_plus" -> "Disney+"
            "apple_tv" -> "Apple TV+"
            "movistar" -> "Movistar TV"
            else -> s.split('_', '-').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        }
        source.isBlank() -> "" to "" // MoviesFad no sabe dónde se vio: queda vacío, no "Otro"
        else -> "Otro" to ""
    }

    /** 0..100 % -> 0..10 (cada punto es media estrella). 0 = sin calificar. */
    fun toRating(percent: Int?): Int =
        if (percent == null || percent <= 0) 0 else ((percent + 5) / 10).coerceIn(1, 10)

    /** CSV (RFC 4180): comillas dobles, comas y saltos de línea dentro de campos entrecomillados. */
    fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(cell.toString())
                        cell.setLength(0)
                    }
                    '\r' -> {}
                    '\n' -> {
                        row.add(cell.toString())
                        cell.setLength(0)
                        rows.add(row)
                        row = ArrayList()
                    }
                    else -> cell.append(c)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotEmpty() } }
    }
}
