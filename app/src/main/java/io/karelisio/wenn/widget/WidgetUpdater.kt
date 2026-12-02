package io.karelisio.wenn.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Rafraîchit les widgets posés (données changées, mode changé, heure changée). */
object WidgetUpdater {
    private const val TAG = "WennWidget"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _refreshTick = MutableStateFlow(0)

    /**
     * Incrémenté à chaque demande : une session Glance encore ouverte ne relance
     * pas provideGlance, les widgets relisent donc leurs données sur ce signal.
     */
    val refreshTick: StateFlow<Int> = _refreshTick.asStateFlow()

    /** Sans attendre (appelable depuis n'importe quel thread). Ne lève jamais. */
    fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        scope.launch { updateAll(appContext) }
    }

    suspend fun updateAll(context: Context) {
        _refreshTick.update { it + 1 }
        for (widget in listOf(DaysRemainingWidget(), OrbitWidget())) {
            try {
                widget.updateAll(context)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Rafraîchissement du widget impossible : ${e.javaClass.simpleName}")
            }
        }
    }
}
