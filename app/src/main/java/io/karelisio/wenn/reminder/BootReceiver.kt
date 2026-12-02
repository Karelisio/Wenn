package io.karelisio.wenn.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.karelisio.wenn.WennApp
import io.karelisio.wenn.widget.WidgetUpdater
import kotlinx.coroutines.launch

/**
 * Redémarrage, mise à jour de l'appli, changement d'heure ou de fuseau, ou
 * « Alarmes et rappels » accordé : les alarmes sont perdues ou décalées, on
 * recale le rappel de règles et recalcule les widgets.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED_ACTIONS) return
        val container = (context.applicationContext as? WennApp)?.container ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                // Date ou fuseau changé, mise à jour de l'appli : widgets recalculés aussi.
                WidgetUpdater.updateAll(context.applicationContext)
                container.rescheduleReminder()
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
