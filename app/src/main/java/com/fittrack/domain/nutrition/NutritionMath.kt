package com.fittrack.domain.nutrition

import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.MealItemDraft
import com.fittrack.data.db.MealItemEntity
import com.fittrack.data.db.MealLogEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.MealType
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

data class Nutrients(
    val kcal: Double = 0.0,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0,
    /** Null when no counted food had a fiber value. */
    val fiberG: Double? = null,
) {
    operator fun plus(o: Nutrients) = Nutrients(
        kcal + o.kcal, proteinG + o.proteinG, carbsG + o.carbsG, fatG + o.fatG,
        if (fiberG == null && o.fiberG == null) null else (fiberG ?: 0.0) + (o.fiberG ?: 0.0),
    )

    operator fun times(f: Double) = Nutrients(kcal * f, proteinG * f, carbsG * f, fatG * f, fiberG?.times(f))

    /** "420 kcal · 18 g protein" */
    fun short(): String = "${kcal.roundToInt()} kcal · ${Units.num(proteinG, 0)} g protein"

    companion object { val ZERO = Nutrients() }
}

data class MealWithItems(val meal: MealLogEntity, val items: List<MealItemEntity>) {
    val totals: Nutrients get() = NutritionMath.totalOf(items)
    val title: String get() = NutritionMath.mealTitle(meal)
}

/** One day's food log. Calorie figures only count meals that have food items. */
data class DayNutrition(
    val date: LocalDate,
    val meals: Int,
    val itemCount: Int,
    val totals: Nutrients,
    val fruitVegServings: Int?,
    val proteinServings: Int?,
)

object NutritionMath {
    fun baseUnit(f: FoodItemEntity) = if (f.liquid) "ml" else "g"

    /** Units the user can log this food in, household measures first. */
    fun unitsFor(f: FoodItemEntity): List<String> =
        f.units.map { it.name } + if (f.weightKnown) listOf(baseUnit(f)) else emptyList()

    fun defaultUnit(f: FoodItemEntity): String = f.units.firstOrNull()?.name ?: baseUnit(f)

    /** Grams (or ml) for a quantity, or null if the unit doesn't apply to this food. */
    fun grams(f: FoodItemEntity, quantity: Double, unit: String): Double? {
        if (unit.equals(baseUnit(f), ignoreCase = true) || (unit == "g" && !f.liquid) || (unit == "ml" && f.liquid)) {
            return if (f.weightKnown) quantity else null
        }
        val u = f.units.firstOrNull { it.name.equals(unit, ignoreCase = true) } ?: return null
        return u.grams * quantity
    }

    fun nutrients(f: FoodItemEntity, grams: Double): Nutrients =
        Nutrients(f.kcal, f.proteinG, f.carbsG, f.fatG, f.fiberG) * (grams / 100.0)

    /** A loggable item for this food, or null for an unknown unit or a non-positive quantity. */
    fun draft(f: FoodItemEntity, quantity: Double, unit: String): MealItemDraft? {
        if (quantity <= 0.0 || quantity.isNaN()) return null
        val canonicalUnit = unitsFor(f).firstOrNull { it.equals(unit, ignoreCase = true) } ?: return null
        val g = grams(f, quantity, canonicalUnit) ?: return null
        val n = nutrients(f, g)
        return MealItemDraft(
            foodId = f.id, name = f.name, quantity = quantity, unit = canonicalUnit,
            grams = if (f.weightKnown) g else null,
            kcal = n.kcal, proteinG = n.proteinG, carbsG = n.carbsG, fatG = n.fatG, fiberG = n.fiberG,
        )
    }

    /** Same item at a new quantity when its food is gone from the catalog: scales the snapshot. */
    fun rescale(d: MealItemDraft, quantity: Double): MealItemDraft {
        if (d.quantity <= 0.0) return d
        val k = quantity / d.quantity
        return d.copy(
            quantity = quantity, grams = d.grams?.times(k), kcal = d.kcal * k, proteinG = d.proteinG * k,
            carbsG = d.carbsG * k, fatG = d.fatG * k, fiberG = d.fiberG?.times(k),
        )
    }

    fun nutrientsOf(d: MealItemDraft) = Nutrients(d.kcal, d.proteinG, d.carbsG, d.fatG, d.fiberG)
    fun nutrientsOf(i: MealItemEntity) = Nutrients(i.kcal, i.proteinG, i.carbsG, i.fatG, i.fiberG)
    fun totalOf(items: List<MealItemEntity>): Nutrients = items.fold(Nutrients.ZERO) { acc, i -> acc + nutrientsOf(i) }
    fun totalOfDrafts(items: List<MealItemDraft>): Nutrients = items.fold(Nutrients.ZERO) { acc, i -> acc + nutrientsOf(i) }

