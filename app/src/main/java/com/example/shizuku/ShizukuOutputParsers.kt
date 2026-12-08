package com.example.shizuku

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.example.model.BatteryStatsDrainSummary
import com.example.model.CoolingDeviceStatus
import com.example.model.ProcessCpuInfo
import com.example.model.ThermalZoneCategory
import com.example.model.ThermalZoneReading
import com.example.model.WakelockInfo

data class ParsedThermalDump(
    val zones: List<ThermalZoneReading>,
    val coolingDevices: List<CoolingDeviceStatus>
)

data class ParsedTelephonySimDump(
    val phoneId: Int,
    val rsrpDbm: Int?,
    val rsrqDb: Int?,
    val sinrDb: Int?,
    val networkGeneration: String?,
    val dataActivity: String?
)

object ShizukuOutputParsers {

    private val tempRegex = Regex(
        """Temperature\{mValue=([-+]?\d+(?:\.\d+)?),\s*mType=(\d+),\s*mName=([^,]+),\s*mStatus=(\d+)\}"""
    )

    private val coolingRegex = Regex(
        """CoolingDevice\{mValue=(\d+),\s*mType=(\d+),\s*mName=([^}]+)\}"""
    )

    private val wakelockLineRegex = Regex(
        """(PARTIAL_WAKE_LOCK|FULL_WAKE_LOCK|SCREEN_DIM_WAKE_LOCK|SCREEN_BRIGHT_WAKE_LOCK|PROXIMITY_SCREEN_OFF_WAKE_LOCK|DOZE_WAKE_LOCK)\s+'([^']+)'(?:\s+ACQ=([^\s]+))?.*?uid=(\d+)(?:.*?WorkSource\{[^}]*([a-zA-Z0-9_.]+))?"""
    )

    private val packageInLineRegex = Regex("""([a-zA-Z][a-zA-Z0-9_]*\.[a-zA-Z0-9_.]+)""")

    fun parseThermalService(raw: String): ParsedThermalDump {
        if (raw.isBlank() || raw.startsWith("ERROR:")) {
            return ParsedThermalDump(emptyList(), emptyList())
        }
        val zones = mutableListOf<ThermalZoneReading>()
        val cooling = mutableListOf<CoolingDeviceStatus>()

        val currentSection = raw.substringAfter("Current temperatures from HAL:", raw)
            .substringBefore("Current cooling devices from HAL:")
        val searchZones = if (currentSection.isNotBlank()) currentSection else raw

        tempRegex.findAll(searchZones).forEach { m ->
            val value = m.groupValues[1].toFloatOrNull() ?: return@forEach
            val typeCode = m.groupValues[2].toIntOrNull() ?: -1
            val name = m.groupValues[3].trim()
            val statusCode = m.groupValues[4].toIntOrNull() ?: 0
            if (value in -20f..130f) {
                val category = classifyThermalZone(typeCode, name)
                zones += ThermalZoneReading(
                    name = name,
                    category = category,
                    temperatureC = value,
                    throttlingStatus = thermalStatusCodeToLabel(statusCode)
                )
            }
        }

        val dedupedZones = zones
            .groupBy { it.name.lowercase() }
            .values
            .map { group -> group.maxByOrNull { it.temperatureC }!! }
            .sortedWith(compareBy<ThermalZoneReading> { it.category.ordinal }.thenByDescending { it.temperatureC })

        coolingRegex.findAll(raw).forEach { m ->
            val throttleVal = m.groupValues[1].toLongOrNull() ?: 0L
            val typeCode = m.groupValues[2].toIntOrNull() ?: -1
            val name = m.groupValues[3].trim()
            cooling += CoolingDeviceStatus(
                name = name,
                type = coolingTypeCodeToLabel(typeCode),
                throttleValue = throttleVal
            )
        }

        return ParsedThermalDump(
            zones = dedupedZones,
            coolingDevices = cooling.distinctBy { it.name }.sortedByDescending { it.throttleValue }
        )
    }

    fun parseTopProcesses(raw: String, packageManager: PackageManager): List<ProcessCpuInfo> {
        if (raw.isBlank() || raw.startsWith("ERROR:")) return emptyList()
        val results = mutableListOf<ProcessCpuInfo>()

        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() ||
                trimmed.startsWith("Tasks:") ||
                trimmed.startsWith("Mem:") ||
                trimmed.startsWith("Swap:") ||
                trimmed.startsWith("PID") ||
                trimmed.contains("%cpu") ||
                trimmed.startsWith("400%cpu") ||
                trimmed.startsWith("800%cpu")
            ) {
                return@forEach
            }
            val tokens = trimmed.split(Regex("\\s+"))
            if (tokens.size < 4) return@forEach
            val pid = tokens[0].toIntOrNull() ?: return@forEach

