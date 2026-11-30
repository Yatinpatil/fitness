package com.fittrack.data.db

import androidx.room.TypeConverter
import com.fittrack.domain.model.BodyRegion
import com.fittrack.domain.model.Equipment
import com.fittrack.domain.model.Goal
import com.fittrack.domain.model.Muscle
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

object InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

object LocalTimeSerializer : KSerializer<LocalTime> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LocalTime", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalTime = LocalTime.parse(decoder.decodeString())
}

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

class Converters {
    @TypeConverter fun instantToLong(v: Instant?): Long? = v?.toEpochMilli()
    @TypeConverter fun longToInstant(v: Long?): Instant? = v?.let(Instant::ofEpochMilli)

    // ISO-8601 strings sort lexicographically in date order, so BETWEEN/ORDER BY work.
    @TypeConverter fun dateToString(v: LocalDate?): String? = v?.toString()
    @TypeConverter fun stringToDate(v: String?): LocalDate? = v?.let(LocalDate::parse)

    @TypeConverter fun timeToString(v: LocalTime?): String? = v?.toString()
    @TypeConverter fun stringToTime(v: String?): LocalTime? = v?.let(LocalTime::parse)

    @TypeConverter fun goalsToString(v: Set<Goal>): String = v.joinToString(",") { it.name }
    @TypeConverter fun stringToGoals(v: String): Set<Goal> = splitEnum(v) { Goal.valueOf(it) }

    @TypeConverter fun equipmentToString(v: Set<Equipment>): String = v.joinToString(",") { it.name }
    @TypeConverter fun stringToEquipment(v: String): Set<Equipment> = splitEnum(v) { Equipment.valueOf(it) }

    @TypeConverter fun regionsToString(v: Set<BodyRegion>): String = v.joinToString(",") { it.name }
    @TypeConverter fun stringToRegions(v: String): Set<BodyRegion> = splitEnum(v) { BodyRegion.valueOf(it) }

    @TypeConverter fun musclesToString(v: Set<Muscle>): String = v.joinToString(",") { it.name }
    @TypeConverter fun stringToMuscles(v: String): Set<Muscle> = splitEnum(v) { Muscle.valueOf(it) }

    @TypeConverter fun intSetToString(v: Set<Int>): String = v.sorted().joinToString(",")
    @TypeConverter fun stringToIntSet(v: String): Set<Int> =
        v.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()

    @TypeConverter fun stringSetToString(v: Set<String>): String = AppJson.encodeToString(v.toList())
    @TypeConverter fun stringToStringSet(v: String): Set<String> =
        if (v.isBlank()) emptySet() else AppJson.decodeFromString<List<String>>(v).toSet()

    @TypeConverter fun stringListToString(v: List<String>): String = AppJson.encodeToString(v)
    @TypeConverter fun stringToStringList(v: String): List<String> =
        if (v.isBlank()) emptyList() else AppJson.decodeFromString(v)

    @TypeConverter fun doubleListToString(v: List<Double>): String = v.joinToString(",")
    @TypeConverter fun stringToDoubleList(v: String): List<Double> =
        v.split(',').mapNotNull { it.trim().toDoubleOrNull() }

    @TypeConverter fun foodUnitsToString(v: List<FoodUnit>): String = AppJson.encodeToString(v)
    @TypeConverter fun stringToFoodUnits(v: String): List<FoodUnit> =
        if (v.isBlank()) emptyList() else AppJson.decodeFromString(v)

    @TypeConverter fun mealDraftsToString(v: List<MealItemDraft>): String = AppJson.encodeToString(v)
    @TypeConverter fun stringToMealDrafts(v: String): List<MealItemDraft> =
        if (v.isBlank()) emptyList() else AppJson.decodeFromString(v)

    private inline fun <T> splitEnum(v: String, parse: (String) -> T): Set<T> =
        v.split(',').filter { it.isNotBlank() }.mapNotNull { runCatching { parse(it.trim()) }.getOrNull() }.toSet()
}
