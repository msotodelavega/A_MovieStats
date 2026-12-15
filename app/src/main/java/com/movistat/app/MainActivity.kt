package com.movistat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.movistat.app.ui.CatalogScreen
import com.movistat.app.ui.CollectionScreen
import com.movistat.app.ui.CollectionsScreen
import com.movistat.app.ui.DetailScreen
import com.movistat.app.ui.Feedback
import com.movistat.app.ui.FormScreen
import com.movistat.app.ui.HomeScreen
import com.movistat.app.ui.LocalFeedback
import com.movistat.app.ui.MovistatTheme
import com.movistat.app.ui.RecsScreen
import com.movistat.app.ui.StatsScreen
import com.movistat.app.ui.WatchScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MovistatTheme {
                AppNav()
            }
        }
    }
}

private fun NavHostController.goToTab(route: String) {
    navigate(route) {
        popUpTo("catalog") {
            inclusive = false
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun AppNav(vm: MovistatViewModel = viewModel()) {
    val nav = rememberNavController()
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val feedback = remember { Feedback(snackbarHost, scope) }
    val bottom: @Composable () -> Unit = { BottomBar(nav) }
    val idArg = listOf(navArgument("id") { type = NavType.LongType })

    // Completa país y reparto de las películas registradas antes de que la app los guardara.
    val loaded = vm.entries.collectAsStateWithLifecycle().value != null
    val key = vm.apiKey.collectAsStateWithLifecycle().value
    LaunchedEffect(loaded, key) { if (loaded) { vm.backfillDetails(); vm.backfillKeywords(); vm.backfillVoices(); vm.retitleLatam(); vm.runAutoBackup() } }

    val importState = vm.importState.collectAsStateWithLifecycle().value

    CompositionLocalProvider(LocalFeedback provides feedback) {
        Box(Modifier.fillMaxSize()) {
            if (importState != null && importState.visible) ImportDialog(importState, vm)
            NavHost(nav, startDestination = "catalog") {
                composable("catalog") {
                    CatalogScreen(
                        vm = vm,
                        onPicked = { nav.navigate("form/0") },
                        onManual = { vm.clearDraft(); nav.navigate("form/0") },
                        onOpenExisting = { id -> nav.navigate("detail/$id") },
                        bottomBar = bottom,
                    )
                }
                composable("recs") {
                    RecsScreen(
                        vm = vm,
                        onFull = { nav.navigate("form/0") },
                        onOpenExisting = { id -> nav.navigate("detail/$id") },
                        onGoCatalog = { nav.goToTab("catalog") },
                        bottomBar = bottom,
                    )
                }
                composable("watch") {
                    WatchScreen(
                        vm = vm,
                        onFull = { nav.navigate("form/0") },
                        onOpenExisting = { id -> nav.navigate("detail/$id") },
                        onGoCatalog = { nav.goToTab("catalog") },
                        bottomBar = bottom,
                    )
                }
                composable("home") {
                    HomeScreen(
                        vm = vm,
                        onOpen = { nav.navigate("detail/$it") },
                        onAdd = { nav.goToTab("catalog") },
                        onSearchCatalog = { q -> vm.searchSeed = q; nav.goToTab("catalog") },
                        onCollections = { nav.navigate("collections") },
                        bottomBar = bottom,
                    )
                }
                composable("stats") {
                    StatsScreen(
                        vm, bottom,
                        onPerson = { name, mode ->
                            vm.searchSeed = name
                            vm.searchSeedMode = mode
                            nav.goToTab("catalog")
                        },
                        onFilter = { f ->
                            vm.filterSeed = f
                            nav.goToTab("catalog")
                        },
                    )
                }
                composable("detail/{id}", arguments = idArg) { e ->
                    DetailScreen(
                        id = e.arguments?.getLong("id") ?: 0L,
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate("form/$it") },
                        onCollection = { nav.navigate("collection/$it") },
                    )
                }
                composable("collections") {
                    CollectionsScreen(vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate("collection/$it") })
                }
                composable("collection/{id}", arguments = idArg) { e ->
                    CollectionScreen(
                        id = e.arguments?.getLong("id") ?: 0L,
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onOpenExisting = { nav.navigate("detail/$it") },
                    )
                }
                composable("form/{id}", arguments = idArg) { e ->
                    val id = e.arguments?.getLong("id") ?: 0L
                    FormScreen(
                        id = id,
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onSaved = { savedId ->
                            nav.popBackStack()
                            vm.clearDraft()
                            if (id == 0L) {
                                feedback.show("Agregada a Vistas", "Deshacer") { vm.undoSave(savedId) }
                            } else {
                                feedback.show("Cambios guardados")
                            }
                        },
                    )
                }
            }
            SnackbarHost(
                snackbarHost,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp),
            )
        }
    }
}

private val TABS = listOf(
    Triple("catalog", "Catálogo", Icons.Filled.Explore),
    Triple("recs", "Para ti", Icons.Filled.AutoAwesome),
    Triple("watch", "Por ver", Icons.Filled.Bookmark),
    Triple("home", "Vistas", Icons.Filled.Movie),
    Triple("stats", "Estadísticas", Icons.Filled.BarChart),
)

@Composable
private fun BottomBar(nav: NavHostController) {
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    NavigationBar {
        TABS.forEach { (route, label, icon) ->
            NavigationBarItem(
                selected = current == route,
                onClick = { nav.goToTab(route) },
                icon = { Icon(icon, contentDescription = null) },
                label = {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

@Composable
private fun ImportDialog(state: ImportState, vm: MovistatViewModel) {
    AlertDialog(
        onDismissRequest = { if (state.running) vm.hideImport() else vm.closeImport() },
        title = { Text("Importando desde MoviesFad") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.running) {
                    if (state.total == 0) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Leyendo el archivo…")
                    } else {
                        LinearProgressIndicator(progress = { state.done.toFloat() / state.total }, modifier = Modifier.fillMaxWidth())
                        Text("${state.done} de ${state.total}")
                    }
                    Text(
                        "Puedes seguir usando la app mientras termina; no la cierres del todo.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else if (state.total > 0) {
                    Text("Importadas: ${state.added}")
                    if (state.updated > 0) Text("Actualizadas: ${state.updated}")
                    if (state.skipped > 0) Text("Sin cambios: ${state.skipped}")
                    if (state.failed > 0) Text("No se pudieron traer: ${state.failed}")
                    if (state.undated > 0) {
                        Text(
                            "${state.undated} no traen fecha en MoviesFad: quedan como «Sin fecha» y no cuentan en las " +
                                "estadísticas por mes o día. Puedes ponerles la fecha editando su visualización.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                state.message?.let { Text(it) }
            }
        },
        confirmButton = {
            if (state.running) {
                TextButton(onClick = { vm.hideImport() }) { Text("Seguir en segundo plano") }
            } else {
                TextButton(onClick = { vm.closeImport() }) { Text("Aceptar") }
            }
        },
        dismissButton = {
            if (state.running) TextButton(onClick = { vm.cancelImport() }) { Text("Cancelar") }
        },
    )
}
