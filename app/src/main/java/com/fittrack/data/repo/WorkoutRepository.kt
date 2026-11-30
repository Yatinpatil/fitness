package com.fittrack.data.repo

import androidx.room.withTransaction
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.PlannedExerciseEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.SessionExerciseEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.SetLogEntity
import com.fittrack.data.db.TemplateEntity
import com.fittrack.data.db.TemplateExerciseEntity
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.domain.model.Discomfort
import com.fittrack.domain.model.LogType
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.SessionStatus
import com.fittrack.domain.model.SetType
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.progression.ProgressionEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

data class SessionDetail(
    val session: WorkoutSessionEntity,
    val exercises: List<SessionExerciseEntity>,
    val sets: List<SetLogEntity>,
) {
    fun setsFor(seId: String) = sets.filter { it.sessionExerciseId == seId }.sortedBy { it.setIndex }

    /** Active time excluding pauses. */
    fun elapsed(now: Instant = Instant.now()): Duration {
        val end = session.endedAt ?: now
        var ms = Duration.between(session.startedAt, end).toMillis() - session.pausedTotalMs
        session.pausedAt?.let { if (session.endedAt == null) ms -= Duration.between(it, now).toMillis() }
        return Duration.ofMillis(ms.coerceAtLeast(0))
    }
}

class WorkoutRepository(private val db: AppDatabase) {
    private val dao = db.sessionDao()

    val activeSession: Flow<WorkoutSessionEntity?> = dao.observeActive()
    fun completed(limit: Int = 200): Flow<List<WorkoutSessionEntity>> = dao.observeCompleted(limit)
    fun completedInRange(start: LocalDate, end: LocalDate) = dao.observeCompletedInRange(start, end)
    suspend fun completedInRangeOnce(start: LocalDate, end: LocalDate) = dao.getCompletedInRange(start, end)
    val allHistory: Flow<List<SetHistoryRow>> = dao.observeAllHistory()
    suspend fun allHistoryOnce(): List<SetHistoryRow> = dao.getAllHistory()
    suspend fun historyFor(exerciseId: String): List<SetHistoryRow> = dao.getHistoryForExercise(exerciseId)
    suspend fun getActive(): WorkoutSessionEntity? = dao.getActive()
    suspend fun getSession(id: String) = dao.getSession(id)

    fun observeDetail(sessionId: String): Flow<SessionDetail?> = combine(
        dao.observeSession(sessionId), dao.observeExercises(sessionId), dao.observeSets(sessionId),
    ) { s, ex, sets -> s?.let { SessionDetail(it, ex, sets) } }

    // ------------------------------------------------------------- starting

    data class Prescription(
        val exerciseId: String, val sets: Int, val repMin: Int, val repMax: Int, val durationSec: Int?, val restSec: Int, val priority: Int,
    )

    suspend fun startFromPlanned(planned: PlannedWorkoutEntity, items: List<PlannedExerciseEntity>, catalog: Map<String, ExerciseEntity>): String {
        val prescriptions = items.filter { !it.dropped }.map {
            Prescription(it.exerciseId, it.sets, it.repMin, it.repMax, it.durationSec, it.restSec, it.priority)
        }
        return start(planned.title, planned.kind, prescriptions, catalog, plannedId = planned.id)
    }

    suspend fun startFromTemplate(t: TemplateEntity, items: List<TemplateExerciseEntity>, catalog: Map<String, ExerciseEntity>): String =
        start(t.name, t.kind, items.map { Prescription(it.exerciseId, it.sets, it.repMin, it.repMax, it.durationSec, it.restSec, it.priority) },
            catalog, templateId = t.id)

    suspend fun startEmpty(title: String = "Workout"): String = start(title, WorkoutKind.CUSTOM, emptyList(), emptyMap())

    private suspend fun start(
        title: String, kind: WorkoutKind, items: List<Prescription>, catalog: Map<String, ExerciseEntity>,
        plannedId: String? = null, templateId: String? = null,
    ): String {
        dao.getActive()?.let { return it.id }
        val now = Instant.now()
        val session = WorkoutSessionEntity(
            plannedWorkoutId = plannedId, templateId = templateId, title = title, kind = kind,
            date = LocalDate.now(), startedAt = now,
        )
        db.withTransaction {
            dao.insertSession(session)
            items.forEachIndexed { i, p ->
                val se = SessionExerciseEntity(
                    sessionId = session.id, exerciseId = p.exerciseId, orderIndex = i, targetSets = p.sets,
                    repMin = p.repMin, repMax = p.repMax, durationSec = p.durationSec, restSec = p.restSec, priority = p.priority,
                )
                dao.insertExercise(se)
                dao.insertSets(prefilledSets(se, catalog[p.exerciseId]))
            }
            if (plannedId != null) {
                db.planDao().get(plannedId)?.let { db.planDao().updateWorkout(it.copy(sessionId = session.id, updatedAt = now)) }
            }
        }
        return session.id
    }

