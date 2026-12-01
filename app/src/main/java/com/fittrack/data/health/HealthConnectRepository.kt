package com.fittrack.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.data.db.SleepLogEntity
import com.fittrack.data.db.newId
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.domain.activity.SedentaryMath
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.MetricType
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass

data class SyncResult(
    val days: Int, val activities: Int, val weights: Int, val nights: Int = 0, val heartRates: Int = 0, val error: String? = null,
)

/**
 * Read-only Health Connect adapter (spec §13). Imports steps/distance/active calories per day, hourly steps for today
 * (sedentary time), exercise sessions, sleep sessions and resting heart rate (all deduplicated by Health Connect
 * record id), and weight. Core features never depend on it.
 */
class HealthConnectRepository(private val context: Context, private val db: AppDatabase, private val settings: SettingsRepository) {

    /** Data types shown in the UI, in order. */
    val dataTypes: List<Pair<String, KClass<out androidx.health.connect.client.records.Record>>> = listOf(
        "Steps" to StepsRecord::class,
        "Distance" to DistanceRecord::class,
        "Exercise sessions" to ExerciseSessionRecord::class,
        "Weight" to WeightRecord::class,
        "Sleep" to SleepSessionRecord::class,
        "Resting heart rate" to RestingHeartRateRecord::class,
        "Active calories" to ActiveCaloriesBurnedRecord::class,
    )

