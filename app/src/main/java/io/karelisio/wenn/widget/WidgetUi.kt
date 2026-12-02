package io.karelisio.wenn.widget

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.DynamicThemeColorProviders
import androidx.glance.material3.ColorProviders
import io.karelisio.wenn.MainActivity
import io.karelisio.wenn.R
import io.karelisio.wenn.ui.theme.WennBrand
import io.karelisio.wenn.ui.theme.WennDarkColors
import io.karelisio.wenn.ui.theme.WennLightColors

/**
 * Couleurs de repli sans thème dynamique (avant Android 12) : en clair, celles
 * de l'icône (fond #F6C9DC, anneau #E0577E, point et chiffre #A13A5C).
 */
private val WennGlanceColors = ColorProviders(
    light = WennLightColors.copy(
        primary = WennBrand.Ring,
        primaryContainer = WennBrand.Background,
        onPrimaryContainer = WennBrand.Dot,
    ),
    dark = WennDarkColors,
)

/** Thème des widgets : couleurs du fond d'écran (Android 12+), sinon celles de la marque. */
@Composable
fun WennGlanceTheme(content: @Composable @GlanceComposable () -> Unit) {
    GlanceTheme(
        colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) DynamicThemeColorProviders else WennGlanceColors,
        content = content,
    )
}

/** Fond du widget (coins arrondis du système sur Android 12+) ; un appui ouvre l'appli. */
@Composable
fun GlanceModifier.widgetRoot(): GlanceModifier {
    val color = GlanceTheme.colors.primaryContainer
    val background = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        appWidgetBackground().background(color).cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        appWidgetBackground().background(ImageProvider(R.drawable.widget_background), colorFilter = ColorFilter.tint(color))
    }
    return background.clickable(actionStartActivity<MainActivity>())
}

/**
 * État affiché, relu à chaque [WidgetUpdater.refreshTick] (une session Glance
 * encore ouverte ne relance pas provideGlance). [initial] : lu avant le premier rendu.
 */
@Composable
fun rememberWidgetState(initial: WidgetCycleState): WidgetCycleState {
    val context = LocalContext.current
    val tick by WidgetUpdater.refreshTick.collectAsState()
    val state by produceState(initial, tick) { value = loadWidgetState(context) }
    return state
}
