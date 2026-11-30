package com.fittrack.domain.coach

/**
 * Deterministic red-flag screen on what the person types (spec §12.5). It runs before any model call,
 * so the stop-and-get-help message shows immediately and doesn't depend on the model's reply.
 */
object CoachSafety {
    private val redFlags = listOf(
        Regex("""chest (pain|pressure|tightness|hurts|is hurting)|pain in (my )?chest|tight(ness)? in (my )?chest"""),
        Regex("""\bfaint(ed|ing)?\b|passed out|pass out|blacked out|black out|lost consciousness"""),
        Regex("""can'?t (catch my )?breathe?|cannot breathe|struggling to breathe|(severe|extreme) (shortness of breath|breathlessness)"""),
        Regex("""numb(ness)? (on|in|down) (one|my (left|right)) side|face (is )?droop|slurred speech|sudden (weakness|numbness|confusion)|worst headache"""),
        Regex("""heart (is )?(racing|pounding).{0,30}(won'?t|not|doesn'?t) (stop|slow)|irregular heartbeat"""),
        Regex("""cough(ing|ed)? (up )?blood"""),
    )

    fun isRedFlag(text: String): Boolean {
        val t = text.lowercase()
        return redFlags.any { it.containsMatchIn(t) }
    }

    const val EMERGENCY_TEXT =
        "Stop exercising now. Chest pain, fainting, severe shortness of breath, or sudden numbness, weakness or confusion " +
            "need urgent care: call your local emergency number (112 in India and Europe) or get to a hospital. Don't wait for the coach."

    const val FOOTER = "Suggestions are checked by the app and need your OK. General guidance, not medical advice."
}
