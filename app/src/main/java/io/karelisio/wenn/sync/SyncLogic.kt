package io.karelisio.wenn.sync

import io.karelisio.wenn.data.cycleDayId
import io.karelisio.wenn.data.remote.ApiCycleDay
import io.karelisio.wenn.data.remote.ApiPartnerNote
import io.karelisio.wenn.data.remote.SyncResponse
import io.karelisio.wenn.data.remote.TABLE_CYCLE_DAYS
import io.karelisio.wenn.data.remote.TABLE_PARTNER_NOTES
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.CycleDayFields
import io.karelisio.wenn.domain.FlowIntensity
import io.karelisio.wenn.domain.PartnerNote
import io.karelisio.wenn.domain.Present
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// Logique pure de la sync Duo (sans Android, testée sur JVM), portée de
// src/context/CoupleContext.tsx : écritures en file, superposition sur la copie
// serveur, fusion des lignes reçues.

/** Une écriture en file : [row] est exactement la ligne envoyée au Worker. */
data class PendingChange(val id: Long, val table: String, val row: JsonObject, val createdAt: String)

/**
 * Ligne `cycle_days` à envoyer : la date, les seuls champs présents (écriture
 * partielle, fusionnée côté serveur) et updated_at = heure de la saisie.
 */
fun cycleDayChangeRow(date: String, fields: CycleDayFields, at: String): JsonObject = buildJsonObject {
    put("date", date)
    fields.flow?.let { put("flow", it.value?.value) }
    fields.vaginalPain?.let { put("vaginal_pain", it.value?.value) }
    fields.symptoms?.let { list -> put("symptoms", JsonArray(list.map(::JsonPrimitive))) }
    fields.mood?.let { put("mood", it.value) }
    fields.note?.let { put("note", it.value) }
    put("updated_at", at)
}

fun partnerNoteChangeRow(id: String, date: String, message: String, at: String): JsonObject = buildJsonObject {
    put("id", id)
    put("date", date)
    put("message", message)
    put("created_at", at)
    put("updated_at", at)
}

private fun JsonElement.stringOrNull(): String? = if (this is JsonNull) null else jsonPrimitive.contentOrNull

/** Champs présents d'une ligne `cycle_days` en file (inverse de [cycleDayChangeRow]). */
fun fieldsFromRow(row: JsonObject): CycleDayFields = CycleDayFields(
    flow = row["flow"]?.let { Present(FlowIntensity.fromValue(it.stringOrNull())) },
    vaginalPain = row["vaginal_pain"]?.let { Present(FlowIntensity.fromValue(it.stringOrNull())) },
    symptoms = row["symptoms"]?.let { el -> runCatching { el.jsonArray.mapNotNull { it.stringOrNull() } }.getOrDefault(emptyList()) },
    mood = row["mood"]?.let { Present(it.stringOrNull()) },
    note = row["note"]?.let { Present(it.stringOrNull()) },
)

/**
 * Réapplique, par-dessus la copie serveur, les écritures encore en file (dans
 * l'ordre) : l'écran montre tout de suite ce qui a été saisi, même hors ligne.
 */
fun overlayPending(
    days: List<CycleDay>,
    notes: List<PartnerNote>,
    pending: List<PendingChange>,
    space: String,
    memberId: String,
): Pair<List<CycleDay>, List<PartnerNote>> {
    if (pending.isEmpty()) return days to notes
    val dayMap = LinkedHashMap<String, CycleDay>().apply { days.forEach { put(it.date, it) } }
    val noteMap = LinkedHashMap<String, PartnerNote>().apply { notes.forEach { put(it.id, it) } }
    for (change in pending) {
        val row = change.row
        val date = row["date"]?.stringOrNull() ?: continue
        val at = row["updated_at"]?.stringOrNull() ?: change.createdAt
        when (change.table) {
            TABLE_CYCLE_DAYS -> {
                val base = dayMap[date] ?: CycleDay(
                    id = cycleDayId(space, date),
                    space = space,
                    date = date,
                    updatedBy = memberId,
                    createdAt = at,
                )
                dayMap[date] = fieldsFromRow(row).applyTo(base).copy(updatedAt = at)
            }
            TABLE_PARTNER_NOTES -> {
                val id = row["id"]?.stringOrNull() ?: continue
                noteMap[id] = PartnerNote(
                    id = id,
                    space = space,
                    date = date,
                    authorId = memberId,
                    message = row["message"]?.stringOrNull().orEmpty(),
                    createdAt = row["created_at"]?.stringOrNull() ?: at,
                    updatedAt = at,
                )
            }
        }
    }
    return dayMap.values.sortedBy { it.date } to noteMap.values.sortedWith(NOTE_ORDER)
}

