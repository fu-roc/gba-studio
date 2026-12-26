package com.gbastudio.android

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gbastudio.android.data.UpdateCheckState
import com.gbastudio.android.ui.game.GameRoute
import com.gbastudio.android.ui.library.LibraryRoute
import com.gbastudio.android.ui.library.LibraryViewModel
import com.gbastudio.android.ui.settings.SettingsScreen
import com.gbastudio.android.ui.theme.GbaStudioTheme
import com.gbastudio.android.ui.theme.ThemeMode
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val container: AppContainer by lazy { (application as GbaStudioApp).container }

    // Activity-scoped: the library keeps its import result and scroll state
    // across the trip into a game and back.
    private val libraryViewModel: LibraryViewModel by viewModels {
        LibraryViewModel.Factory(container)
    }

    /**
     * Resources resolve against the locale chosen in settings, so the whole UI can
     * switch language without changing the phone's system language.
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val appSettings by container.settingsRepository.settings.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (appSettings.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                else -> systemDark
            }

            val navController = rememberNavController()
            val currentBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = currentBackStackEntry?.destination?.route
            val inGame = currentRoute?.startsWith("game/") == true
            val lightSystemBars = !darkTheme && !inGame

            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = lightSystemBars
                controller.isAppearanceLightNavigationBars = lightSystemBars
            }

            LaunchedEffect(appSettings.fastForwardVolume, appSettings.muteAtHighSpeed) {
                container.session.setFastForwardAudio(
                    appSettings.fastForwardVolume,
                    appSettings.muteAtHighSpeed,
                )
            }

            LaunchedEffect(appSettings.videoFilter) {
                container.session.setVideoFilter(appSettings.videoFilter.nativeId)
            }

            LaunchedEffect(Unit) {
                if (container.settingsRepository.settings.value.checkUpdatesOnStartup &&
                    container.updateChecker.state.value is UpdateCheckState.Idle
                ) {
                    container.updateChecker.checkForUpdates(silent = true)
                }
            }

            GbaStudioTheme(darkTheme = darkTheme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    NavHost(navController = navController, startDestination = "library") {
                        composable("library") {
                            LibraryRoute(
                                viewModel = libraryViewModel,
                                updateChecker = container.updateChecker,
                                settingsRepository = container.settingsRepository,
                                onOpenGame = { game -> navController.navigate("game/${game.sha256}") },
                                onOpenSettings = { navController.navigate("settings") },
                            )
                        }
                        composable("settings") {
                            SettingsScreen(
                                settingsRepository = container.settingsRepository,
                                paths = container.storage,
                                syncClient = container.saveSync,
                                updateChecker = container.updateChecker,
                                currentLanguage = LocaleManager.current(this@MainActivity),
                                onLanguage = { tag ->
                                    LocaleManager.set(this@MainActivity, tag)
                                    container.settingsRepository.setLanguage(tag)
                                    // Recreate so every screen re-resolves its strings.
                                    recreate()
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            route = "game/{sha}",
                            arguments = listOf(navArgument("sha") { type = NavType.StringType }),
                        ) { entry ->
                            val sha = entry.arguments?.getString("sha").orEmpty()
                            GameRoute(
                                container = container,
                                sha256 = sha,
                                onExit = { navController.popBackStack("library", inclusive = false) },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch { container.session.setForeground(true) }
    }

    override fun onStop() {
        // Background means no audio and no emulation until we come back.
        lifecycleScope.launch { container.session.setForeground(false) }
        super.onStop()
    }
}
