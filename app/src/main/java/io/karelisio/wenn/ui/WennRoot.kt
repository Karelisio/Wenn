package io.karelisio.wenn.ui

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import io.karelisio.wenn.AppContainer
import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.ui.nav.WennNavShell
import io.karelisio.wenn.ui.screens.DuoPairingScreen
import io.karelisio.wenn.ui.screens.ModeSelectScreen
import kotlinx.coroutines.launch

/** Racine : choix du mode au premier lancement, puis l'appli du mode choisi. */
@Composable
fun WennRoot(container: AppContainer, mode: AppMode?) {
    val scope = rememberCoroutineScope()
    val setMode: (AppMode?) -> Unit = { scope.launch { container.settingsStore.setMode(it) } }

    Crossfade(targetState = mode, label = "mode") { current ->
        val repository = current?.let(container::repositoryFor)
        when {
            current == null -> ModeSelectScreen(onSelect = setMode)
            repository == null -> DuoPairingScreen(onBack = { setMode(null) })
            else -> WennNavShell(repository, onChangeMode = { setMode(null) })
        }
    }
}
