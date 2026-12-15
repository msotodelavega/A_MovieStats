package com.movistat.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.movistat.app.MEDIUMS
import com.movistat.app.PLATFORMS
import com.movistat.app.formatDay
import com.movistat.app.ratingText
import com.movistat.app.splitTags
import com.movistat.app.todayEpochDay
import java.io.File
import kotlin.math.roundToInt

private object LeftHalfShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, 0f, size.width / 2f, size.height))
}

/**
 * Estrellas con precisión de media estrella. [value] va de 0 a 10.
 * Con [onChange] se puede tocar o deslizar el dedo; también se maneja con TalkBack.
 */
@Composable
fun RatingBar(
    value: Int,
    modifier: Modifier = Modifier,
    starSize: Dp = 28.dp,
    onChange: ((Int) -> Unit)? = null,
) {
    val gold = if (isSystemInDarkTheme()) Color(0xFFFFC107) else Color(0xFFC78500)
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)

    fun valueAt(x: Float, width: Int): Int = (((x / width) * 10f).toInt() + 1).coerceIn(1, 10)

    val gestures = if (onChange != null) {
        Modifier
            .pointerInput(onChange) {
                detectTapGestures { o -> onChange(valueAt(o.x, size.width)) }
            }
            .pointerInput(onChange) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onChange(valueAt(change.position.x, size.width))
                }
            }
    } else {
        Modifier
    }
    val description = if (value == 0) "Sin calificar" else "Calificación ${ratingText(value)} de 5"
    val semantic = Modifier.semantics {
        contentDescription = description
        if (onChange != null) {
            progressBarRangeInfo = ProgressBarRangeInfo(value / 2f, 0f..5f, 9)
            setProgress { target ->
                onChange((target * 2f).roundToInt().coerceIn(0, 10))
                true
            }
        }
    }

    Row(modifier.then(semantic).then(gestures)) {
        for (i in 0 until 5) {
            Box(Modifier.size(starSize)) {
                Icon(Icons.Filled.Star, contentDescription = null, tint = empty, modifier = Modifier.fillMaxSize())
                val fill = (value - i * 2).coerceIn(0, 2)
                if (fill > 0) {
                    val halfClip = if (fill == 1) Modifier.clip(LeftHalfShape) else Modifier
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        tint = gold,
                        modifier = Modifier.fillMaxSize().then(halfClip),
                    )
                }
            }
        }
    }
}

/** Calificación con valor en vivo y botón explícito para quitarla. */
@Composable
fun RatingInput(
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = 44.dp,
) {
    Column(modifier) {
        RatingBar(value, starSize = starSize, onChange = onChange)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (value > 0) "${ratingText(value)} / 5" else "Toca o desliza para calificar",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (value > 0) {
                TextButton(onClick = { onChange(0) }) { Text("Quitar calificación") }
            }
        }
    }
}

