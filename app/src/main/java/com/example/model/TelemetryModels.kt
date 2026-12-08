package com.example.model

enum class ThermoPulseTab(val label: String) {
    PULSE("Pulse"),
    MODEM("Modem"),
    PROCESSES("Processes"),
    COOLER("Cooler"),
    AI_DOCTOR("AI Doctor")
}

enum class ShizukuConnectionState {
    NOT_INSTALLED,
    STOPPED,
    PERMISSION_REQUIRED,
    CONNECTING,
    CONNECTED
}

data class ShizukuStatus(
    val state: ShizukuConnectionState = ShizukuConnectionState.STOPPED,
    val remoteUid: Int = -1,
    val lastError: String? = null
) {
    val isPrivilegedActive: Boolean
        get() = state == ShizukuConnectionState.CONNECTED && remoteUid >= 0
}

enum class ThermalZoneCategory(val displayName: String) {
    CPU("CPU"),
    GPU("GPU"),
    SKIN("SKIN"),
    MODEM("MODEM"),
    BATTERY("BATTERY"),
    CHARGER("CHARGER"),
    OTHER("SENSOR")
}

data class ThermalZoneReading(
    val name: String,
    val category: ThermalZoneCategory,
    val temperatureC: Float,
    val throttlingStatus: String = "NONE"
)

data class CoolingDeviceStatus(
    val name: String,
    val type: String,
    val throttleValue: Long
)

data class PowerBatteryMetrics(
    val batteryTempC: Float = 0f,
    val voltageMv: Int = 0,
    val instantCurrentMa: Float = 0f,
    val averageCurrentMa: Float = 0f,
    val wattageW: Float = 0f,
    val isCharging: Boolean = false,
    val chargingType: String = "Discharging",
    val batteryLevelPct: Int = 0,
    val chargeCounterMah: Int = 0,
    val healthLabel: String = "Unknown",
    val cycleCount: Int? = null,
    val screenOnDrainPctPerHr: Float? = null,
    val screenOffDrainPctPerHr: Float? = null,
    val thermalStatusCode: Int = 0,
    val thermalStatusLabel: String = "NONE",
    val thermalHeadroom30s: Float? = null,
    val screenBrightnessPct: Int = 0,
    val isLowPowerMode: Boolean = false
)

data class SimRfTelemetry(
    val slotIndex: Int,
    val subscriptionId: Int,
    val carrierName: String,
    val networkGeneration: String,
    val rsrpDbm: Int?,
    val rsrqDb: Int?,
    val sinrDb: Int?,
    val dataActivity: String,
    val handoffsLast5Min: Int,
    val modemHeatRiskScore: Int,
    val isActiveDataSim: Boolean
)

data class WifiTelemetry(
    val isConnected: Boolean = false,
    val ssid: String = "Not Connected",
    val rssiDbm: Int = 0,
    val frequencyMhz: Int = 0,
    val bandLabel: String = "--",
    val linkSpeedMbps: Int = 0
)

data class AppNetworkUsage(
    val packageName: String,
    val appName: String,
    val foregroundBytes: Long,
    val backgroundBytes: Long
) {
    val totalBytes: Long get() = foregroundBytes + backgroundBytes
}

data class ProcessCpuInfo(
    val pid: Int,
    val processName: String,
    val packageName: String?,
    val appLabel: String,
    val cpuPercent: Float,
    val memPercent: Float,
    val ramDisplay: String,
    val isUserApp: Boolean
)

data class WakelockInfo(
    val tag: String,
    val type: String,
    val packageName: String?,
    val uid: Int?,
    val durationLabel: String
)

data class BatteryStatsDrainSummary(
    val mobileRadioActiveLabel: String = "Unavailable",
    val deepDozeLabel: String = "Unavailable",
    val screenOnDrainLabel: String = "Unavailable",
    val partialWakelockCount: Int = 0
)

enum class HeatRootCause(val title: String, val shortBadge: String) {
    BALANCED("Thermal Equilibrium", "Nominal"),
    MODEM_OVERDRIVE("Modem Overdrive (Weak Signal)", "Modem Overdrive"),
    CPU_SPIKE("CPU / Rogue Process Spike", "CPU Spike"),
    WAKELOCK_DRAIN("Wakelock / Background Sync Drain", "Wakelock Drain"),
    DISPLAY_LOAD("Display / High Brightness Load", "Display Load"),
    FAST_CHARGING("Fast-Charging Thermal Load", "Fast Charge Load")
}

data class HeatClassification(
    val primaryCause: HeatRootCause = HeatRootCause.BALANCED,
    val confidencePct: Int = 100,
    val summary: String = "Device thermal envelope is balanced.",
    val culpritPackage: String? = null,
    val culpritLabel: String? = null
)

