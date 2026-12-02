package io.karelisio.wenn

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import io.karelisio.wenn.widget.DaysRemainingWidget
import io.karelisio.wenn.widget.OrbitWidget

// Mêmes noms de classes que les récepteurs de la v1 : les widgets déjà posés
// sur l'écran d'accueil restent en place après la mise à jour.

/** Widget « jours restants ». */
class WennWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DaysRemainingWidget()

    override fun onReceive(context: Context, intent: Intent) = safely { super.onReceive(context, intent) }
}

/** Widget « Orbite ». */
class WennOrbitWidgetProvider : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OrbitWidget()

    override fun onReceive(context: Context, intent: Intent) = safely { super.onReceive(context, intent) }
}

/** Le rendu tourne dans le processus de l'appli : une erreur ne doit jamais la fermer. */
private inline fun safely(block: () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        Log.w("WennWidget", "Widget : ${e.javaClass.simpleName}")
    }
}
