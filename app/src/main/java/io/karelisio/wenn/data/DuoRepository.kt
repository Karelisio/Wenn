package io.karelisio.wenn.data

import io.karelisio.wenn.data.remote.SpaceInfo
import io.karelisio.wenn.data.remote.TABLE_CYCLE_DAYS
import io.karelisio.wenn.data.remote.TABLE_PARTNER_NOTES
import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.CycleDayFields
import io.karelisio.wenn.domain.PartnerNote
import io.karelisio.wenn.domain.Role
import io.karelisio.wenn.domain.isoTimestamp
import io.karelisio.wenn.sync.cycleDayChangeRow
import io.karelisio.wenn.sync.overlayPending
import io.karelisio.wenn.sync.partnerNoteChangeRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import java.util.UUID

/**
 * Mode Duo (CoupleContext) : copie serveur en Room, écritures en file
 * réappliquées par-dessus à l'affichage, envoyées par [requestSync].
 */
class DuoRepository(
    val session: DeviceSession,
    private val store: DuoStore,
    /** Hors ligne d'après la dernière sync. */
    offlineFlow: Flow<Boolean>,
    /** Message du refus local quand le/la partenaire tente d'écrire le cycle. */
    private val ownerOnlyMessage: String,
    private val requestSync: () -> Unit,
    /** Écriture locale (widgets…), comme après une sync. */
    private val onLocalChange: () -> Unit = {},
    private val now: () -> String = { isoTimestamp() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : CycleRepository {
    private val space = session.householdId
    /** Infos de l'espace reçues du serveur (null avant la première sync). */
    val spaceInfo: Flow<SpaceInfo?> = store.observeSpace(space).map { it?.info }.distinctUntilChanged()
    private val pending = store.observePending(space)

    override val mode = AppMode.DUO
    override val coupleName: Flow<String> = spaceInfo.map { it?.couple?.name.orEmpty() }
    override val role: Flow<Role?> = spaceInfo.map { it?.role?.toDomain() ?: session.role }
    override val canEdit: Flow<Boolean> = role.map { it == Role.OWNER }
    override val averageCycleLength: Flow<Int> =
        spaceInfo.map { it?.couple?.averageCycleLength ?: CycleRepository.DEFAULT_CYCLE_LENGTH }
    override val averagePeriodLength: Flow<Int> =
        spaceInfo.map { it?.couple?.averagePeriodLength ?: CycleRepository.DEFAULT_PERIOD_LENGTH }

    private val displayed: Flow<Pair<List<CycleDay>, List<PartnerNote>>> = combine(
        store.observeCycleDays(space),
        store.observePartnerNotes(space),
        pending,
    ) { days, notes, queue -> overlayPending(days, notes, queue, space, session.memberId) }

    override val cycleDays: Flow<List<CycleDay>> = displayed.map { it.first }
    override val partnerNotes: Flow<List<PartnerNote>> = displayed.map { it.second }
    override val offline: Flow<Boolean> = offlineFlow
    override val pendingSyncCount: Flow<Int> = pending.map { it.size }

    override suspend fun upsertCycleDay(date: String, fields: CycleDayFields): Result<Unit> {
        if (role.first() != Role.OWNER) return Result.failure(IllegalStateException(ownerOnlyMessage))
        if (fields.isEmpty) return Result.success(Unit)
        val at = now()
        return queueWrite(TABLE_CYCLE_DAYS, cycleDayChangeRow(date, fields, at), at)
    }

    override suspend fun addPartnerNote(date: String, message: String): Result<Unit> {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return Result.success(Unit)
        val at = now()
        return queueWrite(TABLE_PARTNER_NOTES, partnerNoteChangeRow(newId(), date, trimmed, at), at)
    }

    private suspend fun queueWrite(table: String, row: JsonObject, at: String): Result<Unit> =
        runCatching { store.enqueue(space, table, row, at) }.onSuccess {
            onLocalChange()
            requestSync()
        }
}