@Composable
fun Poster(path: String?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (path != null) {
            AsyncImage(
                model = if (path.startsWith("http")) path else File(path),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Filled.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}

/**
 * Campo de texto con sugerencias tomadas de lo ya registrado.
 * Con [single] = false acepta varios valores separados por comas (reparto, acompañantes).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    suggestions: List<String>,
    modifier: Modifier = Modifier,
    single: Boolean = false,
) {
    val token = if (single) value.trim() else value.substringAfterLast(',').trim()
    val chosen = if (single) emptySet() else value.splitTags().map { it.lowercase() }.toSet()
    val matches = if (token.isEmpty()) {
        emptyList()
    } else {
        suggestions
            .filter { it.contains(token, ignoreCase = true) && !it.equals(token, ignoreCase = true) && it.lowercase() !in chosen }
            .take(6)
    }
    Column(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            modifier = Modifier.fillMaxWidth(),
            maxLines = if (single) 1 else 3,
        )
        if (matches.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                matches.forEach { s ->
                    SuggestionChip(
                        onClick = {
                            if (single) {
                                onValueChange(s)
                            } else {
                                val before = value.substringBeforeLast(',', "").trim()
                                val prefix = if (before.isEmpty()) "" else "$before, "
                                onValueChange("$prefix$s, ")
                            }
                        },
                        label = { Text(s) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    epochDay: Long,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier.fillMaxWidth()) {
        Icon(Icons.Filled.DateRange, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("$label: ${formatDay(epochDay)}")
    }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (if (epochDay == 0L) todayEpochDay() else epochDay) * DAY_MILLIS,
            selectableDates = object : androidx.compose.material3.SelectableDates {
                // No se puede registrar una película como vista en el futuro.
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayEpochDay() * DAY_MILLIS
                override fun isSelectableYear(year: Int) = year <= java.time.LocalDate.now().year
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Math.floorDiv(it, DAY_MILLIS)) }
                    open = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } },
        ) {
            DatePicker(state = state)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediumChips(selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MEDIUMS.forEach { m ->
            FilterChip(selected = selected == m, onClick = { onSelect(if (selected == m) "" else m) }, label = { Text(m) })
        }
    }
}

/** Plataformas de streaming: solo se muestran si el medio es Streaming. Se guardan en "lugar". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlatformChips(medium: String, place: String, onPlace: (String) -> Unit) {
    if (medium != "Streaming") return
    var other by remember { mutableStateOf(place.isNotBlank() && place !in PLATFORMS) }
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        androidx.compose.material3.OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Plataforma", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (other) place.ifBlank { "Otra…" } else place.ifBlank { "Elegir…" },
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Sin especificar") }, onClick = { open = false; other = false; onPlace("") })
            PLATFORMS.forEach { p ->
                DropdownMenuItem(
                    text = { Text(p) },
                    onClick = { open = false; other = false; onPlace(p) },
                )
            }
            DropdownMenuItem(
                text = { Text("Otra…") },
                onClick = { open = false; other = true; if (place in PLATFORMS) onPlace("") },
            )
        }
    }
    if (other) {
        OutlinedTextField(
            place, { onPlace(it) },
            label = { Text("¿Cuál plataforma?") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun DropdownChip(label: String, options: List<String>, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onSelect(i) })
            }
        }
    }
}

private const val DAY_MILLIS = 86_400_000L

/** Abre la ficha completa de la película en TMDB (reparto, equipo, tráilers, dónde verla…). */
@androidx.compose.runtime.Composable
fun TmdbLinkButton(tmdbId: Long?, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier, label: String = "Ver ficha completa en TMDB") {
    if (tmdbId == null || tmdbId <= 0L) return
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.material3.OutlinedButton(
        onClick = {
            val uri = android.net.Uri.parse("https://www.themoviedb.org/movie/$tmdbId?language=es-ES")
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) }
        },
        modifier = modifier,
    ) { androidx.compose.material3.Text(label, maxLines = 1) }
}

private val MONTH_NAMES = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
)

