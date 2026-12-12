package it.uniroma1.edgelens.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import it.uniroma1.edgelens.EdgeLensApp
import it.uniroma1.edgelens.ui.screens.AuthScreen
import it.uniroma1.edgelens.ui.screens.BenchmarkScreen
import it.uniroma1.edgelens.ui.screens.CameraScreen
import it.uniroma1.edgelens.ui.screens.DetailScreen
import it.uniroma1.edgelens.ui.screens.HistoryScreen
import it.uniroma1.edgelens.ui.screens.SettingsScreen

object Routes {
    const val AUTH = "auth"
    const val HISTORY = "history"
    const val CAMERA = "camera"
    const val BENCHMARK = "benchmark"
    const val SETTINGS = "settings"
    const val DETAIL = "detail/{id}"
    fun detail(id: Long) = "detail/$id"
}

private data class TopLevel(val route: String, val label: String, val icon: ImageVector)

private val topLevel = listOf(
    TopLevel(Routes.HISTORY, "History", Icons.AutoMirrored.Filled.List),
    TopLevel(Routes.CAMERA, "Capture", Icons.Filled.CameraAlt),
    TopLevel(Routes.BENCHMARK, "Benchmark", Icons.Filled.Speed),
    TopLevel(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
)

@Composable
fun EdgeLensNavHost() {
    val nav = rememberNavController()
    val container = (LocalContext.current.applicationContext as EdgeLensApp).container
    val start = remember { if (container.auth.currentUser != null) Routes.HISTORY else Routes.AUTH }
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    Scaffold(
        bottomBar = {
            if (currentRoute != Routes.AUTH) {
                NavigationBar {
                    topLevel.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route,
                            onClick = {
                                nav.navigate(item.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = start, modifier = Modifier.padding(padding)) {
            composable(Routes.AUTH) {
                AuthScreen(onSignedIn = {
                    nav.navigate(Routes.HISTORY) { popUpTo(Routes.AUTH) { inclusive = true } }
                })
            }
            composable(Routes.HISTORY) {
                HistoryScreen(onOpen = { nav.navigate(Routes.detail(it)) }, onCapture = { nav.navigate(Routes.CAMERA) })
            }
            composable(Routes.CAMERA) {
                CameraScreen(onSaved = { id -> nav.navigate(Routes.detail(id)) })
            }
            composable(Routes.DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                DetailScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.BENCHMARK) { BenchmarkScreen() }
            composable(Routes.SETTINGS) {
                SettingsScreen(onSignedOut = {
                    nav.navigate(Routes.AUTH) { popUpTo(0) { inclusive = true } }
                })
            }
        }
    }
}
