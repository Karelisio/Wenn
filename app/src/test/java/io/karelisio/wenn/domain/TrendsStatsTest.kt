package io.karelisio.wenn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Chiffres et points de Tendances (Trends.tsx). */
class TrendsStatsTest {
    private val today = LocalDate.parse("2026-09-01")

    @Test
    fun `sans donnees - replis et aucune variabilite`() {
        val stats = computeTrendsStats(emptyList(), 30, 6, today)
        assertEquals(30, stats.averageCycleLength)
        assertEquals(6, stats.averagePeriodLength)
        assertNull(stats.variability)
        assertTrue(stats.cycleLengths.isEmpty())
        assertTrue(stats.intensity.isEmpty())
        assertFalse(stats.hasFlow)
        assertFalse(stats.hasPain)
    }

    @Test
    fun `un seul cycle complet - pas de variabilite`() {
        val stats = computeTrendsStats(periods(listOf("2026-06-01", "2026-06-29")), 28, 5, today)
        assertEquals(listOf(CycleLength("2026-06-01", 28)), stats.cycleLengths)
        assertNull(stats.variability)
    }

    @Test
    fun `variabilite - demi ecart arrondi comme Math round`() {
        // Cycles de 27 et 30 jours : écart 3, ±Math.round(1,5) = ±2
        val stats = computeTrendsStats(periods(listOf("2026-05-01", "2026-05-28", "2026-06-27")), 28, 5, today)
        assertEquals(listOf(27, 30), stats.cycleLengths.map { it.length })
        assertEquals(2, stats.variability)
        assertEquals(29, stats.averageCycleLength) // médiane 28,5 arrondie vers le haut
        assertEquals(4, stats.averagePeriodLength)
    }

    @Test
    fun `variabilite nulle pour des cycles identiques`() {
        val stats = computeTrendsStats(periods(listOf("2026-06-01", "2026-06-29", "2026-07-27")), 28, 5, today)
        assertEquals(0, stats.variability)
    }

    @Test
    fun `intensites - valeurs de l axe et jours sans flux ni douleurs ignores`() {
        val days = listOf(
            day("2026-08-03", FlowIntensity.ABONDANT),
            CycleDay(id = "b", space = "c", date = "2026-08-01", flow = FlowIntensity.SPOTTING),
            CycleDay(id = "c", space = "c", date = "2026-08-02", vaginalPain = FlowIntensity.MOYEN),
            CycleDay(id = "d", space = "c", date = "2026-08-04", mood = "😊"),
            CycleDay(id = "e", space = "c", date = "2026-08-05", flow = FlowIntensity.LEGER, vaginalPain = FlowIntensity.LEGER),
        )
        val stats = computeTrendsStats(days, 28, 5, today)
        assertEquals(
            listOf(
                IntensityPoint("2026-08-01", 0.5, null),
                IntensityPoint("2026-08-02", null, 2.0),
                IntensityPoint("2026-08-03", 3.0, null),
                IntensityPoint("2026-08-05", 1.0, 1.0),
            ),
            stats.intensity,
        )
        assertTrue(stats.hasFlow)
        assertTrue(stats.hasPain)
    }

    @Test
    fun `intensites - seulement les 14 derniers jours renseignes`() {
        val days = (0 until 20).map { day(shift("2026-07-01", it), FlowIntensity.MOYEN) }
        val stats = computeTrendsStats(days, 28, 5, today)
        assertEquals(14, stats.intensity.size)
        assertEquals(shift("2026-07-01", 6), stats.intensity.first().date)
        assertEquals(shift("2026-07-01", 19), stats.intensity.last().date)
        assertFalse(stats.hasPain)
    }

    @Test
    fun `graduations rondes depuis zero`() {
        assertEquals(listOf(0.0, 10.0, 20.0, 30.0), niceAxisTicks(30.0))
        assertEquals(listOf(0.0, 10.0, 20.0, 30.0, 40.0), niceAxisTicks(35.0))
        assertEquals(listOf(0.0, 20.0, 40.0, 60.0), niceAxisTicks(60.0))
        assertEquals(listOf(0.0, 1.0), niceAxisTicks(0.0))
    }
}
