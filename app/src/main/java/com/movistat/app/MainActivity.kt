package com.movistat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.movistat.app.ui.DetailScreen
import com.movistat.app.ui.FormScreen
import com.movistat.app.ui.HomeScreen
import com.movistat.app.ui.MovistatTheme
import com.movistat.app.ui.SearchScreen
import com.movistat.app.ui.StatsScreen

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

@Composable
private fun AppNav(vm: MovistatViewModel = viewModel()) {
    val nav = rememberNavController()
    val bottom: @Composable () -> Unit = { BottomBar(nav) }
    val idArg = listOf(navArgument("id") { type = NavType.LongType })

    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                vm = vm,
                onOpen = { nav.navigate("detail/$it") },
                onAdd = { nav.navigate("search") },
                onSearchCatalog = { q -> vm.searchSeed = q; nav.navigate("search") },
                bottomBar = bottom,
            )
        }
        composable("search") {
            SearchScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onPicked = { nav.navigate("form/0") },
                onManual = { vm.clearDraft(); nav.navigate("form/0") },
                onOpenExisting = { id ->
                    nav.popBackStack()
                    nav.navigate("detail/$id")
                },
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
            FormScreen(
                id = e.arguments?.getLong("id") ?: 0L,
                vm = vm,
                onBack = { nav.popBackStack() },
                onSaved = {
                    if ((e.arguments?.getLong("id") ?: 0L) == 0L) nav.popBackStack("home", false) else nav.popBackStack()
                    vm.clearDraft()
                },
            )
        }
    }
}

@Composable
private fun BottomBar(nav: NavHostController) {
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    NavigationBar {
        NavigationBarItem(
            selected = current == "home",
            onClick = {
                nav.navigate("home") {
                    popUpTo("home") { inclusive = false }
                    launchSingleTop = true
                }
            },
            icon = { Icon(Icons.Filled.Movie, contentDescription = null) },
            label = { Text("Diario") },
        )
        NavigationBarItem(
            selected = current == "stats",
            onClick = {
                nav.navigate("stats") {
                    popUpTo("home") { inclusive = false }
                    launchSingleTop = true
                }
            },
            icon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
            label = { Text("Estadísticas") },
        )
    }
}
