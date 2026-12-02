package io.karelisio.wenn

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.karelisio.wenn.crash.CrashLog
import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.widget.WidgetUpdater
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class WennApp : Application() {
    lateinit var container: AppContainer
        private set

    /** Duo appairé : les déclencheurs de sync sont actifs. */
    @Volatile
    private var duoActive = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        // En premier : une fermeture brutale pendant l'initialisation est aussi gardée.
        CrashLog.install(this)
        container = AppContainer(this)
        // Widgets recalculés après chaque sync reçue (même appli fermée, SyncWorker),
        // saisie locale ou purge.
        container.onDataChanged = { WidgetUpdater.refreshAll(this) }

        // Rappel de règles recalé à chaque changement de prédiction, de délai ou de mode.
        container.appScope.launch {
            container.reminderRequest.collect { request ->
                runCatching { container.reminderScheduler.apply(request) }
            }
        }

        // Retour au premier plan (et ouverture de l'appli).
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    if (duoActive) container.syncNow()
                }
            },
        )

        // Changement de mode ou d'appairage (et ouverture de l'appli) : widgets à jour.
        container.appScope.launch {
            combine(container.settingsStore.mode, container.duoSession) { mode, session -> mode to session }
                .distinctUntilChanged()
                .collect { WidgetUpdater.refreshAll(this@WennApp) }
        }

        container.appScope.launch {
            combine(container.settingsStore.mode, container.duoSession) { mode, session ->
                mode == AppMode.DUO && session is DuoSessionState.Paired
            }.distinctUntilChanged().collect { active ->
                duoActive = active
                if (active) {
                    container.syncNow()
                    container.refreshFcmToken()
                    registerNetworkCallback()
                } else {
                    unregisterNetworkCallback()
                }
            }
        }
    }

    /** Retour du réseau (seulement en Duo appairé). */
    @Synchronized
    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                container.syncIfBehind()
            }
        }
        runCatching { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback) }
            .onSuccess { networkCallback = callback }
    }

    @Synchronized
    private fun unregisterNetworkCallback() {
        val callback = networkCallback ?: return
        runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback) }
        networkCallback = null
    }
}
