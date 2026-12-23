package com.movistat.app

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Estado del Catálogo. Vive en el ViewModel para que al cambiar de pestaña y volver
 * no se pierdan la búsqueda, los filtros, los resultados ni la posición del scroll.
 */
class CatalogState {
    var mode by mutableIntStateOf(0)
    var query by mutableStateOf("")
    var yearText by mutableStateOf("")
    /** Géneros elegidos (se piden todos a la vez). */
    var genres by mutableStateOf<Set<Int>>(emptySet())
    var sortIdx by mutableIntStateOf(0)
    /** Década elegida (año de inicio, p. ej. 1990) y país de origen (código ISO). */
    var decade by mutableStateOf<Int?>(null)
    var country by mutableStateOf<String?>(null)
    /** Duración: 0 = todas, 1 = largometrajes (más de 40 min), 2 = cortometrajes (40 min o menos). */
    var length by mutableStateOf(0)
    /** Películas marcadas para agregar en lote (se conservan al cargar más páginas). */
    val selected = androidx.compose.runtime.mutableStateMapOf<Long, TmdbItem>()

    /** Sube al tocar «Reintentar» para volver a pedir la lista tras un error. */
    var retryTick by mutableIntStateOf(0)
    /** Oculta las películas que ya están en Vistas. */
    var hideSeen by mutableStateOf(false)
    /** Plataformas elegidas (ids de TMDB) y sus nombres. */
    var providers by mutableStateOf<Set<Int>>(emptySet())
    var providerNames by mutableStateOf<Map<Int, String>>(emptyMap())
    /** Al venir de Estadísticas: abrir directamente la filmografía de la persona buscada. */
    var autoPick by mutableStateOf(false)
    var tab by mutableIntStateOf(0) // 0 = Más recientes

    var people by mutableStateOf<List<TmdbPerson>>(emptyList())
    var person by mutableStateOf<TmdbPerson?>(null)
    var results by mutableStateOf<List<TmdbItem>>(emptyList())
    var page by mutableIntStateOf(1)
    var canMore by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    /** Firma de la última carga completada: evita volver a llamar a TMDB al regresar a la pestaña. */
    var loadedSig: List<Any?>? = null

    /** Aumenta con cada carga nueva; descarta resultados de "cargar más" de una búsqueda anterior. */
    var generation = 0

    val grid = LazyGridState()

    /** Quita todos los filtros (no toca el texto de búsqueda). */
    fun clearFilters() {
        yearText = ""; genres = emptySet(); providers = emptySet(); decade = null; country = null; length = 0; sortIdx = 0
        if (mode != 0) changeMode(0)
    }

    fun changeMode(i: Int) {
        mode = i
        person = null
        people = emptyList()
        results = emptyList()
    }
}

/** Filtro con el que se abre el catálogo desde Estadísticas. */
data class FilterSeed(val genre: Int? = null, val decade: Int? = null, val country: String? = null)
