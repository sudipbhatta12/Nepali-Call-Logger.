package com.calllogger.nepali.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Room database for storing call recordings and their transcription data.
 */
@Database(
    entities = [CallRecording::class],
    version = 2,
    exportSchema = false
)
@androidx.room.TypeConverters(Converters::class)
abstract class CallDatabase : RoomDatabase() {

    abstract fun callRecordingDao(): CallRecordingDao

    companion object {
        @Volatile
        private var INSTANCE: CallDatabase? = null

        /**
         * Get singleton database instance
         */
        fun getDatabase(context: Context): CallDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CallDatabase::class.java,
                    "call_logger_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
