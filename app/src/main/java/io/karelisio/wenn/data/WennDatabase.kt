package io.karelisio.wenn.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Un jour du cycle. id = "space:date" (comme `household_id:date` côté Worker). */
@Entity(tableName = "cycle_days", indices = [Index(value = ["space", "date"], unique = true)])
data class CycleDayEntity(
    @PrimaryKey val id: String,
    val space: String,
    val date: String,
    val flow: String?,
    @ColumnInfo(name = "vaginal_pain") val vaginalPain: String?,
    /** Tableau JSON de chaînes, comme en base D1. */
    val symptoms: String,
    val mood: String?,
    val note: String?,
    @ColumnInfo(name = "updated_by") val updatedBy: String?,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String?,
)

@Entity(tableName = "partner_notes", indices = [Index(value = ["space", "date"])])
data class PartnerNoteEntity(
    @PrimaryKey val id: String,
    val space: String,
    val date: String,
    @ColumnInfo(name = "author_id") val authorId: String,
    val message: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String?,
    @ColumnInfo(name = "deleted_at") val deletedAt: String?,
)

/** File des écritures pas encore envoyées au Worker (mode Duo), dans l'ordre de [id]. */
@Entity(tableName = "pending_changes", indices = [Index(value = ["space"])])
data class PendingChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val space: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "table_name") val tableName: String,
    /** Ligne envoyée telle quelle au Worker (JSON, champs présents + updated_at). */
    val payload: String,
)

/** Espace Duo de l'appareil : dernières infos reçues (SpaceInfo en JSON) et curseur de sync. */
@Entity(tableName = "duo_space")
data class DuoSpaceEntity(
    @PrimaryKey val space: String,
    /** SpaceInfo sérialisé (réponse de /sync). */
    val info: String,
    /** `rev` du serveur : la prochaine sync demande ce qui a changé depuis. */
    val cursor: Long,
)

@Dao
abstract class CycleDao {
    @Query("SELECT * FROM cycle_days WHERE space = :space AND deleted_at IS NULL ORDER BY date")
    abstract fun observeCycleDays(space: String): Flow<List<CycleDayEntity>>

    @Query("SELECT * FROM cycle_days WHERE space = :space AND date = :date LIMIT 1")
    abstract suspend fun getCycleDay(space: String, date: String): CycleDayEntity?

    @Upsert
    abstract suspend fun upsertCycleDay(day: CycleDayEntity)

    @Query("SELECT * FROM partner_notes WHERE space = :space AND deleted_at IS NULL ORDER BY date, created_at")
    abstract fun observePartnerNotes(space: String): Flow<List<PartnerNoteEntity>>

    @Upsert
    abstract suspend fun upsertCycleDays(days: List<CycleDayEntity>)

    @Upsert
    abstract suspend fun upsertPartnerNotes(notes: List<PartnerNoteEntity>)

    @Query("DELETE FROM cycle_days WHERE space = :space AND date IN (:dates)")
    abstract suspend fun deleteCycleDays(space: String, dates: List<String>)

    @Query("DELETE FROM partner_notes WHERE space = :space AND id IN (:ids)")
    abstract suspend fun deletePartnerNotes(space: String, ids: List<String>)

    @Query("DELETE FROM cycle_days WHERE space = :space")
    abstract suspend fun clearCycleDays(space: String)

    @Query("DELETE FROM partner_notes WHERE space = :space")
    abstract suspend fun clearPartnerNotes(space: String)

    /** Lecture puis écriture d'un jour, sans qu'une autre écriture s'intercale. */
    @Transaction
    open suspend fun updateCycleDay(space: String, date: String, update: (CycleDayEntity?) -> CycleDayEntity) {
        upsertCycleDay(update(getCycleDay(space, date)))
    }
}

/** File d'attente et état de l'espace Duo. */
@Dao
abstract class DuoDao {
    @Query("SELECT * FROM pending_changes WHERE space = :space ORDER BY id")
    abstract fun observePending(space: String): Flow<List<PendingChangeEntity>>

    @Query("SELECT * FROM pending_changes WHERE space = :space ORDER BY id LIMIT :limit")
    abstract suspend fun pendingBatch(space: String, limit: Int): List<PendingChangeEntity>

    @Query("SELECT COUNT(*) FROM pending_changes WHERE space = :space")
    abstract suspend fun pendingCount(space: String): Int

    @Insert
    abstract suspend fun insertPending(change: PendingChangeEntity)

    @Query("DELETE FROM pending_changes WHERE id IN (:ids)")
    abstract suspend fun deletePending(ids: List<Long>)

    @Query("SELECT * FROM duo_space WHERE space = :space")
    abstract fun observeSpace(space: String): Flow<DuoSpaceEntity?>

    @Query("SELECT * FROM duo_space WHERE space = :space")
    abstract suspend fun getSpace(space: String): DuoSpaceEntity?

    @Query("SELECT cursor FROM duo_space WHERE space = :space")
    abstract suspend fun cursor(space: String): Long?

    @Upsert
    abstract suspend fun upsertSpace(space: DuoSpaceEntity)

    @Query("DELETE FROM cycle_days WHERE space != :keep")
    abstract suspend fun deleteCycleDaysExcept(keep: String)

    @Query("DELETE FROM partner_notes WHERE space != :keep")
    abstract suspend fun deletePartnerNotesExcept(keep: String)

    @Query("DELETE FROM pending_changes")
    abstract suspend fun deleteAllPending()

    @Query("DELETE FROM duo_space")
    abstract suspend fun deleteAllSpaces()
}

@Database(
    entities = [CycleDayEntity::class, PartnerNoteEntity::class, PendingChangeEntity::class, DuoSpaceEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class WennDatabase : RoomDatabase() {
    abstract fun cycleDao(): CycleDao
    abstract fun duoDao(): DuoDao

    companion object {
        fun create(context: Context): WennDatabase =
            Room.databaseBuilder(context, WennDatabase::class.java, "wenn.db").build()
    }
}
