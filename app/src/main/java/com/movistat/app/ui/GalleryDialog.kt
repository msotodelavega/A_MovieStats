package com.movistat.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp

/** Pregunta cómo armar la galería para estados de WhatsApp o Instagram: formato y título. */
@Composable
fun GalleryDialog(count: Int, defaultTitle: String, onCreate: (title: String, grid: Boolean) -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(defaultTitle) }
    var grid by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Galería para estados") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (count == 1) "1 película seleccionada" else "$count películas seleccionadas", style = MaterialTheme.typography.bodyMedium)
                FilterChip(selected = grid, onClick = { grid = true }, label = { Text("Varias por imagen (se adapta a la cantidad)") })
                FilterChip(selected = !grid, onClick = { grid = false }, label = { Text("Una imagen por película") })
                if (grid) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título de la galería") }, singleLine = true)
                }
                Text(
                    "Se abrirá el menú de compartir con todas las imágenes (formato vertical): elige WhatsApp y luego " +
                        "«Mi estado», o Instagram e «Historia». WhatsApp admite hasta 30 imágenes a la vez.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(title.trim().ifBlank { defaultTitle }, grid) }) { Text("Crear") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
