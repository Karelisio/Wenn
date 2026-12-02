package io.karelisio.wenn.reminder

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Heure du rappel de règles (9 h, comme la v1). */
val REMINDER_TIME: LocalTime = LocalTime.of(9, 0)

/** Délais proposés dans Réglages : le jour J, 1, 2 ou 3 jours avant. */
val REMINDER_DAYS_BEFORE_OPTIONS = listOf(0, 1, 2, 3)

/**
 * Ce que le rappel doit devenir pour le mode actif : désactivé, pas de
 * prédiction, ou prochaines règles prévues le [nextPeriodStart] (aaaa-mm-jj).
 */
data class ReminderRequest(val enabled: Boolean, val nextPeriodStart: String?, val daysBefore: Int) {
    companion object {
        val NONE = ReminderRequest(enabled = false, nextPeriodStart = null, daysBefore = 0)
    }
}

/**
 * Moment du rappel : [daysBefore] jours avant [nextPeriodStart], à 9 h dans
 * [zone] (schedulePeriodNotification de la v1). Null si la date est illisible
 * ou si ce moment est déjà passé (il sera recalé sur les règles suivantes).
 */
fun reminderTriggerTime(
    nextPeriodStart: String,
    daysBefore: Int,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): ZonedDateTime? {
    val date = runCatching { LocalDate.parse(nextPeriodStart) }.getOrNull() ?: return null
    val trigger = ZonedDateTime.of(date.minusDays(daysBefore.toLong()), REMINDER_TIME, zone)
    return trigger.takeIf { it.toInstant().isAfter(now) }
}

/** Moment du rappel pour [request], ou null s'il ne doit pas y en avoir. */
fun reminderTriggerTime(
    request: ReminderRequest,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): ZonedDateTime? {
    val next = request.nextPeriodStart ?: return null
    if (!request.enabled) return null
    return reminderTriggerTime(next, request.daysBefore, now, zone)
}
