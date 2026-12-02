package io.karelisio.wenn.data.remote

import io.karelisio.wenn.domain.Role
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// Corps échangés avec le Worker (worker/src/index.ts, sync.ts), noms de champs
// identiques côté serveur.

@Serializable
enum class ApiRole {
    @SerialName("owner") OWNER,
    @SerialName("partner") PARTNER;

    fun toDomain(): Role = if (this == OWNER) Role.OWNER else Role.PARTNER
}

@Serializable
data class PairResponse(
    val token: String,
    @SerialName("member_id") val memberId: String,
    @SerialName("household_id") val householdId: String,
    val role: ApiRole,
)

@Serializable
data class PairCodeResponse(val code: String, @SerialName("expires_at") val expiresAt: Long = 0)

@Serializable
data class OrbitLinkResponse(val token: String)

@Serializable
data class OkResponse(val ok: Boolean = true)

@Serializable
data class Couple(
    val id: String,
    val name: String,
    @SerialName("average_cycle_length") val averageCycleLength: Int = 28,
    @SerialName("average_period_length") val averagePeriodLength: Int = 5,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("has_partner") val hasPartner: Boolean = false,
)

@Serializable
data class SpaceInfo(
    @SerialName("member_id") val memberId: String,
    val role: ApiRole,
    val couple: Couple,
    @SerialName("notifications_days_before") val notificationsDaysBefore: Int = 2,
    @SerialName("orbit_linked") val orbitLinked: Boolean = false,
)

/** Ligne `cycle_days` telle que renvoyée par `toApiRow` (symptoms en tableau). */
@Serializable
data class ApiCycleDay(
    val date: String,
    val flow: String? = null,
    @SerialName("vaginal_pain") val vaginalPain: String? = null,
    val symptoms: List<String> = emptyList(),
    val mood: String? = null,
    val note: String? = null,
    @SerialName("updated_by") val updatedBy: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("deleted_at") val deletedAt: String? = null,
)

@Serializable
data class ApiPartnerNote(
    val id: String,
    val date: String,
    @SerialName("author_id") val authorId: String = "",
    val message: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
)

@Serializable
data class SyncRows(
    @SerialName("cycle_days") val cycleDays: List<ApiCycleDay> = emptyList(),
    @SerialName("partner_notes") val partnerNotes: List<ApiPartnerNote> = emptyList(),
)

/** Une écriture envoyée : `row` ne porte que les champs présents (+ updated_at). */
@Serializable
data class SyncChange(val table: String, val row: JsonObject)

@Serializable
data class SyncRequest(val since: Long, val changes: List<SyncChange>, val tz: String)

@Serializable
data class SyncResponse(
    val results: List<String> = emptyList(),
    val reasons: List<String?> = emptyList(),
    val rows: SyncRows = SyncRows(),
    val conflicts: SyncRows = SyncRows(),
    val cursor: Long,
    val space: SpaceInfo,
)

const val TABLE_CYCLE_DAYS = "cycle_days"
const val TABLE_PARTNER_NOTES = "partner_notes"
