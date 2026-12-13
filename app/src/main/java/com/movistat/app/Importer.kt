package com.movistat.app

import android.content.Context
import android.net.Uri
import java.time.Instant
import java.time.ZoneId

/** Una fila de `movies_reviews.csv` (exportación de MoviesFad). */
data class FadRow(
    val tmdbId: Long,
    val name: String,
    /** Calificación 0..100 (porcentaje). */
    val percent: Int?,
    val review: String,
    /** Día (epoch day) en que se registró la reseña, si viene. */
    val day: Long?,
)

/** Progreso de una importación. [visible] = si se muestra el cuadro de avance. */
data class ImportState(
    val total: Int = 0,
    val done: Int = 0,
    val added: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val running: Boolean = true,
    val visible: Boolean = true,
    val message: String? = null,
)

object FadImport {
    /** Lee el CSV de reseñas de MoviesFad. Devuelve null si no tiene el formato esperado. */
    fun read(context: Context, uri: Uri): List<FadRow>? {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: return null
        val table = parseCsv(text.removePrefix("﻿"))
        if (table.isEmpty()) return null
        val header = table[0].withIndex().associate { it.value.trim() to it.index }
        val iId = header["movie.tmdbId"] ?: return null
        val iName = header["movie.name"]
        val iRating = header["review.rating"]
        val iType = header["review.ratingType"]
        val iReview = header["review.review"]
        val iDate = header["review.addDate"]

        fun cell(r: List<String>, i: Int?) = if (i != null && i < r.size) r[i].trim() else ""

        return table.drop(1).mapNotNull { r ->
            val id = cell(r, iId).toLongOrNull() ?: return@mapNotNull null
            val raw = cell(r, iRating).toDoubleOrNull()
            // Solo se interpretan porcentajes (0..100); otro tipo de escala se ignora.
            val percent = if (raw != null && (iType == null || cell(r, iType).equals("PERCENTAGE", true))) raw.toInt() else null
            val day = runCatching {
                Instant.parse(cell(r, iDate)).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            }.getOrNull()
            FadRow(id, cell(r, iName), percent, cell(r, iReview), day)
        }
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
