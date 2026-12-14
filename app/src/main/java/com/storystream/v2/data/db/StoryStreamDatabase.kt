package com.storystream.v2.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class RoomTypeConverters {
    @TypeConverter
    fun fromSourceType(value: SourceType): String = value.name

    @TypeConverter
    fun toSourceType(value: String): SourceType = SourceType.valueOf(value)

    @TypeConverter
    fun fromAudioStatus(value: ChapterAudioStatus): String = value.name

    @TypeConverter
    fun toAudioStatus(value: String): ChapterAudioStatus = ChapterAudioStatus.valueOf(value)
}

/** Adds the browser tables. The SQL has to match what Room generates for the entities. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `site_profiles` (`id` TEXT NOT NULL, `host` TEXT NOT NULL, " +
                "`name` TEXT NOT NULL, `contentSelector` TEXT NOT NULL, `nextChapterSelector` TEXT, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_site_profiles_host` ON `site_profiles` (`host`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `browser_entries` (`id` TEXT NOT NULL, `url` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `isBookmark` INTEGER NOT NULL, `lastVisitedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_browser_entries_url` ON `browser_entries` (`url`)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_browser_entries_isBookmark_lastVisitedAt` " +
                "ON `browser_entries` (`isBookmark`, `lastVisitedAt`)",
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE chapters ADD COLUMN isManuallyEdited INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `pronunciation_rules` (`id` TEXT NOT NULL, `bookId` TEXT, " +
                "`pattern` TEXT NOT NULL, `replacement` TEXT NOT NULL, `isRegex` INTEGER NOT NULL, " +
                "`ignoreCase` INTEGER NOT NULL, `wholeWord` INTEGER NOT NULL, `isEnabled` INTEGER NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_pronunciation_rules_bookId` ON `pronunciation_rules` (`bookId`)",
        )
    }
}

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        SiteProfileEntity::class,
        BrowserEntryEntity::class,
        PronunciationRuleEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
@TypeConverters(RoomTypeConverters::class)
abstract class StoryStreamDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

    abstract fun chapterDao(): ChapterDao

    abstract fun siteProfileDao(): SiteProfileDao

    abstract fun browserEntryDao(): BrowserEntryDao

    abstract fun pronunciationRuleDao(): PronunciationRuleDao

    companion object {
        private const val NAME = "storystream.db"

        fun build(context: Context): StoryStreamDatabase =
            Room.databaseBuilder(context.applicationContext, StoryStreamDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}
