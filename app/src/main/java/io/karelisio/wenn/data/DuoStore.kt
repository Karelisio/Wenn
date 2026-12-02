package io.karelisio.wenn.data

import androidx.room.withTransaction
import io.karelisio.wenn.data.remote.SpaceInfo
import io.karelisio.wenn.data.remote.WennApi
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.PartnerNote
import io.karelisio.wenn.sync.PendingChange
import io.karelisio.wenn.sync.SyncPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Infos de l'espace reçues à la dernière sync et curseur associé. */
data class StoredSpace(val info: SpaceInfo, val cursor: Long)

/**
 * Stockage local du mode Duo : copie serveur, file d'attente et curseur.
 * Interface pour tester la sync sur JVM avec une version en mémoire.
 */
interface DuoStore {
    fun observeCycleDays(space: String): Flow<List<CycleDay>>
    fun observePartnerNotes(space: String): Flow<List<PartnerNote>>
    fun observePending(space: String): Flow<List<PendingChange>>
    fun observeSpace(space: String): Flow<StoredSpace?>

    suspend fun pendingBatch(space: String, limit: Int): List<PendingChange>
    suspend fun pendingCount(space: String): Int
    suspend fun enqueue(space: String, table: String, row: JsonObject, createdAt: String)

    /** 0 = jamais synchronisé (la prochaine sync recharge tout). */
    suspend fun cursor(space: String): Long

    /**
     * Réponse de /sync appliquée d'un bloc : les écritures envoyées ([sentIds])
     * sortent de la file, la copie est mise à jour, les infos et le curseur enregistrés.
     */
    suspend fun applySync(space: String, sentIds: List<Long>, plan: SyncPlan, info: SpaceInfo, cursor: Long)

    /**
     * Infos de l'espace modifiées hors sync (renommage, délai du rappel, lien
     * Orbit), curseur inchangé. Sans copie enregistrée, rien n'est fait (la
     * prochaine sync apportera les infos à jour).
     */
    suspend fun updateSpaceInfo(space: String, transform: (SpaceInfo) -> SpaceInfo)

    /** Tout ce que les espaces Duo ont laissé sur l'appareil (les données Solo restent). */
    suspend fun wipe()
}

class RoomDuoStore(private val db: WennDatabase) : DuoStore {
    private val cycleDao = db.cycleDao()
    private val duoDao = db.duoDao()

    override fun observeCycleDays(space: String): Flow<List<CycleDay>> =
        cycleDao.observeCycleDays(space).map { rows -> rows.map { it.toDomain() } }

    override fun observePartnerNotes(space: String): Flow<List<PartnerNote>> =
        cycleDao.observePartnerNotes(space).map { rows -> rows.map { it.toDomain() } }

    override fun observePending(space: String): Flow<List<PendingChange>> =
        duoDao.observePending(space).map { rows -> rows.mapNotNull { it.toDomain() } }

    override fun observeSpace(space: String): Flow<StoredSpace?> =
        duoDao.observeSpace(space).map { entity ->
            entity?.let { e ->
                runCatching { WennApi.json.decodeFromString(SpaceInfo.serializer(), e.info) }.getOrNull()
                    ?.let { StoredSpace(it, e.cursor) }
            }
        }

    override suspend fun pendingBatch(space: String, limit: Int): List<PendingChange> =
        duoDao.pendingBatch(space, limit).mapNotNull { it.toDomain() }

    override suspend fun pendingCount(space: String): Int = duoDao.pendingCount(space)

    override suspend fun enqueue(space: String, table: String, row: JsonObject, createdAt: String) {
        duoDao.insertPending(PendingChangeEntity(space = space, createdAt = createdAt, tableName = table, payload = row.toString()))
    }

    override suspend fun cursor(space: String): Long = duoDao.cursor(space) ?: 0L

    override suspend fun applySync(space: String, sentIds: List<Long>, plan: SyncPlan, info: SpaceInfo, cursor: Long) {
        db.withTransaction {
            if (sentIds.isNotEmpty()) duoDao.deletePending(sentIds)
            if (plan.full) {
                cycleDao.clearCycleDays(space)
                cycleDao.clearPartnerNotes(space)
            }
            if (plan.dayDeletes.isNotEmpty()) cycleDao.deleteCycleDays(space, plan.dayDeletes)
            if (plan.dayUpserts.isNotEmpty()) cycleDao.upsertCycleDays(plan.dayUpserts.map { it.toEntity() })
            if (plan.noteDeletes.isNotEmpty()) cycleDao.deletePartnerNotes(space, plan.noteDeletes)
            if (plan.noteUpserts.isNotEmpty()) cycleDao.upsertPartnerNotes(plan.noteUpserts.map { it.toEntity() })
            duoDao.upsertSpace(
                DuoSpaceEntity(space, WennApi.json.encodeToString(SpaceInfo.serializer(), info), cursor),
            )
        }
    }

    override suspend fun updateSpaceInfo(space: String, transform: (SpaceInfo) -> SpaceInfo) {
        db.withTransaction {
            val entity = duoDao.getSpace(space) ?: return@withTransaction
            val info = runCatching { WennApi.json.decodeFromString(SpaceInfo.serializer(), entity.info) }.getOrNull()
                ?: return@withTransaction
            duoDao.upsertSpace(entity.copy(info = WennApi.json.encodeToString(SpaceInfo.serializer(), transform(info))))
        }
    }

    override suspend fun wipe() {
        db.withTransaction {
            duoDao.deleteCycleDaysExcept(SoloRepository.SPACE)
            duoDao.deletePartnerNotesExcept(SoloRepository.SPACE)
            duoDao.deleteAllPending()
            duoDao.deleteAllSpaces()
        }
    }
}

private fun PendingChangeEntity.toDomain(): PendingChange? =
    runCatching { WennApi.json.parseToJsonElement(payload).jsonObject }.getOrNull()
        ?.let { PendingChange(id, tableName, it, createdAt) }

internal fun PartnerNote.toEntity() = PartnerNoteEntity(
    id = id,
    space = space,
    date = date,
    authorId = authorId,
    message = message,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)