    /** Prefill from the last completed session for this exercise (spec §6.4), else from the target. */
    private suspend fun prefilledSets(se: SessionExerciseEntity, ex: ExerciseEntity?): List<SetLogEntity> {
        val last = ProgressionEngine.history(dao.getHistoryForExercise(se.exerciseId)).firstOrNull()?.sets.orEmpty()
        val isTime = ex?.logType == LogType.TIME || ex?.logType == LogType.WEIGHT_TIME
        return (0 until se.targetSets.coerceAtLeast(1)).map { i ->
            val prev = last.getOrNull(i) ?: last.lastOrNull()
            SetLogEntity(
                sessionExerciseId = se.id, sessionId = se.sessionId, exerciseId = se.exerciseId, setIndex = i,
                type = SetType.WORKING,
                reps = if (isTime) null else prev?.reps ?: se.repMin.takeIf { it > 0 },
                weightKg = if (ex?.logType == LogType.WEIGHT_REPS || ex?.logType == LogType.WEIGHT_TIME) prev?.weightKg else null,
                durationSec = if (isTime) prev?.durationSec ?: se.durationSec ?: ex?.durationSec else null,
            )
        }
    }

    // ------------------------------------------------------------- editing during a session

    suspend fun addExercise(sessionId: String, ex: ExerciseEntity) {
        val order = dao.getExercises(sessionId).size
        val se = SessionExerciseEntity(
            sessionId = sessionId, exerciseId = ex.id, orderIndex = order, targetSets = ex.defaultSets,
            repMin = ex.repMin, repMax = ex.repMax, durationSec = ex.durationSec, restSec = ex.restSec,
        )
        db.withTransaction {
            dao.insertExercise(se)
            dao.insertSets(prefilledSets(se, ex))
        }
    }

    suspend fun removeExercise(seId: String) = dao.deleteExercise(seId)

    /** Swap keeps the set rows (values cleared for incompatible types) and records what it replaced. */
    suspend fun swapExercise(seId: String, newEx: ExerciseEntity) = db.withTransaction {
        val se = dao.getExercise(seId) ?: return@withTransaction
        dao.updateExercise(
            se.copy(
                exerciseId = newEx.id, substitutedFromId = se.substitutedFromId ?: se.exerciseId,
                repMin = newEx.repMin, repMax = newEx.repMax, durationSec = newEx.durationSec,
            ),
        )
        dao.reassignSets(seId, newEx.id)
        val fresh = prefilledSets(se.copy(exerciseId = newEx.id, repMin = newEx.repMin, repMax = newEx.repMax, durationSec = newEx.durationSec), newEx)
        dao.getSetsForExercise(seId).forEachIndexed { i, set ->
            if (!set.completed) {
                val f = fresh.getOrNull(i) ?: fresh.lastOrNull()
                dao.updateSet(set.copy(reps = f?.reps, weightKg = f?.weightKg, durationSec = f?.durationSec))
            }
        }
    }

    suspend fun setDiscomfort(seId: String, d: Discomfort) {
        dao.getExercise(seId)?.let { dao.updateExercise(it.copy(discomfort = d)) }
    }

    suspend fun setExerciseNotes(seId: String, notes: String) {
        dao.getExercise(seId)?.let { dao.updateExercise(it.copy(notes = notes)) }
    }

    suspend fun moveExercise(sessionId: String, seId: String, delta: Int) = db.withTransaction {
        val list = dao.getExercises(sessionId).toMutableList()
        val i = list.indexOfFirst { it.id == seId }
        val j = i + delta
        if (i < 0 || j !in list.indices) return@withTransaction
        val tmp = list[i]; list[i] = list[j]; list[j] = tmp
        list.forEachIndexed { idx, e -> if (e.orderIndex != idx) dao.updateExercise(e.copy(orderIndex = idx)) }
    }

    suspend fun addSet(seId: String) {
        val se = dao.getExercise(seId) ?: return
        val sets = dao.getSetsForExercise(seId)
        val last = sets.lastOrNull()
        dao.insertSet(
            SetLogEntity(
                sessionExerciseId = seId, sessionId = se.sessionId, exerciseId = se.exerciseId,
                setIndex = (sets.maxOfOrNull { it.setIndex } ?: -1) + 1,
                reps = last?.reps ?: se.repMin.takeIf { it > 0 }, weightKg = last?.weightKg,
                durationSec = last?.durationSec ?: se.durationSec,
            ),
        )
    }

    suspend fun getSetById(id: String): SetLogEntity? = dao.getSet(id)
    suspend fun setsForExercise(sessionExerciseId: String): List<SetLogEntity> = dao.getSetsForExercise(sessionExerciseId)
    suspend fun deleteSet(set: SetLogEntity) = dao.deleteSet(set)
    suspend fun updateSet(set: SetLogEntity) = dao.updateSet(set)

    /** Read-modify-write a single set so quick successive field edits never overwrite each other. */
    suspend fun editSet(setId: String, transform: (SetLogEntity) -> SetLogEntity) = db.withTransaction {
        dao.getSet(setId)?.let { dao.updateSet(transform(it)) }
    }

