package com.example.telemetry

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.example.model.PowerBatteryMetrics
import kotlin.math.abs

/**
 * Reads real electrical & thermal power telemetry from Android BatteryManager and PowerManager.
 * Auto-normalizes sign conventions across Qualcomm/Samsung/MediaTek OEMs for accurate Wattage (W = V * I).
 */
class BatteryPowerCollector(private val context: Context) {

    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    // Track real screen-on vs screen-off discharge windows to compute actual %/hr drain
    private var lastSampleTimeMs: Long = 0L
    private var lastBatteryPct: Int = -1
    private var lastWasInteractive: Boolean = true
    private var screenOnElapsedMs: Long = 0L
    private var screenOnDropPct: Float = 0f
    private var screenOffElapsedMs: Long = 0L
    private var screenOffDropPct: Float = 0f

    fun collect(cycleCountFromShizuku: Int? = null): PowerBatteryMetrics {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val batteryTempC = tempTenths / 10f

        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 0

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        val rawCurrentNow = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val rawCurrentAvg = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
        val chargeCounterUah = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)

        // Most modern Android devices report microamperes (µA); some OEMs report milliamperes (mA).
        val instantMaAbs = normalizeToMilliamps(rawCurrentNow)
        val averageMaAbs = normalizeToMilliamps(rawCurrentAvg)

        // Signed convention for UI clarity: positive when charging, negative when discharging
        val signedInstantMa = if (isCharging) instantMaAbs else -instantMaAbs
        val signedAverageMa = if (isCharging) averageMaAbs else -averageMaAbs

        // Electrical power W = V(volts) * I(amps)
        val wattageW = ((voltageMv / 1000.0) * (instantMaAbs / 1000.0)).toFloat()

        val chargingType = resolveChargingType(isCharging, plugged, wattageW)

        val healthCode = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthLabel = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }

        val apiCycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it >= 0 }
        } else {
            null
        }
        val cycleCount = apiCycleCount ?: cycleCountFromShizuku

        updateDrainRates(pct, isCharging, powerManager.isInteractive)

        val screenOnRate = if (screenOnElapsedMs >= 60_000L && screenOnDropPct > 0f) {
            screenOnDropPct / (screenOnElapsedMs / 3_600_000f)
        } else null

        val screenOffRate = if (screenOffElapsedMs >= 60_000L && screenOffDropPct > 0f) {
            screenOffDropPct / (screenOffElapsedMs / 3_600_000f)
        } else null

        val thermalStatusCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager.currentThermalStatus }.getOrDefault(0)
        } else 0

        val thermalStatusLabel = when (thermalStatusCode) {
            0 -> "NONE"
            1 -> "LIGHT"
            2 -> "MODERATE"
            3 -> "SEVERE"
            4 -> "CRITICAL"
            5 -> "EMERGENCY"
            6 -> "SHUTDOWN"
            else -> "NONE"
        }

        val thermalHeadroom30s = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val h = powerManager.getThermalHeadroom(30)
                if (h.isNaN() || h < 0f) null else h
            }.getOrNull()
        } else null

        val brightnessRaw = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        val brightnessPct = ((brightnessRaw.coerceIn(0, 255) / 255f) * 100f).toInt()

        return PowerBatteryMetrics(
            batteryTempC = batteryTempC,
            voltageMv = voltageMv,
            instantCurrentMa = signedInstantMa,
            averageCurrentMa = signedAverageMa,
            wattageW = wattageW,
            isCharging = isCharging,
            chargingType = chargingType,
            batteryLevelPct = pct,
            chargeCounterMah = if (chargeCounterUah > 0) chargeCounterUah / 1000 else 0,
            healthLabel = healthLabel,
            cycleCount = cycleCount,
            screenOnDrainPctPerHr = screenOnRate,
            screenOffDrainPctPerHr = screenOffRate,
            thermalStatusCode = thermalStatusCode,
            thermalStatusLabel = thermalStatusLabel,
            thermalHeadroom30s = thermalHeadroom30s,
            screenBrightnessPct = brightnessPct,
            isLowPowerMode = powerManager.isPowerSaveMode
        )
    }

    private fun normalizeToMilliamps(raw: Int): Float {
        if (raw == Int.MIN_VALUE || raw == 0) return 0f
        val magnitude = abs(raw).toFloat()
        // If magnitude > 10,000 it is almost certainly microamperes (µA)
        return if (magnitude > 10_000f) magnitude / 1000f else magnitude
    }

    private fun resolveChargingType(isCharging: Boolean, plugged: Int, wattageW: Float): String {
        if (!isCharging) return "Discharging"
        return when {
            plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            plugged == BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            plugged == BatteryManager.BATTERY_PLUGGED_AC && wattageW >= 25f -> "Super Fast"
            plugged == BatteryManager.BATTERY_PLUGGED_AC && wattageW >= 14f -> "Fast Charge"
            plugged == BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            else -> "Charging"
        }
    }

    private fun updateDrainRates(currentPct: Int, isCharging: Boolean, isInteractive: Boolean) {
        val now = System.currentTimeMillis()
        if (lastSampleTimeMs == 0L || lastBatteryPct < 0) {
            lastSampleTimeMs = now
            lastBatteryPct = currentPct
            lastWasInteractive = isInteractive
            return
        }
        val dt = (now - lastSampleTimeMs).coerceAtLeast(0L)
        if (!isCharging && dt in 1_000L..600_000L) {
            val drop = (lastBatteryPct - currentPct).coerceAtLeast(0).toFloat()
            if (lastWasInteractive) {
                screenOnElapsedMs += dt
                screenOnDropPct += drop
            } else {
                screenOffElapsedMs += dt
                screenOffDropPct += drop
            }
        }
        lastSampleTimeMs = now
        lastBatteryPct = currentPct
        lastWasInteractive = isInteractive
    }
}
