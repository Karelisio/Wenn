package io.karelisio.wenn.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.karelisio.wenn.R
import io.karelisio.wenn.WennApp

/**
 * Sync en arrière-plan (push FCM app fermée, écritures restées en file au
 * retour du réseau). Ne fait qu'appeler [SyncEngine.sync].
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as WennApp).container
        container.awaitDuoSession() ?: return Result.success()
        container.syncEngine.sync()
        // Pas de réponse alors que des écritures attendent : on réessaiera.
        return if (container.syncEngine.offline.value && container.hasPendingChanges()) Result.retry() else Result.success()
    }

    /** Avant Android 12, une tâche accélérée tourne en service de premier plan : notification discrète. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val context = applicationContext
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.sync_channel_name), NotificationManager.IMPORTANCE_MIN)
                .apply { description = context.getString(R.string.sync_channel_description) },
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_wenn)
            .setContentTitle(context.getString(R.string.sync_notification_title))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    private companion object {
        const val CHANNEL_ID = "sync"
        const val NOTIFICATION_ID = 1001
    }
}

object SyncScheduler {
    private const val WORK_NAME = "wenn-sync"

    /**
     * Demande une sync dès que le réseau le permet, même appli fermée. Une
     * demande pendant qu'une sync tourne est ajoutée à la suite (rien de manqué).
     */
    fun requestSync(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}
