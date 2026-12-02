package io.karelisio.wenn.domain

import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow

// Chiffres et points des graphiques de Tendances (calculs de src/pages/Trends.tsx).

/** Nombre de jours renseignés (flux ou douleurs) montrés dans les graphiques d'intensité. */
const val INTENSITY_POINTS = 14

/** Valeur d'une intensité sur l'axe 0–3 des graphiques (INTENSITY_VALUE de la v1). */
fun intensityValue(intensity: FlowIntensity): Double = when (intensity) {
    FlowIntensity.SPOTTING -> 0.5
    FlowIntensity.LEGER -> 1.0
    FlowIntensity.MOYEN -> 2.0
    FlowIntensity.ABONDANT -> 3.0
}

/** Un jour renseigné : flux et douleurs sur l'axe 0–3, null si non saisi. */
data class IntensityPoint(val date: String, val flow: Double?, val pain: Double?)

data class TrendsStats(
    val averageCycleLength: Int,
    val averagePeriodLength: Int,
    /** ± demi-écart entre le cycle le plus long et le plus court ; null avec moins de deux cycles. */
    val variability: Int?,
    val cycleLengths: List<CycleLength>,
    /** Les [INTENSITY_POINTS] derniers jours avec flux ou douleurs, par date croissante. */
    val intensity: List<IntensityPoint>,
) {
    val hasFlow: Boolean get() = intensity.any { (it.flow ?: 0.0) > 0 }
    val hasPain: Boolean get() = intensity.any { (it.pain ?: 0.0) > 0 }
}

fun computeTrendsStats(
    days: List<CycleDay>,
    fallbackCycleLength: Int,
    fallbackPeriodLength: Int,
    today: LocalDate = LocalDate.now(),
): TrendsStats {
    val prediction = computeCyclePrediction(days, fallbackCycleLength, fallbackPeriodLength, today)
    val lengths = prediction.cycleLengths.map { it.length }
    // JS : lengths.length > 1 ? max - min : null, affiché ±Math.round(variabilité / 2)
    val variability = if (lengths.size > 1) jsRound((lengths.max() - lengths.min()) / 2.0) else null
    val intensity = days
        .filter { it.flow != null || it.vaginalPain != null }
        .sortedBy { it.date }
        .takeLast(INTENSITY_POINTS)
        .map { IntensityPoint(it.date, it.flow?.let(::intensityValue), it.vaginalPain?.let(::intensityValue)) }
    return TrendsStats(
        averageCycleLength = prediction.averageCycleLength,
        averagePeriodLength = prediction.averagePeriodLength,
        variability = variability,
        cycleLengths = prediction.cycleLengths,
        intensity = intensity,
    )
}

/**
 * Graduations « rondes » de 0 jusqu'au premier multiple du pas couvrant [max]
 * (pas de 1, 2, 5 × 10ⁿ, environ [intervals] intervalles), comme l'axe
 * automatique de recharts qui part de 0.
 */
fun niceAxisTicks(max: Double, intervals: Int = 4): List<Double> {
    if (max <= 0.0) return listOf(0.0, 1.0)
    val raw = max / intervals
    val magnitude = 10.0.pow(kotlin.math.floor(log10(raw)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).map { it * magnitude }.first { it >= raw - 1e-9 }
    val top = ceil(max / step - 1e-9) * step
    return generateSequence(0.0) { it + step }.takeWhile { it <= top + 1e-9 }.toList()
}
