package com.example.telemetry

import com.example.model.HeatClassification
import com.example.model.HeatRootCause
import com.example.model.PowerBatteryMetrics
import com.example.model.ProcessCpuInfo
import com.example.model.SimRfTelemetry
import com.example.model.WakelockInfo

/**
 * Classifies the live root cause of thermal load using real multi-domain hardware telemetry.
 */
object HeatClassifierEngine {

    fun classify(
        power: PowerBatteryMetrics,
        sims: List<SimRfTelemetry>,
        topProcesses: List<ProcessCpuInfo>,
        wakelocks: List<WakelockInfo>
    ): HeatClassification {
        val maxModemRisk = sims.maxOfOrNull { it.modemHeatRiskScore } ?: 0
        val weakestSim = sims.maxByOrNull { it.modemHeatRiskScore }
        val topUserApp = topProcesses.firstOrNull { it.packageName != null && it.packageName != "com.thermopulse.monitor" }
        val peakCpu = topUserApp?.cpuPercent ?: topProcesses.maxOfOrNull { it.cpuPercent } ?: 0f
        val partialWakelocks = wakelocks.count { it.type.contains("PARTIAL", ignoreCase = true) }

        // 1. Fast-charging thermal load
        if (power.isCharging && (power.wattageW >= 15f || power.chargingType.contains("Fast")) && power.batteryTempC >= 37.5f) {
            return HeatClassification(
                primaryCause = HeatRootCause.FAST_CHARGING,
                confidencePct = 92,
                summary = "Charging at ${"%.1f".format(power.wattageW)}W (${power.chargingType}) is raising battery temperature to ${"%.1f".format(power.batteryTempC)}°C."
            )
        }

        // 2. Modem Overdrive (Weak Signal + elevated draw or poor RSRP/SINR)
        if (maxModemRisk >= 55 && (power.batteryTempC >= 36.0f || power.wattageW >= 2.8f)) {
            val rsrpText = weakestSim?.rsrpDbm?.let { "${it} dBm" } ?: "weak RF"
            return HeatClassification(
                primaryCause = HeatRootCause.MODEM_OVERDRIVE,
                confidencePct = (65 + (maxModemRisk / 3)).coerceAtMost(96),
                summary = "${weakestSim?.carrierName ?: "Cellular"} (${weakestSim?.networkGeneration ?: "RF"}) at $rsrpText is forcing high PA transmit power."
            )
        }

        // 3. CPU / Rogue Process Spike
        if (peakCpu >= 32f && topUserApp != null) {
            return HeatClassification(
                primaryCause = HeatRootCause.CPU_SPIKE,
                confidencePct = (70 + (peakCpu / 3).toInt()).coerceAtMost(95),
                summary = "${topUserApp.appLabel} is consuming ${"%.1f".format(topUserApp.cpuPercent)}% CPU right now.",
                culpritPackage = topUserApp.packageName,
                culpritLabel = topUserApp.appLabel
            )
        }

        // 4. Wakelock / Background Sync Drain
        if (partialWakelocks >= 4 && !power.isCharging && power.wattageW >= 2.2f) {
            val culpritLock = wakelocks.firstOrNull { it.packageName != null }
            return HeatClassification(
                primaryCause = HeatRootCause.WAKELOCK_DRAIN,
                confidencePct = 81,
                summary = "$partialWakelocks active partial wakelocks are preventing deep sleep.",
                culpritPackage = culpritLock?.packageName,
                culpritLabel = culpritLock?.packageName?.substringAfterLast('.')
            )
        }

        // 5. Display / High Brightness Load
        if (power.screenBrightnessPct >= 82 && !power.isCharging && power.wattageW >= 3.0f) {
            return HeatClassification(
                primaryCause = HeatRootCause.DISPLAY_LOAD,
                confidencePct = 78,
                summary = "Display brightness at ${power.screenBrightnessPct}% is driving ${"%.1f".format(power.wattageW)}W draw."
            )
        }

        // Fallback check if warm with moderate modem risk
        if (power.batteryTempC >= 38.0f && maxModemRisk >= 35) {
            return HeatClassification(
                primaryCause = HeatRootCause.MODEM_OVERDRIVE,
                confidencePct = 72,
                summary = "Elevated cellular RF effort (Risk $maxModemRisk/100) contributing to ${"%.1f".format(power.batteryTempC)}°C load."
            )
        }

        return HeatClassification(
            primaryCause = HeatRootCause.BALANCED,
            confidencePct = 95,
            summary = if (power.batteryTempC > 0f) {
                "Thermals balanced at ${"%.1f".format(power.batteryTempC)}°C (${"%.1f".format(power.wattageW)}W)."
            } else {
                "Sampling real hardware telemetry streams."
            }
        )
    }
}