    /** Returns rest seconds to start, or null. */
    suspend fun toggleSetComplete(setId: String): Int? {
        val set = dao.getSet(setId) ?: return null
        val now = Instant.now()
        if (set.completed) {
            dao.updateSet(set.copy(completed = false, completedAt = null))
            return null
        }
        val se = dao.getExercise(set.sessionExerciseId)
        dao.updateSet(
            set.copy(
                completed = true, completedAt = now,
                reps = set.reps ?: se?.repMin?.takeIf { it > 0 },
                durationSec = set.durationSec ?: se?.durationSec,
            ),
        )
        if (se == null || set.type == SetType.WARMUP) return se?.restSec?.coerceAtMost(60)
        return se.restSec
    }

    suspend fun setRest(sessionId: String, endsAt: Instant?, totalSec: Int?) {
        dao.getSession(sessionId)?.let { dao.updateSession(it.copy(restEndsAt = endsAt, restTotalSec = totalSec, updatedAt = Instant.now())) }
    }

    suspend fun pause(sessionId: String) {
        val s = dao.getSession(sessionId) ?: return
        if (s.pausedAt == null) dao.updateSession(s.copy(pausedAt = Instant.now(), restEndsAt = null))
    }

    suspend fun resume(sessionId: String) {
        val s = dao.getSession(sessionId) ?: return
        val pausedAt = s.pausedAt ?: return
        dao.updateSession(s.copy(pausedAt = null, pausedTotalMs = s.pausedTotalMs + Duration.between(pausedAt, Instant.now()).toMillis()))
    }

    suspend fun setWarmupDone(sessionId: String, done: Boolean) {
        dao.getSession(sessionId)?.let { dao.updateSession(it.copy(warmupDone = done)) }
    }

    suspend fun rename(sessionId: String, title: String) {
        dao.getSession(sessionId)?.let { dao.updateSession(it.copy(title = title)) }
    }

    /** Finish: drop unfinished sets/exercises, stamp end time, and mark the planned workout complete. */
    suspend fun finish(sessionId: String, effort: Int?, notes: String) = db.withTransaction {
        val s = dao.getSession(sessionId) ?: return@withTransaction
        val now = Instant.now()
        val pausedExtra = s.pausedAt?.let { Duration.between(it, now).toMillis() } ?: 0
        dao.getSets(sessionId).filter { !it.completed }.forEach { dao.deleteSet(it) }
        val remaining = dao.getSets(sessionId).map { it.sessionExerciseId }.toSet()
        dao.getExercises(sessionId).filter { it.id !in remaining }.forEach { dao.deleteExercise(it.id) }
        dao.updateSession(
            s.copy(
                status = SessionStatus.COMPLETED, endedAt = now, pausedAt = null, pausedTotalMs = s.pausedTotalMs + pausedExtra,
                effort = effort, notes = notes, restEndsAt = null, updatedAt = now,
            ),
        )
        val planned = s.plannedWorkoutId?.let { db.planDao().get(it) } ?: db.planDao().getBySession(sessionId)
        planned?.let { db.planDao().updateWorkout(it.copy(status = PlannedStatus.COMPLETED, sessionId = sessionId, updatedAt = now)) }
    }

    /** Discard an in-progress session entirely; the planned workout goes back to planned. */
    suspend fun discard(sessionId: String) = db.withTransaction {
        db.planDao().getBySession(sessionId)?.let {
            db.planDao().updateWorkout(it.copy(sessionId = null, status = PlannedStatus.PLANNED, updatedAt = Instant.now()))
        }
        dao.deleteSession(sessionId)
    }

    /** Delete a completed session from history. */
    suspend fun deleteCompleted(sessionId: String) = discard(sessionId)

    suspend fun updateSessionMeta(sessionId: String, effort: Int?, notes: String) {
        dao.getSession(sessionId)?.let { dao.updateSession(it.copy(effort = effort, notes = notes, updatedAt = Instant.now())) }
    }

    suspend fun saveAsTemplate(sessionId: String, name: String, catalog: CatalogRepository) {
        val s = dao.getSession(sessionId) ?: return
        val exercises = dao.getExercises(sessionId)
        val sets = dao.getSets(sessionId)
        val t = TemplateEntity(name = name, kind = s.kind)
        catalog.saveTemplate(
            t,
            exercises.map { se ->
                val count = sets.count { it.sessionExerciseId == se.id }.coerceAtLeast(1)
                TemplateExerciseEntity(
                    templateId = t.id, exerciseId = se.exerciseId, orderIndex = se.orderIndex, sets = count,
                    repMin = se.repMin, repMax = se.repMax, durationSec = se.durationSec, restSec = se.restSec, priority = se.priority,
                )
            },
        )
    }

    /** How often each exercise appeared in sessions since [since] (used for plan continuity). */
    suspend fun recentUse(since: LocalDate): Map<String, Int> {
        val sinceInstant = since.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()
        return dao.getAllHistory().filter { !it.startedAt.isBefore(sinceInstant) }
            .groupBy { it.exerciseId }.mapValues { (_, rows) -> rows.map { it.sessionId }.distinct().size }
    }
}
