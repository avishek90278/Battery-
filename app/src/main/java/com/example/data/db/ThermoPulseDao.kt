package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ThermoPulseDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelemetry(record: TelemetryRecordEntity)

    @Query("SELECT * FROM telemetry_records WHERE timestampMs >= :sinceMs ORDER BY timestampMs ASC")
    suspend fun getTelemetrySince(sinceMs: Long): List<TelemetryRecordEntity>

    @Query("SELECT * FROM telemetry_records ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentTelemetry(limit: Int = 90): Flow<List<TelemetryRecordEntity>>

    @Query("DELETE FROM telemetry_records WHERE timestampMs < :cutoffMs")
    suspend fun pruneTelemetryBefore(cutoffMs: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIncident(incident: ThermalIncidentEntity): Long

    @Query("SELECT * FROM thermal_incidents ORDER BY timestampMs DESC LIMIT 50")
    fun observeIncidents(): Flow<List<ThermalIncidentEntity>>

    @Query("DELETE FROM thermal_incidents")
    suspend fun clearIncidents()
}
