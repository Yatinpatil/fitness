package com.fittrack.domain

import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.FoodUnit
import com.fittrack.data.db.MealItemEntity
import com.fittrack.data.db.MealLogEntity
import com.fittrack.data.seed.FoodSeed
import com.fittrack.domain.model.MealType
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.nutrition.NutritionMath
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.max

class NutritionTest {
    private val foods = FoodSeed.all
    private fun food(id: String) = foods.first { it.id == id }

    @Test fun seedIdsAreUniqueAndEveryFoodIsLoggable() {
        assertEquals("duplicate ids", foods.size, foods.map { it.id }.toSet().size)
        assertTrue("catalog is too small: ${foods.size}", foods.size >= 150)
        foods.forEach { f ->
            assertTrue("${f.id} has no household unit", f.units.isNotEmpty())
            f.units.forEach { u -> assertTrue("${f.id}/${u.name} grams", u.grams > 0 && u.grams <= 700) }
            assertTrue("${f.id} unit names must be unique", f.units.map { it.name }.toSet().size == f.units.size)
            assertTrue("${f.id} nutrients must be non-negative", f.kcal >= 0 && f.proteinG >= 0 && f.carbsG >= 0 && f.fatG >= 0)
            assertTrue("${f.id} macros exceed 100 g", f.proteinG + f.carbsG + f.fatG <= 101)
            assertTrue("${f.id} source", f.source.isNotBlank() && f.sourceUpdatedAt != null)
        }
    }

    /** Guards against typos in the hand-entered table: stated kcal must roughly match the macros. */
    @Test fun seedCaloriesAgreeWithMacros() {
        val off = foods.filter { it.id !in FoodSeed.alcoholic }.mapNotNull { f ->
            val fiber = f.fiberG ?: 0.0
            val calc = 4 * f.proteinG + 4 * (f.carbsG - fiber).coerceAtLeast(0.0) + 2 * fiber + 9 * f.fatG
            val tolerance = max(0.15 * f.kcal, 12.0)
            if (abs(calc - f.kcal) > tolerance) "${f.id}: stated ${f.kcal}, macros give ${calc.toInt()}" else null
        }
        assertTrue(off.joinToString("\n"), off.isEmpty())
    }

    @Test fun portionsConvertThroughHouseholdUnitsAndGrams() {
        val roti = food("roti")
        val two = NutritionMath.draft(roti, 2.0, "roti")!!
        assertEquals(80.0, two.grams!!, 0.001)
        assertEquals(208.0, two.kcal, 0.5)
        assertEquals(6.8, two.proteinG, 0.05)
        val grams = NutritionMath.draft(roti, 80.0, "g")!!
        assertEquals(two.kcal, grams.kcal, 0.001)
        // Units are matched case-insensitively but stored in the catalog's spelling.
        assertEquals("roti", NutritionMath.draft(roti, 1.0, "Roti")!!.unit)
        assertNull("unknown unit", NutritionMath.draft(roti, 1.0, "katori"))
        assertNull("zero quantity", NutritionMath.draft(roti, 0.0, "roti"))
        val milk = food("milk_toned")
        assertEquals(listOf("glass", "cup", "ml"), NutritionMath.unitsFor(milk))
        assertNotNull(NutritionMath.draft(milk, 250.0, "ml"))
        assertNull("liquids are logged in ml", NutritionMath.draft(milk, 250.0, "g"))
    }

    @Test fun customFoodWithoutWeightOnlyUsesItsServing() {
        val bar = FoodItemEntity(
            id = "bar", name = "Protein bar", kcal = 200.0, proteinG = 20.0, carbsG = 20.0, fatG = 7.0,
            weightKnown = false, units = listOf(FoodUnit("bar", 100.0)), isCustom = true,
        )
        assertEquals(listOf("bar"), NutritionMath.unitsFor(bar))
        val one = NutritionMath.draft(bar, 1.0, "bar")!!
        assertEquals(200.0, one.kcal, 0.001)
        assertNull("no grams for a weightless serving", one.grams)
        assertNull(NutritionMath.draft(bar, 50.0, "g"))
        val rescaled = NutritionMath.rescale(one, 2.0)
        assertEquals(400.0, rescaled.kcal, 0.001)
        assertEquals(40.0, rescaled.proteinG, 0.001)
    }

