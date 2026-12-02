package io.karelisio.wenn.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.floor

// Port exact de src/lib/cyclePredictions.ts (identique à worker/src/cycle.ts).

private const val DEFAULT_CYCLE_LENGTH = 28
private const val DEFAULT_PERIOD_LENGTH = 5
private const val OVULATION_OFFSET_BEFORE_NEXT_PERIOD = 14L
private const val FERTILE_WINDOW_BEFORE_OVULATION = 5L
private const val FERTILE_WINDOW_AFTER_OVULATION = 1L

private fun toDate(dateStr: String): LocalDate = LocalDate.parse(dateStr)

private fun format(date: LocalDate): String = date.toString() // aaaa-mm-jj

/** `differenceInCalendarDays(left, right)` de date-fns. */
private fun differenceInCalendarDays(left: LocalDate, right: LocalDate): Int =
    ChronoUnit.DAYS.between(right, left).toInt()

/** `Math.round` de JavaScript : .5 arrondi vers le haut (28,5 -> 29, -2,5 -> -2). */
internal fun jsRound(x: Double): Int = floor(x + 0.5).toInt()

/**
 * Vrai flux de règles. Le spotting (et l'absence de flux) ne compte ni pour
 * détecter un début de règles ni dans leur durée : un spotting en milieu de
 * cycle devenait sinon un "début de règles" et décalait la prochaine date
 * d'environ deux semaines. Il reste affiché tel quel au calendrier.
 */
private fun isPeriodFlow(day: CycleDay): Boolean =
    day.flow == FlowIntensity.LEGER || day.flow == FlowIntensity.MOYEN || day.flow == FlowIntensity.ABONDANT

/** Médiane, non arrondie (nombre pair : moyenne des deux du milieu). */
private fun median(values: List<Int>): Double {
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 != 0) sorted[middle].toDouble() else (sorted[middle - 1] + sorted[middle]) / 2.0
}

/**
 * Regroupe les jours de règles consécutifs (vrai flux, voir isPeriodFlow) en
 * "débuts de cycle", pour en déduire la longueur des cycles passés.
 */
private fun getPeriodStarts(days: List<CycleDay>): List<String> {
    val periodDates = days.filter(::isPeriodFlow).map { it.date }.sorted()
    val starts = mutableListOf<String>()
    var previous: String? = null
    for (date in periodDates) {
        if (previous == null || differenceInCalendarDays(toDate(date), toDate(previous)) > 1) {
            starts += date
        }
        previous = date
    }
    return starts
}

fun computeCyclePrediction(
    days: List<CycleDay>,
    fallbackCycleLength: Int = DEFAULT_CYCLE_LENGTH,
    fallbackPeriodLength: Int = DEFAULT_PERIOD_LENGTH,
    today: LocalDate = LocalDate.now(),
): CyclePrediction {
    val starts = getPeriodStarts(days)

    val cycleLengths = mutableListOf<CycleLength>()
    for (i in 1 until starts.size) {
        val length = differenceInCalendarDays(toDate(starts[i]), toDate(starts[i - 1]))
        if (length in 15..60) {
            cycleLengths += CycleLength(starts[i - 1], length)
        }
    }

    // Médiane (et non moyenne) des 6 dernières durées : un cycle inhabituel
    // (règles oubliées dans la saisie, cycle isolé très long ou très court) ne
    // décale plus toute la prédiction.
    val recentLengths = cycleLengths.takeLast(6).map { it.length }
    val averageCycleLength = if (recentLengths.isNotEmpty()) jsRound(median(recentLengths)) else fallbackCycleLength

    val lastPeriodStart = starts.lastOrNull()

    // Longueur moyenne des règles observées (vrai flux seulement, voir isPeriodFlow)
    val periodLengths = mutableListOf<Int>()
    var currentRun = 0
    val sortedFlowDays = days.filter(::isPeriodFlow).map { it.date }.sorted()
    for (i in sortedFlowDays.indices) {
        currentRun++
        val next = sortedFlowDays.getOrNull(i + 1)
        if (next == null || differenceInCalendarDays(toDate(next), toDate(sortedFlowDays[i])) > 1) {
            periodLengths += currentRun
            currentRun = 0
        }
    }
    val averagePeriodLength = if (periodLengths.isNotEmpty()) {
        jsRound(periodLengths.sum().toDouble() / periodLengths.size)
    } else {
        fallbackPeriodLength
    }

    var nextPeriodStart: String? = null
    var ovulationDate: String? = null
    var fertileWindowStart: String? = null
    var fertileWindowEnd: String? = null
    var currentCycleDay: Int? = null

    if (lastPeriodStart != null) {
        val next = toDate(lastPeriodStart).plusDays(averageCycleLength.toLong())
        nextPeriodStart = format(next)

        val ovulation = next.minusDays(OVULATION_OFFSET_BEFORE_NEXT_PERIOD)
        ovulationDate = format(ovulation)

        fertileWindowStart = format(ovulation.minusDays(FERTILE_WINDOW_BEFORE_OVULATION))
        fertileWindowEnd = format(ovulation.plusDays(FERTILE_WINDOW_AFTER_OVULATION))

        currentCycleDay = differenceInCalendarDays(today, toDate(lastPeriodStart)) + 1
    }

    return CyclePrediction(
        lastPeriodStart = lastPeriodStart,
        nextPeriodStart = nextPeriodStart,
        ovulationDate = ovulationDate,
        fertileWindowStart = fertileWindowStart,
        fertileWindowEnd = fertileWindowEnd,
        averageCycleLength = averageCycleLength,
        averagePeriodLength = averagePeriodLength,
        cycleLengths = cycleLengths,
        currentCycleDay = currentCycleDay,
    )
}

fun isWithinRange(date: String, start: String?, end: String?): Boolean {
    if (start == null || end == null) return false
    val d = toDate(date)
    return d >= toDate(start) && d <= toDate(end)
}

/**
 * Jours de règles prédits, en projetant plusieurs cycles à partir de
 * `nextPeriodStart` jusqu'à couvrir la date `until` — sans ça, le calendrier
 * ne prédisait que le tout prochain cycle et n'affichait plus rien en
 * naviguant sur les mois suivants.
 */
fun predictedPeriodDatesUntil(
    nextPeriodStart: String?,
    averageCycleLength: Int,
    averagePeriodLength: Int,
    until: LocalDate,
): Set<String> {
    val result = linkedSetOf<String>()
    if (nextPeriodStart == null) return result

    var cursor = toDate(nextPeriodStart)
    // Garde-fou : au plus 24 cycles projetés (~2 ans), largement suffisant.
    var cycle = 0
    while (cycle < 24 && cursor <= until) {
        for (i in 0 until averagePeriodLength) {
            result += format(cursor.plusDays(i.toLong()))
        }
        cursor = cursor.plusDays(averageCycleLength.toLong())
        cycle++
    }
    return result
}
