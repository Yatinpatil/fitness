package com.fittrack.domain.nutrition

import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.MealItemDraft
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** What the model returns for a food photo (see [PhotoSchema]). Every field is required in the schema. */
@Serializable
data class PhotoReply(
    @SerialName("is_food") val isFood: Boolean = true,
    val description: String = "",
    val items: List<PhotoItem> = emptyList(),
    val uncertainty: String = "",
    @SerialName("follow_up") val followUp: String = "",
)

@Serializable
data class PhotoItem(
    val name: String = "",
    /** An id from the food list, or "" when nothing fits. */
    @SerialName("food_id") val foodId: String = "",
    val quantity: Double = 1.0,
    val unit: String = "",
    /** Estimated weight of the portion, 0 if unsure. */
    val grams: Double = 0.0,
    // The model's own estimate, used only when the food isn't in the catalog.
    val kcal: Double = 0.0,
    @SerialName("protein_g") val proteinG: Double = 0.0,
    @SerialName("carbs_g") val carbsG: Double = 0.0,
    @SerialName("fat_g") val fatG: Double = 0.0,
    /** -1 when unknown. */
    @SerialName("fiber_g") val fiberG: Double = -1.0,
    val confidence: String = "low",
)

/** How sure the estimate is, and how wide a range that implies for its calories. */
enum class Confidence(val label: String, val spread: Double) {
    HIGH("High", 0.15), MEDIUM("Medium", 0.25), LOW("Low", 0.40);

    companion object {
        fun parse(s: String?): Confidence = entries.firstOrNull { it.name.equals(s?.trim(), ignoreCase = true) } ?: LOW
    }
}

data class PhotoEstimate(
    val isFood: Boolean,
    val description: String,
    val items: List<MealItemDraft>,
    val uncertainty: String,
    val followUp: String,
    /** What the app adjusted or left out. */
    val notes: List<String>,
    val kcalLow: Int,
    val kcalHigh: Int,
) {
    val totals: Nutrients get() = NutritionMath.totalOfDrafts(items)
}

/**
 * Structured-output schema for photo estimates. Same rules as the coach schema: closed objects, every field
 * required, no numeric bounds (the app checks ranges in [PhotoEstimator]).
 */
object PhotoSchema {
    private fun str(d: String) = mapOf("type" to "string", "description" to d)
    private fun num(d: String) = mapOf("type" to "number", "description" to d)
    private fun obj(p: Map<String, Any>) = mapOf("type" to "object", "additionalProperties" to false, "required" to p.keys.toList(), "properties" to p)

    private val item = obj(
        linkedMapOf(
            "name" to str("What it is, in everyday words, e.g. \"Dal tadka\""),
            "food_id" to str("Closest id from the food list, or empty if none fits"),
            "quantity" to num("Amount in the unit, e.g. 2 (roti) or 1.5 (katori)"),
            "unit" to str("A unit listed for that food; for foods not in the list, a household measure such as \"bowl\" or \"piece\""),
            "grams" to num("Estimated weight of this portion in grams, 0 if unsure"),
            "kcal" to num("Your estimate for this portion"),
            "protein_g" to num("Your estimate for this portion"),
            "carbs_g" to num("Your estimate for this portion"),
            "fat_g" to num("Your estimate for this portion"),
            "fiber_g" to num("Your estimate, or -1 if unknown"),
            "confidence" to mapOf("type" to "string", "enum" to listOf("high", "medium", "low")),
        ),
    )

    val schema: Map<String, Any> = obj(
        linkedMapOf(
            "is_food" to mapOf("type" to "boolean", "description" to "False if the photo doesn't show food or drink"),
            "description" to str("One short sentence describing the plate"),
            "items" to mapOf("type" to "array", "items" to item),
            "uncertainty" to str("What a photo can't show for this meal, e.g. oil, ghee, sugar, hidden layers, portion depth"),
            "follow_up" to str("One short question whose answer would most improve the estimate, or empty"),
        ),
    )
}

object PhotoPrompt {
    const val VERSION = "photo-1 (2026-12-01)"

    val SYSTEM = """
You estimate meals from photos for a personal food log used in India. Look at the photo and list each distinct food or drink you can see.

- Prefer foods from the food list provided: use the exact food_id and one of that food's units, with a realistic quantity (2 roti, 1 katori dal, 1 plate rice). The app calculates nutrition for these itself.
- For something that isn't in the list, set food_id to "" and give your own estimate of grams, calories, protein, carbs, fat and fiber for the portion shown.
- Judge portions from visual cues: a dinner plate is about 25–28 cm across, a katori holds about 150 ml, a roti is 15–18 cm. Count pieces you can see.
- Be honest about uncertainty. A photo can't show oil, ghee, butter or sugar in the cooking, what's under other food, or how deep a bowl is. Use low confidence when a food is partly hidden or hard to identify, medium when the dish is clear but the portion isn't, and high only for clearly countable items like rotis, eggs or fruit.
- If the person added a note, trust it over what you see (for example "2 rotis" or "cooked in ghee").
- If the photo isn't food or drink, set is_food to false and return no items.
- Never present the numbers as precise. Don't comment on whether the meal is good or bad, and don't give diet advice.
""".trim()

