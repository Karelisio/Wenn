package io.karelisio.wenn.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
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

/** File des écritures pas encore envoyées au Worker (mode Duo, jalon 3). */
@Entity(tableName = "pending_changes", indices = [Index(value = ["space"])])
data class PendingChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val space: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "table_name") val tableName: String,
    /** Écriture sérialisée en JSON. */
    val payload: String,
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

    /** Lecture puis écriture d'un jour, sans qu'une autre écriture s'intercale. */
    @Transaction
    open suspend fun updateCycleDay(space: String, date: String, update: (CycleDayEntity?) -> CycleDayEntity) {
        upsertCycleDay(update(getCycleDay(space, date)))
    }
}

@Database(
    entities = [CycleDayEntity::class, PartnerNoteEntity::class, PendingChangeEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class WennDatabase : RoomDatabase() {
    abstract fun cycleDao(): CycleDao

    companion object {
        fun create(context: Context): WennDatabase =
            Room.databaseBuilder(context, WennDatabase::class.java, "wenn.db").build()
    }
}
