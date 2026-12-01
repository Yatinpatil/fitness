@file:UseSerializers(InstantSerializer::class, LocalDateSerializer::class)

package com.fittrack.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.GoalStatus
import com.fittrack.domain.model.GoalType
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant
import java.time.LocalDate

/** One night (or nap). [date] is the day you woke up, so "last night" is today's entry. */
@Serializable
@Entity(tableName = "sleep_log", indices = [Index("date"), Index(value = ["sourceRecordId"], unique = true)])
data class SleepLogEntity(
    @PrimaryKey val id: String = newId(),
    val date: LocalDate,
    val bedtime: Instant,
    val wakeTime: Instant,
    /** Time asleep. Health Connect stages exclude awake time; manual entries use bed to wake. */
    val durationMin: Int,
    /** 1–5, optional. */
    val quality: Int? = null,
    val source: DataSource = DataSource.MANUAL,
    val sourceRecordId: String? = null,
    val sourceApp: String? = null,
    val notes: String = "",
    val createdAt: Instant = Instant.now(),
)

/** A target with an optional date, e.g. "72 kg by 1 March" or "3 workouts a week". */
@Serializable
@Entity(tableName = "goal_target", indices = [Index("status")])
data class GoalEntity(
    @PrimaryKey val id: String = newId(),
    val type: GoalType,
    /** kg for weight and lifts, cm for waist, count for workouts, steps for steps. */
    val targetValue: Double,
    /** Where it started, for the progress bar. Null = take it from the data on the start date. */
    val startValue: Double? = null,
    /** For [GoalType.LIFT]. */
    val exerciseId: String? = null,
    val startDate: LocalDate = LocalDate.now(),
    val targetDate: LocalDate? = null,
    val status: GoalStatus = GoalStatus.ACTIVE,
    val achievedAt: Instant? = null,
    val notes: String = "",
    val createdAt: Instant = Instant.now(),
)

@Dao
interface SleepDao {
    @Query("SELECT * FROM sleep_log WHERE date BETWEEN :start AND :end ORDER BY date DESC, wakeTime DESC")
    fun observeRange(start: LocalDate, end: LocalDate): Flow<List<SleepLogEntity>>

    @Query("SELECT * FROM sleep_log WHERE date BETWEEN :start AND :end ORDER BY date DESC, wakeTime DESC")
    suspend fun getRange(start: LocalDate, end: LocalDate): List<SleepLogEntity>

    @Query("SELECT * FROM sleep_log WHERE sourceRecordId = :id")
    suspend fun getBySourceRecord(id: String): SleepLogEntity?

    @Upsert
    suspend fun upsert(s: SleepLogEntity)

    @Query("DELETE FROM sleep_log WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM sleep_log") suspend fun all(): List<SleepLogEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<SleepLogEntity>)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goal_target ORDER BY status, createdAt DESC")
    fun observeAll(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goal_target WHERE status = 'ACTIVE'")
    suspend fun active(): List<GoalEntity>

    @Upsert
    suspend fun upsert(g: GoalEntity)

    @Query("DELETE FROM goal_target WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM goal_target") suspend fun all(): List<GoalEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<GoalEntity>)
}
