package io.karelisio.wenn.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.karelisio.wenn.AppContainer
import io.karelisio.wenn.DuoSessionState
import io.karelisio.wenn.data.DeviceSession
import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.ui.nav.WennNavShell
import io.karelisio.wenn.ui.onboarding.OnboardingScreen
import io.karelisio.wenn.ui.screens.DuoPairingScreen
import io.karelisio.wenn.ui.screens.ModeSelectScreen
import kotlinx.coroutines.launch

/** Écran racine affiché (clé du fondu entre écrans). */
private sealed interface RootScreen {
    data object Onboarding : RootScreen
    data object ModeSelect : RootScreen
    data object Solo : RootScreen
    data object Loading : RootScreen
    data class Pairing(val unlinked: Boolean) : RootScreen
    data class Duo(val session: DeviceSession) : RootScreen
}

/**
 * Racine : onboarding au premier lancement, sinon choix du mode (après un
 * changement de mode depuis Réglages), appairage en Duo, puis l'appli du mode
 * choisi.
 */
@Composable
fun WennRoot(container: AppContainer, mode: AppMode?, onboardingDone: Boolean) {
    val scope = rememberCoroutineScope()
    val setMode: (AppMode?) -> Unit = { scope.launch { container.settingsStore.setMode(it) } }
    val duoState by container.duoSession.collectAsStateWithLifecycle()
    // Décidé à l'ouverture : l'onboarding continue après le choix du mode
    // (appairage, autorisations). Jamais pour qui a déjà choisi un mode.
    var showOnboarding by rememberSaveable { mutableStateOf(mode == null && !onboardingDone) }
    // Changer de mode depuis Réglages ramène au simple choix du mode, pas à l'onboarding.
    val changeMode: () -> Unit = {
        scope.launch {
            container.settingsStore.setOnboardingDone(true)
            container.settingsStore.setMode(null)
        }
    }

    val screen = if (showOnboarding) {
        RootScreen.Onboarding
    } else {
        when (mode) {
            null -> RootScreen.ModeSelect
            AppMode.SOLO -> RootScreen.Solo
            AppMode.DUO -> when (val state = duoState) {
                DuoSessionState.Loading -> RootScreen.Loading
                is DuoSessionState.Unpaired -> RootScreen.Pairing(state.unlinked)
                is DuoSessionState.Paired -> RootScreen.Duo(state.session)
            }
        }
    }

    Crossfade(targetState = screen, label = "root") { current ->
        when (current) {
            RootScreen.Onboarding -> OnboardingScreen(
                container = container,
                mode = mode,
                onFinish = {
                    scope.launch { container.settingsStore.setOnboardingDone(true) }
                    showOnboarding = false
                },
            )
            RootScreen.ModeSelect -> ModeSelectScreen(onSelect = setMode)
            RootScreen.Solo -> WennNavShell(container, container.soloRepository, onChangeMode = changeMode)
            RootScreen.Loading -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            is RootScreen.Pairing -> DuoPairingScreen(
                unlinked = current.unlinked,
                onBack = { setMode(null) },
                onCreate = container::createSpace,
                onJoin = container::joinSpace,
                onDismissUnlinked = container::clearUnlinkedMessage,
            )
            is RootScreen.Duo -> WennNavShell(
                container = container,
                repository = container.duoRepository(current.session),
                onChangeMode = changeMode,
            )
        }
    }
}
