package com.pdfsmith.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("history", "History", Icons.Filled.DateRange),
    Tab("settings", "Settings", Icons.Filled.Settings)
)

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val incoming by IncomingShare.uris.collectAsState()

    // 分享进来 1 个文件 → Compress；2 个及以上 → Merge
    LaunchedEffect(incoming) {
        if (incoming.isNotEmpty()) {
            nav.navigate(if (incoming.size >= 2) "merge" else "compress")
        }
    }

    val backStack by nav.currentBackStackEntryAsState()

    Scaffold(
        bottomBar = {
            NavigationBar {
                TABS.forEach { tab ->
                    val selected = backStack?.destination?.hierarchy?.any { it.route == tab.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.padding(padding)
        ) {
            composable("home") { HomeScreen(nav) }
            composable("history") { HistoryScreen() }
            composable("settings") { SettingsScreen() }
            composable("compress") { CompressScreen() }
            composable("merge") { MergeScreen() }
            composable("split") { SplitScreen() }
            composable("organize") { OrganizeScreen() }
            composable("ocr") { OcrScreen() }
            composable("fill") { FillScreen() }
            composable("redact") { RedactScreen() }
            composable("protect") { ProtectScreen() }
            composable("stamp") { StampScreen() }
        }
    }
}
