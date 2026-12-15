package com.movistat.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.movistat.app.BackupPreview
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movistat.app.MovistatViewModel
import java.time.LocalDate

/** Ajustes: clave de TMDB y copia de seguridad (guardar y restaurar). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(vm: MovistatViewModel, onKey: () -> Unit, onDismiss: () -> Unit) {
    val feedback = LocalFeedback.current

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            vm.exportBackup(uri) { ok ->
                feedback.show(if (ok) "Copia guardada correctamente" else "No se pudo guardar la copia")
            }
            onDismiss()
        }
    }
    val scope = rememberCoroutineScope()
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    var confirmReplace by remember { mutableStateOf(false) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val p = vm.previewBackup(uri)
                if (p == null) {
                    feedback.show("No se pudo leer: el archivo no es una copia de MovieStats")
                } else {
                    pendingUri = uri
                    preview = p
                }
            }
        }
    }

    fun merge(uri: Uri) {
        vm.restoreBackup(uri, replace = false) { r ->
            feedback.show(
                when {
                    r == null -> "No se pudo restaurar la copia"
                    r.added == 0 && r.watchAdded == 0 -> "No había nada nuevo que restaurar (${r.skipped} ya estaban)"
                    else -> buildString {
                        append("Restauradas ${r.added} películas")
                        if (r.watchAdded > 0) append(" y ${r.watchAdded} en Por ver")
                        if (r.skipped > 0) append(" (${r.skipped} ya estaban)")
                    }
                },
            )
        }
    }

    fun replaceAll(uri: Uri) {
        vm.restoreBackup(uri, replace = true) { r ->
            if (r == null) {
                feedback.show("No se pudo reemplazar; no se cambió nada")
            } else {
                feedback.show("Copia restaurada: ${r.added} películas y ${r.watchAdded} en Por ver", "Deshacer") {
                    vm.undoReplace { u -> feedback.show(if (u != null) "Se restauró lo que tenías antes" else "No se pudo deshacer") }
                }
            }
        }
    }

    val pv = preview
    val uriNow = pendingUri
    if (pv != null && uriNow != null) {
        if (!confirmReplace) {
            AlertDialog(
                onDismissRequest = { preview = null; pendingUri = null },
                title = { Text("Restaurar copia") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("La copia trae ${pv.movies} películas, ${pv.viewings} visualizaciones y ${pv.watch} en Por ver.")
                        Text("Ahora tienes ${pv.currentMovies} películas, ${pv.currentViewings} visualizaciones y ${pv.currentWatch} en Por ver.")
                        Text("Fusionar: agrega ${pv.newMovies} películas y ${pv.newWatch} en Por ver; no se borra ni se cambia nada.", fontWeight = FontWeight.SemiBold)
                        Text("Reemplazar todo: borra lo que tienes y deja exactamente lo de la copia.")
                    }
                },
                confirmButton = {
                    TextButton(onClick = { merge(uriNow); preview = null; pendingUri = null; onDismiss() }) { Text("Fusionar") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = { confirmReplace = true }) { Text("Reemplazar todo") }
                        TextButton(onClick = { preview = null; pendingUri = null }) { Text("Cancelar") }
                    }
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { confirmReplace = false },
                title = { Text("¿Reemplazar todo?") },
                text = {
                    Text(
                        "Se borrarán tus ${pv.currentMovies} películas, ${pv.currentViewings} visualizaciones y ${pv.currentWatch} en Por ver, " +
                            "y quedará solo lo de la copia (${pv.movies} películas). Antes se guarda una copia interna de lo actual, " +
                            "y podrás deshacerlo desde el aviso que aparece al terminar.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = { replaceAll(uriNow); confirmReplace = false; preview = null; pendingUri = null; onDismiss() }) {
                        Text("Sí, reemplazar")
                    }
                },
                dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Volver") } },
            )
        }
    }

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setAutoBackupFolder(uri)
    }
    val auto by vm.autoBackup.collectAsStateWithLifecycle()

    val fadImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            vm.importMoviesFad(uris)
            onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Ajustes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            Text("Catálogo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            OutlinedButton(onClick = { onDismiss(); onKey() }, modifier = Modifier.fillMaxWidth()) {
                Text("Clave de TMDB")
            }

            val region by vm.region.collectAsStateWithLifecycle()
            DropdownChip(
                label = "Dónde verla: ${vm.regionLabel(region)}",
                options = vm.regions.map { vm.regionLabel(it) },
            ) { vm.setRegion(vm.regions[it]) }

            val minVotes by vm.minVotes.collectAsStateWithLifecycle()
            DropdownChip(
                label = "Mínimo de votos: " + if (minVotes == 0) "sin mínimo" else "$minVotes",
                options = vm.minVotesOptions.map { if (it == 0) "Sin mínimo" else "$it votos" },
            ) { vm.setMinVotes(vm.minVotesOptions[it]) }
            Text(
                "Al ordenar el catálogo por \"Mejor calificadas\": sin mínimo salen todas las películas, pero las de pocos votos pueden quedar primero.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                "Importar historial",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "Trae tu historial de MoviesFad. Elige a la vez movies_watched.csv (vistas, fechas y dónde) y " +
                    "movies_reviews.csv (calificaciones y reseñas); también sirve con uno solo. Necesita internet y la " +
                    "clave de TMDB; tarda unos minutos y se puede repetir sin duplicar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { fadImporter.launch(arrayOf("text/*", "text/csv", "application/csv", "*/*")) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Importar desde MoviesFad (CSV)") }

            Text(
                "Copia de seguridad",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "Guarda en un solo archivo tus películas, calificaciones, visualizaciones, pósters y la lista " +
                    "Por ver. Guárdalo en Drive o envíalo por correo para no perderlo si cambias de celular.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { exporter.launch("MovieStats-copia-${LocalDate.now()}.zip") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Guardar copia de seguridad") }
            OutlinedButton(
                onClick = { importer.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Restaurar desde una copia") }
            Text(
                "Copia automática semanal",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (auto.folder == null) {
                Text(
                    "Elige una carpeta (por ejemplo en Drive o en tu almacenamiento) y la app guardará sola una copia " +
                        "cada semana al abrirla. Conserva las 4 más recientes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { treePicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Activar: elegir carpeta")
                }
            } else {
                val last = if (auto.lastMillis > 0) {
                    java.time.Instant.ofEpochMilli(auto.lastMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
                } else {
                    "aún ninguna"
                }
                Text(
                    "Activada · carpeta: ${auto.folder} · última copia: $last",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (auto.running) Text("Guardando copia…", style = MaterialTheme.typography.bodySmall)
                auto.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                OutlinedButton(onClick = { vm.runAutoBackup(force = true) }, modifier = Modifier.fillMaxWidth(), enabled = !auto.running) {
                    Text("Hacer una copia ahora")
                }
                OutlinedButton(onClick = { treePicker.launch(null) }, modifier = Modifier.fillMaxWidth()) { Text("Cambiar carpeta") }
                OutlinedButton(onClick = { vm.disableAutoBackup() }, modifier = Modifier.fillMaxWidth()) { Text("Desactivar") }
            }
            Text(
                "Al restaurar eliges: fusionar (agrega lo que falta y no borra nada) o reemplazar todo (deja exactamente lo de la copia, con opción de deshacer).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text("Acerca de", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val version = remember {
                runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(androidx.compose.ui.graphics.Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { c -> android.widget.ImageView(c).apply { setImageResource(com.movistat.app.R.drawable.ic_launcher_foreground) } },
                        modifier = Modifier.size(72.dp),
                    )
                }
                Column {
                    Text("MovieStats", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (version.isNotBlank()) Text("Versión $version", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Tu diario de películas. Datos de películas y pósters: TMDB. Disponibilidad en plataformas: JustWatch.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
