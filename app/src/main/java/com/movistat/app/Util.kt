package com.movistat.app

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val ALL_GENRES = listOf(
    "Acción", "Aventura", "Animación", "Biografía", "Bélica", "Ciencia ficción",
    "Comedia", "Crimen", "Documental", "Drama", "Familiar", "Fantasía",
    "Misterio", "Musical", "Romance", "Suspenso", "Terror", "Western",
)

val PLATFORMS = listOf("Netflix", "Prime Video", "Disney+", "HBO Max", "Apple TV+", "YouTube", "Paramount+", "Star+", "Starz", "Movistar TV", "Claro video", "Hulu", "Peacock", "Crunchyroll", "MUBI", "Pluto TV", "Tubi")
val MEDIUMS = listOf("Cine", "Streaming", "Televisión", "Disco", "Digital", "Otro")

private val ES = Locale.forLanguageTag("es")
private val DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", ES)

fun String.splitTags(): List<String> =
    split(',').map { it.trim() }.filter { it.isNotEmpty() }

fun todayEpochDay(): Long = LocalDate.now().toEpochDay()

/** Día 0 = fecha desconocida (p. ej. películas importadas sin fecha). */
fun formatDay(epochDay: Long): String =
    if (epochDay == 0L) "Sin fecha" else LocalDate.ofEpochDay(epochDay).format(DAY_FORMAT)

private val MONTH_YEAR_FORMAT = DateTimeFormatter.ofPattern("MMM yyyy", ES)

/** Fecha de una visualización según su precisión: "12 dic 2026", "dic 2026", "2026" o "Sin fecha". */
/** Hora actual en minutos desde medianoche. */
fun nowMinute(): Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }

fun formatMinute(m: Int): String = "%02d:%02d".format(m / 60, m % 60)

fun formatViewing(v: Viewing): String = when {
    v.dateEpochDay == 0L -> "Sin fecha"
    v.datePrecision == 2 -> LocalDate.ofEpochDay(v.dateEpochDay).year.toString()
    v.datePrecision == 1 -> LocalDate.ofEpochDay(v.dateEpochDay).format(MONTH_YEAR_FORMAT)
    v.minuteOfDay >= 0 -> formatDay(v.dateEpochDay) + " · " + formatMinute(v.minuteOfDay)
    else -> formatDay(v.dateEpochDay)
}

fun yearOf(epochDay: Long): Int = LocalDate.ofEpochDay(epochDay).year

fun monthOf(epochDay: Long): Int = LocalDate.ofEpochDay(epochDay).monthValue

/** Calificación 0..10 (medias estrellas) como texto: 7 -> "3.5". */
fun ratingText(rating: Int): String = if (rating % 2 == 0) "${rating / 2}" else "${rating / 2}.5"

private fun List<String>.byFrequency(): List<String> =
    filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .map { it.key }

fun List<MovieEntry>.placeSuggestions(): List<String> =
    flatMap { e -> e.viewings.map { v -> v.place.trim() } }.byFrequency()

fun List<MovieEntry>.directorSuggestions(): List<String> =
    map { e -> e.movie.director.trim() }.byFrequency()

fun List<MovieEntry>.actorSuggestions(): List<String> =
    flatMap { e -> e.movie.actors.splitTags() }.byFrequency()

fun List<MovieEntry>.companionSuggestions(): List<String> =
    flatMap { e -> e.viewings.flatMap { v -> v.companions.splitTags() } }.byFrequency()
