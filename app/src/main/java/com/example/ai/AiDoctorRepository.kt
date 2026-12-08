package com.example.ai

import com.example.data.db.TelemetryRecordEntity
import com.example.data.db.ThermoPulseDao
import com.example.model.AiActionItem
import com.example.model.AiActionType
import com.example.model.AiDiagnosisResult
import com.example.model.HeatRootCause
import com.example.model.TelemetrySnapshot
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

class AiDoctorRepository(
    private val dao: ThermoPulseDao
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val api: GeminiRestApi = Retrofit.Builder()
        .baseUrl("https://generativelanguage.googleapis.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GeminiRestApi::class.java)

    suspend fun runDiagnosis(
        snapshot: TelemetrySnapshot,
        apiKey: String,
        model: String
    ): Result<AiDiagnosisResult> = withContext(Dispatchers.IO) {
        val sinceMs = System.currentTimeMillis() - 15L * 60L * 1000L
        val history = runCatching { dao.getTelemetrySince(sinceMs) }.getOrDefault(emptyList())

        if (apiKey.isBlank()) {
            return@withContext Result.success(runOfflineHeuristicEngine(snapshot, history))
        }

        val telemetryJson = buildTelemetryPromptJson(snapshot, history)
        val prompt = """
You are ThermoPulse AI, a Principal Android Thermal, Power, and Cellular RF Systems Engineer.
Analyze this real 15-minute Android hardware telemetry snapshot (JSON below) and diagnose the EXACT root cause of current thermal or battery load.
Distinguish clearly between weak-signal cellular modem PA overdrive (RSRP < -110 dBm / SINR < 0 dB / handoffs), specific rogue app CPU% spikes, partial wakelocks, high display brightness, or fast charging.

Return ONLY valid JSON matching this exact schema:
{
  "primaryRootCause": "concise root cause title",
  "thermalRiskScore": 1-10 integer,
  "summary": "2-3 crisp technical sentences citing real numbers from the snapshot",
  "hardwareBreakdown": ["bullet 1 with exact reading", "bullet 2", "bullet 3"],
  "recommendedActions": [
    {
      "title": "short button label",
      "description": "why this helps",
      "actionType": "FORCE_STOP_PACKAGE | RESTRICT_PACKAGE | OPEN_MOBILE_NETWORK_SETTINGS | START_TURBO_COOLDOWN | OPEN_DISPLAY_SETTINGS | OPEN_BATTERY_SETTINGS",
      "targetPackage": "exact package name from topProcesses or wakelocks if applicable, else null"
    }
  ]
}

TELEMETRY_JSON:
$telemetryJson
        """.trimIndent()

        try {
            val response = api.generateContent(
                model = model,
                apiKey = apiKey,
                request = GeminiGenerateRequest(
                    contents = listOf(GeminiContent(parts = listOf(GeminiPart(text = prompt)))),
                    generationConfig = GeminiGenerationConfig(
                        temperature = 0.2,
                        responseMimeType = "application/json"
                    )
                )
            )
            val rawJson = response.candidates
                ?.firstOrNull()
                ?.content
                ?.parts
                ?.firstOrNull()
                ?.text
                ?.trim()
                ?.removePrefix("```json")
                ?.removePrefix("```")
                ?.removeSuffix("```")
                ?.trim()
                ?: throw IllegalStateException("Empty Gemini response")

            val adapter = moshi.adapter(GeminiStructuredDiagnosis::class.java)
            val parsed = adapter.fromJson(rawJson)
                ?: throw IllegalStateException("Unable to parse diagnosis JSON")

            val actions = parsed.recommendedActions.orEmpty().mapNotNull { item ->
                val title = item.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val type = parseActionType(item.actionType)
                val pkg = item.targetPackage?.takeIf { it.contains('.') }
                if ((type == AiActionType.FORCE_STOP_PACKAGE || type == AiActionType.RESTRICT_PACKAGE) && pkg == null) {
                    return@mapNotNull null
                }
                AiActionItem(
                    title = title,
                    description = item.description.orEmpty(),
                    actionType = type,
                    targetPackage = pkg
                )
            }

            Result.success(
                AiDiagnosisResult(
                    timestampMs = System.currentTimeMillis(),
                    engineLabel = "Gemini ($model)",
                    primaryRootCause = parsed.primaryRootCause ?: snapshot.heatClassification.primaryCause.title,
                    thermalRiskScore = (parsed.thermalRiskScore ?: computeHeuristicRiskScore(snapshot)).coerceIn(1, 10),
                    summary = parsed.summary ?: snapshot.heatClassification.summary,
                    hardwareBreakdown = parsed.hardwareBreakdown.orEmpty().ifEmpty { buildDefaultBullets(snapshot) },
                    actions = actions.ifEmpty { buildOfflineActions(snapshot) }
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun runOfflineHeuristicEngine(
        snapshot: TelemetrySnapshot,
        history: List<TelemetryRecordEntity> = emptyList()
    ): AiDiagnosisResult {
        val power = snapshot.power
        val heat = snapshot.heatClassification
        val riskScore = computeHeuristicRiskScore(snapshot)
        val peakTemp15m = history.maxOfOrNull { it.batteryTempC } ?: power.batteryTempC
        val avgWatt15m = if (history.isNotEmpty()) {
            history.map { it.wattageW }.average().toFloat()
        } else power.wattageW

        val summary = buildString {
            append(heat.summary)
            append(" 15-min peak battery temperature reached ${"%.1f".format(peakTemp15m)}°C with average electrical draw of ${"%.2f".format(avgWatt15m)}W.")
            if (power.thermalHeadroom30s != null) {
                append(" 30s thermal headroom forecast is ${(power.thermalHeadroom30s * 100).toInt()}% of throttling ceiling.")
            }
        }

        return AiDiagnosisResult(
            timestampMs = System.currentTimeMillis(),
            engineLabel = "Offline Heuristic Engine",
            primaryRootCause = heat.primaryCause.title,
            thermalRiskScore = riskScore,
            summary = summary,
            hardwareBreakdown = buildDefaultBullets(snapshot),
            actions = buildOfflineActions(snapshot)
        )
    }

    private fun computeHeuristicRiskScore(snapshot: TelemetrySnapshot): Int {
        var score = 1
        val temp = snapshot.power.batteryTempC
        score += when {
            temp >= 43f -> 5
            temp >= 41f -> 4
            temp >= 39f -> 3
            temp >= 37f -> 2
            temp >= 35f -> 1
            else -> 0
        }
        score += when {
            snapshot.power.wattageW >= 6.5f && !snapshot.power.isCharging -> 2
            snapshot.power.wattageW >= 4.0f && !snapshot.power.isCharging -> 1
            else -> 0
        }
        if (snapshot.maxModemHeatRisk >= 60) score += 2 else if (snapshot.maxModemHeatRisk >= 40) score += 1
        if (snapshot.peakCpuPercent >= 45f) score += 1
        return score.coerceIn(1, 10)
    }

    private fun buildDefaultBullets(snapshot: TelemetrySnapshot): List<String> {
        val p = snapshot.power
        val list = mutableListOf<String>()
        list += "Battery: ${"%.1f".format(p.batteryTempC)}°C • ${"%.2f".format(p.wattageW)}W (${"%.0f".format(p.instantCurrentMa)} mA @ ${p.voltageMv} mV, ${p.chargingType})"
        val cpuZone = snapshot.thermalZones.firstOrNull { it.category.name == "CPU" }
        val modemZone = snapshot.thermalZones.firstOrNull { it.category.name == "MODEM" }
        if (cpuZone != null || modemZone != null) {
            val cpuStr = cpuZone?.let { "CPU ${"%.1f".format(it.temperatureC)}°C" } ?: "CPU --"
            val mdmStr = modemZone?.let { "Modem ${"%.1f".format(it.temperatureC)}°C" } ?: "Modem --"
            list += "Multi-Zone HAL: $cpuStr • $mdmStr • Thermal Status: ${p.thermalStatusLabel}"
        } else {
            list += "Android Thermal Status: ${p.thermalStatusLabel} • Brightness: ${p.screenBrightnessPct}%"
        }
        val sim = snapshot.sims.firstOrNull()
        if (sim != null) {
            list += "Cellular RF (${sim.carrierName} ${sim.networkGeneration}): RSRP ${sim.rsrpDbm ?: "--"} dBm • SINR ${sim.sinrDb ?: "--"} dB • Modem Heat Risk ${sim.modemHeatRiskScore}/100"
        }
        val topProc = snapshot.topProcesses.firstOrNull()
        if (topProc != null) {
            list += "Top Process: ${topProc.appLabel} (${"%.1f".format(topProc.cpuPercent)}% CPU, ${topProc.ramDisplay} RAM) • Active Wakelocks: ${snapshot.activeWakelocks.size}"
        }
        return list
    }

    private fun buildOfflineActions(snapshot: TelemetrySnapshot): List<AiActionItem> {
        val actions = mutableListOf<AiActionItem>()
        val culpritPkg = snapshot.heatClassification.culpritPackage
            ?: snapshot.topProcesses.firstOrNull { it.packageName != null && it.isUserApp && it.cpuPercent >= 18f }?.packageName
        val culpritLabel = snapshot.heatClassification.culpritLabel
            ?: snapshot.topProcesses.firstOrNull { it.packageName == culpritPkg }?.appLabel

        if (culpritPkg != null && culpritLabel != null) {
            actions += AiActionItem(
                title = "Force-Stop $culpritLabel",
                description = "Terminate runaway CPU/wakelock load immediately via Shizuku.",
                actionType = AiActionType.FORCE_STOP_PACKAGE,
                targetPackage = culpritPkg
            )
            actions += AiActionItem(
                title = "Restrict $culpritLabel Background",
                description = "Set RUN_IN_BACKGROUND to ignore (1-tap reversible in Processes).",
                actionType = AiActionType.RESTRICT_PACKAGE,
                targetPackage = culpritPkg
            )
        }

        if (snapshot.maxModemHeatRisk >= 40 || snapshot.heatClassification.primaryCause == HeatRootCause.MODEM_OVERDRIVE) {
            actions += AiActionItem(
                title = "Switch 5G → LTE / Mobile Network",
                description = "Weak RSRP/SINR boosts PA transmit wattage; locking LTE cuts modem heat.",
                actionType = AiActionType.OPEN_MOBILE_NETWORK_SETTINGS
            )
        }

        if (snapshot.power.screenBrightnessPct >= 75) {
            actions += AiActionItem(
                title = "Reduce Display Brightness",
                description = "High panel luminance adds substantial sustained heat and wattage.",
                actionType = AiActionType.OPEN_DISPLAY_SETTINGS
            )
        }

        actions += AiActionItem(
            title = "Launch Turbo Cooldown",
            description = "Run reversible CPU cap and stop top heat contributors until ${"%.1f".format(36.0f)}°C.",
            actionType = AiActionType.START_TURBO_COOLDOWN
        )

        return actions.take(4)
    }

    private fun buildTelemetryPromptJson(
        snapshot: TelemetrySnapshot,
        history: List<TelemetryRecordEntity>
    ): String {
        val root = JSONObject()
        val power = JSONObject().apply {
            put("batteryTempC", snapshot.power.batteryTempC)
            put("voltageMv", snapshot.power.voltageMv)
            put("instantCurrentMa", snapshot.power.instantCurrentMa)
            put("averageCurrentMa", snapshot.power.averageCurrentMa)
            put("wattageW", snapshot.power.wattageW)
            put("isCharging", snapshot.power.isCharging)
            put("chargingType", snapshot.power.chargingType)
            put("batteryLevelPct", snapshot.power.batteryLevelPct)
            put("thermalStatus", snapshot.power.thermalStatusLabel)
            put("thermalHeadroom30s", snapshot.power.thermalHeadroom30s)
            put("screenBrightnessPct", snapshot.power.screenBrightnessPct)
            put("screenOnDrainPctHr", snapshot.power.screenOnDrainPctPerHr)
            put("screenOffDrainPctHr", snapshot.power.screenOffDrainPctPerHr)
        }
        root.put("livePower", power)

        val zonesArr = JSONArray()
        snapshot.thermalZones.take(12).forEach { z ->
            zonesArr.put(JSONObject().apply {
                put("zone", z.name)
                put("category", z.category.displayName)
                put("tempC", z.temperatureC)
                put("throttle", z.throttlingStatus)
            })
        }
        root.put("thermalZones", zonesArr)

        val simsArr = JSONArray()
        snapshot.sims.forEach { s ->
            simsArr.put(JSONObject().apply {
                put("slot", s.slotIndex)
                put("carrier", s.carrierName)
                put("gen", s.networkGeneration)
                put("rsrpDbm", s.rsrpDbm)
                put("rsrqDb", s.rsrqDb)
                put("sinrDb", s.sinrDb)
                put("handoffs5m", s.handoffsLast5Min)
                put("modemHeatRisk", s.modemHeatRiskScore)
            })
        }
        root.put("cellularSims", simsArr)

        val procsArr = JSONArray()
        snapshot.topProcesses.take(10).forEach { p ->
            procsArr.put(JSONObject().apply {
                put("label", p.appLabel)
                put("packageName", p.packageName)
                put("cpuPct", p.cpuPercent)
                put("ram", p.ramDisplay)
            })
        }
        root.put("topProcesses", procsArr)

        val locksArr = JSONArray()
        snapshot.activeWakelocks.take(8).forEach { w ->
            locksArr.put(JSONObject().apply {
                put("type", w.type)
                put("tag", w.tag)
                put("packageName", w.packageName)
                put("duration", w.durationLabel)
            })
        }
        root.put("activeWakelocks", locksArr)

        val dataAppsArr = JSONArray()
        snapshot.topMobileDataApps.take(5).forEach { app ->
            dataAppsArr.put(JSONObject().apply {
                put("packageName", app.packageName)
                put("fgMB", app.foregroundBytes / (1024.0 * 1024.0))
                put("bgMB", app.backgroundBytes / (1024.0 * 1024.0))
            })
        }
        root.put("topMobileDataApps24h", dataAppsArr)

        // Downsample 15-minute Room history to max 18 points for compact token usage
        val step = (history.size / 18).coerceAtLeast(1)
        val histArr = JSONArray()
        history.filterIndexed { idx, _ -> idx % step == 0 }.forEach { h ->
            histArr.put(JSONObject().apply {
                put("battC", h.batteryTempC)
                put("cpuC", h.cpuTempC)
                put("w", h.wattageW)
                put("rsrp", h.primaryRsrpDbm)
                put("cpuPct", h.peakCpuPercent)
            })
        }
        root.put("history15Min", histArr)
        return root.toString()
    }

    private fun parseActionType(raw: String?): AiActionType {
        return when (raw?.uppercase()?.trim()) {
            "FORCE_STOP_PACKAGE" -> AiActionType.FORCE_STOP_PACKAGE
            "RESTRICT_PACKAGE" -> AiActionType.RESTRICT_PACKAGE
            "OPEN_MOBILE_NETWORK_SETTINGS" -> AiActionType.OPEN_MOBILE_NETWORK_SETTINGS
            "START_TURBO_COOLDOWN" -> AiActionType.START_TURBO_COOLDOWN
            "OPEN_DISPLAY_SETTINGS" -> AiActionType.OPEN_DISPLAY_SETTINGS
            "OPEN_BATTERY_SETTINGS" -> AiActionType.OPEN_BATTERY_SETTINGS
            else -> AiActionType.START_TURBO_COOLDOWN
        }
    }
}
