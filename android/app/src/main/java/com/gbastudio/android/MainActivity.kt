package com.gbastudio.android

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gbastudio.android.ui.game.GameRoute
import com.gbastudio.android.ui.library.LibraryRoute
import com.gbastudio.android.ui.library.LibraryViewModel
import com.gbastudio.android.ui.settings.SettingsScreen
import com.gbastudio.android.ui.theme.GbaStudioTheme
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
            GbaStudioTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val navController = rememberNavController()
                    NavHost(navController = navController, startDestination = "library") {
                        composable("library") {
                            LibraryRoute(
                                viewModel = libraryViewModel,
                                onOpenGame = { game -> navController.navigate("game/${game.sha256}") },
                                onOpenSettings = { navController.navigate("settings") },
                            )
                        }
                        composable("settings") {
                            SettingsScreen(
                                language = LocaleManager.current(this@MainActivity),
                                onLanguage = { tag ->
                                    LocaleManager.set(this@MainActivity, tag)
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
