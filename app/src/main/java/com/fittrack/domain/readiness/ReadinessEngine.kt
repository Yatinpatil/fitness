package com.fittrack.domain.readiness

import com.fittrack.data.db.CheckInEntity
import com.fittrack.domain.Units

enum class ReadinessLevel(val label: String) { GOOD("Good to go"), OK("Train, listen to your body"), LOW("Take it easier"), UNKNOWN("No check-in") }

data class Readiness(
    val level: ReadinessLevel,
    val factors: List<String>,
    val recommendation: String,
)

/**
 * Transparent wellness heuristic (spec §6.8 / §11.5). Not a medical score.
 * Each answered factor maps to −2…+1; the average decides the level, with two hard red flags.
 */
object ReadinessEngine {

    fun evaluate(c: CheckInEntity?): Readiness {
        if (c == null) return unknown()
        val scored = buildList {
            c.sleepHours?.let { h ->
                val s = when { h < 5 -> -2; h < 6 -> -1; h < 7 -> 0; else -> 1 }
                add(s to "Sleep ${Units.num(h)} h${if (s < 0) " (short)" else ""}")
            }
            c.sleepQuality?.let { add(scale(it) to "Sleep quality ${it}/5") }
            c.energy?.let { add(scale(it) to "Energy ${it}/5") }
            c.stress?.let { v ->
                val s = when (v) { 5 -> -2; 4 -> -1; 3 -> 0; else -> 1 }
                add(s to "Stress ${v}/5")
            }
            c.soreness?.let { v ->
                val s = when (v) { 5 -> -2; 4 -> -1; else -> 0 }
                add(s to "Soreness ${v}/5")
            }
        }
        if (scored.size < 2) return unknown("Answer at least two questions to get a suggestion.")

        val avg = scored.sumOf { it.first }.toDouble() / scored.size
        val redFlag = (c.soreness ?: 0) >= 5 || (c.energy ?: 5) <= 1
        val level = when {
            redFlag || avg < -0.5 -> ReadinessLevel.LOW
            avg >= 0.5 -> ReadinessLevel.GOOD
            else -> ReadinessLevel.OK
        }
        // Show the factors that pulled the result down first, then the rest.
        val factors = scored.sortedBy { it.first }.map { it.second }
        val rec = when (level) {
            ReadinessLevel.GOOD -> "Train as planned."
            ReadinessLevel.OK -> "Train as planned; stop a rep or two short of failure if you feel off."
            ReadinessLevel.LOW -> buildString {
                append("Consider a lighter day: shorten the session, swap it for a walk or mobility, or rest.")
                if ((c.soreness ?: 0) >= 4) append(" Avoid hard work for very sore areas.")
            }
            ReadinessLevel.UNKNOWN -> ""
        }
        return Readiness(level, factors, rec)
    }

    private fun scale(v: Int) = when (v) { 1 -> -2; 2 -> -1; 3 -> 0; else -> 1 }

    private fun unknown(msg: String = "Do a quick check-in for a suggestion. You can always ignore it.") =
        Readiness(ReadinessLevel.UNKNOWN, emptyList(), msg)
}
