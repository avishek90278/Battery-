package com.example.shizuku

import android.os.Process
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Remote Shizuku UserService running under UID 2000 (ADB shell) or root.
 * Executes bounded, sanitized read-only hardware diagnostics and reversible cooling commands.
 */
@Keep
class HardwareUserService() : IHardwareBridge.Stub() {

    private val validPackageRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")

    private val protectedPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.settings",
        "com.android.providers.telephony",
        "com.google.android.gms",
        "moe.shizuku.privileged.api",
        "com.thermopulse.monitor"
    )

    override fun destroy() {
        exitProcess(0)
    }

    override fun getUid(): Int = Process.myUid()

    override fun runThermalDump(): String {
        return execCommand(listOf("dumpsys", "thermalservice"), maxChars = 48_000)
    }

    override fun runTopProcesses(): String {
        val primary = execCommand(
            listOf("top", "-n", "1", "-b", "-m", "15", "-o", "PID,NAME,%CPU,%MEM,RES"),
            maxChars = 32_000
        )
        if (primary.isNotBlank() && !primary.contains("Unknown option", ignoreCase = true)) {
            return primary
        }
        return execCommand(listOf("top", "-n", "1", "-b", "-m", "15"), maxChars = 32_000)
    }

    override fun runPowerDump(): String {
        val raw = execCommand(listOf("dumpsys", "power"), maxChars = 120_000)
        // Extract Wake Locks & Power Manager state sections to stay well under Binder IPC limits
        val lines = raw.lineSequence()
        val out = StringBuilder()
        var inWakeLocks = false
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("Wake Locks:") || trimmed.startsWith("mWakefulness=") ||
                trimmed.startsWith("mHoldingWakeLockSuspendBlocker=") ||
                trimmed.startsWith("mLowPowerModeSetting=") ||
                trimmed.startsWith("mLastScreenBrightnessSetting=")
            ) {
                out.appendLine(line)
                if (trimmed.startsWith("Wake Locks:")) inWakeLocks = true
                continue
            }
            if (inWakeLocks) {
                if (trimmed.isEmpty() || (!line.startsWith("  ") && !trimmed.startsWith("PARTIAL_WAKE_LOCK") &&
                        !trimmed.startsWith("SCREEN_") && !trimmed.startsWith("PROXIMITY_") && !trimmed.startsWith("DOZE_"))
                ) {
                    inWakeLocks = false
                } else {
                    out.appendLine(line)
                }
            }
            if (out.length >= 40_000) break
        }
        return out.toString()
    }

    override fun runBatteryStatsSummary(): String {
        val raw = execCommand(listOf("dumpsys", "batterystats", "--charged"), maxChars = 180_000)
        val out = StringBuilder()
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.contains("Screen on:") ||
                trimmed.contains("Discharge:") ||
                trimmed.contains("Discharge rate") ||
                trimmed.contains("Mobile radio active time:") ||
                trimmed.contains("Wake lock ") ||
                trimmed.contains("All kernel wake locks:") ||
                trimmed.contains("All partial wake locks:") ||
                trimmed.contains("Deep doze time:") ||
                trimmed.contains("Light doze time:")
            ) {
                out.appendLine(trimmed)
                if (out.length >= 36_000) break
            }
        }
        return out.toString()
    }

    override fun runBatteryDump(): String {
        return execCommand(listOf("dumpsys", "battery"), maxChars = 16_000)
    }

    override fun runTelephonyDump(): String {
        val raw = execCommand(listOf("dumpsys", "telephony.registry"), maxChars = 160_000)
        val out = StringBuilder()
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("Phone Id=") ||
                trimmed.contains("mSignalStrength=") ||
                trimmed.contains("mServiceState=") ||
                trimmed.contains("mDataConnectionState=") ||
                trimmed.contains("mDataActivity=") ||
                trimmed.contains("mDisplayInfo=") ||
                trimmed.contains("overrideNetwork=")
            ) {
                out.appendLine(trimmed)
                if (out.length >= 48_000) break
            }
        }
        return out.toString()
    }

    override fun forceStopPackage(packageName: String?): Boolean {
        val pkg = sanitizePackage(packageName) ?: return false
        return execExitCode(listOf("am", "force-stop", pkg)) == 0
    }

    override fun setBackgroundRestriction(packageName: String?, ignore: Boolean): Boolean {
        val pkg = sanitizePackage(packageName) ?: return false
        val mode = if (ignore) "ignore" else "allow"
        return execExitCode(listOf("cmd", "appops", "set", pkg, "RUN_IN_BACKGROUND", mode)) == 0
    }

    override fun setLowPowerMode(enabled: Boolean): Boolean {
        val mode = if (enabled) "1" else "0"
        return execExitCode(listOf("cmd", "power", "set-mode", mode)) == 0
    }

    override fun forceDeviceIdle(enableIdle: Boolean): Boolean {
        val action = if (enableIdle) "force-idle" else "unforce"
        return execExitCode(listOf("dumpsys", "deviceidle", action)) == 0
    }

    private fun sanitizePackage(packageName: String?): String? {
        val pkg = packageName?.trim() ?: return null
        if (!validPackageRegex.matches(pkg)) return null
        if (pkg in protectedPackages) return null
        return pkg
    }

    private fun execCommand(command: List<String>, maxChars: Int): String {
        return try {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line = reader.readLine()
                while (line != null && sb.length < maxChars) {
                    sb.appendLine(line)
                    line = reader.readLine()
                }
            }
            if (!process.waitFor(4, TimeUnit.SECONDS)) {
                process.destroyForcibly()
            }
            sb.toString()
        } catch (t: Throwable) {
            "ERROR: ${t.message}"
        }
    }

    private fun execExitCode(command: List<String>): Int {
        return try {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(4, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                -1
            } else {
                process.exitValue()
            }
        } catch (_: Throwable) {
            -1
        }
    }
}