    @Test fun dayTotalsAddMealsAndQuickServings() {
        val date = LocalDate.of(2026, 11, 30)
        val breakfast = MealLogEntity(id = "b", date = date, time = LocalTime.of(8, 0), type = MealType.BREAKFAST, fruitVegServings = 1)
        val lunch = MealLogEntity(id = "l", date = date, time = LocalTime.of(13, 0), type = MealType.LUNCH, fruitVegServings = 2, proteinServings = 1)
        val other = MealLogEntity(id = "o", date = date.minusDays(1), time = LocalTime.NOON, type = MealType.LUNCH)
        fun item(meal: String, kcal: Double, p: Double, fiber: Double?) =
            MealItemEntity(mealId = meal, name = "x", quantity = 1.0, unit = "piece", kcal = kcal, proteinG = p, carbsG = 0.0, fatG = 0.0, fiberG = fiber)
        val meals = NutritionMath.group(listOf(breakfast, lunch, other), listOf(item("b", 300.0, 10.0, null), item("l", 500.0, 20.0, 4.0), item("o", 900.0, 1.0, null)))
        val day = NutritionMath.day(date, meals)
        assertEquals(2, day.meals)
        assertEquals(800.0, day.totals.kcal, 0.001)
        assertEquals(30.0, day.totals.proteinG, 0.001)
        assertEquals(4.0, day.totals.fiberG!!, 0.001)
        assertEquals(3, day.fruitVegServings)
        assertEquals(1, day.proteinServings)
        val empty = NutritionMath.day(date.plusDays(1), meals)
        assertEquals(0, empty.meals)
        assertNull(empty.fruitVegServings)
        assertNull(empty.totals.fiberG)
        assertEquals("Lunch", MealWithItems(lunch, emptyList()).title)
        assertEquals("Late snack", NutritionMath.mealTitle(other.copy(type = MealType.OTHER, customName = "Late snack")))
    }

    @Test fun searchHandlesSpellingsAliasesAndRanking() {
        fun top(q: String) = NutritionMath.search(foods, q).firstOrNull()?.id
        assertEquals("roti", top("roti"))
        assertEquals("roti", top("chapati"))
        assertEquals("roti", top("chapathi"))
        assertTrue(NutritionMath.search(foods, "daal").take(3).any { it.id == "dal" })
        assertEquals("paneer", top("paneer"))
        assertEquals("paneer", top("panner"))
        assertEquals("idli", top("idly"))
        assertTrue(NutritionMath.search(foods, "chicken").size >= 6)
        assertTrue(NutritionMath.search(foods, "egg").first().id.startsWith("egg"))
        assertTrue(NutritionMath.search(foods, "   ").isEmpty())
        assertTrue(NutritionMath.search(foods, "zzqx").isEmpty())
        // A name that starts with the query wins; recently eaten foods rise among equally good matches.
        val dals = NutritionMath.search(foods, "dal", recentIds = listOf("masoor_dal"))
        assertEquals("dal", dals.first().id)
        assertEquals("masoor_dal", dals.first { it.id in setOf("masoor_dal", "moong_dal") }.id)
        val plain = NutritionMath.search(foods, "dal")
        assertEquals("moong_dal", plain.first { it.id in setOf("masoor_dal", "moong_dal") }.id)
    }

    @Test fun weekFoodAveragesOnlyCountDaysWithFoods() {
        val d = LocalDate.of(2026, 11, 23)
        fun meal(id: String, day: Long, fv: Int? = null) = MealLogEntity(id = id, date = d.plusDays(day), time = LocalTime.NOON, type = MealType.LUNCH, fruitVegServings = fv)
        fun item(meal: String, kcal: Double, p: Double) = MealItemEntity(mealId = meal, name = "x", quantity = 1.0, unit = "piece", kcal = kcal, proteinG = p, carbsG = 0.0, fatG = 0.0)
        val meals = NutritionMath.group(
            listOf(meal("a", 0), meal("b", 1, fv = 4), meal("c", 2, fv = 2)),
            listOf(item("a", 1000.0, 50.0), item("b", 2000.0, 100.0)),
        )
        val f = com.fittrack.domain.review.WeeklyReviewCalculator.food(meals, com.fittrack.data.db.ProfileEntity(proteinGoalG = 80))!!
        assertEquals(3, f.daysLogged)
        assertEquals(2, f.daysCounted)
        assertEquals(1500, f.avgKcal)
        assertEquals(75, f.avgProteinG)
        assertEquals(1, f.proteinGoalDays)
        assertEquals(3.0, f.avgFruitVeg!!, 0.001)
        assertNull(com.fittrack.domain.review.WeeklyReviewCalculator.food(emptyList(), com.fittrack.data.db.ProfileEntity()))
    }

