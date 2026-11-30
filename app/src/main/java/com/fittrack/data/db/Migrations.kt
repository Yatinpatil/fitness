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

    val ALL = arrayOf(MIGRATION_1_2)
}
