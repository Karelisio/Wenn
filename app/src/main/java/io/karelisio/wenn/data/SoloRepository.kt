package io.karelisio.wenn.data

import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.CycleDayFields
import io.karelisio.wenn.domain.FlowIntensity
import io.karelisio.wenn.domain.PartnerNote
import io.karelisio.wenn.domain.Role
import io.karelisio.wenn.domain.isoTimestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** Mode Solo : tout reste sur l'appareil (Room, espace "solo"), comme SoloContext. */
class SoloRepository(private val dao: CycleDao) : CycleRepository {
    override val mode = AppMode.SOLO
    override val coupleName: Flow<String> = flowOf("Mon cycle")
    override val role: Flow<Role?> = flowOf(Role.OWNER)
    override val canEdit: Flow<Boolean> = flowOf(true)
    override val averageCycleLength: Flow<Int> = flowOf(CycleRepository.DEFAULT_CYCLE_LENGTH)
    override val averagePeriodLength: Flow<Int> = flowOf(CycleRepository.DEFAULT_PERIOD_LENGTH)

    override val cycleDays: Flow<List<CycleDay>> =
        dao.observeCycleDays(SPACE).map { rows -> rows.map { it.toDomain() } }

    override val partnerNotes: Flow<List<PartnerNote>> = flowOf(emptyList())
    override val offline: Flow<Boolean> = flowOf(false)
    override val pendingSyncCount: Flow<Int> = flowOf(0)

    override suspend fun upsertCycleDay(date: String, fields: CycleDayFields): Result<Unit> = runCatching {
        val now = isoTimestamp()
        dao.updateCycleDay(SPACE, date) { existing ->
            val base = existing?.toDomain()?.copy(deletedAt = null)
                ?: CycleDay(id = cycleDayId(SPACE, date), space = SPACE, date = date, createdAt = now)
            fields.applyTo(base).copy(updatedAt = now).toEntity()
        }
    }

    override suspend fun addPartnerNote(date: String, message: String): Result<Unit> =
        Result.failure(IllegalStateException("Indisponible en mode solo"))

    companion object {
        const val SPACE = "solo"
    }
}

fun cycleDayId(space: String, date: String) = "$space:$date"

internal fun CycleDayEntity.toDomain() = CycleDay(
    id = id,
    space = space,
    date = date,
    flow = FlowIntensity.fromValue(flow),
    vaginalPain = FlowIntensity.fromValue(vaginalPain),
    symptoms = decodeSymptoms(symptoms),
    mood = mood,
    note = note,
    updatedBy = updatedBy,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

internal fun CycleDay.toEntity() = CycleDayEntity(
    id = id,
    space = space,
    date = date,
    flow = flow?.value,
    vaginalPain = vaginalPain?.value,
    symptoms = JsonArray(symptoms.map(::JsonPrimitive)).toString(),
    mood = mood,
    note = note,
    updatedBy = updatedBy,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

internal fun PartnerNoteEntity.toDomain() = PartnerNote(
    id = id,
    space = space,
    date = date,
    authorId = authorId,
    message = message,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

private fun decodeSymptoms(json: String): List<String> =
    runCatching { Json.parseToJsonElement(json).jsonArray.map { it.jsonPrimitive.content } }.getOrDefault(emptyList())
