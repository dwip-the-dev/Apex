package com.apex.browser.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.apex.browser.ui.screens.BookmarksScreen
import com.apex.browser.ui.screens.DownloadsScreen
import com.apex.browser.ui.screens.HistoryScreen
import com.apex.browser.ui.screens.SearchEnginesScreen
import com.apex.browser.ui.screens.SettingsScreen

@Composable
fun AppNavHost(navController: NavController, startDestination: String = "browser") {
    NavHost(navController, startDestination) {
        composable("browser") {
            // Main browser screen - handled by MainActivity
        }
        composable("settings") {
            SettingsScreen(
                preferencesRepository = com.apex.browser.ApexApplication.getInstance().getPreferencesRepository(),
                onBack = { navController.popBackStack() }
            )
        }
        composable("bookmarks") {
            BookmarksScreen(onBack = { navController.popBackStack() })
        }
        composable("history") {
            HistoryScreen(onBack = { navController.popBackStack() })
        }
        composable("downloads") {
            DownloadsScreen(onBack = { navController.popBackStack() })
        }
        composable("search_engines") {
            SearchEnginesScreen(onBack = { navController.popBackStack() })
        }
    }
}

@Composable
fun RememberAppNavController(): NavController {
    return rememberNavController()
}