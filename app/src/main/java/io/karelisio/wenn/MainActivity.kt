package io.karelisio.wenn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.data.LaunchState
import io.karelisio.wenn.data.SettingsStore
import io.karelisio.wenn.data.ThemeMode
import io.karelisio.wenn.ui.WennRoot
import io.karelisio.wenn.ui.settings.UpdateSheetHost
import io.karelisio.wenn.ui.theme.WennTheme

class MainActivity : ComponentActivity() {
    /** L'écran de démarrage reste affiché tant que le mode enregistré n'est pas lu. */
    @Volatile
    private var settingsLoaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !settingsLoaded }
        enableEdgeToEdge()
        val container = (application as WennApp).container
        // Au plus une vérification toutes les 6 h (feuille ouverte si une version sort).
        if (savedInstanceState == null) container.updateManager.checkAtLaunch()
        setContent {
            val themeMode by container.settingsStore.themeMode.collectAsStateWithLifecycle(ThemeMode.SYSTEM)
            val uiScale by container.settingsStore.uiScale.collectAsStateWithLifecycle(SettingsStore.DEFAULT_UI_SCALE)
            // null tant que les réglages ne sont pas lus, puis le mode (lui-même null avant le choix).
            val launch by produceState<LaunchState?>(null) {
                container.settingsStore.launchState.collect { value = it }
            }
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            WennTheme(darkTheme = darkTheme) {
                // Taille d'affichage (réglage par appareil) : tout est agrandi, texte et mise en page,
                // comme le `zoom` de la v1.
                val base = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(base.density * uiScale, base.fontScale)) {
                    launch?.let { loaded ->
                        SideEffect { settingsLoaded = true }
                        WennRoot(container, loaded.mode, loaded.onboardingDone)
                        UpdateSheetHost(container.updateManager)
                    }
                }
            }
        }
    }
}
