@file:UseSerializers(InstantSerializer::class, LocalDateSerializer::class, LocalTimeSerializer::class)

package com.fittrack.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.FoodCategory
import com.fittrack.domain.model.MealType
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** A household measure for a food, e.g. "roti" = 40 g or "katori" = 150 g. */
@Serializable
data class FoodUnit(val name: String, val grams: Double)

/**
 * A food in the catalog. Nutrients are per 100 g (per 100 ml when [liquid]); [units] convert household
 * measures to that base. Built-in rows are re-synced from the seed; custom rows are the user's own.
 */
@Serializable
@Entity(tableName = "food_item", indices = [Index("name")])
data class FoodItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** Extra search words (other names, spellings, languages), space-separated. */
    val aliases: String = "",
    val category: FoodCategory = FoodCategory.OTHER,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double? = null,
    val liquid: Boolean = false,
    /**
     * False for a custom food entered "per serving" without a weight: only its own unit can be used, and the
     * nutrient columns hold per-serving values with that unit set to 100 "grams".
     */
    val weightKnown: Boolean = true,
    val units: List<FoodUnit> = emptyList(),
    /** Serving assumptions, e.g. "Thin home dal with about 1 tsp oil per katori." */
    val note: String = "",
    val brand: String? = null,
    val source: String = "",
    val sourceUpdatedAt: LocalDate? = null,
    val isCustom: Boolean = false,
    val isFavorite: Boolean = false,
    val updatedAt: Instant = Instant.now(),
)

/** One eating occasion. A meal may have no items when logged the quick way (quality and servings only). */
@Serializable
@Entity(tableName = "meal_log", indices = [Index("date")])
data class MealLogEntity(
    @PrimaryKey val id: String = newId(),
    val date: LocalDate,
    val time: LocalTime,
    val type: MealType,
    /** Shown instead of the type label for [MealType.OTHER]. */
    val customName: String? = null,
    /** Quick logging without counting: 1 = could be better, 2 = okay, 3 = good. */
    val quality: Int? = null,
    val proteinServings: Int? = null,
    val fruitVegServings: Int? = null,
    val notes: String = "",
    val source: DataSource = DataSource.MANUAL,
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = Instant.now(),
    /** Absolute path of the meal photo in app storage (schema 4). Photos aren't part of JSON backups. */
    val photoPath: String? = null,
)