val NOTE_ORDER: Comparator<PartnerNote> = compareBy<PartnerNote> { it.date }.thenBy { it.createdAt }

/**
 * Ce qu'une réponse de /sync change dans la copie locale : [full] = repartir de
 * vide (since == 0), puis écrire/supprimer ligne par ligne. Les `rows` puis les
 * `conflicts` (versions serveur des écritures refusées) sont appliqués dans
 * l'ordre : la dernière version d'une ligne l'emporte.
 */
data class SyncPlan(
    val full: Boolean,
    val dayUpserts: List<CycleDay>,
    val dayDeletes: List<String>,
    val noteUpserts: List<PartnerNote>,
    val noteDeletes: List<String>,
) {
    val hasChanges: Boolean
        get() = full || dayUpserts.isNotEmpty() || dayDeletes.isNotEmpty() || noteUpserts.isNotEmpty() || noteDeletes.isNotEmpty()
}

fun planSync(response: SyncResponse, space: String, full: Boolean): SyncPlan {
    val days = LinkedHashMap<String, CycleDay?>()
    for (row in response.rows.cycleDays + response.conflicts.cycleDays) {
        days.remove(row.date)
        days[row.date] = if (row.deletedAt != null) null else row.toDomain(space)
    }
    val notes = LinkedHashMap<String, PartnerNote?>()
    for (row in response.rows.partnerNotes + response.conflicts.partnerNotes) {
        notes.remove(row.id)
        notes[row.id] = if (row.deletedAt != null) null else row.toDomain(space)
    }
    return SyncPlan(
        full = full,
        dayUpserts = days.values.filterNotNull(),
        dayDeletes = days.filterValues { it == null }.keys.toList(),
        noteUpserts = notes.values.filterNotNull(),
        noteDeletes = notes.filterValues { it == null }.keys.toList(),
    )
}

/** Applique [plan] à une copie en mémoire (même sémantique que le stockage Room). */
fun applyPlan(days: List<CycleDay>, notes: List<PartnerNote>, plan: SyncPlan): Pair<List<CycleDay>, List<PartnerNote>> {
    val dayMap = LinkedHashMap<String, CycleDay>()
    val noteMap = LinkedHashMap<String, PartnerNote>()
    if (!plan.full) {
        days.forEach { dayMap[it.date] = it }
        notes.forEach { noteMap[it.id] = it }
    }
    plan.dayDeletes.forEach(dayMap::remove)
    plan.dayUpserts.forEach { dayMap[it.date] = it }
    plan.noteDeletes.forEach(noteMap::remove)
    plan.noteUpserts.forEach { noteMap[it.id] = it }
    return dayMap.values.sortedBy { it.date } to noteMap.values.sortedWith(NOTE_ORDER)
}

fun ApiCycleDay.toDomain(space: String) = CycleDay(
    id = cycleDayId(space, date),
    space = space,
    date = date,
    flow = FlowIntensity.fromValue(flow),
    vaginalPain = FlowIntensity.fromValue(vaginalPain)?.takeIf { it != FlowIntensity.SPOTTING },
    symptoms = symptoms,
    mood = mood,
    note = note,
    updatedBy = updatedBy,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

fun ApiPartnerNote.toDomain(space: String) = PartnerNote(
    id = id,
    space = space,
    date = date,
    authorId = authorId,
    message = message,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)
