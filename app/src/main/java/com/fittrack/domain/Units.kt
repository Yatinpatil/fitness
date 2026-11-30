package com.fittrack.domain

import com.fittrack.domain.model.UnitSystem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object Units {
    const val KG_PER_LB = 0.45359237
    const val CM_PER_IN = 2.54
    const val M_PER_MILE = 1609.344

    fun weightUnit(u: UnitSystem) = if (u == UnitSystem.METRIC) "kg" else "lb"
    fun lengthUnit(u: UnitSystem) = if (u == UnitSystem.METRIC) "cm" else "in"
    fun distanceUnit(u: UnitSystem) = if (u == UnitSystem.METRIC) "km" else "mi"

    fun kgToDisplay(kg: Double, u: UnitSystem): Double = if (u == UnitSystem.METRIC) kg else kg / KG_PER_LB
    fun displayToKg(v: Double, u: UnitSystem): Double = if (u == UnitSystem.METRIC) v else v * KG_PER_LB

    fun cmToDisplay(cm: Double, u: UnitSystem): Double = if (u == UnitSystem.METRIC) cm else cm / CM_PER_IN
    fun displayToCm(v: Double, u: UnitSystem): Double = if (u == UnitSystem.METRIC) v else v * CM_PER_IN

    fun metersToDisplay(m: Double, u: UnitSystem): Double = if (u == UnitSystem.METRIC) m / 1000.0 else m / M_PER_MILE
    fun displayToMeters(v: Double, u: UnitSystem): Double = if (u == UnitSystem.METRIC) v * 1000.0 else v * M_PER_MILE

    /** "20", "22.5", "2.25" — trims trailing zeros, max 2 decimals. */
    fun num(v: Double, maxDecimals: Int = 1): String {
        val rounded = String.format(Locale.US, "%.${maxDecimals}f", v)
        return if (rounded.contains('.')) rounded.trimEnd('0').trimEnd('.') else rounded
    }

    fun formatWeight(kg: Double?, u: UnitSystem, withUnit: Boolean = true): String {
        if (kg == null) return "–"
        val v = kgToDisplay(kg, u)
        val s = num(v, if (abs(v - v.roundToInt()) < 0.05) 0 else 1)
        return if (withUnit) "$s ${weightUnit(u)}" else s
    }

    fun formatDistance(m: Double?, u: UnitSystem): String =
        if (m == null) "–" else "${num(metersToDisplay(m, u), 2)} ${distanceUnit(u)}"

    fun formatLength(cm: Double?, u: UnitSystem): String =
        if (cm == null) "–" else "${num(cmToDisplay(cm, u))} ${lengthUnit(u)}"

    /** 75 -> "1:15", 45 -> "0:45". */
    fun clock(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
    }

    /** 45 -> "45 s", 90 -> "1 min 30 s", 3600 -> "60 min". */
    fun shortDuration(seconds: Int): String = when {
        seconds < 60 -> "$seconds s"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "${seconds / 60} min ${seconds % 60} s"
    }

    fun minutesLabel(minutes: Int): String = if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60} h" else
        if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"

    fun grouped(n: Int): String = String.format(Locale.US, "%,d", n)
}
