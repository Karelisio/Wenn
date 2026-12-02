package io.karelisio.wenn.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import io.karelisio.wenn.R

/** Widget « jours restants » avant les prochaines règles (WennWidgetProvider de la v1). */
class DaysRemainingWidget : GlanceAppWidget() {
    // Taille exacte : le libellé disparaît quand le widget est réduit au minimum.
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = loadWidgetState(context)
        provideContent {
            WennGlanceTheme { DaysRemainingContent(rememberWidgetState(initial)) }
        }
    }
}

@Composable
private fun DaysRemainingContent(state: WidgetCycleState) {
    val context = LocalContext.current
    // Sous ~55dp de haut : libellé masqué et chiffre plus petit, sans déborder.
    val compact = LocalSize.current.height < 55.dp
    val (number, label) = widgetTexts(context, state)
    val textColor = GlanceTheme.colors.onPrimaryContainer
    Column(
        modifier = GlanceModifier.fillMaxSize().widgetRoot().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = number,
            style = TextStyle(
                color = textColor,
                fontSize = if (compact) 20.sp else 28.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        if (!compact) {
            Text(
                text = label,
                style = TextStyle(color = textColor, fontSize = 12.sp, textAlign = TextAlign.Center),
                modifier = GlanceModifier.padding(top = 2.dp),
            )
        }
    }
}

/** Chiffre (ou emoji) et libellé, mêmes textes que la v1. */
fun widgetTexts(context: Context, state: WidgetCycleState): Pair<String, String> = when (state.display) {
    WidgetDisplay.NO_DATA -> context.getString(R.string.widget_no_data_emoji) to context.getString(R.string.widget_no_data_label)
    WidgetDisplay.PERIOD -> context.getString(R.string.widget_period_emoji) to context.getString(R.string.widget_period_label)
    WidgetDisplay.ONE_DAY -> "1" to context.getString(R.string.widget_one_day_label)
    WidgetDisplay.DAYS -> state.daysRemaining.toString() to context.getString(R.string.widget_days_label)
}
