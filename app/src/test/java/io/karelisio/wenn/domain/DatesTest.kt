package io.karelisio.wenn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** Cas « dates locales » de scripts/smoke-test.ts. */
class DatesTest {
    private val paris = ZoneId.of("Europe/Paris")

    @Test
    fun `date du jour en local, meme juste apres minuit`() {
        // 0 h 30 le 1er janvier à Paris = 23 h 30 la veille en UTC.
        assertEquals("2026-01-01", localDateString(Instant.parse("2025-12-31T23:30:00Z"), paris))
        assertEquals("2026-12-31", localDateString(Instant.parse("2026-12-31T22:59:00Z"), paris))
        // 0 h 15 le 30 septembre à Paris (heure d'été) = 22 h 15 la veille en UTC.
        assertEquals("wenn-sauvegarde-2026-09-30.json", backupFileName(Instant.parse("2026-09-29T22:15:00Z"), paris))
    }

    @Test
    fun `dates aaaa-mm-jj reelles uniquement`() {
        assertTrue(isValidDateString("2026-09-30"))
        assertTrue("année bissextile", isValidDateString("2024-02-29"))
        assertFalse(isValidDateString("2026-02-29"))
        assertFalse(isValidDateString("2026-02-30"))
        assertFalse(isValidDateString("2026-13-01"))
        assertFalse(isValidDateString("2026-9-30"))
        assertFalse(isValidDateString("30/09/2026"))
        assertFalse(isValidDateString(20260930))
        assertFalse(isValidDateString(null))
        assertFalse("années 0-99 refusées comme en JS", isValidDateString("0050-01-01"))
    }

    @Test
    fun `horodatage ISO en UTC avec millisecondes`() {
        assertEquals("2026-07-01T08:30:00.123Z", isoTimestamp(Instant.parse("2026-07-01T08:30:00.123456Z")))
        assertEquals("2026-07-01T08:30:00.000Z", isoTimestamp(Instant.parse("2026-07-01T08:30:00Z")))
    }
}
