package io.karelisio.wenn

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import io.karelisio.wenn.data.CycleRepository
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
import io.karelisio.wenn.data.remote.OrbitLinkResponse
import io.karelisio.wenn.data.remote.PairCodeResponse
import io.karelisio.wenn.data.remote.PairResponse
import io.karelisio.wenn.data.remote.SpaceInfo
import io.karelisio.wenn.data.remote.WennApi
import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.domain.Role
import io.karelisio.wenn.domain.computeCyclePrediction
import io.karelisio.wenn.reminder.ReminderRequest
import io.karelisio.wenn.reminder.ReminderScheduler
import io.karelisio.wenn.sync.SyncEngine
import io.karelisio.wenn.sync.SyncScheduler
import io.karelisio.wenn.update.UpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(appContext) }
    val updateManager: UpdateManager by lazy { UpdateManager(appContext, settingsStore, appScope) }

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

    /**
     * Ce que le rappel de règles doit devenir, à jour de la prédiction du mode
     * actif (ReminderSync de la v1). Solo et titulaire : selon le réglage ;
     * partenaire, mode non choisi ou appareil non appairé : aucun rappel. Duo
     * pas encore chargé : rien n'est émis, le rappel déjà programmé est gardé.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val reminderRequest: Flow<ReminderRequest> by lazy {
        combine(settingsStore.mode, duoSession) { mode, session -> mode to session }
            .flatMapLatest { (mode, session) ->
                when {
                    mode == AppMode.SOLO -> combine(
                        soloRepository.cycleDays,
                        settingsStore.notificationsDaysBefore,
                        settingsStore.reminderEnabled,
                    ) { days, daysBefore, enabled ->
                        val next = computeCyclePrediction(
                            days,
                            CycleRepository.DEFAULT_CYCLE_LENGTH,
                            CycleRepository.DEFAULT_PERIOD_LENGTH,
                        ).nextPeriodStart
                        ReminderRequest(enabled, next, daysBefore)
                    }
                    mode == AppMode.DUO && session is DuoSessionState.Paired -> {
                        val repo = duoRepository(session.session)
                        combine(
                            repo.cycleDays,
                            repo.spaceInfo,
                            settingsStore.reminderEnabled,
                        ) { days, info, enabled ->
                            when {
                                info == null -> null
                                info.role.toDomain() != Role.OWNER -> ReminderRequest.NONE
                                else -> ReminderRequest(
                                    enabled,
                                    computeCyclePrediction(
                                        days,
                                        info.couple.averageCycleLength,
                                        info.couple.averagePeriodLength,
                                    ).nextPeriodStart,
                                    info.notificationsDaysBefore,
                                )
                            }
                        }.filterNotNull()
                    }
                    mode == AppMode.DUO && session == DuoSessionState.Loading -> emptyFlow()
                    else -> flowOf(ReminderRequest.NONE)
                }
            }
            .distinctUntilChanged()
    }

    /** Recale le rappel une fois (démarrage du téléphone, changement d'heure…). */
    suspend fun rescheduleReminder() {
        val request = withTimeoutOrNull(REMINDER_TIMEOUT_MS) { reminderRequest.first() } ?: return
        reminderScheduler.apply(request)
    }

    // --- Réglages Duo (Couple lié, Orbit, délai du rappel) ---

    /**
     * Appel authentifié du Worker. Un 401 (appareil délié, espace supprimé) :
     * la sync le constate et purge l'appareil.
     */
    private suspend fun <T> duoCall(block: suspend (DeviceSession) -> ApiResult<T>): ApiResult<T> =
        appScope.async {
            val session = activeSession
                ?: return@async ApiResult<T>(null, appContext.getString(R.string.pairing_unlinked), 401)
            block(session).also { if (it.status == 401) syncNow() }
        }.await()

    private suspend fun saveSpaceInfo(transform: (SpaceInfo) -> SpaceInfo) {
        val space = activeSession?.householdId ?: return
        runCatching { duoStore.updateSpaceInfo(space, transform) }
    }

    /** Titulaire : renomme l'espace. Renvoie le message d'erreur, null si réussi. */
    suspend fun renameSpace(name: String): String? {
        val result = duoCall { api.putCouple(it.token, name.trim()) }
        result.data?.let { info -> saveSpaceInfo { info } }
        return result.error
    }

    /** Délai du rappel, enregistré sur le serveur pour ce membre (comme la v1). */
    suspend fun setDuoReminderDaysBefore(days: Int): String? {
        val result = duoCall { api.putMe(it.token, days) }
        result.data?.let { info -> saveSpaceInfo { info } }
        return result.error
    }

    /** Code d'appairage (10 min, usage unique) : pour le/la partenaire ou, [forMe], un autre appareil. */
    suspend fun createPairingCode(forMe: Boolean): ApiResult<PairCodeResponse> =
        duoCall { api.pairCode(it.token, forMe) }

    /** Titulaire : nouveau jeton Orbit (l'ancien ne marche plus). */
    suspend fun linkOrbit(): ApiResult<OrbitLinkResponse> {
        val result = duoCall { api.orbitLink(it.token) }
        if (result.data != null) saveSpaceInfo { it.copy(orbitLinked = true) }
        return result
    }

    suspend fun unlinkOrbit(): String? {
        val result = duoCall { api.orbitUnlink(it.token) }
        if (result.error == null) saveSpaceInfo { it.copy(orbitLinked = false) }
        return result.error
    }

    /**
     * POST /leave : partenaire → se délie ; titulaire → supprime tout l'espace.
     * Puis purge locale et retour à l'appairage. Renvoie le message d'erreur.
     */
    suspend fun leaveSpace(): String? = appScope.async {
        syncEngine.exclusive {
            val session = activeSession ?: return@exclusive null
            val result = api.leave(session.token)
            if (result.error != null && result.status != 401) return@exclusive result.error
            forgetDevice(unlinked = false)
            null
        }
    }.await()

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
        const val REMINDER_TIMEOUT_MS = 8_000L
    }
}