data class ChartSamplePoint(
    val timestampMs: Long,
    val batteryTempC: Float,
    val cpuTempC: Float?,
    val wattageW: Float,
    val rsrpDbm: Int?
)

data class TelemetrySnapshot(
    val timestampMs: Long = System.currentTimeMillis(),
    val power: PowerBatteryMetrics = PowerBatteryMetrics(),
    val thermalZones: List<ThermalZoneReading> = emptyList(),
    val coolingDevices: List<CoolingDeviceStatus> = emptyList(),
    val sims: List<SimRfTelemetry> = emptyList(),
    val wifi: WifiTelemetry = WifiTelemetry(),
    val topMobileDataApps: List<AppNetworkUsage> = emptyList(),
    val topProcesses: List<ProcessCpuInfo> = emptyList(),
    val activeWakelocks: List<WakelockInfo> = emptyList(),
    val drainSummary: BatteryStatsDrainSummary = BatteryStatsDrainSummary(),
    val heatClassification: HeatClassification = HeatClassification(),
    val peakCpuPercent: Float = 0f,
    val maxModemHeatRisk: Int = 0
) {
    val headlineTempC: Float
        get() = thermalZones.firstOrNull { it.category == ThermalZoneCategory.CPU }?.temperatureC
            ?.takeIf { it > 10f && it < 110f }
            ?: power.batteryTempC

    val primaryRsrpDbm: Int?
        get() = sims.firstOrNull { it.isActiveDataSim }?.rsrpDbm ?: sims.firstOrNull()?.rsrpDbm
}

data class CooldownStep(
    val id: String,
    val label: String,
    val detail: String,
    val status: CooldownStepStatus = CooldownStepStatus.PENDING
)

enum class CooldownStepStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    SKIPPED,
    FAILED
}

data class CooldownSessionState(
    val isActive: Boolean = false,
    val isCompleted: Boolean = false,
    val startTimeMs: Long = 0L,
    val startTempC: Float = 0f,
    val currentTempC: Float = 0f,
    val targetTempC: Float = 36.0f,
    val startWattageW: Float = 0f,
    val currentWattageW: Float = 0f,
    val coolingVelocityCPerMin: Float = 0f,
    val appliedLowPowerMode: Boolean = false,
    val appliedDeepDoze: Boolean = false,
    val stoppedPackages: List<String> = emptyList(),
    val steps: List<CooldownStep> = emptyList(),
    val statusMessage: String = ""
)

enum class AiActionType {
    FORCE_STOP_PACKAGE,
    RESTRICT_PACKAGE,
    OPEN_MOBILE_NETWORK_SETTINGS,
    START_TURBO_COOLDOWN,
    OPEN_DISPLAY_SETTINGS,
    OPEN_BATTERY_SETTINGS
}

data class AiActionItem(
    val title: String,
    val description: String,
    val actionType: AiActionType,
    val targetPackage: String? = null
)

data class AiDiagnosisResult(
    val timestampMs: Long,
    val engineLabel: String,
    val primaryRootCause: String,
    val thermalRiskScore: Int,
    val summary: String,
    val hardwareBreakdown: List<String>,
    val actions: List<AiActionItem>
)

sealed interface AiDiagnosisUiState {
    data object Idle : AiDiagnosisUiState
    data class Loading(val stage: String) : AiDiagnosisUiState
    data class Success(val result: AiDiagnosisResult) : AiDiagnosisUiState
    data class Error(val message: String, val fallbackResult: AiDiagnosisResult? = null) : AiDiagnosisUiState
}

data class UserSettings(
    val autoGuardEnabled: Boolean = true,
    val autoGuardTempThresholdC: Float = 41.0f,
    val autoGuardThermalStatusThreshold: Int = 2, // THERMAL_STATUS_MODERATE
    val autoGuardAutoMitigate: Boolean = false, // Default: high-priority alert with 1-tap Cooldown action
    val targetCooldownTempC: Float = 36.0f,
    val selectedGeminiModel: String = "gemini-2.5-flash",
    val floatingHudEnabled: Boolean = false,
    val restrictedPackages: Set<String> = emptySet()
)

data class PermissionChecklistState(
    val shizukuStatus: ShizukuStatus = ShizukuStatus(),
    val hasUsageStats: Boolean = false,
    val hasPhoneState: Boolean = false,
    val hasFineLocation: Boolean = false,
    val hasPostNotifications: Boolean = false,
    val hasWriteSettings: Boolean = false,
    val hasOverlayPermission: Boolean = false
) {
    val grantedCount: Int
        get() = listOf(
            shizukuStatus.isPrivilegedActive,
            hasUsageStats,
            hasPhoneState,
            hasFineLocation,
            hasPostNotifications,
            hasWriteSettings,
            hasOverlayPermission
        ).count { it }

    val totalCount: Int = 7
    val isAllReady: Boolean get() = grantedCount == totalCount
}