/** A food eaten in a meal. Name and nutrients are snapshots, so later catalog edits never rewrite history. */
@Serializable
@Entity(
    tableName = "meal_item",
    foreignKeys = [ForeignKey(
        entity = MealLogEntity::class, parentColumns = ["id"], childColumns = ["mealId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("mealId"), Index("foodId")],
)
data class MealItemEntity(
    @PrimaryKey val id: String = newId(),
    val mealId: String,
    val foodId: String? = null,
    val name: String,
    val quantity: Double,
    val unit: String,
    val grams: Double? = null,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double? = null,
    val orderIndex: Int = 0,
    /** Set when the item came from a photo estimate: LOW / MEDIUM / HIGH (schema 4). */
    val photoConfidence: String? = null,
)

/** A meal item before it belongs to a meal (editor state, saved meals). */
@Serializable
data class MealItemDraft(
    val foodId: String?,
    val name: String,
    val quantity: Double,
    val unit: String,
    val grams: Double?,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double?,
    val photoConfidence: String? = null,
)

/** A saved meal for one-tap logging ("usual breakfast"). */
@Serializable
@Entity(tableName = "meal_template")
data class MealTemplateEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val type: MealType? = null,
    val items: List<MealItemDraft>,
    val useCount: Int = 0,
    val lastUsedAt: Instant? = null,
    val createdAt: Instant = Instant.now(),
)

@Dao
interface NutritionDao {
    // ------------------------------------------------------------- foods
    @Query("SELECT * FROM food_item ORDER BY name COLLATE NOCASE")
    fun observeFoods(): Flow<List<FoodItemEntity>>

    @Query("SELECT * FROM food_item ORDER BY name COLLATE NOCASE")
    suspend fun getFoods(): List<FoodItemEntity>

    @Query("SELECT * FROM food_item WHERE id = :id")
    suspend fun getFood(id: String): FoodItemEntity?

    @Upsert
    suspend fun upsertFood(food: FoodItemEntity)

    @Upsert
    suspend fun upsertFoods(foods: List<FoodItemEntity>)

    @Query("UPDATE food_item SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM food_item WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustomFood(id: String)

    /** Foods eaten most recently first. */
    @Query(
        "SELECT i.foodId FROM meal_item i JOIN meal_log m ON m.id = i.mealId WHERE i.foodId IS NOT NULL " +
            "GROUP BY i.foodId ORDER BY MAX(m.date || ' ' || m.time) DESC LIMIT :limit",
    )
    fun observeRecentFoodIds(limit: Int): Flow<List<String>>

    // ------------------------------------------------------------- meals
    @Query("SELECT * FROM meal_log WHERE date BETWEEN :start AND :end ORDER BY date, time")
    fun observeMeals(start: LocalDate, end: LocalDate): Flow<List<MealLogEntity>>

    @Query("SELECT * FROM meal_log WHERE date BETWEEN :start AND :end ORDER BY date, time")
    suspend fun getMeals(start: LocalDate, end: LocalDate): List<MealLogEntity>

    @Query(
        "SELECT i.* FROM meal_item i JOIN meal_log m ON m.id = i.mealId " +
            "WHERE m.date BETWEEN :start AND :end ORDER BY i.orderIndex",
    )
    fun observeItems(start: LocalDate, end: LocalDate): Flow<List<MealItemEntity>>

    @Query(
        "SELECT i.* FROM meal_item i JOIN meal_log m ON m.id = i.mealId " +
            "WHERE m.date BETWEEN :start AND :end ORDER BY i.orderIndex",
    )
    suspend fun getItems(start: LocalDate, end: LocalDate): List<MealItemEntity>

    @Query("SELECT * FROM meal_log WHERE id = :id")
    suspend fun getMeal(id: String): MealLogEntity?

    @Query("SELECT * FROM meal_item WHERE mealId = :mealId ORDER BY orderIndex")
    suspend fun getMealItems(mealId: String): List<MealItemEntity>

    @Upsert
    suspend fun upsertMeal(meal: MealLogEntity)

    @Query("DELETE FROM meal_log WHERE id = :id")
    suspend fun deleteMeal(id: String)

    @Query("SELECT photoPath FROM meal_log WHERE photoPath IS NOT NULL")
    suspend fun photoPaths(): List<String>

    @Insert
    suspend fun insertItems(items: List<MealItemEntity>)

    @Query("DELETE FROM meal_item WHERE mealId = :mealId")
    suspend fun deleteItems(mealId: String)

    // ------------------------------------------------------------- saved meals
    @Query("SELECT * FROM meal_template ORDER BY useCount DESC, createdAt DESC")
    fun observeTemplates(): Flow<List<MealTemplateEntity>>

    @Query("SELECT * FROM meal_template WHERE id = :id")
    suspend fun getTemplate(id: String): MealTemplateEntity?

    @Upsert
    suspend fun upsertTemplate(t: MealTemplateEntity)

    @Query("DELETE FROM meal_template WHERE id = :id")
    suspend fun deleteTemplate(id: String)

    // ------------------------------------------------------------- backup
    @Query("SELECT * FROM food_item WHERE isCustom = 1") suspend fun customFoods(): List<FoodItemEntity>
    @Query("SELECT id FROM food_item WHERE isFavorite = 1") suspend fun favoriteFoodIds(): List<String>
    @Query("SELECT * FROM meal_log") suspend fun allMeals(): List<MealLogEntity>
    @Query("SELECT * FROM meal_item") suspend fun allItems(): List<MealItemEntity>
    @Query("SELECT * FROM meal_template") suspend fun allTemplates(): List<MealTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFoods(items: List<FoodItemEntity>)
    @Query("UPDATE food_item SET isFavorite = 1 WHERE id IN (:ids)") suspend fun markFavorites(ids: List<String>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMeals(items: List<MealLogEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMealItems(items: List<MealItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTemplates(items: List<MealTemplateEntity>)
}
