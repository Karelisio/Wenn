package io.karelisio.wenn.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderTimeTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val now = ZonedDateTime.of(2026, 12, 2, 12, 0, 0, 0, paris).toInstant()

    @Test
    fun twoDaysBeforeAtNineLocal() {
        val trigger = reminderTriggerTime("2026-12-10", 2, now, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 8, 9, 0, 0, 0, paris), trigger)
    }

    @Test
    fun sameDayWhenZeroDaysBefore() {
        val trigger = reminderTriggerTime("2026-12-10", 0, now, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 10, 9, 0, 0, 0, paris), trigger)
    }

    @Test
    fun pastTriggerGivesNull() {
        // Règles le 3 décembre, rappel 2 jours avant = 1er décembre : déjà passé.
        assertNull(reminderTriggerTime("2026-12-03", 2, now, paris))
        // Aujourd'hui 9 h alors qu'il est midi : passé aussi.
        assertNull(reminderTriggerTime("2026-12-02", 0, now, paris))
    }

    @Test
    fun triggerExactlyNowGivesNull() {
        val nine = ZonedDateTime.of(2026, 12, 4, 9, 0, 0, 0, paris).toInstant()
        assertNull(reminderTriggerTime("2026-12-05", 1, nine, paris))
        assertEquals(
            ZonedDateTime.of(2026, 12, 4, 9, 0, 0, 0, paris),
            reminderTriggerTime("2026-12-05", 1, nine.minusSeconds(1), paris),
        )
    }

    @Test
    fun keepsNineAcrossDaylightSavingChange() {
        // Passage à l'heure d'été le 29 mars 2026 : toujours 9 h locales (7 h UTC).
        val before = ZonedDateTime.of(2026, 3, 20, 12, 0, 0, 0, paris).toInstant()
        val trigger = reminderTriggerTime("2026-03-31", 1, before, paris)!!
        assertEquals(9, trigger.hour)
        assertEquals(Instant.parse("2026-03-30T07:00:00Z"), trigger.toInstant())
    }

    @Test
    fun crossesMonthAndYear() {
        val trigger = reminderTriggerTime("2027-01-01", 3, now, paris)
        assertEquals(ZonedDateTime.of(2026, 12, 29, 9, 0, 0, 0, paris), trigger)
    }

    @Test
    fun invalidDateGivesNull() {
        assertNull(reminderTriggerTime("2026-02-30", 1, now, paris))
        assertNull(reminderTriggerTime("pas une date", 1, now, paris))
    }

    @Test
    fun requestDisabledOrWithoutPredictionGivesNull() {
        assertNull(reminderTriggerTime(ReminderRequest(false, "2026-12-10", 2), now, paris))
        assertNull(reminderTriggerTime(ReminderRequest(true, null, 2), now, paris))
        assertNull(reminderTriggerTime(ReminderRequest.NONE, now, paris))
        assertEquals(
            ZonedDateTime.of(2026, 12, 9, 9, 0, 0, 0, paris),
            reminderTriggerTime(ReminderRequest(true, "2026-12-10", 1), now, paris),
        )
    }
}
