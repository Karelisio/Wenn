package io.karelisio.wenn.widget

import android.content.Context
import android.util.Log
import io.karelisio.wenn.WennApp
import io.karelisio.wenn.data.CycleRepository
import io.karelisio.wenn.domain.AppMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

private const val TAG = "WennWidget"
private const val LOAD_TIMEOUT_MS = 8_000L

/**
 * Lit les données du mode actif dans Room (Solo : espace "solo" ; Duo : copie
 * serveur + écritures en file, via DuoRepository) et recalcule l'état du
 * widget pour aujourd'hui. Ne lève jamais : en cas d'erreur, widget vide.
 */
suspend fun loadWidgetState(context: Context): WidgetCycleState = try {
    withTimeoutOrNull(LOAD_TIMEOUT_MS) { readActiveRepository(context) } ?: WidgetCycleState.EMPTY
} catch (e: Throwable) {
    if (e is kotlinx.coroutines.CancellationException) throw e
    Log.w(TAG, "Lecture du widget impossible : ${e.javaClass.simpleName}")
    WidgetCycleState.EMPTY
}

private suspend fun readActiveRepository(context: Context): WidgetCycleState {
    val container = (context.applicationContext as WennApp).container
    val repository: CycleRepository = when (container.settingsStore.mode.first()) {
        AppMode.SOLO -> container.soloRepository
        AppMode.DUO -> container.awaitDuoSession()?.let(container::duoRepository) ?: return WidgetCycleState.EMPTY
        null -> return WidgetCycleState.EMPTY
    }
    return computeWidgetState(
        days = repository.cycleDays.first(),
        fallbackCycleLength = repository.averageCycleLength.first(),
        fallbackPeriodLength = repository.averagePeriodLength.first(),
        today = LocalDate.now(),
    )
}
