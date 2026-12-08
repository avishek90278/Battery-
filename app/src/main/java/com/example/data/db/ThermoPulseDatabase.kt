package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TelemetryRecordEntity::class, ThermalIncidentEntity::class],
    version = 1,
    exportSchema = false
)
abstract class ThermoPulseDatabase : RoomDatabase() {
    abstract fun dao(): ThermoPulseDao

    companion object {
        @Volatile
        private var INSTANCE: ThermoPulseDatabase? = null

        fun getInstance(context: Context): ThermoPulseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ThermoPulseDatabase::class.java,
                    "thermopulse_telemetry.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