    @Test fun backupsCarryFoodDataAndOlderBackupsStillLoad() {
        val meal = MealLogEntity(id = "m", date = LocalDate.of(2026, 11, 30), time = LocalTime.of(13, 0), type = MealType.LUNCH, quality = 2)
        val item = NutritionMath.draft(food("roti"), 2.0, "roti")!!.let {
            MealItemEntity(mealId = "m", foodId = it.foodId, name = it.name, quantity = it.quantity, unit = it.unit, grams = it.grams,
                kcal = it.kcal, proteinG = it.proteinG, carbsG = it.carbsG, fatG = it.fatG, fiberG = it.fiberG)
        }
        val custom = FoodItemEntity(id = "custom_1", name = "Protein bar", kcal = 200.0, proteinG = 20.0, carbsG = 20.0, fatG = 7.0,
            weightKnown = false, units = listOf(FoodUnit("bar", 100.0)), isCustom = true)
        val saved = com.fittrack.data.db.MealTemplateEntity(name = "Usual lunch", type = MealType.LUNCH,
            items = listOf(NutritionMath.draft(food("dal"), 1.0, "katori")!!))
        val b = com.fittrack.data.backup.BackupFile(
            schemaVersion = 3, exportedAt = java.time.Instant.parse("2026-11-30T10:00:00Z"), settings = com.fittrack.data.prefs.AppSettings(),
            profiles = listOf(com.fittrack.data.db.ProfileEntity(proteinGoalG = 100)), customExercises = emptyList(), favoriteExerciseIds = emptyList(),
            templates = emptyList(), templateExercises = emptyList(), plannedWorkouts = emptyList(), plannedExercises = emptyList(),
            sessions = emptyList(), sessionExercises = emptyList(), sets = emptyList(), activities = emptyList(), steps = emptyList(),
            checkIns = emptyList(), metrics = emptyList(), water = emptyList(), habits = emptyList(), habitLogs = emptyList(),
            reminderEvents = emptyList(), weeklyReviews = emptyList(),
            customFoods = listOf(custom), favoriteFoodIds = listOf("roti"), meals = listOf(meal), mealItems = listOf(item), mealTemplates = listOf(saved),
        )
        val json = com.fittrack.data.db.AppJson.encodeToString(com.fittrack.data.backup.BackupFile.serializer(), b)
        val back = com.fittrack.data.db.AppJson.decodeFromString(com.fittrack.data.backup.BackupFile.serializer(), json)
        assertEquals(b.meals, back.meals)
        assertEquals(b.mealItems, back.mealItems)
        assertEquals(b.customFoods.map { it.copy(updatedAt = java.time.Instant.EPOCH) }, back.customFoods.map { it.copy(updatedAt = java.time.Instant.EPOCH) })
        assertEquals("katori", back.mealTemplates.single().items.single().unit)
        assertEquals(100, back.profiles.single().proteinGoalG)

        // A schema-2 backup has none of the food keys and no nutrition targets on the profile.
        val tree = com.fittrack.data.db.AppJson.parseToJsonElement(json).jsonObject
        val foodKeys = setOf("customFoods", "favoriteFoodIds", "meals", "mealItems", "mealTemplates")
        val oldProfiles = JsonArray(tree.getValue("profiles").jsonArray.map { p -> JsonObject(p.jsonObject - "proteinGoalG") })
        val old = JsonObject(tree.filterKeys { it !in foodKeys } + ("profiles" to oldProfiles)).toString()
        assertTrue("test setup: keys removed", !old.contains("\"meals\"") && !old.contains("proteinGoalG"))
        val legacy = com.fittrack.data.db.AppJson.decodeFromString(com.fittrack.data.backup.BackupFile.serializer(), old)
        assertTrue(legacy.meals.isEmpty() && legacy.customFoods.isEmpty() && legacy.mealTemplates.isEmpty())
        assertNull(legacy.profiles.single().proteinGoalG)
    }

    @Test fun labelsReadNaturally() {
        assertEquals("2 roti", NutritionMath.itemLabel("Roti / chapati", 2.0, "roti"))
        assertEquals("1 katori dal", NutritionMath.itemLabel("Dal (toor, home-style)", 1.0, "katori"))
        assertEquals("3 idli", NutritionMath.itemLabel("Idli", 3.0, "piece"))
        assertEquals("150 g paneer", NutritionMath.itemLabel("Paneer", 150.0, "g"))
        assertEquals("1½ katori", NutritionMath.quantityLabel(1.5, "katori"))
        assertEquals("½ plate", NutritionMath.quantityLabel(0.5, "plate"))
        assertEquals("1 omelette (2 eggs)", NutritionMath.itemLabel("Omelette", 1.0, "omelette (2 eggs)"))
        assertEquals(MealType.BREAKFAST, MealType.forHour(8))
        assertEquals(MealType.LUNCH, MealType.forHour(13))
        assertEquals(MealType.SNACK, MealType.forHour(17))
        assertEquals(MealType.DINNER, MealType.forHour(21))
        assertEquals(MealType.SNACK, MealType.forHour(1))
    }
}
