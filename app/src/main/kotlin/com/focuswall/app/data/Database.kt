package com.focuswall.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import com.focuswall.engine.Blocking
import com.focuswall.engine.UsageKind
import kotlinx.coroutines.flow.Flow

/** The blocking is one JSON column: it is always read and written as a whole. */
@Entity(tableName = "schedules")
data class ScheduleRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val blocking: Blocking,
)

/** Usage of one app, website host or blocking rule within one local hour. */
@Entity(tableName = "usage", primaryKeys = ["hour", "kind", "item"])
data class UsageRow(
    val hour: Long,
    val kind: UsageKind,
    val item: String,
    val millis: Long = 0,
    val launches: Int = 0,
    val blocked: Int = 0,
)

class Converters {
    @TypeConverter fun toJson(value: Blocking): String = AppJson.encodeToString(Blocking.serializer(), value)
    @TypeConverter fun fromJson(value: String): Blocking = AppJson.decodeFromString(Blocking.serializer(), value)
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM schedules ORDER BY id")
    fun observe(): Flow<List<ScheduleRow>>

    @Query("SELECT * FROM schedules ORDER BY id")
    suspend fun all(): List<ScheduleRow>

    @Insert
    suspend fun insert(row: ScheduleRow): Long

    @Upsert
    suspend fun upsert(row: ScheduleRow)

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM schedules")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(rows: List<ScheduleRow>) {
        clear()
        rows.forEach { insert(it.copy(id = 0)) }
    }
}

@Dao
interface UsageDao {
    @Query("SELECT * FROM usage WHERE hour >= :from AND hour < :to")
    suspend fun between(from: Long, to: Long): List<UsageRow>

    @Query("SELECT * FROM usage WHERE hour >= :from AND hour < :to")
    fun observeBetween(from: Long, to: Long): Flow<List<UsageRow>>

    @Query("SELECT * FROM usage")
    suspend fun all(): List<UsageRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(rows: List<UsageRow>)

    @Query(
        "UPDATE usage SET millis = millis + :millis, launches = launches + :launches, blocked = blocked + :blocked " +
            "WHERE hour = :hour AND kind = :kind AND item = :item",
    )
    suspend fun increase(hour: Long, kind: UsageKind, item: String, millis: Long, launches: Int, blocked: Int)

    @Query(
        "UPDATE usage SET millis = MAX(millis, :millis), launches = MAX(launches, :launches), blocked = MAX(blocked, :blocked) " +
            "WHERE hour = :hour AND kind = :kind AND item = :item",
    )
    suspend fun raise(hour: Long, kind: UsageKind, item: String, millis: Long, launches: Int, blocked: Int)

    @Transaction
    suspend fun addAll(rows: List<UsageRow>) {
        insertMissing(rows.map { it.copy(millis = 0, launches = 0, blocked = 0) })
        rows.forEach { increase(it.hour, it.kind, it.item, it.millis, it.launches, it.blocked) }
    }

    /** Fills gaps from another source without counting anything twice. */
    @Transaction
    suspend fun mergeAll(rows: List<UsageRow>) {
        insertMissing(rows)
        rows.forEach { raise(it.hour, it.kind, it.item, it.millis, it.launches, it.blocked) }
    }

    @Query("DELETE FROM usage WHERE hour < :before")
    suspend fun prune(before: Long)

    @Query("DELETE FROM usage")
    suspend fun clear()
}

@Database(entities = [ScheduleRow::class, UsageRow::class], version = 1)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun schedules(): ScheduleDao
    abstract fun usage(): UsageDao
}
