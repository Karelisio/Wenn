package io.karelisio.wenn.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Phase du cycle affichée par l'en-tête orbite du calendrier. */
enum class CyclePhase { PERIOD, FOLLICULAR, FERTILE, OVULATION, LUTEAL }

/**
 * Ce que dessine l'en-tête orbite : la phase du jour et des fractions (0–1)
 * du cycle moyen, mesurées depuis le début des dernières règles.
 */
data class OrbitState(
    val phase: CyclePhase,
    /** Position du jour sur l'anneau (bloquée à 1 en cas de retard). */
    val progress: Float,
    /** Fin des règles moyennes. */
    val periodEnd: Float,
    /** Début et fin de la fenêtre fertile. */
    val fertileStart: Float,
    val fertileEnd: Float,
)

/**
 * Phase et position du jour [today] dans le cycle, null sans prédiction.
 * Les règles prévues ou en retard (aujourd'hui ≥ prochaines règles) comptent
 * comme « règles ».
 */
fun computeOrbitState(prediction: CyclePrediction, today: LocalDate): OrbitState? {
    val last = prediction.lastPeriodStart?.let(LocalDate::parse) ?: return null
    val cycleDay = prediction.currentCycleDay ?: return null
    val length = prediction.averageCycleLength.coerceAtLeast(1)
    val next = prediction.nextPeriodStart?.let(LocalDate::parse)
    val ovulation = prediction.ovulationDate?.let(LocalDate::parse)
    val todayStr = today.toString()

    val phase = when {
        next != null && today >= next -> CyclePhase.PERIOD
        cycleDay <= prediction.averagePeriodLength -> CyclePhase.PERIOD
        today == ovulation -> CyclePhase.OVULATION
        isWithinRange(todayStr, prediction.fertileWindowStart, prediction.fertileWindowEnd) -> CyclePhase.FERTILE
        ovulation != null && today < ovulation -> CyclePhase.FOLLICULAR
        else -> CyclePhase.LUTEAL
    }

    fun fraction(date: String?, endOfDay: Boolean = false): Float {
        if (date == null) return 0f
        val days = ChronoUnit.DAYS.between(last, LocalDate.parse(date)) + if (endOfDay) 1 else 0
        return (days / length.toFloat()).coerceIn(0f, 1f)
    }

    return OrbitState(
        phase = phase,
        progress = orbitProgress(cycleDay, length),
        periodEnd = (prediction.averagePeriodLength / length.toFloat()).coerceIn(0f, 1f),
        fertileStart = fraction(prediction.fertileWindowStart),
        fertileEnd = fraction(prediction.fertileWindowEnd, endOfDay = true),
    )
}

/**
 * Avancée dans le cycle moyen, 0–1 : 0 le premier jour des règles. Contrairement
 * au widget (qui repart de zéro), un retard laisse l'anneau plein.
 */
fun orbitProgress(currentCycleDay: Int, averageCycleLength: Int): Float {
    if (averageCycleLength <= 0) return 0f
    return ((currentCycleDay - 1) / averageCycleLength.toFloat()).coerceIn(0f, 1f)
}
