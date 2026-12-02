package io.karelisio.wenn.widget

import io.karelisio.wenn.domain.FlowIntensity
import io.karelisio.wenn.domain.day
import io.karelisio.wenn.domain.periods
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Mêmes calculs que WennWidgetProvider.readState (v1), recalculés pour la date du jour. */
class WidgetStateTest {
    // 3 cycles de 28 jours : dernières règles le 27/07, prochaines le 24/08.
    private val regular = periods(listOf("2026-06-01", "2026-06-29", "2026-07-27"))

    private fun state(today: String) = computeWidgetState(regular, 28, 5, LocalDate.parse(today))

    @Test
    fun `sans donnees - Ouvre Wenn`() {
        val s = computeWidgetState(emptyList(), 28, 5, LocalDate.parse("2026-08-01"))
        assertEquals(WidgetCycleState.EMPTY, s)
        assertEquals(WidgetDisplay.NO_DATA, s.display)
        assertEquals(0f, s.progress)
    }

    @Test
    fun `seul du spotting - pas de prediction`() {
        val s = computeWidgetState(listOf(day("2026-08-01", FlowIntensity.SPOTTING)), 28, 5, LocalDate.parse("2026-08-02"))
        assertEquals(WidgetDisplay.NO_DATA, s.display)
    }

    @Test
    fun `jours restants recalcules depuis la date du jour`() {
        assertEquals(WidgetCycleState(true, 10, 18 / 28f), state("2026-08-14"))
        assertEquals(WidgetDisplay.DAYS, state("2026-08-14").display)
        // Le lendemain, sans nouvelle saisie : un jour de moins, le point avance.
        assertEquals(WidgetCycleState(true, 9, 19 / 28f), state("2026-08-15"))
    }

    @Test
    fun `un jour restant`() {
        val s = state("2026-08-23")
        assertEquals(1, s.daysRemaining)
        assertEquals(WidgetDisplay.ONE_DAY, s.display)
    }

    @Test
    fun `regles attendues le jour meme puis en retard`() {
        assertEquals(WidgetDisplay.PERIOD, state("2026-08-24").display)
        assertEquals(0, state("2026-08-24").daysRemaining)
        val late = state("2026-08-27")
        assertEquals(-3, late.daysRemaining)
        assertEquals(WidgetDisplay.PERIOD, late.display)
        // En retard : le point repart du haut, (jour du cycle - 1) % 28 / 28.
        assertEquals(3 / 28f, late.progress)
    }

    @Test
    fun `premier jour des regles - point en haut`() {
        assertEquals(0f, state("2026-07-27").progress)
    }

    @Test
    fun `repli sur la duree du cycle sans historique complet`() {
        val s = computeWidgetState(periods(listOf("2026-08-01")), 30, 5, LocalDate.parse("2026-08-11"))
        assertEquals(20, s.daysRemaining)
        assertEquals(10 / 30f, s.progress)
    }
}
