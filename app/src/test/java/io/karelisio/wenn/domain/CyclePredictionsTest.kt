package io.karelisio.wenn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Cas « prédiction des règles » de scripts/smoke-test.ts. */
class CyclePredictionsTest {
    // 3 cycles réguliers de 28 jours, règles de 4 jours
    private val regular = periods(listOf("2026-06-01", "2026-06-29", "2026-07-27"))

    @Test
    fun `cas regulier - durees deduites de l historique`() {
        val p = computeCyclePrediction(regular)
        assertEquals(28, p.averageCycleLength)
        assertEquals(4, p.averagePeriodLength)
        assertEquals("2026-07-27", p.lastPeriodStart)
        assertEquals("2026-08-24", p.nextPeriodStart)
        assertEquals("2026-08-10", p.ovulationDate)
        assertEquals("2026-08-05", p.fertileWindowStart)
        assertEquals("2026-08-11", p.fertileWindowEnd)
    }

    @Test
    fun `un spotting en milieu de cycle ne decale pas les prochaines regles`() {
        val p = computeCyclePrediction(regular + day("2026-08-10", FlowIntensity.SPOTTING) + day("2026-08-11", FlowIntensity.SPOTTING))
        assertEquals("2026-07-27", p.lastPeriodStart)
        assertEquals("2026-08-24", p.nextPeriodStart)
        assertEquals("le spotting ne compte pas dans la durée des règles", 4, p.averagePeriodLength)
    }

    @Test
    fun `un spotting avant les regles n avance pas leur debut`() {
        val p = computeCyclePrediction(regular + day("2026-07-26", FlowIntensity.SPOTTING))
        assertEquals("2026-07-27", p.lastPeriodStart)
        assertEquals(4, p.averagePeriodLength)
    }

    @Test
    fun `du spotting seul ne donne aucune prediction`() {
        val p = computeCyclePrediction(listOf(day("2026-07-01", FlowIntensity.SPOTTING), day("2026-07-02", FlowIntensity.SPOTTING)))
        assertNull(p.lastPeriodStart)
        assertNull(p.nextPeriodStart)
    }

    @Test
    fun `la mediane ignore un cycle aberrant`() {
        // Cycles de 28, 45 puis 28 jours : la moyenne donnerait 34 jours, la médiane reste à 28.
        val p = computeCyclePrediction(periods(listOf("2026-03-01", "2026-03-29", "2026-05-13", "2026-06-10")))
        assertEquals(listOf(28, 45, 28), p.cycleLengths.map { it.length })
        assertEquals(28, p.averageCycleLength)
        assertEquals("2026-07-08", p.nextPeriodStart)
    }

    @Test
    fun `mediane d un nombre pair de cycles - moyenne des deux du milieu, arrondie`() {
        // Cycles de 27, 28, 29 et 40 jours -> (28 + 29) / 2 = 28,5 -> 29
        val p = computeCyclePrediction(periods(listOf("2026-01-01", "2026-01-28", "2026-02-25", "2026-03-26", "2026-05-05")))
        assertEquals(listOf(27, 28, 29, 40), p.cycleLengths.map { it.length })
        assertEquals(29, p.averageCycleLength)
    }

    @Test
    fun `seules les 6 dernieres durees comptent`() {
        // 6 cycles anciens de 35 jours, puis 6 récents de 26 jours : médiane des 6 derniers = 26.
        val starts = mutableListOf("2025-01-01")
        repeat(6) { starts += shift(starts.last(), 35) }
        repeat(6) { starts += shift(starts.last(), 26) }
        val p = computeCyclePrediction(periods(starts))
        assertEquals(12, p.cycleLengths.size)
        assertEquals(26, p.averageCycleLength)
    }

    @Test
    fun `durees hors 15-60 jours ignorees, repli sans cycle valide`() {
        val p = computeCyclePrediction(periods(listOf("2026-01-01", "2026-04-01")), 30, 5)
        assertEquals(emptyList<CycleLength>(), p.cycleLengths)
        assertEquals("repli inchangé", 30, p.averageCycleLength)
        assertEquals("2026-05-01", p.nextPeriodStart)
    }

    @Test
    fun `aucune prediction sans historique`() {
        val p = computeCyclePrediction(emptyList())
        assertNull(p.nextPeriodStart)
        assertNull(p.currentCycleDay)
        assertEquals(28, p.averageCycleLength)
        assertEquals(5, p.averagePeriodLength)
        assertEquals(0, predictedPeriodDatesUntil(p.nextPeriodStart, 28, 5, LocalDate.of(2027, 1, 1)).size)
    }

    @Test
    fun `la projection couvre les mois suivants`() {
        val p = computeCyclePrediction(regular)
        val predicted = predictedPeriodDatesUntil(p.nextPeriodStart, p.averageCycleLength, p.averagePeriodLength, LocalDate.of(2026, 11, 30))
        assertTrue("cycle suivant", "2026-08-24" in predicted)
        assertTrue("mois d'après", "2026-09-21" in predicted)
        assertTrue("et encore après", "2026-11-16" in predicted)
        assertFalse("s'arrête après la durée des règles", "2026-08-28" in predicted)
    }

    @Test
    fun `projection limitee a 24 cycles`() {
        val predicted = predictedPeriodDatesUntil("2026-01-01", 28, 1, LocalDate.of(2040, 1, 1))
        assertEquals(24, predicted.size)
        assertEquals(shift("2026-01-01", 23 * 28), predicted.last())
    }

    @Test
    fun `jour du cycle calcule a partir d aujourd hui`() {
        assertEquals(1, computeCyclePrediction(regular, today = LocalDate.of(2026, 7, 27)).currentCycleDay)
        assertEquals(10, computeCyclePrediction(regular, today = LocalDate.of(2026, 8, 5)).currentCycleDay)
    }

    @Test
    fun `duree des regles arrondie comme Math round`() {
        // Règles de 2 puis 3 jours : 2,5 -> 3 (Math.round arrondit .5 vers le haut).
        val days = periods(listOf("2026-01-01"), 2) + periods(listOf("2026-01-29"), 3)
        assertEquals(3, computeCyclePrediction(days).averagePeriodLength)
        assertEquals(29, jsRound(28.5))
        assertEquals(-2, jsRound(-2.5))
    }

    @Test
    fun `fenetre fertile - bornes incluses`() {
        assertTrue(isWithinRange("2026-08-05", "2026-08-05", "2026-08-11"))
        assertTrue(isWithinRange("2026-08-11", "2026-08-05", "2026-08-11"))
        assertFalse(isWithinRange("2026-08-12", "2026-08-05", "2026-08-11"))
        assertFalse(isWithinRange("2026-08-06", null, "2026-08-11"))
    }

    @Test
    fun `cas de parite du Worker - flux isoles et regles de 6 jours`() {
        // Deux des cas comparés au Worker par le smoke-test, valeurs vérifiées à la main.
        val sparse = listOf(day("2026-07-01", FlowIntensity.LEGER), day("2026-07-03", FlowIntensity.ABONDANT), day("2026-07-30", FlowIntensity.MOYEN))
        val p = computeCyclePrediction(sparse, 31, 3)
        assertEquals("2 jours entre les deux premiers : ignoré", listOf(CycleLength("2026-07-03", 27)), p.cycleLengths)
        assertEquals(27, p.averageCycleLength)
        assertEquals(1, p.averagePeriodLength)
        assertEquals("2026-08-26", p.nextPeriodStart)
    }
}