    fun userText(mealLabel: String?, note: String): String = buildString {
        append("Estimate this meal")
        if (!mealLabel.isNullOrBlank()) append(" (").append(mealLabel.lowercase()).append(")")
        append(".")
        if (note.isNotBlank()) append("\nNote from the person: \"").append(note.trim().take(300)).append("\"")
    }
}

/** Turns a model reply into checked meal items. Catalog matches are priced from the catalog, not from the model. */
object PhotoEstimator {
    const val MAX_ITEMS = 12
    private const val MAX_ITEM_KCAL = 2500.0

    fun build(reply: PhotoReply, foods: Map<String, FoodItemEntity>): PhotoEstimate {
        val notes = mutableListOf<String>()
        val items = mutableListOf<MealItemDraft>()
        if (reply.isFood) {
            for (p in reply.items.take(MAX_ITEMS)) {
                val conf = Confidence.parse(p.confidence)
                val food = p.foodId.trim().takeIf { it.isNotEmpty() }?.let { id -> foods[id] ?: foods.values.firstOrNull { it.id.equals(id, ignoreCase = true) } }
                val fromCatalog = food?.let { catalogItem(it, p) }
                if (fromCatalog != null) {
                    items += fromCatalog.copy(photoConfidence = conf.name)
                    continue
                }
                if (food != null) notes += "${food.name}: the amount didn't fit its units, so the photo estimate was used."
                estimated(p, conf, notes)?.let { items += it }
            }
        }
        val (low, high) = range(items)
        return PhotoEstimate(
            isFood = reply.isFood, description = reply.description.trim().take(200), items = items,
            uncertainty = reply.uncertainty.trim().take(300), followUp = reply.followUp.trim().take(200),
            notes = notes, kcalLow = low, kcalHigh = high,
        )
    }

    private fun catalogItem(f: FoodItemEntity, p: PhotoItem): MealItemDraft? {
        val unit = p.unit.trim().ifEmpty { NutritionMath.defaultUnit(f) }
        val weighed = unit.equals("g", ignoreCase = true) || unit.equals("ml", ignoreCase = true)
        val max = if (weighed) 2000.0 else 20.0
        if (p.quantity > 0 && p.quantity <= max) NutritionMath.draft(f, p.quantity, unit)?.let { return it }
        // Unknown unit but a believable weight: log it in grams/ml.
        if (p.grams in 5.0..2000.0 && f.weightKnown) return NutritionMath.draft(f, p.grams, NutritionMath.baseUnit(f))
        return null
    }

    private fun estimated(p: PhotoItem, conf: Confidence, notes: MutableList<String>): MealItemDraft? {
        val name = p.name.trim().take(60).ifEmpty { "Unidentified food" }
        val protein = p.proteinG.coerceAtLeast(0.0)
        val carbs = p.carbsG.coerceAtLeast(0.0)
        val fat = p.fatG.coerceAtLeast(0.0)
        var kcal = p.kcal
        if (kcal <= 0.0) kcal = 4 * protein + 4 * carbs + 9 * fat
        if (kcal <= 0.0) { notes += "$name: no estimate was given, so it was left out."; return null }
        if (kcal > MAX_ITEM_KCAL) { notes += "$name: the estimate (${kcal.roundToInt()} kcal) looked wrong, so it was left out."; return null }
        return MealItemDraft(
            foodId = null, name = name, quantity = p.quantity.takeIf { it > 0 && it <= 50 } ?: 1.0,
            unit = p.unit.trim().take(24).ifEmpty { "serving" }, grams = p.grams.takeIf { it in 1.0..3000.0 },
            kcal = kcal, proteinG = protein, carbsG = carbs, fatG = fat, fiberG = p.fiberG.takeIf { it >= 0 },
            photoConfidence = conf.name,
        )
    }

    /** Likely calorie range: each item's estimate widened by its confidence, rounded to 10. */
    fun range(items: List<MealItemDraft>): Pair<Int, Int> {
        var low = 0.0
        var high = 0.0
        items.forEach { i ->
            val s = i.photoConfidence?.let { Confidence.parse(it).spread } ?: 0.10
            low += i.kcal * (1 - s)
            high += i.kcal * (1 + s)
        }
        return ((low / 10).roundToInt() * 10) to ((high / 10).roundToInt() * 10)
    }
}