    fun toDraft(i: MealItemEntity) =
        MealItemDraft(i.foodId, i.name, i.quantity, i.unit, i.grams, i.kcal, i.proteinG, i.carbsG, i.fatG, i.fiberG, i.photoConfidence)

    /** Usual clock time for a meal, used when logging for another day without a time. */
    fun typicalTime(type: MealType): LocalTime = when (type) {
        MealType.BREAKFAST -> LocalTime.of(8, 30)
        MealType.LUNCH -> LocalTime.of(13, 30)
        MealType.SNACK -> LocalTime.of(17, 0)
        MealType.DINNER -> LocalTime.of(20, 30)
        MealType.OTHER -> LocalTime.NOON
    }

    fun mealTitle(m: MealLogEntity): String =
        if (m.type == MealType.OTHER) m.customName?.takeIf { it.isNotBlank() } ?: MealType.OTHER.label else m.type.label

    fun quantityText(quantity: Double): String = when {
        quantity == 0.5 -> "½"
        quantity == 0.25 -> "¼"
        quantity % 1.0 == 0.5 && quantity < 10 -> "${quantity.toInt()}½"
        else -> Units.num(quantity, 2)
    }

    /** "2 roti", "1½ katori", "150 g". */
    fun quantityLabel(quantity: Double, unit: String): String =
        if (unit == "g" || unit == "ml") "${Units.num(quantity, 0)} $unit" else "${quantityText(quantity)} $unit"

    /** "Dal (toor, home-style)" → "dal", "Roti / chapati" → "roti". */
    fun shortName(name: String): String =
        name.substringBefore(" (").substringBefore(" /").substringBefore(",").trim().lowercase()

    /** Compact item text for meal summaries: "2 roti", "1 katori dal", "3 idli", "100 g paneer". */
    fun itemLabel(name: String, quantity: Double, unit: String): String {
        val short = shortName(name)
        return when {
            unit == "piece" -> "${quantityText(quantity)} $short"
            unit.lowercase().startsWith(short) -> "${quantityText(quantity)} $unit"
            else -> "${quantityLabel(quantity, unit)} $short"
        }
    }

    fun day(date: LocalDate, meals: List<MealWithItems>): DayNutrition {
        val ms = meals.filter { it.meal.date == date }
        val fv = ms.mapNotNull { it.meal.fruitVegServings }
        val ps = ms.mapNotNull { it.meal.proteinServings }
        return DayNutrition(
            date = date, meals = ms.size, itemCount = ms.sumOf { it.items.size },
            totals = ms.fold(Nutrients.ZERO) { acc, m -> acc + m.totals },
            fruitVegServings = if (fv.isEmpty()) null else fv.sum(),
            proteinServings = if (ps.isEmpty()) null else ps.sum(),
        )
    }

    fun group(meals: List<MealLogEntity>, items: List<MealItemEntity>): List<MealWithItems> {
        val byMeal = items.groupBy { it.mealId }
        return meals.map { m -> MealWithItems(m, byMeal[m.id].orEmpty().sortedBy { it.orderIndex }) }
    }

    // ------------------------------------------------------------- search

    /** Lowercase, letters and digits only, repeated letters collapsed ("daal" → "dal", "paneer" → "paner"). */
    fun normalize(s: String): String {
        val cleaned = s.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        val sb = StringBuilder()
        for (c in cleaned) if (sb.isEmpty() || c != sb.last() || c == ' ' || c.isDigit()) sb.append(c)
        return sb.toString().trim().replace(Regex(" +"), " ")
    }

    /**
     * Ranked matches. Prefix matches on the name beat alias matches, which beat substring matches; favourites
     * and recently eaten foods break ties.
     */
    fun search(foods: List<FoodItemEntity>, query: String, recentIds: List<String> = emptyList(), limit: Int = 40): List<FoodItemEntity> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val tokens = q.split(' ')
        val recentRank = recentIds.withIndex().associate { (i, id) -> id to i }
        return foods.mapNotNull { f ->
            val name = normalize(f.name)
            // "Dal (toor, home-style)" → "dal": the description in brackets shouldn't push the plain dish down.
            val short = normalize(shortName(f.name))
            val words = name.split(' ')
            val aliasWords = normalize(f.aliases).split(' ').filter { it.isNotEmpty() }
            val all = words + aliasWords
            val score = when {
                name == q || short == q -> 1000
                name.startsWith(q) -> 900
                tokens.all { t -> words.any { it.startsWith(t) } } -> 800
                tokens.all { t -> all.any { it.startsWith(t) } } -> 600
                tokens.all { t -> all.any { it.contains(t) } } -> 400
                else -> return@mapNotNull null
            }
            val bonus = (if (f.isFavorite) 50 else 0) + (recentRank[f.id]?.let { 40 - it.coerceAtMost(39) } ?: 0) + (if (f.isCustom) 20 else 0)
            f to (score + bonus - short.length / 4)
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }
}
