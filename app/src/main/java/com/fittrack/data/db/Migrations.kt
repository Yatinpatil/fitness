package com.fittrack.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Schema history. Each migration's SQL is copied from Room's exported schema (app/schemas) so the
 * migrated database matches a freshly created one exactly.
 */
object Migrations {
    /** v2: AI coach tables. Existing tables are untouched. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `coach_conversation` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_conversation_updatedAt` ON `coach_conversation` (`updatedAt`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `coach_message` (`id` TEXT NOT NULL, `conversationId` TEXT NOT NULL, `role` TEXT NOT NULL, " +
                    "`task` TEXT NOT NULL, `text` TEXT NOT NULL, `rawJson` TEXT, `plannedRefsJson` TEXT NOT NULL, `proposalStatus` TEXT NOT NULL, " +
                    "`failure` TEXT, `model` TEXT, `promptVersion` TEXT, `inputTokens` INTEGER NOT NULL, `outputTokens` INTEGER NOT NULL, " +
                    "`cacheReadTokens` INTEGER NOT NULL, `cacheWriteTokens` INTEGER NOT NULL, `costUsd` REAL NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`), FOREIGN KEY(`conversationId`) REFERENCES `coach_conversation`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_message_conversationId` ON `coach_message` (`conversationId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_message_createdAt` ON `coach_message` (`createdAt`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `coach_action` (`id` TEXT NOT NULL, `messageId` TEXT NOT NULL, `proposalIndex` INTEGER NOT NULL, " +
                    "`kind` TEXT NOT NULL, `summary` TEXT NOT NULL, `recordId` TEXT, `model` TEXT, `promptVersion` TEXT, " +
                    "`appliedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_action_appliedAt` ON `coach_action` (`appliedAt`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `coach_usage` (`id` TEXT NOT NULL, `at` INTEGER NOT NULL, `model` TEXT NOT NULL, `task` TEXT NOT NULL, " +
                    "`ok` INTEGER NOT NULL, `inputTokens` INTEGER NOT NULL, `outputTokens` INTEGER NOT NULL, `cacheReadTokens` INTEGER NOT NULL, " +
                    "`cacheWriteTokens` INTEGER NOT NULL, `costUsd` REAL NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_usage_at` ON `coach_usage` (`at`)")
        }
    }

    /** v3: nutrition (food catalog, meals, saved meals) and optional nutrition targets on the profile. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `profile` ADD COLUMN `calorieGoal` INTEGER")
            db.execSQL("ALTER TABLE `profile` ADD COLUMN `proteinGoalG` INTEGER")
            db.execSQL("ALTER TABLE `profile` ADD COLUMN `fruitVegGoal` INTEGER")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `food_item` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `aliases` TEXT NOT NULL, " +
                    "`category` TEXT NOT NULL, `kcal` REAL NOT NULL, `proteinG` REAL NOT NULL, `carbsG` REAL NOT NULL, `fatG` REAL NOT NULL, " +
                    "`fiberG` REAL, `liquid` INTEGER NOT NULL, `weightKnown` INTEGER NOT NULL, `units` TEXT NOT NULL, `note` TEXT NOT NULL, " +
                    "`brand` TEXT, `source` TEXT NOT NULL, `sourceUpdatedAt` TEXT, `isCustom` INTEGER NOT NULL, `isFavorite` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_item_name` ON `food_item` (`name`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `meal_log` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `time` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                    "`customName` TEXT, `quality` INTEGER, `proteinServings` INTEGER, `fruitVegServings` INTEGER, `notes` TEXT NOT NULL, " +
                    "`source` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_log_date` ON `meal_log` (`date`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `meal_item` (`id` TEXT NOT NULL, `mealId` TEXT NOT NULL, `foodId` TEXT, `name` TEXT NOT NULL, " +
                    "`quantity` REAL NOT NULL, `unit` TEXT NOT NULL, `grams` REAL, `kcal` REAL NOT NULL, `proteinG` REAL NOT NULL, " +
                    "`carbsG` REAL NOT NULL, `fatG` REAL NOT NULL, `fiberG` REAL, `orderIndex` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                    "FOREIGN KEY(`mealId`) REFERENCES `meal_log`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_item_mealId` ON `meal_item` (`mealId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_item_foodId` ON `meal_item` (`foodId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `meal_template` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT, `items` TEXT NOT NULL, " +
                    "`useCount` INTEGER NOT NULL, `lastUsedAt` INTEGER, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
        }
    }

    /** v4: sleep log, goals with targets, meal photos, Health Connect active calories and hourly steps. */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `daily_steps` ADD COLUMN `activeKcal` REAL")
            db.execSQL("ALTER TABLE `daily_steps` ADD COLUMN `hourly` TEXT")
            db.execSQL("ALTER TABLE `meal_log` ADD COLUMN `photoPath` TEXT")
            db.execSQL("ALTER TABLE `meal_item` ADD COLUMN `photoConfidence` TEXT")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `sleep_log` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `bedtime` INTEGER NOT NULL, " +
                    "`wakeTime` INTEGER NOT NULL, `durationMin` INTEGER NOT NULL, `quality` INTEGER, `source` TEXT NOT NULL, " +
                    "`sourceRecordId` TEXT, `sourceApp` TEXT, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_sleep_log_date` ON `sleep_log` (`date`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sleep_log_sourceRecordId` ON `sleep_log` (`sourceRecordId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `goal_target` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `targetValue` REAL NOT NULL, " +
                    "`startValue` REAL, `exerciseId` TEXT, `startDate` TEXT NOT NULL, `targetDate` TEXT, `status` TEXT NOT NULL, " +
                    "`achievedAt` INTEGER, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_target_status` ON `goal_target` (`status`)")
        }
    }

    val ALL = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
}