            // Support both `-o PID,NAME,%CPU,%MEM,RES` and default toybox top columns
            val (name, cpuPct, memPct, resStr) = if (tokens.size >= 5 && tokens[2].toFloatOrNull() != null) {
                Quad(
                    tokens[1],
                    tokens[2].toFloatOrNull() ?: 0f,
                    tokens[3].toFloatOrNull() ?: 0f,
                    tokens[4]
                )
            } else if (tokens.size >= 11) {
                // Default Android toybox top: PID USER PR NI VIRT RES SHR S %CPU %MEM TIME+ ARGS
                Quad(
                    tokens.drop(11).joinToString(" ").ifBlank { tokens.last() },
                    tokens.getOrNull(8)?.toFloatOrNull() ?: 0f,
                    tokens.getOrNull(9)?.toFloatOrNull() ?: 0f,
                    tokens.getOrNull(5) ?: "--"
                )
            } else {
                return@forEach
            }

            val cleanName = name.substringBefore(':').trim()
            val candidatePkg = if (cleanName.contains('.') && !cleanName.startsWith("[")) cleanName else null
            var appLabel = cleanName
            var isUserApp = false

            if (candidatePkg != null) {
                try {
                    val info = packageManager.getApplicationInfo(candidatePkg, 0)
                    appLabel = packageManager.getApplicationLabel(info).toString()
                    isUserApp = (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0
                } catch (_: Throwable) {
                    appLabel = candidatePkg.substringAfterLast('.')
                }
            }

            results += ProcessCpuInfo(
                pid = pid,
                processName = name,
                packageName = candidatePkg,
                appLabel = appLabel,
                cpuPercent = cpuPct.coerceAtLeast(0f),
                memPercent = memPct.coerceAtLeast(0f),
                ramDisplay = resStr,
                isUserApp = isUserApp
            )
        }

