package io.karelisio.wenn.ui.trends

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MonotoneCurveTest {
    @Test
    fun `pente nulle sur un sommet - pas de bosse inventee`() {
        val t = monotoneTangents(floatArrayOf(0f, 1f, 2f), floatArrayOf(0f, 2f, 0f))
        assertEquals(0f, t[1])
    }

    @Test
    fun `droite - pentes egales a la pente de la droite`() {
        val t = monotoneTangents(floatArrayOf(0f, 1f, 2f, 3f), floatArrayOf(0f, 2f, 4f, 6f))
        assertArrayEquals(floatArrayOf(2f, 2f, 2f, 2f), t, 1e-6f)
    }

    @Test
    fun `un ou deux points`() {
        assertArrayEquals(floatArrayOf(0f), monotoneTangents(floatArrayOf(5f), floatArrayOf(3f)), 0f)
        assertArrayEquals(floatArrayOf(1f, 1f), monotoneTangents(floatArrayOf(0f, 2f), floatArrayOf(0f, 2f)), 0f)
    }
}
