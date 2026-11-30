package com.fittrack.domain.planner

import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.model.BodyRegion
import com.fittrack.domain.model.WorkoutKind

object WarmupSuggestions {
    fun forKind(kind: WorkoutKind, p: ProfileEntity): List<String> {
        val general = listOf("2 min easy marching or brisk walk in place", "Arm circles ×10 each way", "Hip circles ×10 each way")
        val lower = listOf("Leg swings ×10 each leg", "Bodyweight squats ×10 (slow)", "Glute bridges ×10")
        val upper = listOf("Band pull-aparts or arm swings ×15", "Wall or incline push-ups ×8", "Cat-cow ×6 slow breaths")
        val list = when (kind) {
            WorkoutKind.UPPER, WorkoutKind.PUSH, WorkoutKind.PULL -> general + upper
            WorkoutKind.LOWER, WorkoutKind.LEGS -> general + lower
            WorkoutKind.MOBILITY, WorkoutKind.CARDIO -> listOf("Start easy for the first 3–5 minutes")
            else -> general + listOf(lower[1], upper[1])
        }
        val filtered = list.filterNot { line ->
            (BodyRegion.KNEE in p.avoidRegions && line.contains("squat", true)) ||
                (BodyRegion.WRIST in p.avoidRegions && line.contains("push-up", true))
        }
        val lifting = kind != WorkoutKind.MOBILITY && kind != WorkoutKind.CARDIO && kind != WorkoutKind.CIRCUIT
        return if (lifting) filtered + "First working set: use about half your working weight" else filtered
    }

    fun cooldown(kind: WorkoutKind): List<String> = when (kind) {
        WorkoutKind.CARDIO -> listOf("Walk slowly for 2–3 min", "Calf and hip flexor stretch, 30 s each")
        else -> listOf("Easy walk for 1–2 min", "Stretch the muscles you trained, 30 s each", "A few slow breaths")
    }
}

data class BreakIdea(val id: String, val title: String, val detail: String, val minutes: Int, val regions: Set<BodyRegion> = emptySet())

/** Desk-job movement break ideas (spec §6.7), filtered against restrictions. */
object MovementBreaks {
    val all = listOf(
        BreakIdea("walk", "Short walk", "Walk for 2–5 minutes: refill water, take the stairs, or walk during a call.", 3),
        BreakIdea("stand", "Stand and reach", "Stand up, reach overhead, lean gently side to side ×5.", 1),
        BreakIdea("shoulders", "Shoulder rolls", "Roll shoulders back ×10, squeeze shoulder blades together ×10.", 1),
        BreakIdea("neck", "Neck reset", "Chin tucks ×8, then slow ear-to-shoulder tilts each side.", 1, setOf(BodyRegion.NECK)),
        BreakIdea("chest", "Doorway chest stretch", "Forearms on a door frame, step through gently, 30 s.", 1, setOf(BodyRegion.SHOULDER)),
        BreakIdea("hips", "Hip flexor stretch", "Half-kneel or staggered stance, tuck pelvis, 30 s each side.", 2, setOf(BodyRegion.KNEE)),
        BreakIdea("calves", "Calf raises", "15 slow calf raises holding the desk.", 1, setOf(BodyRegion.ANKLE)),
        BreakIdea("squats", "Desk squats", "10 sit-to-stands from your chair.", 1, setOf(BodyRegion.KNEE)),
        BreakIdea("water", "Water break", "Get up and refill your water.", 2),
        BreakIdea("eyes", "Eye rest (20-20-20)", "Look at something ~20 ft (6 m) away for 20 seconds.", 1),
        BreakIdea("wrists", "Wrist and forearm stretch", "Gently stretch palms up and down, 20 s each.", 1, setOf(BodyRegion.WRIST)),
    )

    fun allowed(p: ProfileEntity?): List<BreakIdea> =
        all.filter { idea -> p == null || idea.regions.none { it in p.avoidRegions } }

    fun pick(p: ProfileEntity?, seed: Int): BreakIdea {
        val list = allowed(p)
        return list[Math.floorMod(seed, list.size)]
    }
}