        return results.sortedByDescending { it.cpuPercent }.take(15)
    }

    fun parsePowerWakelocks(raw: String, packageManager: PackageManager): List<WakelockInfo> {
        if (raw.isBlank() || raw.startsWith("ERROR:")) return emptyList()
        val list = mutableListOf<WakelockInfo>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            val match = wakelockLineRegex.find(trimmed)
            if (match != null) {
                val type = match.groupValues[1]
                val tag = match.groupValues[2]
                val duration = match.groupValues[3].ifBlank { "Active" }
                val uid = match.groupValues[4].toIntOrNull()
                val explicitPkg = match.groupValues[5].takeIf { it.contains('.') }
                val resolvedPkg = explicitPkg ?: uid?.let { u ->
                    try {
                        packageManager.getPackagesForUid(u)?.firstOrNull()
                    } catch (_: Throwable) {
                        null
                    }
                } ?: packageInLineRegex.find(tag)?.groupValues?.getOrNull(1)

                list += WakelockInfo(
                    tag = tag,
                    type = type.removeSuffix("_WAKE_LOCK"),
                    packageName = resolvedPkg,
                    uid = uid,
                    durationLabel = duration
                )
            }
        }
        return list.distinctBy { "${it.type}:${it.tag}:${it.uid}" }
    }

    fun parseBatteryStatsSummary(raw: String, activeWakelockCount: Int): BatteryStatsDrainSummary {
        if (raw.isBlank() || raw.startsWith("ERROR:")) {
            return BatteryStatsDrainSummary(partialWakelockCount = activeWakelockCount)
        }
        var radioActive = "Unavailable"
        var deepDoze = "Unavailable"
        var screenOn = "Unavailable"

        raw.lineSequence().forEach { line ->
            when {
                line.contains("Mobile radio active time:") -> {
                    radioActive = line.substringAfter("Mobile radio active time:").trim()
                }
                line.contains("Deep doze time:") -> {
                    deepDoze = line.substringAfter("Deep doze time:").trim()
                }
                line.contains("Screen on:") && screenOn == "Unavailable" -> {
                    screenOn = line.substringAfter("Screen on:").trim()
                }
            }
        }

        return BatteryStatsDrainSummary(
            mobileRadioActiveLabel = radioActive,
            deepDozeLabel = deepDoze,
            screenOnDrainLabel = screenOn,
            partialWakelockCount = activeWakelockCount
        )
    }

    fun parseBatteryCycleCount(raw: String): Int? {
        if (raw.isBlank() || raw.startsWith("ERROR:")) return null
        val match = Regex("""(?i)(?:cycle\s*count|mCycleCount|Charge counter cycles)\s*[:=]\s*(\d+)""")
            .find(raw)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    fun parseTelephonyDump(raw: String): Map<Int, ParsedTelephonySimDump> {
        if (raw.isBlank() || raw.startsWith("ERROR:")) return emptyMap()
        val result = mutableMapOf<Int, ParsedTelephonySimDump>()
        var currentPhoneId = 0
        var rsrp: Int? = null
        var rsrq: Int? = null
        var sinr: Int? = null
        var gen: String? = null
        var dataActivity: String? = null

        fun flush() {
            if (rsrp != null || rsrq != null || sinr != null || gen != null) {
                result[currentPhoneId] = ParsedTelephonySimDump(
                    phoneId = currentPhoneId,
                    rsrpDbm = rsrp,
                    rsrqDb = rsrq,
                    sinrDb = sinr,
                    networkGeneration = gen,
                    dataActivity = dataActivity
                )
            }
        }

        raw.lineSequence().forEach { line ->
            val phoneMatch = Regex("""Phone Id=(\d+)""").find(line)
            if (phoneMatch != null) {
                flush()
                currentPhoneId = phoneMatch.groupValues[1].toIntOrNull() ?: 0
                rsrp = null
                rsrq = null
                sinr = null
                gen = null
                dataActivity = null
            }
            if (line.contains("mSignalStrength=")) {
                // Prefer 5G NR ssRsrp if valid, else LTE rsrp
                val nrRsrp = Regex("""ssRsrp=(-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in -145..-40 }
                val lteRsrp = Regex("""\brsrp=(-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in -145..-40 }
                rsrp = nrRsrp ?: lteRsrp ?: rsrp

                val nrRsrq = Regex("""ssRsrq=(-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in -35..0 }
                val lteRsrq = Regex("""\brsrq=(-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in -35..0 }
                rsrq = nrRsrq ?: lteRsrq ?: rsrq

                val nrSinr = Regex("""ssSinr=(-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in -30..45 }
                val lteSinr = Regex("""rssnr=(-?\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in -30..45 }
                sinr = nrSinr ?: lteSinr ?: sinr
            }
            if (line.contains("overrideNetwork=")) {
                val override = Regex("""overrideNetwork=([A-Z0-9_]+)""").find(line)?.groupValues?.get(1)
                gen = when (override) {
                    "NR_NSA", "NR_NSA_MMWAVE", "NR_ADVANCED" -> "5G NR"
                    "LTE_CA", "LTE_ADVANCED_PRO" -> "LTE_CA"
                    else -> gen
                }
            }
            if (line.contains("mDataActivity=")) {
                val act = Regex("""mDataActivity=(\d+)""").find(line)?.groupValues?.get(1)?.toIntOrNull()
                dataActivity = when (act) {
                    1 -> "RX"
                    2 -> "TX"
                    3 -> "RX/TX"
                    4 -> "DORMANT"
                    else -> "IDLE"
                }
            }
        }
        flush()
        return result
    }

    private fun classifyThermalZone(typeCode: Int, name: String): ThermalZoneCategory {
        val lower = name.lowercase()
        return when {
            typeCode == 0 || lower.contains("cpu") || lower.contains("tsens_tz") || lower.contains("cluster") -> ThermalZoneCategory.CPU
            typeCode == 1 || lower.contains("gpu") || lower.contains("gpuss") -> ThermalZoneCategory.GPU
            typeCode == 2 || lower.contains("batt") -> ThermalZoneCategory.BATTERY
            typeCode == 3 || lower.contains("skin") || lower.contains("quiet_therm") || lower.contains("xo_therm") -> ThermalZoneCategory.SKIN
            typeCode == 5 || lower.contains("modem") || lower.contains("pa_therm") || lower.contains("rf") || lower.contains("mdm") -> ThermalZoneCategory.MODEM
            typeCode == 6 || lower.contains("chg") || lower.contains("charger") || lower.contains("usb") -> ThermalZoneCategory.CHARGER
            else -> ThermalZoneCategory.OTHER
        }
    }

    private fun thermalStatusCodeToLabel(code: Int): String = when (code) {
        0 -> "NONE"
        1 -> "LIGHT"
        2 -> "MODERATE"
        3 -> "SEVERE"
        4 -> "CRITICAL"
        5 -> "EMERGENCY"
        6 -> "SHUTDOWN"
        else -> "UNKNOWN"
    }

    private fun coolingTypeCodeToLabel(code: Int): String = when (code) {
        0 -> "FAN"
        1 -> "BATTERY"
        2 -> "CPU"
        3 -> "GPU"
        4 -> "MODEM"
        5 -> "NPU"
        6 -> "COMPONENT"
        else -> "COOLER"
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
