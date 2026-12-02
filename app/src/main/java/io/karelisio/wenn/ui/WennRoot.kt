package io.karelisio.wenn.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.AppContainer
import io.karelisio.wenn.DuoSessionState
import io.karelisio.wenn.data.DeviceSession
import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.ui.nav.WennNavShell
import io.karelisio.wenn.ui.screens.DuoPairingScreen
import io.karelisio.wenn.ui.screens.ModeSelectScreen
import kotlinx.coroutines.launch

/** Écran racine affiché (clé du fondu entre écrans). */
private sealed interface RootScreen {
    data object ModeSelect : RootScreen
    data object Solo : RootScreen
    data object Loading : RootScreen
    data class Pairing(val unlinked: Boolean) : RootScreen
    data class Duo(val session: DeviceSession) : RootScreen
}

/** Racine : choix du mode au premier lancement, appairage en Duo, puis l'appli du mode choisi. */
@Composable
fun WennRoot(container: AppContainer, mode: AppMode?) {
    val scope = rememberCoroutineScope()
    val setMode: (AppMode?) -> Unit = { scope.launch { container.settingsStore.setMode(it) } }
    val duoState by container.duoSession.collectAsStateWithLifecycle()

    val screen = when (mode) {
        null -> RootScreen.ModeSelect
        AppMode.SOLO -> RootScreen.Solo
        AppMode.DUO -> when (val state = duoState) {
            DuoSessionState.Loading -> RootScreen.Loading
            is DuoSessionState.Unpaired -> RootScreen.Pairing(state.unlinked)
            is DuoSessionState.Paired -> RootScreen.Duo(state.session)
        }
    }

    Crossfade(targetState = screen, label = "root") { current ->
        when (current) {
            RootScreen.ModeSelect -> ModeSelectScreen(onSelect = setMode)
            RootScreen.Solo -> WennNavShell(container.soloRepository, onChangeMode = { setMode(null) })
            RootScreen.Loading -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            is RootScreen.Pairing -> DuoPairingScreen(
                unlinked = current.unlinked,
                onBack = { setMode(null) },
                onCreate = container::createSpace,
                onJoin = container::joinSpace,
                onDismissUnlinked = container::clearUnlinkedMessage,
            )
            is RootScreen.Duo -> WennNavShell(
                repository = container.duoRepository(current.session),
                onChangeMode = { setMode(null) },
                onUnlinkDevice = container::unlinkDevice,
            )
        }
    }
}
