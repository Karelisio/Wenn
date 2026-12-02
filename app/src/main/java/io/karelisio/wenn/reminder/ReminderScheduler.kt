package io.karelisio.wenn.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Programme le rappel de règles avec AlarmManager (un seul, id fixe : chaque
 * appel remplace le précédent). Exact si « Alarmes et rappels » est accordé,
 * sinon inexact (Doze peut alors le retarder).
 */
class ReminderScheduler(context: Context) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)

    fun apply(request: ReminderRequest) {
        val trigger = reminderTriggerTime(request)
        val pendingIntent = pendingIntent(request.daysBefore)
        if (trigger == null) {
            alarmManager.cancel(pendingIntent)
            return
        }
        val at = trigger.toInstant().toEpochMilli()
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
            }
        } catch (e: SecurityException) {
            // Autorisation retirée entre la vérification et l'appel : alarme inexacte.
            Log.w(TAG, "Alarme exacte refusée : ${e.javaClass.simpleName}")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
        }
    }

    private fun pendingIntent(daysBefore: Int): PendingIntent = PendingIntent.getBroadcast(
        appContext,
        REQUEST_CODE,
        Intent(appContext, ReminderReceiver::class.java).putExtra(ReminderReceiver.EXTRA_DAYS_BEFORE, daysBefore),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val TAG = "ReminderScheduler"
        const val REQUEST_CODE = 1000
    }
}