    private val readPermissions: Set<String> = dataTypes.map { HealthPermission.getReadPermission(it.second) }.toSet()

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)
    fun isAvailable(): Boolean = sdkStatus() == HealthConnectClient.SDK_AVAILABLE
    fun needsUpdate(): Boolean = sdkStatus() == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED

    private fun client(): HealthConnectClient = HealthConnectClient.getOrCreate(context)

    /** Background reads let the hourly sync work while the app is closed (newer Health Connect versions only). */
    fun backgroundSupported(): Boolean = isAvailable() && runCatching {
        client().features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }.getOrDefault(false)

    /** Everything the app asks for: all read types, plus background reading where Health Connect supports it. */
    val permissions: Set<String>
        get() = if (backgroundSupported()) readPermissions + HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND else readPermissions

    fun permissionFor(type: KClass<out androidx.health.connect.client.records.Record>) = HealthPermission.getReadPermission(type)
    val backgroundPermission: String get() = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    suspend fun granted(): Set<String> =
        if (!isAvailable()) emptySet() else runCatching { client().permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    suspend fun sync(days: Int = 14): SyncResult {
        if (!isAvailable()) return SyncResult(0, 0, 0, error = "Health Connect is not available on this device")
        val granted = granted()
        if (granted.isEmpty()) return SyncResult(0, 0, 0, error = "No Health Connect permissions granted")
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val startDate = today.minusDays(days.toLong() - 1)
        val ownPackage = context.packageName
        fun has(t: KClass<out androidx.health.connect.client.records.Record>) = HealthPermission.getReadPermission(t) in granted
        return try {
            // ---- daily steps, distance, active calories (+ hourly steps for today and yesterday)
            var dayCount = 0
            if (has(StepsRecord::class)) {
                val metrics = buildSet {
                    if (has(StepsRecord::class)) add(StepsRecord.COUNT_TOTAL)
                    if (has(DistanceRecord::class)) add(DistanceRecord.DISTANCE_TOTAL)
                    if (has(ActiveCaloriesBurnedRecord::class)) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                }
                val groups = client().aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = metrics,
                        timeRangeFilter = TimeRangeFilter.between(startDate.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                        timeRangeSlicer = Period.ofDays(1),
                    ),
                )
                val hourly = if (has(StepsRecord::class)) mapOf(today to hourlySteps(today, zone), today.minusDays(1) to hourlySteps(today.minusDays(1), zone)) else emptyMap()
                val rows = groups.mapNotNull { g ->
                    val date = g.startTime.toLocalDate()
                    // A Health Connect row replaces manual steps for the day, so only write one when steps were read.
                    val steps = g.result[StepsRecord.COUNT_TOTAL] ?: return@mapNotNull null
                    val kcal = g.result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                    DailyStepsEntity(
                        date = date, source = DataSource.HEALTH_CONNECT, steps = steps.toInt(),
                        distanceM = g.result[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
                        activeKcal = kcal, hourly = hourly[date]?.let(SedentaryMath::encode),
                    )
                }
                db.stepsDao().upsertAll(rows)
                dayCount = rows.size
            }

            // ---- exercise sessions
            var activityCount = 0
            if (has(ExerciseSessionRecord::class)) {
                val start = startDate.atStartOfDay(zone).toInstant()
                var token: String? = null
                do {
                    val resp = client().readRecords(
                        ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.between(start, Instant.now()), pageToken = token),
                    )
                    for (r in resp.records) {
                        if (r.metadata.dataOrigin.packageName == ownPackage) continue
                        val existing = db.activityDao().getBySourceRecord(r.metadata.id)
                        db.activityDao().upsert(
                            ActivityLogEntity(
                                id = existing?.id ?: newId(),
                                type = mapType(r.exerciseType), title = r.title,
                                date = r.startTime.atZone(zone).toLocalDate(), startAt = r.startTime,
                                durationSec = Duration.between(r.startTime, r.endTime).seconds.toInt(),
                                source = DataSource.HEALTH_CONNECT, sourceRecordId = r.metadata.id,
                                sourceApp = r.metadata.dataOrigin.packageName, notes = existing?.notes ?: "",
                            ),
                        )
                        activityCount++
                    }
                    token = resp.pageToken
                } while (!token.isNullOrEmpty())
            }

            // ---- sleep (last 30 nights)
            var nights = 0
            if (has(SleepSessionRecord::class)) {
                val resp = client().readRecords(
                    ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(today.minusDays(30).atStartOfDay(zone).toInstant(), Instant.now())),
                )
                for (r in resp.records) {
                    if (r.metadata.dataOrigin.packageName == ownPackage) continue
                    val existing = db.sleepDao().getBySourceRecord(r.metadata.id)
                    val minutes = asleepMinutes(r)
                    if (minutes < 20) continue
                    db.sleepDao().upsert(
                        SleepLogEntity(
                            id = existing?.id ?: newId(), date = r.endTime.atZone(zone).toLocalDate(),
                            bedtime = r.startTime, wakeTime = r.endTime, durationMin = minutes, quality = existing?.quality,
                            source = DataSource.HEALTH_CONNECT, sourceRecordId = r.metadata.id, sourceApp = r.metadata.dataOrigin.packageName,
                            notes = existing?.notes ?: "",
                        ),
                    )
                    nights++
                }
            }

            // ---- weight and resting heart rate (last 90 days)
            val since = today.minusDays(90).atStartOfDay(zone).toInstant()
            var weightCount = 0
            if (has(WeightRecord::class)) {
                for (r in client().readRecords(ReadRecordsRequest(WeightRecord::class, TimeRangeFilter.between(since, Instant.now()))).records) {
                    if (r.metadata.dataOrigin.packageName == ownPackage) continue
                    if (db.metricDao().getBySourceRecord(r.metadata.id) != null) continue
                    db.metricDao().upsert(
                        MetricEntryEntity(
                            type = MetricType.WEIGHT, value = r.weight.inKilograms, measuredAt = r.time,
                            date = r.time.atZone(zone).toLocalDate(), source = DataSource.HEALTH_CONNECT, sourceRecordId = r.metadata.id,
                        ),
                    )
                    weightCount++
                }
            }
            var hrCount = 0
            if (has(RestingHeartRateRecord::class)) {
                for (r in client().readRecords(ReadRecordsRequest(RestingHeartRateRecord::class, TimeRangeFilter.between(since, Instant.now()))).records) {
                    if (r.metadata.dataOrigin.packageName == ownPackage) continue
                    if (db.metricDao().getBySourceRecord(r.metadata.id) != null) continue
                    db.metricDao().upsert(
                        MetricEntryEntity(
                            type = MetricType.RESTING_HR, value = r.beatsPerMinute.toDouble(), measuredAt = r.time,
                            date = r.time.atZone(zone).toLocalDate(), source = DataSource.HEALTH_CONNECT, sourceRecordId = r.metadata.id,
                        ),
                    )
                    hrCount++
                }
            }
            settings.update { it.copy(lastHealthSyncEpochMs = System.currentTimeMillis()) }
            SyncResult(dayCount, activityCount, weightCount, nights, hrCount)
        } catch (e: SecurityException) {
            SyncResult(0, 0, 0, error = "Permission was revoked or background reading isn't allowed. Reconnect Health Connect.")
        } catch (e: Exception) {
            SyncResult(0, 0, 0, error = e.message ?: e.javaClass.simpleName)
        }
    }

    /** Steps per clock hour for [date] (24 values). */
    private suspend fun hourlySteps(date: LocalDate, zone: ZoneId): List<Int> {
        val out = MutableList(24) { 0 }
        val end = minOf(date.plusDays(1).atStartOfDay(zone).toInstant(), Instant.now())
        val start = date.atStartOfDay(zone).toInstant()
        if (!end.isAfter(start)) return out
        val groups = client().aggregateGroupByDuration(
            AggregateGroupByDurationRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, end), Duration.ofHours(1)),
        )
        groups.forEach { g ->
            val h = g.startTime.atZone(zone).hour
            out[h] += (g.result[StepsRecord.COUNT_TOTAL] ?: 0L).toInt()
        }
        return out
    }

    /** Time asleep from stages when present (awake and out-of-bed excluded), otherwise the whole session. */
    private fun asleepMinutes(r: SleepSessionRecord): Int {
        val asleep = setOf(
            SleepSessionRecord.STAGE_TYPE_SLEEPING, SleepSessionRecord.STAGE_TYPE_LIGHT,
            SleepSessionRecord.STAGE_TYPE_DEEP, SleepSessionRecord.STAGE_TYPE_REM,
        )
        val staged = r.stages.filter { it.stage in asleep }.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
        return (if (staged > 0) staged else Duration.between(r.startTime, r.endTime).toMinutes()).toInt()
    }

    private fun mapType(t: Int): ActivityType = when (t) {
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> ActivityType.WALK
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> ActivityType.RUN
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> ActivityType.CYCLE
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> ActivityType.SWIM
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> ActivityType.HIKE
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> ActivityType.YOGA
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> ActivityType.STRENGTH
        else -> ActivityType.OTHER
    }
}
