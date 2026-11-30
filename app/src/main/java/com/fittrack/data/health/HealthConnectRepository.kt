package com.fittrack.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.MetricType
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId

data class SyncResult(val days: Int, val activities: Int, val weights: Int, val error: String? = null)

/**
 * Read-only Health Connect adapter (spec §13). Imports steps/distance per day, exercise sessions
 * (deduplicated by Health Connect record id) and weight. Core features never depend on it.
 */
class HealthConnectRepository(private val context: Context, private val db: AppDatabase, private val settings: SettingsRepository) {

    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
    )

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)
    fun isAvailable(): Boolean = sdkStatus() == HealthConnectClient.SDK_AVAILABLE
    fun needsUpdate(): Boolean = sdkStatus() == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED

    private fun client(): HealthConnectClient = HealthConnectClient.getOrCreate(context)

    suspend fun granted(): Set<String> =
        if (!isAvailable()) emptySet() else runCatching { client().permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    suspend fun sync(days: Int = 14): SyncResult {
        if (!isAvailable()) return SyncResult(0, 0, 0, "Health Connect is not available on this device")
        val granted = granted()
        if (granted.isEmpty()) return SyncResult(0, 0, 0, "No Health Connect permissions granted")
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val startDate = today.minusDays(days.toLong() - 1)
        val ownPackage = context.packageName
        return try {
            var dayCount = 0
            val stepsPerm = HealthPermission.getReadPermission(StepsRecord::class)
            val distPerm = HealthPermission.getReadPermission(DistanceRecord::class)
            if (stepsPerm in granted) {
                val metrics = buildSet {
                    add(StepsRecord.COUNT_TOTAL)
                    if (distPerm in granted) add(DistanceRecord.DISTANCE_TOTAL)
                }
                val groups = client().aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = metrics,
                        timeRangeFilter = TimeRangeFilter.between(startDate.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                        timeRangeSlicer = Period.ofDays(1),
                    ),
                )
                val rows = groups.mapNotNull { g ->
                    val steps = g.result[StepsRecord.COUNT_TOTAL] ?: return@mapNotNull null
                    DailyStepsEntity(
                        date = g.startTime.toLocalDate(), source = DataSource.HEALTH_CONNECT, steps = steps.toInt(),
                        distanceM = g.result[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
                    )
                }
                db.stepsDao().upsertAll(rows)
                dayCount = rows.size
            }

            var activityCount = 0
            if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) in granted) {
                val start = startDate.atStartOfDay(zone).toInstant()
                var token: String? = null
                do {
                    val resp = client().readRecords(
                        ReadRecordsRequest(
                            recordType = ExerciseSessionRecord::class,
                            timeRangeFilter = TimeRangeFilter.between(start, Instant.now()),
                            pageToken = token,
                        ),
                    )
                    for (r in resp.records) {
                        if (r.metadata.dataOrigin.packageName == ownPackage) continue
                        val existing = db.activityDao().getBySourceRecord(r.metadata.id)
                        val durationSec = java.time.Duration.between(r.startTime, r.endTime).seconds.toInt()
                        db.activityDao().upsert(
                            ActivityLogEntity(
                                id = existing?.id ?: com.fittrack.data.db.newId(),
                                type = mapType(r.exerciseType), title = r.title,
                                date = r.startTime.atZone(zone).toLocalDate(), startAt = r.startTime, durationSec = durationSec,
                                source = DataSource.HEALTH_CONNECT, sourceRecordId = r.metadata.id,
                                sourceApp = r.metadata.dataOrigin.packageName, notes = existing?.notes ?: "",
                            ),
                        )
                        activityCount++
                    }
                    token = resp.pageToken
                } while (!token.isNullOrEmpty())
            }

            var weightCount = 0
            if (HealthPermission.getReadPermission(WeightRecord::class) in granted) {
                val resp = client().readRecords(
                    ReadRecordsRequest(
                        recordType = WeightRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(today.minusDays(90).atStartOfDay(zone).toInstant(), Instant.now()),
                    ),
                )
                for (r in resp.records) {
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
            settings.update { it.copy(lastHealthSyncEpochMs = System.currentTimeMillis()) }
            SyncResult(dayCount, activityCount, weightCount)
        } catch (e: SecurityException) {
            SyncResult(0, 0, 0, "Permission was revoked. Reconnect Health Connect.")
        } catch (e: Exception) {
            SyncResult(0, 0, 0, e.message ?: e.javaClass.simpleName)
        }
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
