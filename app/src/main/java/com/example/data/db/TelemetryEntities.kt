package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "telemetry_records",
    indices = [Index(value = ["timestampMs"])]
)
data class TelemetryRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val batteryTempC: Float,
    val cpuTempC: Float?,
    val skinTempC: Float?,
    val modemTempC: Float?,
    val wattageW: Float,
    val currentMa: Float,
    val voltageMv: Int,
    val batteryPct: Int,
    val isCharging: Boolean,
    val thermalStatusCode: Int,
    val thermalHeadroom30s: Float?,
    val primaryRsrpDbm: Int?,
    val primarySinrDb: Int?,
    val modemHeatRiskScore: Int,
    val peakCpuPercent: Float,
    val topProcessName: String?,
    val activeWakelocksCount: Int,
    val heatCauseKey: String
)

@Entity(
    tableName = "thermal_incidents",
    indices = [Index(value = ["timestampMs"])]
)
data class ThermalIncidentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val peakTempC: Float,
    val endTempC: Float?,
    val wattageStartW: Float,
    val wattageEndW: Float?,
    val coolingVelocityCPerMin: Float?,
    val primaryRootCause: String,
    val riskScore: Int,
    val actionsTakenSummary: String,
    val aiSummary: String? = null
)
