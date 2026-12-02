package io.karelisio.wenn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class CyclePhaseTest {
    // Cycles de 28 jours, règles de 4 jours : dernières règles le 26/02,
    // ovulation le 12/03, fenêtre fertile du 07/03 au 13/03, prochaines le 26/03.
    private val days = periods(listOf("2026-01-01", "2026-01-29", "2026-02-26"))

    private fun stateOn(date: String): OrbitState {
        val today = LocalDate.parse(date)
        return checkNotNull(computeOrbitState(computeCyclePrediction(days, today = today), today))
    }

    @Test
    fun phaseFollowsTheCycle() {
        assertEquals(CyclePhase.PERIOD, stateOn("2026-02-27").phase)
        assertEquals(CyclePhase.FOLLICULAR, stateOn("2026-03-03").phase)
        assertEquals(CyclePhase.FERTILE, stateOn("2026-03-08").phase)
        assertEquals(CyclePhase.OVULATION, stateOn("2026-03-12").phase)
        assertEquals(CyclePhase.FERTILE, stateOn("2026-03-13").phase)
        assertEquals(CyclePhase.LUTEAL, stateOn("2026-03-20").phase)
    }

    @Test
    fun expectedOrLatePeriodCountsAsPeriod() {
        assertEquals(CyclePhase.PERIOD, stateOn("2026-03-26").phase)
        assertEquals(CyclePhase.PERIOD, stateOn("2026-04-02").phase)
    }

    @Test
    fun progressIsPositionInAverageCycle() {
        assertEquals(0f, stateOn("2026-02-26").progress, 1e-6f)
        assertEquals(0.5f, stateOn("2026-03-12").progress, 1e-6f)
        assertEquals(1f, stateOn("2026-03-26").progress, 1e-6f)
        // Retard : l'anneau reste plein au lieu de repartir de zéro.
        assertEquals(1f, stateOn("2026-04-10").progress, 1e-6f)
    }

    @Test
    fun arcsMarkPeriodAndFertileWindow() {
        val state = stateOn("2026-03-03")
        assertEquals(4f / 28, state.periodEnd, 1e-6f)
        assertEquals(9f / 28, state.fertileStart, 1e-6f)
        assertEquals(16f / 28, state.fertileEnd, 1e-6f)
    }

    @Test
    fun noPredictionWithoutPeriods() {
        val today = LocalDate.parse("2026-03-03")
        assertNull(computeOrbitState(computeCyclePrediction(emptyList(), today = today), today))
    }

    @Test
    fun orbitProgressHandlesEdgeCases() {
        assertEquals(0f, orbitProgress(1, 28), 1e-6f)
        assertEquals(0f, orbitProgress(-3, 28), 1e-6f)
        assertEquals(0f, orbitProgress(10, 0), 1e-6f)
        assertEquals(0.25f, orbitProgress(8, 28), 1e-6f)
    }
}
