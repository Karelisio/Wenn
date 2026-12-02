package io.karelisio.wenn.update

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import androidx.core.content.IntentCompat
import io.karelisio.wenn.WennApp

/**
 * Retour de la session PackageInstaller : ouvre la confirmation système
 * (STATUS_PENDING_USER_ACTION), sinon remonte le résultat à [UpdateManager].
 */
class InstallResultReceiver : BroadcastReceiver() {
    // Non exporté : seul l'installeur système (via notre PendingIntent) l'appelle.
    @SuppressLint("UnsafeIntentLaunch")
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (confirm != null) {
                try {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Confirmation impossible : ${e.javaClass.simpleName}")
                }
            }
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            Log.w(TAG, "Installation : statut $status")
        }
        (context.applicationContext as? WennApp)?.container?.updateManager
            ?.onInstallResult(if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) PackageInstaller.STATUS_FAILURE else status)
    }

    private companion object {
        const val TAG = "InstallResult"
    }
}
