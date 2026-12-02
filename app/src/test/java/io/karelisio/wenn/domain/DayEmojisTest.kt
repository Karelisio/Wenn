package io.karelisio.wenn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Emoji des cases du calendrier, dans l'ordre de Calendar.tsx. */
class DayEmojisTest {
    @Test
    fun `rien d enregistre - pas d emoji`() {
        assertNull(dayEmojis(day("2026-07-01", null)))
    }

    @Test
    fun `ordre flux, douleurs, humeur, symptomes puis +N`() {
        val d = day("2026-07-01", FlowIntensity.MOYEN).copy(
            vaginalPain = FlowIntensity.LEGER,
            mood = "😊",
            symptoms = listOf("fatigue", "crampes"),
        )
        assertEquals("🩸🩸🔥😊+2", dayEmojis(d))
    }

    @Test
    fun `entrees libres - marqueurs generiques`() {
        val d = day("2026-07-01", null).copy(mood = "stressée", symptoms = listOf("migraine", "sciatique"))
        assertEquals("💭📝", dayEmojis(d))
        val fixedOrder = day("2026-07-01", null).copy(symptoms = listOf("autre_douleur", "migraine", "crampes"))
        assertEquals("😣⚠️📝", dayEmojis(fixedOrder))
    }
}
