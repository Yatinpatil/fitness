package com.fittrack.data.repo

import androidx.room.withTransaction
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.MealItemDraft
import com.fittrack.data.db.MealItemEntity
import com.fittrack.data.db.MealLogEntity
import com.fittrack.data.db.MealTemplateEntity
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.data.seed.FoodSeed
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.MealType
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.nutrition.NutritionMath
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** A photo estimate waiting to be reviewed in the meal editor. */
data class PhotoDraft(
    val items: List<MealItemDraft>,
    val photoPath: String?,
    val type: MealType?,
    val date: LocalDate?,
    val kcalLow: Int,
    val kcalHigh: Int,
    val uncertainty: String,
)

class NutritionRepository(private val db: AppDatabase, private val settings: SettingsRepository, val photos: PhotoStore) {
    private val dao = db.nutritionDao()

    private val _pendingPhoto = MutableStateFlow<PhotoDraft?>(null)
    /** Set by the photo screen, consumed by the meal editor (new meal, or added to the one being edited). */
    val pendingPhoto: StateFlow<PhotoDraft?> = _pendingPhoto
    fun offerPhoto(d: PhotoDraft) { _pendingPhoto.value = d }
    fun takePhoto(): PhotoDraft? = _pendingPhoto.getAndUpdate { null }

    suspend fun cleanupPhotos() = photos.cleanup(dao.photoPaths().toSet())

    val foods: Flow<List<FoodItemEntity>> = dao.observeFoods()
    val recentFoodIds: Flow<List<String>> = dao.observeRecentFoodIds(15)
    val templates: Flow<List<MealTemplateEntity>> = dao.observeTemplates()

    /** Inserts/updates built-in foods when the seed version changes, keeping favourites. Custom foods are untouched. */
    suspend fun ensureSeeded(force: Boolean = false) {
        val s = settings.get()
        if (!force && s.foodSeedVersion >= FoodSeed.VERSION && dao.getFoods().isNotEmpty()) return
        val existing = dao.getFoods().associateBy { it.id }
        val merged = FoodSeed.all
            .filter { existing[it.id]?.isCustom != true }
            .map { seed -> existing[seed.id]?.let { seed.copy(isFavorite = it.isFavorite) } ?: seed }
        dao.upsertFoods(merged)
        settings.update { it.copy(foodSeedVersion = FoodSeed.VERSION) }
    }

    suspend fun foodsOnce(): List<FoodItemEntity> = dao.getFoods()
    suspend fun foodMap(): Map<String, FoodItemEntity> = dao.getFoods().associateBy { it.id }
    suspend fun food(id: String): FoodItemEntity? = dao.getFood(id)
    suspend fun toggleFavorite(id: String) { dao.getFood(id)?.let { dao.setFavorite(id, !it.isFavorite) } }
    suspend fun saveCustomFood(f: FoodItemEntity) = dao.upsertFood(f.copy(isCustom = true, updatedAt = Instant.now()))
    suspend fun deleteCustomFood(id: String) = dao.deleteCustomFood(id)

    // ------------------------------------------------------------- meals

    fun meals(start: LocalDate, end: LocalDate): Flow<List<MealWithItems>> =
        combine(dao.observeMeals(start, end), dao.observeItems(start, end)) { m, i -> NutritionMath.group(m, i) }

    suspend fun mealsOnce(start: LocalDate, end: LocalDate): List<MealWithItems> =
        NutritionMath.group(dao.getMeals(start, end), dao.getItems(start, end))

    suspend fun meal(id: String): MealWithItems? {
        val m = dao.getMeal(id) ?: return null
        return MealWithItems(m, dao.getMealItems(id))
    }

    /** Creates or replaces a meal and its items. Returns the meal id. */
    suspend fun saveMeal(meal: MealLogEntity, items: List<MealItemDraft>): String = db.withTransaction {
        dao.upsertMeal(meal.copy(updatedAt = Instant.now()))
        dao.deleteItems(meal.id)
        dao.insertItems(items.mapIndexed { i, d ->
            MealItemEntity(
                mealId = meal.id, foodId = d.foodId, name = d.name, quantity = d.quantity, unit = d.unit, grams = d.grams,
                kcal = d.kcal, proteinG = d.proteinG, carbsG = d.carbsG, fatG = d.fatG, fiberG = d.fiberG, orderIndex = i,
                photoConfidence = d.photoConfidence,
            )
        })
        meal.id
    }

    suspend fun deleteMeal(id: String, keepPhoto: Boolean = false) {
        val photo = dao.getMeal(id)?.photoPath
        dao.deleteMeal(id)
        if (!keepPhoto) photos.delete(photo)
    }

    /** Puts a deleted meal back exactly as it was (undo). */
    suspend fun restore(m: MealWithItems) = db.withTransaction {
        dao.upsertMeal(m.meal)
        dao.deleteItems(m.meal.id)
        dao.insertItems(m.items)
    }

    // ------------------------------------------------------------- saved meals

    /** Items for a saved meal, recalculated from the current catalog where the food still exists. */
    suspend fun refreshed(items: List<MealItemDraft>): List<MealItemDraft> {
        val foods = foodMap()
        return items.map { d -> d.foodId?.let(foods::get)?.let { NutritionMath.draft(it, d.quantity, d.unit) } ?: d }
    }

    suspend fun saveTemplate(name: String, type: MealType?, items: List<MealItemDraft>) =
        dao.upsertTemplate(MealTemplateEntity(name = name.trim(), type = type, items = items))

    suspend fun deleteTemplate(id: String) = dao.deleteTemplate(id)

    /** Logs a saved meal now (or at midday on another date). Returns the new meal id. */
    suspend fun logTemplate(id: String, date: LocalDate, type: MealType? = null): String? {
        val t = dao.getTemplate(id) ?: return null
        val today = date == LocalDate.now()
        val now = LocalTime.now().withSecond(0).withNano(0)
        val mealType = type ?: t.type ?: MealType.forHour(now.hour)
        val time = if (today) now else NutritionMath.typicalTime(mealType)
        val meal = MealLogEntity(
            date = date, time = time, type = mealType,
            customName = if (mealType == MealType.OTHER) t.name else null, notes = "",
        )
        saveMeal(meal, refreshed(t.items))
        dao.upsertTemplate(t.copy(useCount = t.useCount + 1, lastUsedAt = Instant.now()))
        return meal.id
    }

    /** Meal from a coach proposal the user confirmed. */
    suspend fun saveFromCoach(date: LocalDate, time: LocalTime, type: MealType, customName: String?, items: List<MealItemDraft>, notes: String): String =
        saveMeal(MealLogEntity(date = date, time = time, type = type, customName = customName, notes = notes, source = DataSource.AI), items)
}
