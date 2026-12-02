package io.karelisio.wenn.sync

import android.util.Log
import io.karelisio.wenn.data.DeviceSession
import io.karelisio.wenn.data.DuoStore
import io.karelisio.wenn.data.remote.SyncChange
import io.karelisio.wenn.data.remote.SyncRequest
import io.karelisio.wenn.data.remote.WennApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Synchronisation Duo (syncOnce/syncNow de CoupleContext) : envoie la file par
 * lots de 200 et reçoit tout ce qui a changé depuis le curseur. Une écriture
 * envoyée sort de la file dès que le serveur répond (acceptée, plus ancienne ou
 * refusée) ; sans réponse elle reste, rien n'est perdu.
 */
class SyncEngine(
    private val api: WennApi,
    private val store: DuoStore,
    private val session: suspend () -> DeviceSession?,
    /** Jeton refusé (401) : tout effacer et revenir à l'appairage. Appelé sous le verrou de sync. */
    private val onUnlinked: suspend () -> Unit,
    /** Données reçues (widgets, rappels…). */
    private val onDataChanged: () -> Unit,
    private val timeZone: () -> String = { ZoneId.systemDefault().id },
) {
    private val mutex = Mutex()
    private val again = AtomicBoolean(false)

    private val _offline = MutableStateFlow(false)
    /** Dernière sync sans réponse du serveur : l'écran montre la copie locale. */
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /**
     * Une seule sync à la fois ; une demande pendant qu'elle tourne en relance
     * une juste après (qui contiendra la dernière écriture). Revient une fois
     * cette demande servie.
     */
    suspend fun sync() {
        again.set(true)
        while (again.get()) {
            mutex.withLock {
                while (again.getAndSet(false)) {
                    while (syncOnce()) {
                        // reste des écritures en file : lot suivant
                    }
                }
            }
        }
    }

    /** Exécute [block] sans sync en cours (déliaison : rien ne se réécrit après la purge). */
    suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

    /** Un aller-retour ; true s'il reste des écritures à envoyer tout de suite. */
    private suspend fun syncOnce(): Boolean {
        val current = session() ?: return false
        val space = current.householdId
        val batch = store.pendingBatch(space, MAX_BATCH)
        val since = store.cursor(space)
        val result = api.sync(
            current.token,
            SyncRequest(since = since, changes = batch.map { SyncChange(it.table, it.row) }, tz = timeZone()),
        )
        if (result.status == 401) {
            Log.w(TAG, "Sync : appareil délié (401)")
            _offline.value = false
            onUnlinked()
            return false
        }
        val data = result.data
        if (result.error != null || data == null) {
            if (result.isNetworkError) _offline.value = true
            _lastError.value = result.error
            return false
        }
        val plan = planSync(data, space, full = since == 0L)
        store.applySync(space, batch.map { it.id }, plan, data.space, data.cursor)
        _offline.value = false
        _lastError.value = null
        Log.i(TAG, "Sync OK (${batch.size} envoyée(s))")
        if (plan.hasChanges) onDataChanged()
        return batch.size == MAX_BATCH && store.pendingCount(space) > 0
    }

    companion object {
        private const val TAG = "SyncEngine"
        const val MAX_BATCH = 200
    }
}
