package com.movistat.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.movistat.app.formatDay
import com.movistat.app.splitTags
import java.io.File

private val Gold = Color(0xFFFFC107)

private object LeftHalfShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, 0f, size.width / 2f, size.height))
}

/**
 * Calificación en estrellas con media estrella de precisión.
 * [value] va de 0 a 10. Si [onChange] no es null se puede tocar; tocar el mismo valor lo borra.
 */
@Composable
fun RatingBar(
    value: Int,
    modifier: Modifier = Modifier,
    starSize: Dp = 28.dp,
    onChange: ((Int) -> Unit)? = null,
) {
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    val tap = if (onChange != null) {
        Modifier.pointerInput(onChange, value) {
            detectTapGestures { offset ->
                val v = ((offset.x / size.width) * 10f).toInt() + 1
                val nv = v.coerceIn(1, 10)
                onChange(if (nv == value) 0 else nv)
            }
        }
    } else {
        Modifier
    }
    Row(modifier.then(tap)) {
        for (i in 0 until 5) {
            Box(Modifier.size(starSize)) {
                Icon(Icons.Filled.Star, contentDescription = null, tint = empty, modifier = Modifier.fillMaxSize())
                val fill = (value - i * 2).coerceIn(0, 2)
                if (fill > 0) {
                    val clip = if (fill == 1) Modifier.clip(LeftHalfShape) else Modifier
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = null,
                        tint = Gold,
                        modifier = Modifier.fillMaxSize().then(clip),
                    )
                }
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
        val state = rememberDatePickerState(initialSelectedDateMillis = epochDay * DAY_MILLIS)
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

private const val DAY_MILLIS = 86_400_000L
