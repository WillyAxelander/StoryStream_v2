package com.storystream.v2.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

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

@Database(entities = [BookEntity::class, ChapterEntity::class], version = 1, exportSchema = false)
@TypeConverters(RoomTypeConverters::class)
abstract class StoryStreamDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

    abstract fun chapterDao(): ChapterDao

    companion object {
        private const val NAME = "storystream.db"

        fun build(context: Context): StoryStreamDatabase =
            Room.databaseBuilder(context.applicationContext, StoryStreamDatabase::class.java, NAME).build()
    }
}
