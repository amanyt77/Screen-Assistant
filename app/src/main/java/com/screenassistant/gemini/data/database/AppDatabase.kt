package com.screenassistant.gemini.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Local-only Room database for conversation transcripts and metadata.
 * Preserves user history across schema upgrades via explicit migrations.
 */
@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun conversationDao(): ConversationDao

    companion object {
        const val DATABASE_NAME = "gemini_screen_assistant.db"

        /**
         * Safely upgrades v1 databases (which may have an older index/column layout) to the
         * exact v2 schema with composite message indices while preserving all existing history.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val convCols = readTableColumns(db, "conversations")
                val msgCols = readTableColumns(db, "messages")

                // 1. Copy existing data into temporary unindexed staging tables
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `conversations_staging` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `language` TEXT NOT NULL,
                        `modelUsed` TEXT NOT NULL,
                        `lastMessagePreview` TEXT NOT NULL,
                        `messageCount` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                if (convCols.isNotEmpty()) {
                    val idExpr = if ("id" in convCols) "`id`" else "rowid"
                    val titleExpr = if ("title" in convCols) "COALESCE(`title`, 'Conversation')" else "'Conversation'"
                    val langExpr = if ("language" in convCols) "COALESCE(`language`, 'auto')" else "'auto'"
                    val modelExpr = if ("modelUsed" in convCols) "COALESCE(`modelUsed`, 'gemini-4-hydrogen')" else "'gemini-4-hydrogen'"
                    val previewExpr = if ("lastMessagePreview" in convCols) "COALESCE(`lastMessagePreview`, '')" else "''"
                    val countExpr = if ("messageCount" in convCols) "COALESCE(`messageCount`, 0)" else "0"
                    val createdExpr = if ("createdAt" in convCols) "COALESCE(`createdAt`, 0)" else "0"
                    val updatedExpr = if ("updatedAt" in convCols) "COALESCE(`updatedAt`, $createdExpr)" else createdExpr
                    db.execSQL(
                        """
                        INSERT INTO `conversations_staging`
                            (`id`, `title`, `language`, `modelUsed`, `lastMessagePreview`, `messageCount`, `createdAt`, `updatedAt`)
                        SELECT $idExpr, $titleExpr, $langExpr, $modelExpr, $previewExpr, $countExpr, $createdExpr, $updatedExpr
                        FROM `conversations`
                        """.trimIndent()
                    )
                }

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `messages_staging` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `conversationId` INTEGER NOT NULL,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `inputType` TEXT NOT NULL,
                        `language` TEXT NOT NULL,
                        `hasScreenContext` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                if (msgCols.isNotEmpty() && "conversationId" in msgCols) {
                    val idExpr = if ("id" in msgCols) "`id`" else "rowid"
                    val roleExpr = if ("role" in msgCols) "COALESCE(`role`, 'user')" else "'user'"
                    val contentExpr = if ("content" in msgCols) "COALESCE(`content`, '')" else "''"
                    val inputTypeExpr = if ("inputType" in msgCols) "COALESCE(`inputType`, 'voice')" else "'voice'"
                    val langExpr = if ("language" in msgCols) "COALESCE(`language`, 'auto')" else "'auto'"
                    val hasScreenExpr = if ("hasScreenContext" in msgCols) "COALESCE(`hasScreenContext`, 0)" else "0"
                    val tsExpr = if ("timestamp" in msgCols) "COALESCE(`timestamp`, 0)" else "0"
                    db.execSQL(
                        """
                        INSERT INTO `messages_staging`
                            (`id`, `conversationId`, `role`, `content`, `inputType`, `language`, `hasScreenContext`, `timestamp`)
                        SELECT $idExpr, `conversationId`, $roleExpr, $contentExpr, $inputTypeExpr, $langExpr, $hasScreenExpr, $tsExpr
                        FROM `messages`
                        WHERE `conversationId` IN (SELECT `id` FROM `conversations_staging`)
                        """.trimIndent()
                    )
                }

                // 2. Drop legacy tables (child first to satisfy foreign keys) & recreate exact v2 tables
                db.execSQL("DROP TABLE IF EXISTS `messages`")
                db.execSQL("DROP TABLE IF EXISTS `conversations`")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `conversations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `language` TEXT NOT NULL,
                        `modelUsed` TEXT NOT NULL,
                        `lastMessagePreview` TEXT NOT NULL,
                        `messageCount` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_conversations_updatedAt` ON `conversations` (`updatedAt`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `messages` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `conversationId` INTEGER NOT NULL,
                        `role` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `inputType` TEXT NOT NULL,
                        `language` TEXT NOT NULL,
                        `hasScreenContext` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        FOREIGN KEY(`conversationId`) REFERENCES `conversations`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_messages_conversationId_timestamp` ON `messages` (`conversationId`, `timestamp`)"
                )

                // 3. Restore preserved rows and remove staging tables
                db.execSQL(
                    """
                    INSERT INTO `conversations`
                        (`id`, `title`, `language`, `modelUsed`, `lastMessagePreview`, `messageCount`, `createdAt`, `updatedAt`)
                    SELECT `id`, `title`, `language`, `modelUsed`, `lastMessagePreview`, `messageCount`, `createdAt`, `updatedAt`
                    FROM `conversations_staging`
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `messages`
                        (`id`, `conversationId`, `role`, `content`, `inputType`, `language`, `hasScreenContext`, `timestamp`)
                    SELECT `id`, `conversationId`, `role`, `content`, `inputType`, `language`, `hasScreenContext`, `timestamp`
                    FROM `messages_staging`
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE IF EXISTS `messages_staging`")
                db.execSQL("DROP TABLE IF EXISTS `conversations_staging`")
            }

            private fun readTableColumns(db: SupportSQLiteDatabase, tableName: String): Set<String> {
                val columns = mutableSetOf<String>()
                db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    if (nameIdx >= 0) {
                        while (cursor.moveToNext()) {
                            cursor.getString(nameIdx)?.let { columns.add(it) }
                        }
                    }
                }
                return columns
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