/**
 * Fecha de una visualización con tres niveles de detalle, para las películas de las que solo
 * se recuerda el año (o el mes y el año): día exacto, mes y año, o solo el año.
 * [onChange] recibe el día guardado (1 del mes / 1 de enero si falta detalle) y la precisión (0, 1, 2).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ViewDateInput(
    epochDay: Long,
    precision: Int,
    onChange: (Long, Int) -> Unit,
    label: String = "Fecha en que la vi",
    /** Año de estreno de la película: si se da, aparece el atajo "Año de estreno". */
    releaseYear: Int? = null,
    /** Hora opcional (minutos desde medianoche, -1 = sin hora); solo con día exacto. */
    minute: Int = -1,
    onMinute: ((Int) -> Unit)? = null,
    /** Opción "Ahora" (la fecha y hora del momento de guardar). Si [onNow] es null no se ofrece. */
    now: Boolean = false,
    onNow: ((Boolean) -> Unit)? = null,
) {
    val today = java.time.LocalDate.now()
    val base = if (epochDay == 0L) today else java.time.LocalDate.ofEpochDay(epochDay)
    fun clamp(d: java.time.LocalDate) = if (d.isAfter(today)) today else d

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onNow != null) {
                FilterChip(selected = now, onClick = { onNow(true) }, label = { Text("Ahora") })
            }
            listOf("Día exacto", "Mes y año", "Solo el año").forEachIndexed { p, text ->
                FilterChip(
                    selected = !now && precision == p,
                    onClick = {
                        onNow?.invoke(false)
                        val d = when (p) {
                            0 -> base
                            1 -> base.withDayOfMonth(1)
                            else -> base.withDayOfYear(1)
                        }
                        onChange(clamp(d).toEpochDay(), p)
                    },
                    label = { Text(text) },
                )
            }
            if (releaseYear != null && releaseYear <= today.year) {
                FilterChip(
                    selected = !now && precision == 2 && base.year == releaseYear,
                    onClick = { onNow?.invoke(false); onChange(clamp(java.time.LocalDate.of(releaseYear, 1, 1)).toEpochDay(), 2) },
                    label = { Text("Año de estreno ($releaseYear)") },
                )
            }
        }
        if (now) {
            Text(
                "Se guardará con la fecha y la hora de este momento.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        when (precision) {
            0 -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(label, epochDay, { onChange(it, 0) })
                if (onMinute != null) TimeInput(minute, onMinute)
            }
            1 -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DropdownChip(MONTH_NAMES[base.monthValue - 1], MONTH_NAMES) { i ->
                    onChange(clamp(java.time.LocalDate.of(base.year, i + 1, 1)).toEpochDay(), 1)
                }
                YearField(base.year) { y -> onChange(clamp(java.time.LocalDate.of(y, base.monthValue, 1)).toEpochDay(), 1) }
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$label:")
                YearField(base.year) { y -> onChange(clamp(java.time.LocalDate.of(y, 1, 1)).toEpochDay(), 2) }
            }
        }
    }
}

/** Año como desplegable: del año actual hacia atrás hasta 1888 (la primera película). */
@Composable
private fun YearField(year: Int, onYear: (Int) -> Unit) {
    val years = remember { (java.time.LocalDate.now().year downTo 1888).toList() }
    DropdownChip(year.toString(), years.map { it.toString() }) { i -> onYear(years[i]) }
}

/** Dónde ver una película en tu país. [compact]: una línea corta para tarjetas; si no, el detalle completo. */
@Composable
fun ProvidersInfo(vm: com.movistat.app.MovistatViewModel, tmdbId: Long?, compact: Boolean = false) {
    if (tmdbId == null) return
    val region by vm.region.collectAsStateWithLifecycle()
    val p by androidx.compose.runtime.produceState<com.movistat.app.Providers?>(null, tmdbId, region) {
        value = vm.providersFor(tmdbId)
    }
    val info = p ?: return
    if (compact) {
        val line = when {
            info.subscription.isNotEmpty() ->
                info.subscription.take(2).joinToString(", ") + if (info.subscription.size > 2) " +${info.subscription.size - 2}" else ""
            info.free.isNotEmpty() -> "Gratis: " + info.free.first()
            info.rent.isNotEmpty() || info.buy.isNotEmpty() -> "Solo alquiler o compra"
            else -> null
        } ?: return
        Text(
            line,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Dónde verla (${vm.regionLabel(region)})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (!info.any) {
            Text(
                "Sin datos de plataformas para tu país.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            listOf(
                "Suscripción" to info.subscription,
                "Gratis" to info.free,
                "Alquiler" to info.rent,
                "Compra" to info.buy,
            ).filter { it.second.isNotEmpty() }.forEach { (label, names) ->
                Text("$label: ${names.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("Datos de JustWatch", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Hora opcional de la vista: botón que abre un selector, y "Quitar" para dejarla vacía. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeInput(minute: Int, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { open = true }) {
            Text(if (minute >= 0) "Hora: ${com.movistat.app.formatMinute(minute)}" else "Agregar hora (opcional)")
        }
        if (minute >= 0) TextButton(onClick = { onChange(-1) }) { Text("Quitar hora") }
    }
    if (open) {
        val start = if (minute >= 0) minute else 20 * 60
        val st = androidx.compose.material3.rememberTimePickerState(start / 60, start % 60, is24Hour = true)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { onChange(st.hour * 60 + st.minute); open = false }) { Text("Aceptar") } },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } },
            text = { androidx.compose.material3.TimePicker(state = st) },
        )
    }
}
