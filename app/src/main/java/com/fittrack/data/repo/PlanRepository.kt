package com.fittrack.data.repo

import androidx.room.withTransaction
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.PlannedExerciseEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.TemplateEntity
import com.fittrack.data.db.TemplateExerciseEntity
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.Intensity
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.planner.DurationEstimator
import com.fittrack.domain.planner.GeneratedWorkout
import com.fittrack.domain.planner.PlanGenerator
import com.fittrack.domain.planner.PlanItem
import com.fittrack.domain.planner.WorkoutAdapter
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class PlanRepository(
    private val db: AppDatabase,
    private val catalog: CatalogRepository,
    private val profiles: ProfileRepository,
    private val workouts: WorkoutRepository,
    private val settings: SettingsRepository,
) {
    private val dao = db.planDao()

    fun weekStart(date: LocalDate, profile: ProfileEntity?): LocalDate =
        PlanGenerator.weekStartFor(date, profile?.weekStartDay ?: 1)

    fun observeRange(start: LocalDate, end: LocalDate): Flow<List<PlannedWorkoutEntity>> = dao.observeRange(start, end)
    fun observeExercisesInRange(start: LocalDate, end: LocalDate) = dao.observeExercisesInRange(start, end)
    fun observe(id: String) = dao.observe(id)
    fun observeExercises(id: String) = dao.observeExercises(id)
    suspend fun get(id: String) = dao.get(id)
    suspend fun getExercises(id: String) = dao.getExercises(id)
    suspend fun getRange(start: LocalDate, end: LocalDate) = dao.getRange(start, end)

    private suspend fun generator() = PlanGenerator(catalog.all())

    private suspend fun recentUse(): Map<String, Int> = workouts.recentUse(LocalDate.now().minusWeeks(6))

    /** Preview a week without saving it. */
    suspend fun previewWeek(weekStart: LocalDate, profile: ProfileEntity, fromDate: LocalDate? = null): List<GeneratedWorkout> =
        generator().generateWeek(profile, weekStart, recentUse(), fromDate)

    /** Replace still-open planned workouts in [weekStart] (from [fromDate]) with [generated]. */
    suspend fun applyWeek(weekStart: LocalDate, generated: List<GeneratedWorkout>, fromDate: LocalDate? = null) = db.withTransaction {
        val start = maxOf(weekStart, fromDate ?: weekStart)
        val end = weekStart.plusDays(6)
        dao.deleteOpenInRange(start, end)
        // Days that already hold a completed, skipped or started workout keep it; don't stack a new one on top.
        val taken = dao.getRange(start, end).filter { it.source == DataSource.RULES }.map { it.date }.toSet()
        generated.filter { !it.date.isBefore(start) && it.date !in taken }.forEach { insertGenerated(it, weekStart, DataSource.RULES) }
    }

    private suspend fun insertGenerated(g: GeneratedWorkout, weekStart: LocalDate, source: DataSource): String {
        val pw = PlannedWorkoutEntity(
            date = g.date, originalDate = g.date, weekStart = weekStart, title = g.title, kind = g.kind,
            intensity = g.intensity, estimatedMinutes = g.estimatedMinutes, targetMinutes = g.targetMinutes,
            activityType = g.activityType, source = source,
        )
        dao.insertWorkout(pw)
        dao.insertExercises(g.items.mapIndexed { i, it -> it.toEntity(pw.id, i) })
        return pw.id
    }

    /**
     * Make sure the current week has a plan. Generates once per week (from today) so deleting
     * workouts on purpose does not make them come back.
     */
    suspend fun ensureCurrentWeek(today: LocalDate = LocalDate.now()) {
        val profile = profiles.get() ?: return
        if (!profile.onboardingComplete) return
        val ws = weekStart(today, profile)
        val s = settings.get()
        if (s.lastAutoPlannedWeek == ws.toString()) return
        if (dao.getRange(ws, ws.plusDays(6)).isEmpty()) {
            applyWeek(ws, previewWeek(ws, profile, today), today)
        }
        settings.update { it.copy(lastAutoPlannedWeek = ws.toString()) }
    }

    /** Regenerate the rest of the week (today onward) from the current profile. */
    suspend fun regenerateFrom(today: LocalDate = LocalDate.now()) {
        val profile = profiles.require()
        val ws = weekStart(today, profile)
        applyWeek(ws, previewWeek(ws, profile, today), today)
        settings.update { it.copy(lastAutoPlannedWeek = ws.toString()) }
    }

    /** Ad-hoc workout for [date] (quick / short-on-time session). Returns planned id. */
    suspend fun createQuick(date: LocalDate, kind: WorkoutKind, minutes: Int): String {
        val profile = profiles.require()
        val g = generator().generateSingle(profile, date, kind, minutes, recentUse(), variant = date.dayOfYear)
        return db.withTransaction {
            insertGenerated(g.copy(title = if (kind == WorkoutKind.CARDIO || kind == WorkoutKind.MOBILITY) g.title else "Quick ${g.title}"),
                weekStart(date, profile), DataSource.APP)
        }
    }

    suspend fun createFromTemplate(date: LocalDate, t: TemplateEntity, items: List<TemplateExerciseEntity>): String {
        val profile = profiles.require()
        val plan = items.map { PlanItem(it.exerciseId, it.sets, it.repMin, it.repMax, it.durationSec, it.restSec, it.priority) }
        val est = DurationEstimator.estimateMinutes(plan, catalog.map(), 5)
        val g = GeneratedWorkout(date, t.name, t.kind, t.intensity, est, est, items = plan)
        return db.withTransaction { insertGenerated(g, weekStart(date, profile), DataSource.MANUAL) }
    }

    /** A workout the person accepted from the coach. The caller has already validated it. Returns planned id. */
    suspend fun createFromCoach(date: LocalDate, title: String, kind: WorkoutKind, items: List<PlanItem>, targetMinutes: Int, estimatedMinutes: Int): String {
        val profile = profiles.require()
        val intensity = if (kind == WorkoutKind.MOBILITY) Intensity.EASY else Intensity.MODERATE
        val g = GeneratedWorkout(date, title, kind, intensity, targetMinutes, estimatedMinutes, items = items)
        return db.withTransaction { insertGenerated(g, weekStart(date, profile), DataSource.AI) }
    }

    // ------------------------------------------------------------- edits

    /** Move a workout. Returns a gentle warning if it lands next to another hard session. */
    suspend fun move(id: String, newDate: LocalDate): String? {
        val w = dao.get(id) ?: return null
        val profile = profiles.get()
        dao.updateWorkout(w.copy(date = newDate, weekStart = weekStart(newDate, profile), updatedAt = Instant.now()))
        if (w.intensity != Intensity.HARD) return null
        val neighbours = dao.getRange(newDate.minusDays(1), newDate.plusDays(1))
            .filter { it.id != id && it.intensity == Intensity.HARD && it.status != PlannedStatus.SKIPPED }
        return if (neighbours.isNotEmpty()) {
            "Heads up: this is next to another hard session (${neighbours.first().title}). That's okay; keep it lighter if you feel worn out."
        } else null
    }

    suspend fun setStatus(id: String, status: PlannedStatus) {
        dao.get(id)?.let { dao.updateWorkout(it.copy(status = status, updatedAt = Instant.now())) }
    }

    suspend fun delete(id: String) = dao.delete(id)

    suspend fun markCardioDone(id: String, activityLogId: String) {
        dao.get(id)?.let { dao.updateWorkout(it.copy(status = PlannedStatus.COMPLETED, activityLogId = activityLogId, updatedAt = Instant.now())) }
    }

    /** Shorten to [minutes]; everything removed is kept and can be restored. */
    suspend fun shorten(id: String, minutes: Int) = db.withTransaction {
        val w = dao.get(id) ?: return@withTransaction
        val ex = WorkoutAdapter.restore(dao.getExercises(id).map { it.toItem() })
        val map = catalog.map()
        if (w.kind == WorkoutKind.CARDIO) {
            dao.updateWorkout(w.copy(targetMinutes = minutes, estimatedMinutes = minutes, shortenedTo = minutes, updatedAt = Instant.now()))
            return@withTransaction
        }
        val fit = WorkoutAdapter.fitToMinutes(ex, map, minutes)
        val current = dao.getExercises(id)
        dao.updateExercises(current.mapIndexed { i, e -> fit.items[i].toEntity(id, e.orderIndex, e.id) })
        dao.updateWorkout(w.copy(estimatedMinutes = fit.estimatedMinutes, shortenedTo = minutes, updatedAt = Instant.now()))
    }

    suspend fun restoreFull(id: String) = db.withTransaction {
        val w = dao.get(id) ?: return@withTransaction
        val current = dao.getExercises(id)
        val restored = WorkoutAdapter.restore(current.map { it.toItem() })
        dao.updateExercises(current.mapIndexed { i, e -> restored[i].toEntity(id, e.orderIndex, e.id) })
        val minutes = if (w.kind == WorkoutKind.CARDIO) w.targetMinutes
        else DurationEstimator.estimateMinutes(restored, catalog.map(), 5)
        dao.updateWorkout(w.copy(estimatedMinutes = minutes, shortenedTo = null, updatedAt = Instant.now()))
    }

    suspend fun swapExercise(plannedExerciseId: String, plannedId: String, newEx: ExerciseEntity) = db.withTransaction {
        val list = dao.getExercises(plannedId)
        val pe = list.firstOrNull { it.id == plannedExerciseId } ?: return@withTransaction
        val isTime = newEx.repMax == 0
        dao.updateExercises(
            listOf(
                pe.copy(
                    exerciseId = newEx.id,
                    repMin = if (isTime) 0 else if (pe.repMax == 0) newEx.repMin else pe.repMin,
                    repMax = if (isTime) 0 else if (pe.repMax == 0) newEx.repMax else pe.repMax,
                    durationSec = if (isTime) newEx.durationSec ?: 30 else null,
                ),
            ),
        )
    }

    /** First free date after today (no planned workout) within the next week, else tomorrow. */
    suspend fun nextFreeDay(after: LocalDate): LocalDate {
        val busy = dao.getRange(after.plusDays(1), after.plusDays(7)).map { it.date }.toSet()
        return (1L..7L).map { after.plusDays(it) }.firstOrNull { it !in busy } ?: after.plusDays(1)
    }

    fun daysBetween(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b)
}

fun PlannedExerciseEntity.toItem() = PlanItem(
    exerciseId, sets, repMin, repMax, durationSec, restSec, priority, dropped, originalSets, originalRestSec,
)

fun PlanItem.toEntity(plannedId: String, order: Int, id: String? = null) = PlannedExerciseEntity(
    id = id ?: com.fittrack.data.db.newId(),
    plannedWorkoutId = plannedId, exerciseId = exerciseId, orderIndex = order, sets = sets, repMin = repMin, repMax = repMax,
    durationSec = durationSec, restSec = restSec, priority = priority, dropped = dropped, originalSets = originalSets,
    originalRestSec = originalRestSec,
)
