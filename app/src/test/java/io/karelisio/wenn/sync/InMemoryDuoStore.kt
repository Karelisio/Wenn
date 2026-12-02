package io.karelisio.wenn.sync

import io.karelisio.wenn.data.DuoStore
import io.karelisio.wenn.data.StoredSpace
import io.karelisio.wenn.data.remote.SpaceInfo
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.PartnerNote
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject

/** Stockage Duo en mémoire (même contrat que RoomDuoStore), pour les tests JVM. */
class InMemoryDuoStore : DuoStore {
    val days = MutableStateFlow<Map<String, List<CycleDay>>>(emptyMap())
    val notes = MutableStateFlow<Map<String, List<PartnerNote>>>(emptyMap())
    val pending = MutableStateFlow<List<Pair<String, PendingChange>>>(emptyList())
    val spaces = MutableStateFlow<Map<String, StoredSpace>>(emptyMap())
    private var nextId = 1L

    override fun observeCycleDays(space: String): Flow<List<CycleDay>> = days.map { it[space].orEmpty() }
    override fun observePartnerNotes(space: String): Flow<List<PartnerNote>> = notes.map { it[space].orEmpty() }
    override fun observePending(space: String): Flow<List<PendingChange>> =
        pending.map { list -> list.filter { it.first == space }.map { it.second } }
    override fun observeSpace(space: String): Flow<StoredSpace?> = spaces.map { it[space] }

    override suspend fun pendingBatch(space: String, limit: Int): List<PendingChange> =
        pending.value.filter { it.first == space }.map { it.second }.take(limit)

    override suspend fun pendingCount(space: String): Int = pending.value.count { it.first == space }

    override suspend fun enqueue(space: String, table: String, row: JsonObject, createdAt: String) {
        pending.value = pending.value + (space to PendingChange(nextId++, table, row, createdAt))
    }

    override suspend fun cursor(space: String): Long = spaces.value[space]?.cursor ?: 0L

    override suspend fun applySync(space: String, sentIds: List<Long>, plan: SyncPlan, info: SpaceInfo, cursor: Long) {
        pending.value = pending.value.filterNot { it.second.id in sentIds }
        val (d, n) = applyPlan(days.value[space].orEmpty(), notes.value[space].orEmpty(), plan)
        days.value = days.value + (space to d)
        notes.value = notes.value + (space to n)
        spaces.value = spaces.value + (space to StoredSpace(info, cursor))
    }

    override suspend fun updateSpaceInfo(space: String, transform: (SpaceInfo) -> SpaceInfo) {
        val current = spaces.value[space] ?: return
        spaces.value = spaces.value + (space to current.copy(info = transform(current.info)))
    }

    override suspend fun wipe() {
        days.value = emptyMap()
        notes.value = emptyMap()
        pending.value = emptyList()
        spaces.value = emptyMap()
    }
}
