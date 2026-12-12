package com.movistat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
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
import com.movistat.app.ui.DetailScreen
import com.movistat.app.ui.Feedback
import com.movistat.app.ui.FormScreen
import com.movistat.app.ui.HomeScreen
import com.movistat.app.ui.LocalFeedback
import com.movistat.app.ui.MovistatTheme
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
    LaunchedEffect(loaded, key) { if (loaded) vm.backfillDetails() }

    CompositionLocalProvider(LocalFeedback provides feedback) {
        Box(Modifier.fillMaxSize()) {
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
                        bottomBar = bottom,
                    )
                }
                composable("stats") { StatsScreen(vm, bottom) }
                composable("detail/{id}", arguments = idArg) { e ->
                    DetailScreen(
                        id = e.arguments?.getLong("id") ?: 0L,
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate("form/$it") },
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
                                feedback.show("Agregada a Mis películas", "Deshacer") { vm.deleteMovieById(savedId) }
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

@Composable
private fun BottomBar(nav: NavHostController) {
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    NavigationBar {
        NavigationBarItem(
            selected = current == "catalog",
            onClick = { nav.goToTab("catalog") },
            icon = { Icon(Icons.Filled.Explore, contentDescription = null) },
            label = { Text("Catálogo") },
        )
        NavigationBarItem(
            selected = current == "watch",
            onClick = { nav.goToTab("watch") },
            icon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
            label = { Text("Por ver") },
        )
        NavigationBarItem(
            selected = current == "home",
            onClick = { nav.goToTab("home") },
            icon = { Icon(Icons.Filled.Movie, contentDescription = null) },
            label = { Text("Mis películas") },
        )
        NavigationBarItem(
            selected = current == "stats",
            onClick = { nav.goToTab("stats") },
            icon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
            label = { Text("Estadísticas") },
        )
    }
}
