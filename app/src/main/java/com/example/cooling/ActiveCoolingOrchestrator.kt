package com.example.cooling

import android.content.Context
import android.provider.Settings
import com.example.data.db.ThermalIncidentEntity
import com.example.data.db.ThermoPulseDao
import com.example.model.CooldownSessionState
import com.example.model.CooldownStep
import com.example.model.CooldownStepStatus
import com.example.shizuku.ShizukuBridgeManager
import com.example.telemetry.TelemetryRepository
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

data class TurboCooldownRequest(
    val packagesToForceStop: List<String>,
    val enableLowPowerCap: Boolean = true,
    val dimScreenBrightness: Boolean = true,
    val triggerDeepDoze: Boolean = false,
    val targetTempC: Float = 36.0f
)

/**
 * Executes real, reversible thermal mitigation actions via Shizuku AIDL and Android Settings,
 * then monitors live temperature drop, wattage delta, and cooling velocity (°C/min).
 */
class ActiveCoolingOrchestrator(
    private val context: Context,
    private val shizukuBridge: ShizukuBridgeManager,
    private val telemetryRepository: TelemetryRepository,
    private val dao: ThermoPulseDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _session = MutableStateFlow(CooldownSessionState())
    val session: StateFlow<CooldownSessionState> = _session.asStateFlow()

    private var monitorJob: Job? = null
    private var previousBrightness: Int? = null

    fun startTurboCooldown(request: TurboCooldownRequest) {
        monitorJob?.cancel()
        val startSnap = telemetryRepository.snapshot.value
        val startTemp = startSnap.power.batteryTempC
        val startWatts = startSnap.power.wattageW
        val startTime = System.currentTimeMillis()
        val hasShizuku = shizukuBridge.status.value.isPrivilegedActive

        val initialSteps = buildList {
            if (request.packagesToForceStop.isNotEmpty()) {
                add(
                    CooldownStep(
                        id = "force_stop",
                        label = "Force-stop ${request.packagesToForceStop.size} culprit app(s)",
                        detail = if (hasShizuku) "am force-stop via Shizuku UID 2000" else "Requires Shizuku active"
                    )
                )
            }
            if (request.enableLowPowerCap) {
                add(
                    CooldownStep(
                        id = "low_power",
                        label = "Apply temporary CPU frequency cap",
                        detail = "cmd power set-mode 1 (auto-reverts when cool)"
                    )
                )
            }
            if (request.dimScreenBrightness) {
                add(
                    CooldownStep(
                        id = "brightness",
                        label = "Reduce display thermal load",
                        detail = "Lower luminance to 30% via WRITE_SETTINGS"
                    )
                )
            }
            if (request.triggerDeepDoze) {
                add(
                    CooldownStep(
                        id = "deep_doze",
                        label = "Trigger Deep Doze standby",
                        detail = "dumpsys deviceidle force-idle"
                    )
                )
            }
            add(
                CooldownStep(
                    id = "track_velocity",
                    label = "Track live cooling velocity",
                    detail = "Target ${"%.1f".format(request.targetTempC)}°C"
                )
            )
        }

        _session.value = CooldownSessionState(
            isActive = true,
            isCompleted = false,
            startTimeMs = startTime,
            startTempC = startTemp,
            currentTempC = startTemp,
            targetTempC = request.targetTempC,
            startWattageW = startWatts,
            currentWattageW = startWatts,
            coolingVelocityCPerMin = 0f,
            steps = initialSteps,
            statusMessage = "Executing real cooling pipeline..."
        )

        monitorJob = scope.launch {
            val stopped = mutableListOf<String>()
            var lowPowerApplied = false
            var dozeApplied = false

            // Step 1: Force-stop selected culprit packages
            if (request.packagesToForceStop.isNotEmpty()) {
                updateStep("force_stop", CooldownStepStatus.RUNNING)
                if (hasShizuku) {
                    for (pkg in request.packagesToForceStop) {
                        if (shizukuBridge.forceStopPackage(pkg)) {
                            stopped += pkg
                        }
                    }
                    updateStep(
                        "force_stop",
                        if (stopped.isNotEmpty()) CooldownStepStatus.COMPLETED else CooldownStepStatus.FAILED,
                        detail = "Stopped ${stopped.size}/${request.packagesToForceStop.size} package(s)"
                    )
                } else {
                    updateStep("force_stop", CooldownStepStatus.SKIPPED, detail = "Connect Shizuku to force-stop")
                }
                delay(350L)
            }

            // Step 2: Temporary Low-Power CPU cap
            if (request.enableLowPowerCap) {
                updateStep("low_power", CooldownStepStatus.RUNNING)
                if (hasShizuku) {
                    lowPowerApplied = shizukuBridge.setLowPowerMode(true)
                    updateStep(
                        "low_power",
                        if (lowPowerApplied) CooldownStepStatus.COMPLETED else CooldownStepStatus.FAILED,
                        detail = if (lowPowerApplied) "CPU cap active (auto-reverts at target)" else "Power mode rejected"
                    )
                } else {
                    updateStep("low_power", CooldownStepStatus.SKIPPED, detail = "Requires Shizuku UID 2000")
                }
                delay(350L)
            }

            // Step 3: Dim screen brightness if WRITE_SETTINGS granted
            if (request.dimScreenBrightness) {
                updateStep("brightness", CooldownStepStatus.RUNNING)
                if (Settings.System.canWrite(context)) {
                    val ok = runCatching {
                        val currentBr = Settings.System.getInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS,
                            128
                        )
                        if (currentBr > 80) {
                            previousBrightness = currentBr
                            Settings.System.putInt(
                                context.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                            )
                            Settings.System.putInt(
                                context.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS,
                                76
                            )
                        }
                        true
                    }.getOrDefault(false)
                    updateStep(
                        "brightness",
                        if (ok) CooldownStepStatus.COMPLETED else CooldownStepStatus.FAILED,
                        detail = if (ok) "Display luminance stepped down to ~30%" else "Unable to update brightness"
                    )
                } else {
                    updateStep("brightness", CooldownStepStatus.SKIPPED, detail = "Grant WRITE_SETTINGS in Setup")
                }
                delay(350L)
            }

            // Step 4: Optional Deep Doze
            if (request.triggerDeepDoze) {
                updateStep("deep_doze", CooldownStepStatus.RUNNING)
                if (hasShizuku) {
                    dozeApplied = shizukuBridge.forceDeviceIdle(true)
                    updateStep(
                        "deep_doze",
                        if (dozeApplied) CooldownStepStatus.COMPLETED else CooldownStepStatus.FAILED
                    )
                } else {
                    updateStep("deep_doze", CooldownStepStatus.SKIPPED, detail = "Requires Shizuku UID 2000")
                }
                delay(300L)
            }

            _session.value = _session.value.copy(
                appliedLowPowerMode = lowPowerApplied,
                appliedDeepDoze = dozeApplied,
                stoppedPackages = stopped,
                statusMessage = "Monitoring live thermal recovery..."
            )
            updateStep("track_velocity", CooldownStepStatus.RUNNING)

            // Refresh Shizuku process list immediately after stopping culprits
            telemetryRepository.forceRefreshShizukuNow()

            // Monitor live temperature & wattage drop until target reached (or max 10 min)
            val maxDurationMs = 10L * 60L * 1000L
            while (isActive) {
                val snap = telemetryRepository.snapshot.value
                val currTemp = snap.power.batteryTempC
                val currWatts = snap.power.wattageW
                val elapsedMin = ((System.currentTimeMillis() - startTime).coerceAtLeast(1_000L)) / 60_000f
                val tempDrop = startTemp - currTemp
                val velocity = if (elapsedMin >= 0.08f) tempDrop / elapsedMin else 0f

                _session.value = _session.value.copy(
                    currentTempC = currTemp,
                    currentWattageW = currWatts,
                    coolingVelocityCPerMin = velocity,
                    statusMessage = if (currTemp <= request.targetTempC) {
                        "Target ${"%.1f".format(request.targetTempC)}°C achieved — reverting temporary cap"
                    } else {
                        "Cooling ${"%.1f".format(startTemp)}°C → ${"%.1f".format(currTemp)}°C • ${"%.1f".format(startWatts)}W → ${"%.1f".format(currWatts)}W"
                    }
                )

                val reachedTarget = currTemp in 1f..request.targetTempC && (System.currentTimeMillis() - startTime) >= 4_000L
                val timedOut = (System.currentTimeMillis() - startTime) >= maxDurationMs

                if (reachedTarget || timedOut) {
                    finishSession(
                        autoReverted = true,
                        lowPowerApplied = lowPowerApplied,
                        dozeApplied = dozeApplied,
                        startCause = startSnap.heatClassification.primaryCause.title,
                        stoppedPackages = stopped
                    )
                    break
                }
                delay(1_500L)
            }
        }
    }

    fun stopAndRevertSession() {
        monitorJob?.cancel()
        val current = _session.value
        if (!current.isActive) return
        scope.launch {
            finishSession(
                autoReverted = false,
                lowPowerApplied = current.appliedLowPowerMode,
                dozeApplied = current.appliedDeepDoze,
                startCause = telemetryRepository.snapshot.value.heatClassification.primaryCause.title,
                stoppedPackages = current.stoppedPackages
            )
        }
    }

    private suspend fun finishSession(
        autoReverted: Boolean,
        lowPowerApplied: Boolean,
        dozeApplied: Boolean,
        startCause: String,
        stoppedPackages: List<String>
    ) {
        if (lowPowerApplied && shizukuBridge.status.value.isPrivilegedActive) {
            shizukuBridge.setLowPowerMode(false)
        }
        if (dozeApplied && shizukuBridge.status.value.isPrivilegedActive) {
            shizukuBridge.forceDeviceIdle(false)
        }
        previousBrightness?.let { orig ->
            if (Settings.System.canWrite(context)) {
                runCatching {
                    Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, orig)
                }
            }
            previousBrightness = null
        }

        updateStep(
            "track_velocity",
            CooldownStepStatus.COMPLETED,
            detail = if (autoReverted) "Target reached & power cap reverted" else "Ended manually & reverted"
        )

        val cur = _session.value
        val actionsText = buildList {
            if (stoppedPackages.isNotEmpty()) add("Stopped ${stoppedPackages.size} apps")
            if (lowPowerApplied) add("Low-Power CPU cap (reverted)")
            if (dozeApplied) add("Deep Doze")
        }.joinToString(" • ").ifBlank { "Manual thermal recovery" }

        runCatching {
            dao.insertIncident(
                ThermalIncidentEntity(
                    timestampMs = cur.startTimeMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    peakTempC = cur.startTempC,
                    endTempC = cur.currentTempC,
                    wattageStartW = cur.startWattageW,
                    wattageEndW = cur.currentWattageW,
                    coolingVelocityCPerMin = cur.coolingVelocityCPerMin,
                    primaryRootCause = startCause,
                    riskScore = when {
                        cur.startTempC >= 42f -> 9
                        cur.startTempC >= 40f -> 7
                        cur.startTempC >= 38f -> 5
                        else -> 3
                    },
                    actionsTakenSummary = actionsText
                )
            )
        }

        _session.value = _session.value.copy(
            isActive = false,
            isCompleted = true,
            appliedLowPowerMode = false,
            appliedDeepDoze = false,
            statusMessage = if (autoReverted) {
                "Cooldown complete: ${"%.1f".format(cur.startTempC)}°C → ${"%.1f".format(cur.currentTempC)}°C"
            } else {
                "Cooldown stopped & settings restored"
            }
        )
    }

    private fun updateStep(id: String, status: CooldownStepStatus, detail: String? = null) {
        _session.value = _session.value.copy(
            steps = _session.value.steps.map { step ->
                if (step.id == id) {
                    step.copy(status = status, detail = detail ?: step.detail)
                } else step
            }
        )
    }
}
