package com.movistat.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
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
import com.movistat.app.ui.FormScreen
import com.movistat.app.ui.HomeScreen
import com.movistat.app.ui.MovistatTheme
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

private fun NavHostController.goToTab(route: String) {
    navigate(route) {
        popUpTo("catalog") { inclusive = false }
        launchSingleTop = true
    }
}

@Composable
private fun AppNav(vm: MovistatViewModel = viewModel()) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val bottom: @Composable () -> Unit = { BottomBar(nav) }
    val idArg = listOf(navArgument("id") { type = NavType.LongType })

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
                onSaved = {
                    nav.popBackStack()
                    vm.clearDraft()
                    if (id == 0L) Toast.makeText(context, "Agregada a Mis películas", Toast.LENGTH_SHORT).show()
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
            selected = current == "catalog",
            onClick = { nav.goToTab("catalog") },
            icon = { Icon(Icons.Filled.Explore, contentDescription = null) },
            label = { Text("Catálogo") },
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
