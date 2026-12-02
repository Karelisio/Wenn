package io.karelisio.wenn

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import io.karelisio.wenn.data.DeviceSession
import io.karelisio.wenn.data.DuoRepository
import io.karelisio.wenn.data.DuoStore
import io.karelisio.wenn.data.RoomDuoStore
import io.karelisio.wenn.data.SettingsStore
import io.karelisio.wenn.data.SoloRepository
import io.karelisio.wenn.data.TokenStore
import io.karelisio.wenn.data.WennDatabase
import io.karelisio.wenn.data.remote.ApiMessages
import io.karelisio.wenn.data.remote.ApiResult
import io.karelisio.wenn.data.remote.PairResponse
import io.karelisio.wenn.data.remote.WennApi
import io.karelisio.wenn.sync.SyncEngine
import io.karelisio.wenn.sync.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Appairage Duo de l'appareil. */
sealed interface DuoSessionState {
    /** Session chiffrée pas encore lue. */
    data object Loading : DuoSessionState

    /** [unlinked] : délié par le serveur (message affiché sur l'écran d'appairage). */
    data class Unpaired(val unlinked: Boolean = false) : DuoSessionState

    data class Paired(val session: DeviceSession) : DuoSessionState
}

/** Dépendances de l'appli (injection manuelle, créée une fois dans [WennApp]). */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Travaux qui doivent survivre à un écran (sync, purge). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: WennDatabase by lazy { WennDatabase.create(appContext) }
    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }
    val soloRepository: SoloRepository by lazy { SoloRepository(database.cycleDao()) }

    private val tokenStore by lazy { TokenStore(appContext) }
    private val duoStore: DuoStore by lazy { RoomDuoStore(database) }
    val api: WennApi by lazy {
        WennApi(
            BuildConfig.API_URL,
            ApiMessages(
                offline = appContext.getString(R.string.error_offline),
                httpError = appContext.getString(R.string.error_http),
                invalidResponse = appContext.getString(R.string.error_invalid_response),
            ),
        )
    }

    /**
     * Appelé quand les données affichées changent (sync reçue, saisie locale,
     * purge) : branchement des widgets et rappels aux jalons suivants.
     */
    @Volatile
    var onDataChanged: () -> Unit = {}

    @Volatile
    private var activeSession: DeviceSession? = null
    private val _duoSession = MutableStateFlow<DuoSessionState>(DuoSessionState.Loading)
    val duoSession: StateFlow<DuoSessionState> = _duoSession.asStateFlow()

    val syncEngine: SyncEngine by lazy {
        SyncEngine(
            api = api,
            store = duoStore,
            session = { activeSession },
            onUnlinked = { forgetDevice(unlinked = true) },
            onDataChanged = { onDataChanged() },
        )
    }

    private var duoRepository: DuoRepository? = null

    init {
        appScope.launch {
            val session = tokenStore.load()
            activeSession = session
            _duoSession.value = session?.let { DuoSessionState.Paired(it) } ?: DuoSessionState.Unpaired()
        }
    }

    /** Session Duo une fois lue (null si l'appareil n'est pas appairé). */
    suspend fun awaitDuoSession(): DeviceSession? =
        (duoSession.first { it != DuoSessionState.Loading } as? DuoSessionState.Paired)?.session

    @Synchronized
    fun duoRepository(session: DeviceSession): DuoRepository =
        duoRepository?.takeIf { it.session == session } ?: DuoRepository(
            session = session,
            store = duoStore,
            offlineFlow = syncEngine.offline,
            ownerOnlyMessage = appContext.getString(R.string.error_owner_only),
            requestSync = ::syncNow,
            onLocalChange = { onDataChanged() },
        ).also { duoRepository = it }

    suspend fun hasPendingChanges(): Boolean = pendingCount() > 0

    suspend fun pendingCount(): Int = activeSession?.let { duoStore.pendingCount(it.householdId) } ?: 0

    /**
     * Sync tout de suite (appli ouverte : état hors ligne mis à jour). Si des
     * écritures restent sans réponse, WorkManager prend le relais au retour du réseau.
     */
    fun syncNow() {
        if (activeSession == null) return
        appScope.launch {
            syncEngine.sync()
            if (syncEngine.offline.value && hasPendingChanges()) SyncScheduler.requestSync(appContext)
        }
    }

    /** Retour du réseau : sync seulement si on était hors ligne ou si des écritures attendent. */
    fun syncIfBehind() {
        if (activeSession == null) return
        appScope.launch { if (syncEngine.offline.value || hasPendingChanges()) syncEngine.sync() }
    }

    /**
     * Crée l'espace (titulaire). Renvoie le message d'erreur, null si appairé.
     * Tourne dans [appScope] : quitter l'écran n'interrompt pas un appairage
     * déjà accepté par le serveur.
     */
    suspend fun createSpace(name: String): String? = appScope.async {
        completePairing(api.pairCreate(name.trim().ifEmpty { appContext.getString(R.string.pairing_default_name) }))
    }.await()

    /** Rejoint un espace avec un code à 6 chiffres. */
    suspend fun joinSpace(code: String): String? = appScope.async {
        completePairing(api.pairJoin(code.filterNot(Char::isWhitespace)))
    }.await()

    private suspend fun completePairing(result: ApiResult<PairResponse>): String? {
        val data = result.data ?: return result.error ?: appContext.getString(R.string.error_invalid_response)
        val session = DeviceSession(data.token, data.memberId, data.householdId, data.role.toDomain())
        syncEngine.exclusive { duoStore.wipe() }
        runCatching { tokenStore.save(session) }.onFailure {
            // Keystore indisponible : appairé pour cette session seulement.
            Log.w(TAG, "Session non enregistrée : ${it.javaClass.simpleName}")
        }
        activeSession = session
        syncEngine.sync() // sync initiale avant d'ouvrir le calendrier
        _duoSession.value = DuoSessionState.Paired(session)
        return null
    }

    /**
     * Délie cet appareil : DELETE /device au mieux (hors ligne, le jeton reste
     * valable côté serveur mais n'existe plus nulle part), puis purge locale.
     */
    suspend fun unlinkDevice() {
        appScope.async {
            syncEngine.exclusive {
                activeSession?.let { api.deleteDevice(it.token) }
                forgetDevice(unlinked = false)
            }
        }.await()
    }

    /** Tout ce que l'espace a laissé sur le téléphone (les données Solo restent). */
    private suspend fun forgetDevice(unlinked: Boolean) {
        activeSession = null
        runCatching { duoStore.wipe() }
        tokenStore.clear()
        SyncScheduler.cancel(appContext)
        synchronized(this) { duoRepository = null }
        _duoSession.value = DuoSessionState.Unpaired(unlinked)
        onDataChanged()
    }

    /** Efface le message de déliaison (nouvel essai d'appairage). */
    fun clearUnlinkedMessage() {
        if (_duoSession.value == DuoSessionState.Unpaired(unlinked = true)) _duoSession.value = DuoSessionState.Unpaired()
    }

    /** Récupère le jeton FCM et l'envoie au Worker (Duo appairé, build avec Firebase). */
    fun refreshFcmToken() {
        if (!BuildConfig.FCM_ENABLED) return
        try {
            val messaging = FirebaseMessaging.getInstance()
            messaging.isAutoInitEnabled = true
            messaging.token.addOnSuccessListener { token -> if (token != null) registerFcmToken(token) }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "FCM indisponible : ${e.javaClass.simpleName}")
        }
    }

    fun registerFcmToken(fcmToken: String) {
        appScope.launch {
            val session = awaitDuoSession() ?: return@launch
            val result = api.putFcmToken(session.token, fcmToken)
            if (result.status == 401) syncNow() // la sync constatera la déliaison et purgera
        }
    }

    private companion object {
        const val TAG = "AppContainer"
    }
}
