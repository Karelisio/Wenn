package io.karelisio.wenn.widget

import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.computeCyclePrediction
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Ce qu'affiche un widget (texte du chiffre et du libellé). */
enum class WidgetDisplay {
    /** Pas de prédiction : 🌸 « Ouvre Wenn ». */
    NO_DATA,

    /** Jours restants ≤ 0 : 🩸 « Règles attendues ». */
    PERIOD,

    /** « 1 jour avant les règles ». */
    ONE_DAY,

    /** « N jours avant les règles ». */
    DAYS,
}

/**
 * État des deux widgets, recalculé à chaque rendu à partir de la date du jour
 * (mêmes calculs que WennWidgetProvider.readState et WidgetSync.tsx de la v1).
 */
data class WidgetCycleState(
    val hasData: Boolean,
    /** Jours avant les prochaines règles (≤ 0 : attendues ou en retard). */
    val daysRemaining: Int,
    /** Avancée dans le cycle moyen, 0–1 (position du point du widget Orbite). */
    val progress: Float,
) {
    val display: WidgetDisplay
        get() = when {
            !hasData -> WidgetDisplay.NO_DATA
            daysRemaining <= 0 -> WidgetDisplay.PERIOD
            daysRemaining == 1 -> WidgetDisplay.ONE_DAY
            else -> WidgetDisplay.DAYS
        }

    companion object {
        /** Rien à montrer (mode non choisi, appareil délié…) : comme clearWidgets() de la v1. */
        val EMPTY = WidgetCycleState(hasData = false, daysRemaining = -1, progress = 0f)
    }
}

fun computeWidgetState(
    days: List<CycleDay>,
    fallbackCycleLength: Int,
    fallbackPeriodLength: Int,
    today: LocalDate = LocalDate.now(),
): WidgetCycleState {
    val prediction = computeCyclePrediction(days, fallbackCycleLength, fallbackPeriodLength, today)
    val next = prediction.nextPeriodStart?.let(LocalDate::parse) ?: return WidgetCycleState.EMPTY
    val last = prediction.lastPeriodStart?.let(LocalDate::parse)
    val average = prediction.averageCycleLength
    // differenceInCalendarDays(nextPeriodStart, aujourd'hui)
    val daysRemaining = ChronoUnit.DAYS.between(today, next).toInt()
    // ((currentCycleDay - 1) % durée moyenne) / durée moyenne, reste tronqué comme en Java/JS
    val progress = if (last != null && average > 0) {
        val currentCycleDay = ChronoUnit.DAYS.between(last, today) + 1
        ((currentCycleDay - 1) % average) / average.toFloat()
    } else {
        0f
    }
    return WidgetCycleState(hasData = true, daysRemaining = daysRemaining, progress = progress)
}
