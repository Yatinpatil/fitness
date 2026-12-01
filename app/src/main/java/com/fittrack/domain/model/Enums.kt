package com.fittrack.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class Goal(val label: String) {
    GENERAL_FITNESS("General fitness"),
    STRENGTH("Strength"),
    FAT_LOSS("Fat loss"),
    ENDURANCE("Endurance"),
    MOBILITY("Mobility"),
    CONSISTENCY("Consistency"),
}

@Serializable
enum class Experience(val label: String, val level: Int) {
    BEGINNER("Beginner", 1),
    INTERMEDIATE("Intermediate", 2),
    ADVANCED("Advanced", 3),
}

@Serializable
enum class UnitSystem { METRIC, IMPERIAL }

@Serializable
enum class Equipment(val label: String) {
    MAT("Mat"),
    BANDS("Resistance bands"),
    DUMBBELLS("Dumbbells"),
    KETTLEBELL("Kettlebell"),
    BENCH("Bench"),
    PULLUP_BAR("Pull-up bar"),
    BARBELL("Barbell + rack"),
    CABLE("Cable machine"),
    MACHINE("Gym machines"),
    ;

    companion object {
        /** Everything a typical commercial gym provides. */
        val GYM: Set<Equipment> = entries.toSet()
    }
}

@Serializable
enum class MovementPattern(val label: String) {
    SQUAT("Squat"),
    HINGE("Hinge"),
    LUNGE("Lunge / single leg"),
    HORIZONTAL_PUSH("Horizontal push"),
    VERTICAL_PUSH("Vertical push"),
    HORIZONTAL_PULL("Horizontal pull"),
    VERTICAL_PULL("Vertical pull"),
    CORE("Core"),
    ROTATION("Rotation"),
    CARRY("Carry"),
    ISOLATION("Isolation"),
    CONDITIONING("Conditioning"),
    MOBILITY("Mobility"),
}

@Serializable
enum class Muscle(val label: String) {
    CHEST("Chest"),
    BACK("Back"),
    SHOULDERS("Shoulders"),
    BICEPS("Biceps"),
    TRICEPS("Triceps"),
    FOREARMS("Forearms"),
    QUADS("Quads"),
    HAMSTRINGS("Hamstrings"),
    GLUTES("Glutes"),
    CALVES("Calves"),
    HIPS("Hips"),
    CORE("Core"),
    FULL_BODY("Full body"),
}

/** Joints / regions an exercise loads noticeably. Used to honour user restrictions deterministically. */
@Serializable
enum class BodyRegion(val label: String) {
    NECK("Neck"),
    SHOULDER("Shoulder"),
    ELBOW("Elbow"),
    WRIST("Wrist"),
    LOWER_BACK("Lower back"),
    HIP("Hip"),
    KNEE("Knee"),
    ANKLE("Ankle"),
}

/** How a set is recorded. */
@Serializable
enum class LogType { WEIGHT_REPS, REPS, TIME, WEIGHT_TIME, DISTANCE_TIME }

@Serializable
enum class SetType { WARMUP, WORKING }

@Serializable
enum class WorkoutKind(val label: String) {
    FULL_BODY("Full body"),
    UPPER("Upper body"),
    LOWER("Lower body"),
    PUSH("Push"),
    PULL("Pull"),
    LEGS("Legs"),
    CIRCUIT("Circuit"),
    CORE("Core"),
    MOBILITY("Mobility"),
    CARDIO("Cardio"),
    CUSTOM("Custom"),
}

@Serializable
enum class Intensity(val label: String) { EASY("Easy"), MODERATE("Moderate"), HARD("Hard") }

@Serializable
enum class PlannedStatus { PLANNED, COMPLETED, SKIPPED }

@Serializable
enum class SessionStatus { IN_PROGRESS, COMPLETED }

@Serializable
enum class DataSource(val label: String) {
    MANUAL("Manual"),
    HEALTH_CONNECT("Health Connect"),
    APP("App"),
    RULES("Planner rules"),
    IMPORTED("Imported"),
    /** Proposed by the AI coach and confirmed by the user. */
    AI("Coach"),
    /** Counted by FitTrack itself from the phone's step sensor. */
    PHONE("This phone"),
}

@Serializable
enum class ActivityType(val label: String) {
    WALK("Walk"),
    RUN("Run"),
    CYCLE("Cycle"),
    SWIM("Swim"),
    HIKE("Hike"),
    YOGA("Yoga"),
    SPORT("Sport"),
    STRENGTH("Strength (external)"),
    MOVEMENT_BREAK("Movement break"),
    OTHER("Other"),
}

@Serializable
enum class MetricType(val label: String, val canonicalUnit: String) {
    WEIGHT("Weight", "kg"),
    WAIST("Waist", "cm"),
    RESTING_HR("Resting heart rate", "bpm"),
    BLOOD_PRESSURE("Blood pressure", "mmHg"),
}

@Serializable
enum class Discomfort(val label: String) {
    NONE("None"),
    MILD("Mild"),
    MODERATE("Moderate"),
    SEVERE("Severe"),
}

@Serializable
enum class ReminderType { WORKOUT, MOVEMENT_BREAK, HYDRATION, CHECK_IN, WEEKLY_REVIEW, HABIT }

@Serializable
enum class ReminderAction { SHOWN, DONE, SNOOZED, DISMISSED }

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** What a goal measures. Units are canonical (kg, cm). */
@Serializable
enum class GoalType(val label: String, val higherIsBetter: Boolean) {
    BODY_WEIGHT("Body weight", false),
    WAIST("Waist", false),
    WEEKLY_WORKOUTS("Workouts per week", true),
    DAILY_STEPS("Average daily steps", true),
    LIFT("Lift a weight", true),
}

@Serializable
enum class GoalStatus { ACTIVE, ACHIEVED, ARCHIVED }

@Serializable
enum class MealType(val label: String) {
    BREAKFAST("Breakfast"),
    LUNCH("Lunch"),
    SNACK("Snack"),
    DINNER("Dinner"),
    /** Uses the meal's custom name. */
    OTHER("Other"),
    ;

    companion object {
        /** A sensible default for "log a meal now". */
        fun forHour(hour: Int): MealType = when (hour) {
            in 4..10 -> BREAKFAST
            in 11..15 -> LUNCH
            in 19..23 -> DINNER
            else -> SNACK
        }
    }
}

@Serializable
enum class FoodCategory(val label: String) {
    BREAD("Breads"),
    GRAINS("Rice & grains"),
    SOUTH_INDIAN("South Indian"),
    LEGUMES("Dals & legumes"),
    VEGETABLES("Vegetables"),
    DAIRY("Paneer & dairy"),
    EGGS("Eggs"),
    MEAT_FISH("Meat & fish"),
    SNACKS("Snacks"),
    SWEETS("Sweets"),
    FRUIT("Fruit"),
    NUTS("Nuts & seeds"),
    DRINKS("Drinks"),
    OTHER("Other"),
}
