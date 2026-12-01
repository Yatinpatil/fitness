package com.fittrack.domain.activity

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/**
 * Turns readings of the phone's hardware step counter into steps per clock hour.
 *
 * The counter (Android's TYPE_STEP_COUNTER) only ever reports a running total since the phone last started, so
 * steps are the difference between two readings. A drop in the total, or in the time since boot, means the phone
 * restarted: the new total is then everything walked since that restart. Steps between two readings are spread
 * evenly over the time between them, so a walk that crosses midnight lands on both days.
 */
object PhoneStepMath {
    /**
     * One reading. [atMs] is wall-clock time of the last counted step, [elapsedMs] the time since boot at that moment
     * (monotonic, unaffected by clock changes).
     */
    data class Reading(val value: Long, val atMs: Long, val elapsedMs: Long) {
        val bootMs: Long get() = atMs - elapsedMs
    }

    /** More than this between two readings is treated as a glitch, not walking. */
    const val MAX_STEPS_PER_READING = 150_000L

    /** A gap longer than this (e.g. the counter was off) is spread over its last week only. */
    private const val MAX_SPREAD_MS = 7L * 24 * 3600 * 1000

    fun rebooted(prev: Reading, cur: Reading): Boolean = cur.elapsedMs < prev.elapsedMs || cur.value < prev.value

    /**
     * Steps between [prev] and [cur], as 24 hourly counts per day touched. With no previous reading, the counter's
     * total is counted only when the phone started today (otherwise it can't be placed on a day and becomes the baseline).
     */
    fun split(prev: Reading?, cur: Reading, zone: ZoneId): Map<LocalDate, List<Int>> {
        val steps: Long
        val fromMs: Long
        when {
            prev == null -> {
                val bootDay = Instant.ofEpochMilli(cur.bootMs).atZone(zone).toLocalDate()
                val day = Instant.ofEpochMilli(cur.atMs).atZone(zone).toLocalDate()
                if (bootDay != day) return emptyMap()
                steps = cur.value
                fromMs = cur.bootMs
            }
            rebooted(prev, cur) -> {
                steps = cur.value
                fromMs = maxOf(cur.bootMs, prev.atMs)
            }
            else -> {
                steps = cur.value - prev.value
                fromMs = prev.atMs
            }
        }
        if (steps <= 0 || steps > MAX_STEPS_PER_READING) return emptyMap()
        return spread(steps.toInt(), fromMs, cur.atMs, zone)
    }

    /**
     * Spreads [steps] over [fromMs, toMs] by clock hour in proportion to time, keeping the exact total
     * (largest-remainder rounding). If the clock went backwards, everything goes to [toMs]'s hour.
     */
    fun spread(steps: Int, fromMs: Long, toMs: Long, zone: ZoneId): Map<LocalDate, List<Int>> {
        data class Slice(val date: LocalDate, val hour: Int, val ms: Long)

        val start = maxOf(fromMs, toMs - MAX_SPREAD_MS)
        val slices = mutableListOf<Slice>()
        if (toMs <= start) {
            val z = Instant.ofEpochMilli(toMs).atZone(zone)
            slices += Slice(z.toLocalDate(), z.hour, 1)
        } else {
            var t = start
            while (t < toMs) {
                val z = Instant.ofEpochMilli(t).atZone(zone)
                val next = z.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
                val end = minOf(next, toMs)
                slices += Slice(z.toLocalDate(), z.hour, end - t)
                t = end
            }
        }
        val total = slices.sumOf { it.ms }.toDouble()
        val raw = slices.map { steps * it.ms / total }
        val counts = raw.map { floor(it).toInt() }.toMutableList()
        val left = steps - counts.sum()
        raw.indices.sortedByDescending { raw[it] - counts[it] }.take(left).forEach { counts[it]++ }

        val out = LinkedHashMap<LocalDate, IntArray>()
        slices.forEachIndexed { i, s -> out.getOrPut(s.date) { IntArray(24) }[s.hour] += counts[i] }
        return out.mapValues { it.value.toList() }
    }

    /** Adds hourly counts to a day's existing ones (24 values each). */
    fun merge(existing: List<Int>?, add: List<Int>): List<Int> = List(24) { (existing?.getOrNull(it) ?: 0) + (add.getOrNull(it) ?: 0) }
}
