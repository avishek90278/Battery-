package com.example.telemetry

import android.content.Context
import com.example.data.db.TelemetryRecordEntity
import com.example.data.db.ThermoPulseDao
import com.example.model.BatteryStatsDrainSummary
import com.example.model.ChartSamplePoint
import com.example.model.CoolingDeviceStatus
import com.example.model.ProcessCpuInfo
import com.example.model.TelemetrySnapshot
import com.example.model.ThermalZoneCategory
import com.example.model.ThermalZoneReading
import com.example.model.WakelockInfo
import com.example.shizuku.ParsedTelephonySimDump
import com.example.shizuku.ShizukuBridgeManager
import com.example.shizuku.ShizukuOutputParsers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Single source of truth for real-time hardware telemetry streams.
 * Combines standard Android sensors (1.5s cadence) with Shizuku UID 2000 dumps (3s cadence)
 * and persists 5-second rolling snapshots to Room DB.
 */
class TelemetryRepository(
    private val context: Context,
    private val shizukuBridge: ShizukuBridgeManager,
    private val dao: ThermoPulseDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val batteryCollector = BatteryPowerCollector(context)
    private val cellularWifiCollector = CellularWifiCollector(context)

    private val _snapshot = MutableStateFlow(TelemetrySnapshot())
    val snapshot: StateFlow<TelemetrySnapshot> = _snapshot.asStateFlow()

    private val _chartHistory = MutableStateFlow<List<ChartSamplePoint>>(emptyList())
    val chartHistory: StateFlow<List<ChartSamplePoint>> = _chartHistory.asStateFlow()

    private var samplingJob: Job? = null

    // Cached Shizuku & heavy stats between ticks
    private var cachedZones: List<ThermalZoneReading> = emptyList()
    private var cachedCooling: List<CoolingDeviceStatus> = emptyList()
    private var cachedProcesses: List<ProcessCpuInfo> = emptyList()
    private var cachedWakelocks: List<WakelockInfo> = emptyList()
    private var cachedDrainSummary: BatteryStatsDrainSummary = BatteryStatsDrainSummary()
    private var cachedCycleCount: Int? = null
    private var cachedTelephonyDump: Map<Int, ParsedTelephonySimDump> = emptyMap()
    private var cachedTopMobileDataApps = emptyList<com.example.model.AppNetworkUsage>()

    fun startSampling() {
        if (samplingJob?.isActive == true) return
        shizukuBridge.initialize()
        samplingJob = scope.launch {
            var tick = 0L
            var lastDbWriteMs = 0L
            var lastPruneMs = 0L

            // Seed chart from recent Room history if available
            runCatching {
                val recent = dao.getTelemetrySince(System.currentTimeMillis() - 10 * 60 * 1000L)
                if (recent.isNotEmpty()) {
                    _chartHistory.value = recent.takeLast(90).map { rec ->
                        ChartSamplePoint(
                            timestampMs = rec.timestampMs,
                            batteryTempC = rec.batteryTempC,
                            cpuTempC = rec.cpuTempC,
                            wattageW = rec.wattageW,
                            rsrpDbm = rec.primaryRsrpDbm
                        )
                    }
                }
            }

            while (isActive) {
                val now = System.currentTimeMillis()
                val shizukuActive = shizukuBridge.status.value.isPrivilegedActive

                // Every 2 ticks (~3s), refresh Shizuku privileged dumps if connected
                if (shizukuActive && tick % 2L == 0L) {
                    val thermalRaw = shizukuBridge.getThermalDump()
                    val parsedThermal = ShizukuOutputParsers.parseThermalService(thermalRaw)
                    if (parsedThermal.zones.isNotEmpty()) cachedZones = parsedThermal.zones
                    if (parsedThermal.coolingDevices.isNotEmpty()) cachedCooling = parsedThermal.coolingDevices

                    val topRaw = shizukuBridge.getTopProcessesRaw()
                    val parsedProcs = ShizukuOutputParsers.parseTopProcesses(topRaw, context.packageManager)
                    if (parsedProcs.isNotEmpty()) cachedProcesses = parsedProcs

                    val powerRaw = shizukuBridge.getPowerDump()
                    cachedWakelocks = ShizukuOutputParsers.parsePowerWakelocks(powerRaw, context.packageManager)

                    val telephonyRaw = shizukuBridge.getTelephonyDump()
                    if (telephonyRaw.isNotBlank()) {
                        cachedTelephonyDump = ShizukuOutputParsers.parseTelephonyDump(telephonyRaw)
                    }

                    // Heavier dumps every ~15 seconds
                    if (tick % 10L == 0L) {
                        val statsRaw = shizukuBridge.getBatteryStatsSummaryRaw()
                        cachedDrainSummary = ShizukuOutputParsers.parseBatteryStatsSummary(
                            statsRaw,
                            cachedWakelocks.size
                        )
                        val batteryRaw = shizukuBridge.getBatteryDump()
                        cachedCycleCount = ShizukuOutputParsers.parseBatteryCycleCount(batteryRaw)
                    }
                } else if (!shizukuActive) {
                    cachedZones = emptyList()
                    cachedCooling = emptyList()
                    cachedProcesses = emptyList()
                    cachedWakelocks = emptyList()
                    cachedTelephonyDump = emptyMap()
                }

                // Refresh mobile data usage every ~20 seconds
                if (tick % 14L == 0L) {
                    cachedTopMobileDataApps = cellularWifiCollector.collectTopMobileDataApps()
                }

                val power = batteryCollector.collect(cycleCountFromShizuku = cachedCycleCount)
                val peakCpu = cachedProcesses.maxOfOrNull { it.cpuPercent } ?: 0f
                val sims = cellularWifiCollector.collectSimTelemetry(
                    currentWattageW = power.wattageW,
                    peakCpuPercent = peakCpu,
                    shizukuDump = cachedTelephonyDump
                )
                val wifi = cellularWifiCollector.collectWifiTelemetry()
                val classification = HeatClassifierEngine.classify(
                    power = power,
                    sims = sims,
                    topProcesses = cachedProcesses,
                    wakelocks = cachedWakelocks
                )
                val maxModemRisk = sims.maxOfOrNull { it.modemHeatRiskScore } ?: 0

                val nextSnapshot = TelemetrySnapshot(
                    timestampMs = now,
                    power = power,
                    thermalZones = cachedZones,
                    coolingDevices = cachedCooling,
                    sims = sims,
                    wifi = wifi,
                    topMobileDataApps = cachedTopMobileDataApps,
                    topProcesses = cachedProcesses,
                    activeWakelocks = cachedWakelocks,
                    drainSummary = cachedDrainSummary,
                    heatClassification = classification,
                    peakCpuPercent = peakCpu,
                    maxModemHeatRisk = maxModemRisk
                )
                _snapshot.value = nextSnapshot

                // Append to live chart ring buffer (keep 90 samples)
                val cpuTemp = cachedZones.firstOrNull { it.category == ThermalZoneCategory.CPU }?.temperatureC
                val point = ChartSamplePoint(
                    timestampMs = now,
                    batteryTempC = power.batteryTempC,
                    cpuTempC = cpuTemp,
                    wattageW = power.wattageW,
                    rsrpDbm = nextSnapshot.primaryRsrpDbm
                )
                val updatedHistory = (_chartHistory.value + point).takeLast(90)
                _chartHistory.value = updatedHistory

                // Persist to Room every 5 seconds
                if (now - lastDbWriteMs >= 5_000L) {
                    lastDbWriteMs = now
                    val skinTemp = cachedZones.firstOrNull { it.category == ThermalZoneCategory.SKIN }?.temperatureC
                    val modemTemp = cachedZones.firstOrNull { it.category == ThermalZoneCategory.MODEM }?.temperatureC
                    runCatching {
                        dao.insertTelemetry(
                            TelemetryRecordEntity(
                                timestampMs = now,
                                batteryTempC = power.batteryTempC,
                                cpuTempC = cpuTemp,
                                skinTempC = skinTemp,
                                modemTempC = modemTemp,
                                wattageW = power.wattageW,
                                currentMa = power.instantCurrentMa,
                                voltageMv = power.voltageMv,
                                batteryPct = power.batteryLevelPct,
                                isCharging = power.isCharging,
                                thermalStatusCode = power.thermalStatusCode,
                                thermalHeadroom30s = power.thermalHeadroom30s,
                                primaryRsrpDbm = nextSnapshot.primaryRsrpDbm,
                                primarySinrDb = sims.firstOrNull()?.sinrDb,
                                modemHeatRiskScore = maxModemRisk,
                                peakCpuPercent = peakCpu,
                                topProcessName = cachedProcesses.firstOrNull()?.appLabel,
                                activeWakelocksCount = cachedWakelocks.size,
                                heatCauseKey = classification.primaryCause.name
                            )
                        )
                    }
                }

                // Prune records older than 24 hours every 10 minutes
                if (now - lastPruneMs >= 600_000L) {
                    lastPruneMs = now
                    runCatching { dao.pruneTelemetryBefore(now - 24L * 60L * 60L * 1000L) }
                }

                tick++
                delay(1_500L)
            }
        }
    }

    suspend fun forceRefreshShizukuNow() {
        if (!shizukuBridge.status.value.isPrivilegedActive) return
        val topRaw = shizukuBridge.getTopProcessesRaw()
        cachedProcesses = ShizukuOutputParsers.parseTopProcesses(topRaw, context.packageManager)
        val powerRaw = shizukuBridge.getPowerDump()
        cachedWakelocks = ShizukuOutputParsers.parsePowerWakelocks(powerRaw, context.packageManager)
        val current = _snapshot.value
        _snapshot.value = current.copy(
            topProcesses = cachedProcesses,
            activeWakelocks = cachedWakelocks,
            peakCpuPercent = cachedProcesses.maxOfOrNull { it.cpuPercent } ?: 0f
        )
    }

    fun hasUsageStatsPermission(): Boolean = cellularWifiCollector.hasUsageStatsPermission()
}
