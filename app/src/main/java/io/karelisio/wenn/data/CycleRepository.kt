package io.karelisio.wenn.data

import io.karelisio.wenn.domain.AppMode
import io.karelisio.wenn.domain.CycleDay
import io.karelisio.wenn.domain.CycleDayFields
import io.karelisio.wenn.domain.PartnerNote
import io.karelisio.wenn.domain.Role
import kotlinx.coroutines.flow.Flow

/**
 * Données du cycle quel que soit le mode (Solo local ou Duo synchronisé),
 * comme `CycleDataContext` dans la v1.
 */
interface CycleRepository {
    val mode: AppMode
    val coupleName: Flow<String>
    val role: Flow<Role?>
    val canEdit: Flow<Boolean>
    /** Repli de la prédiction tant que l'historique ne suffit pas. */
    val averageCycleLength: Flow<Int>
    val averagePeriodLength: Flow<Int>
    /** Jours non supprimés, triés par date. */
    val cycleDays: Flow<List<CycleDay>>
    val partnerNotes: Flow<List<PartnerNote>>
    /** Duo : dernière sync sans réseau (copie locale affichée). Toujours faux en Solo. */
    val offline: Flow<Boolean>
    /** Duo : écritures pas encore envoyées. Toujours 0 en Solo. */
    val pendingSyncCount: Flow<Int>

    /** Écrit les champs présents de [fields] (les autres sont gardés). */
    suspend fun upsertCycleDay(date: String, fields: CycleDayFields): Result<Unit>

    suspend fun addPartnerNote(date: String, message: String): Result<Unit>

    companion object {
        const val DEFAULT_CYCLE_LENGTH = 28
        const val DEFAULT_PERIOD_LENGTH = 5
    }
}
