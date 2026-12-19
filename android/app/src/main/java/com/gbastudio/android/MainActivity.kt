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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gbastudio.android.ui.game.GameLayout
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
        val settings = getSharedPreferences("settings", Context.MODE_PRIVATE)

        setContent {
            var themeMode by remember { mutableStateOf(settings.getString("theme_mode", ThemeMode.SYSTEM) ?: ThemeMode.SYSTEM) }
            var buttonVibration by remember { mutableStateOf(settings.getBoolean("button_vibration", true)) }
            var defaultControlOpacity by remember {
                mutableStateOf(
                    settings.getFloat("control_opacity", GameLayout.DEFAULT_OPACITY)
                        .coerceIn(GameLayout.MIN_OPACITY, 1f),
                )
            }
            var fastForwardVolume by remember {
                mutableStateOf(settings.getFloat("fast_forward_volume", 0.5f).coerceIn(0f, 1f))
            }
            var muteHighSpeed by remember { mutableStateOf(settings.getBoolean("mute_high_speed", true)) }

            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                else -> systemDark
            }

            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }

            LaunchedEffect(fastForwardVolume, muteHighSpeed) {
                container.session.setFastForwardAudio(fastForwardVolume, muteHighSpeed)
            }

            GbaStudioTheme(darkTheme = darkTheme) {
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
                                themeMode = themeMode,
                                onThemeMode = { mode ->
                                    themeMode = mode
                                    settings.edit().putString("theme_mode", mode).apply()
                                },
                                buttonVibration = buttonVibration,
                                onButtonVibration = { enabled ->
                                    settings.edit().putBoolean("button_vibration", enabled).apply()
                                    buttonVibration = enabled
                                },
                                defaultControlOpacity = defaultControlOpacity,
                                onDefaultControlOpacity = { opacity ->
                                    defaultControlOpacity = opacity
                                    settings.edit().putFloat("control_opacity", opacity).apply()
                                },
                                language = LocaleManager.current(this@MainActivity),
                                fastForwardVolume = fastForwardVolume,
                                onFastForwardVolume = { volume ->
                                    fastForwardVolume = volume
                                    settings.edit().putFloat("fast_forward_volume", volume).apply()
                                },
                                muteHighSpeed = muteHighSpeed,
                                onMuteHighSpeed = { enabled ->
                                    muteHighSpeed = enabled
                                    settings.edit().putBoolean("mute_high_speed", enabled).apply()
                                },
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
                                buttonVibration = buttonVibration,
                                defaultControlOpacity = defaultControlOpacity,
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
