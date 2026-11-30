package com.fittrack.domain.records

import com.fittrack.data.db.SetHistoryRow
import com.fittrack.domain.model.SetType
import java.time.Instant

enum class RecordType(val label: String) {
    HEAVIEST("Heaviest"),
    EST_1RM("Est. 1-rep max"),
    MOST_REPS("Most reps"),
    LONGEST_TIME("Longest hold"),
    BEST_VOLUME("Best set volume"),
}

data class PersonalRecord(
    val exerciseId: String,
    val type: RecordType,
    val value: Double,
    val reps: Int?,
    val achievedAt: Instant,
    val sessionId: String,
)

/** Records are derived from logged sets on demand, so editing history never leaves stale records. */
object RecordsCalculator {

    /** Epley estimate; only meaningful for 1–12 reps. Always shown labelled as an estimate. */
    fun e1rm(weightKg: Double, reps: Int): Double? = if (reps in 1..12 && weightKg > 0) weightKg * (1 + reps / 30.0) else null

    private fun candidates(row: SetHistoryRow): List<Pair<RecordType, Double>> = buildList {
        val w = row.weightKg
        val r = row.reps
        if (w != null && w > 0) {
            add(RecordType.HEAVIEST to w)
            if (r != null) {
                e1rm(w, r)?.let { add(RecordType.EST_1RM to it) }
                add(RecordType.BEST_VOLUME to w * r)
            }
        } else if (r != null && r > 0) {
            add(RecordType.MOST_REPS to r.toDouble())
        }
        row.durationSec?.takeIf { it > 0 }?.let { add(RecordType.LONGEST_TIME to it.toDouble()) }
    }

    fun bests(rows: List<SetHistoryRow>): Map<String, List<PersonalRecord>> =
        rows.filter { it.type == SetType.WORKING }
            .groupBy { it.exerciseId }
            .mapValues { (_, exRows) ->
                val best = mutableMapOf<RecordType, PersonalRecord>()
                // Oldest first so the first time a value was reached is the one recorded.
                exRows.sortedBy { it.startedAt }.forEach { row ->
                    candidates(row).forEach { (type, v) ->
                        val cur = best[type]
                        if (cur == null || v > cur.value + 1e-9) {
                            best[type] = PersonalRecord(row.exerciseId, type, v, row.reps, row.startedAt, row.sessionId)
                        }
                    }
                }
                best.values.sortedBy { it.type.ordinal }
            }

    /** Records set in [sessionId] that beat everything before it (first-ever sessions don't count). */
    fun prsInSession(sessionId: String, rows: List<SetHistoryRow>): List<PersonalRecord> {
        val working = rows.filter { it.type == SetType.WORKING }
        val sessionRows = working.filter { it.sessionId == sessionId }
        if (sessionRows.isEmpty()) return emptyList()
        val sessionStart = sessionRows.first().startedAt
        val result = mutableListOf<PersonalRecord>()
        sessionRows.groupBy { it.exerciseId }.forEach { (exId, exRows) ->
            val before = working.filter { it.exerciseId == exId && it.startedAt.isBefore(sessionStart) }
            if (before.isEmpty()) return@forEach
            val priorBest = before.flatMap { candidates(it) }.groupBy({ it.first }, { it.second }).mapValues { it.value.max() }
            val sessionBest = mutableMapOf<RecordType, Pair<Double, SetHistoryRow>>()
            exRows.forEach { row ->
                candidates(row).forEach { (type, v) ->
                    if (v > (sessionBest[type]?.first ?: Double.MIN_VALUE)) sessionBest[type] = v to row
                }
            }
            sessionBest.forEach { (type, pair) ->
                val prior = priorBest[type] ?: return@forEach
                if (pair.first > prior + 1e-9 && type != RecordType.BEST_VOLUME) {
                    result += PersonalRecord(exId, type, pair.first, pair.second.reps, pair.second.startedAt, sessionId)
                }
            }
        }
        return result
    }
}
