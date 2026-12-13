package com.movistat.app

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val ALL_GENRES = listOf(
    "Acción", "Aventura", "Animación", "Biografía", "Bélica", "Ciencia ficción",
    "Comedia", "Crimen", "Documental", "Drama", "Familiar", "Fantasía",
    "Misterio", "Musical", "Romance", "Suspenso", "Terror", "Western",
)

val MEDIUMS = listOf("Cine", "Streaming", "Televisión", "Disco", "Otro")

private val ES = Locale.forLanguageTag("es")
private val DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", ES)

fun String.splitTags(): List<String> =
    split(',').map { it.trim() }.filter { it.isNotEmpty() }

fun todayEpochDay(): Long = LocalDate.now().toEpochDay()

/** Día 0 = fecha desconocida (p. ej. películas importadas sin fecha). */
fun formatDay(epochDay: Long): String =
    if (epochDay == 0L) "Sin fecha" else LocalDate.ofEpochDay(epochDay).format(DAY_FORMAT)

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
