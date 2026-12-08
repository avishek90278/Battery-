package com.example.telemetry

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Process
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.model.AppNetworkUsage
import com.example.model.SimRfTelemetry
import com.example.model.WifiTelemetry
import com.example.shizuku.ParsedTelephonySimDump
import java.util.concurrent.ConcurrentHashMap

/**
 * Collects real Dual-SIM cellular RF telemetry, handoff frequency, Modem Heat Risk Score,
 * Wi-Fi RSSI/band/speed, and per-app mobile data usage via NetworkStatsManager.
 */
class CellularWifiCollector(private val context: Context) {

    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val subscriptionManager =
        context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val networkStatsManager =
        context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager

    // Track 4G/5G / cell generation handoff timestamps per SIM slot over rolling 5-minute window
    private val lastGenPerSlot = ConcurrentHashMap<Int, String>()
    private val handoffTimestamps = ConcurrentHashMap<Int, ArrayDeque<Long>>()

    fun collectSimTelemetry(
        currentWattageW: Float,
        peakCpuPercent: Float,
        shizukuDump: Map<Int, ParsedTelephonySimDump>
    ): List<SimRfTelemetry> {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val defaultDataSubId = SubscriptionManager.getDefaultDataSubscriptionId()
        val sims = mutableListOf<SimRfTelemetry>()

        if (hasPhoneState) {
            val activeSubs = runCatching { subscriptionManager.activeSubscriptionInfoList }.getOrNull()
            if (!activeSubs.isNullOrEmpty()) {
                for (sub in activeSubs) {
                    val slot = sub.simSlotIndex
                    val subTm = telephonyManager.createForSubscriptionId(sub.subscriptionId)
                    val dump = shizukuDump[slot]
                    sims += buildSimEntry(
                        slotIndex = slot,
                        subId = sub.subscriptionId,
                        carrier = sub.carrierName?.toString().takeUnless { it.isNullOrBlank() }
                            ?: subTm.networkOperatorName.ifBlank { "SIM ${slot + 1}" },
                        tm = subTm,
                        dump = dump,
                        isActiveData = sub.subscriptionId == defaultDataSubId || activeSubs.size == 1,
                        currentWattageW = currentWattageW,
                        peakCpuPercent = peakCpuPercent
                    )
                }
            }
        }

        // Fallback to default TelephonyManager if SubscriptionManager returned empty or lacks READ_PHONE_STATE
        if (sims.isEmpty()) {
            val dump0 = shizukuDump[0]
            sims += buildSimEntry(
                slotIndex = 0,
                subId = defaultDataSubId,
                carrier = telephonyManager.networkOperatorName.ifBlank { "Primary SIM" },
                tm = telephonyManager,
                dump = dump0,
                isActiveData = true,
                currentWattageW = currentWattageW,
                peakCpuPercent = peakCpuPercent
            )
        }

        return sims.sortedBy { it.slotIndex }
    }

    private fun buildSimEntry(
        slotIndex: Int,
        subId: Int,
        carrier: String,
        tm: TelephonyManager,
        dump: ParsedTelephonySimDump?,
        isActiveData: Boolean,
        currentWattageW: Float,
        peakCpuPercent: Float
    ): SimRfTelemetry {
        var rsrp: Int? = dump?.rsrpDbm
        var rsrq: Int? = dump?.rsrqDb
        var sinr: Int? = dump?.sinrDb

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val strength = runCatching { tm.signalStrength }.getOrNull()
            val cellStrengths = strength?.cellSignalStrengths.orEmpty()
            for (cs in cellStrengths) {
                when (cs) {
                    is CellSignalStrengthNr -> {
                        if (rsrp == null && cs.ssRsrp in -145..-40) rsrp = cs.ssRsrp
                        if (rsrq == null && cs.ssRsrq in -35..0) rsrq = cs.ssRsrq
                        if (sinr == null && cs.ssSinr in -30..45) sinr = cs.ssSinr
                    }
                    is CellSignalStrengthLte -> {
                        if (rsrp == null && cs.rsrp in -145..-40) rsrp = cs.rsrp
                        if (rsrq == null && cs.rsrq in -35..0) rsrq = cs.rsrq
                        if (sinr == null && cs.rssnr in -30..45) sinr = cs.rssnr
                    }
                }
            }
        }

        val apiGen = resolveNetworkGeneration(tm)
        val gen = dump?.networkGeneration ?: apiGen

        val dataActivity = dump?.dataActivity ?: when (runCatching { tm.dataActivity }.getOrDefault(0)) {
            TelephonyManager.DATA_ACTIVITY_IN -> "RX"
            TelephonyManager.DATA_ACTIVITY_OUT -> "TX"
            TelephonyManager.DATA_ACTIVITY_INOUT -> "RX/TX"
            TelephonyManager.DATA_ACTIVITY_DORMANT -> "DORMANT"
            else -> "IDLE"
        }

        val handoffs = recordAndCountHandoffs(slotIndex, gen)
        val riskScore = computeModemHeatRiskScore(
            rsrpDbm = rsrp,
            sinrDb = sinr,
            networkGen = gen,
            handoffs = handoffs,
            currentWattageW = currentWattageW,
            peakCpuPercent = peakCpuPercent
        )

        return SimRfTelemetry(
            slotIndex = slotIndex,
            subscriptionId = subId,
            carrierName = carrier,
            networkGeneration = gen,
            rsrpDbm = rsrp,
            rsrqDb = rsrq,
            sinrDb = sinr,
            dataActivity = dataActivity,
            handoffsLast5Min = handoffs,
            modemHeatRiskScore = riskScore,
            isActiveDataSim = isActiveData
        )
    }

    private fun resolveNetworkGeneration(tm: TelephonyManager): String {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhoneState) return "Cellular"
        val type = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) tm.dataNetworkType else @Suppress("DEPRECATION") tm.networkType
        }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)

        return when (type) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
            TelephonyManager.NETWORK_TYPE_LTE -> "LTE / 4G"
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
            else -> "No Signal"
        }
    }

    private fun recordAndCountHandoffs(slotIndex: Int, currentGen: String): Int {
        val now = System.currentTimeMillis()
        val windowMs = 5 * 60 * 1000L
        val queue = handoffTimestamps.getOrPut(slotIndex) { ArrayDeque() }
        val prev = lastGenPerSlot.put(slotIndex, currentGen)
        if (prev != null && prev != currentGen && currentGen != "Cellular") {
            queue.addLast(now)
        }
        while (queue.isNotEmpty() && now - queue.first() > windowMs) {
            queue.removeFirst()
        }
        return queue.size
    }

    private fun computeModemHeatRiskScore(
        rsrpDbm: Int?,
        sinrDb: Int?,
        networkGen: String,
        handoffs: Int,
        currentWattageW: Float,
        peakCpuPercent: Float
    ): Int {
        var score = 0
        if (rsrpDbm != null) {
            score += when {
                rsrpDbm <= -118 -> 50
                rsrpDbm <= -110 -> 38
                rsrpDbm <= -102 -> 20
                rsrpDbm <= -95 -> 8
                else -> 0
            }
        }
        if (sinrDb != null) {
            score += when {
                sinrDb < -3 -> 25
                sinrDb < 0 -> 18
                sinrDb < 5 -> 8
                else -> 0
            }
        }
        if (networkGen.contains("5G")) {
            score += if ((rsrpDbm ?: -80) < -105) 14 else 6
        }
        score += (handoffs * 8).coerceAtMost(24)
        // Correlate high wattage when CPU is not heavily loaded -> modem PA draw
        if (currentWattageW >= 3.2f && peakCpuPercent < 35f && (rsrpDbm ?: -80) < -105) {
            score += 15
        }
        return score.coerceIn(0, 100)
    }

    @Suppress("DEPRECATION")
    fun collectWifiTelemetry(): WifiTelemetry {
        val info = runCatching { wifiManager.connectionInfo }.getOrNull()
        if (info == null || info.networkId == -1) {
            return WifiTelemetry(isConnected = false)
        }
        val freq = info.frequency
        val band = when {
            freq in 2400..2500 -> "2.4 GHz"
            freq in 4900..5900 -> "5 GHz"
            freq >= 5925 -> "6 GHz"
            else -> "--"
        }
        val rawSsid = info.ssid?.removeSurrounding("\"") ?: "Wi-Fi"
        val cleanSsid = if (rawSsid == "<unknown ssid>") "Connected Wi-Fi" else rawSsid
        return WifiTelemetry(
            isConnected = true,
            ssid = cleanSsid,
            rssiDbm = info.rssi,
            frequencyMhz = freq,
            bandLabel = band,
            linkSpeedMbps = info.linkSpeed
        )
    }

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    @Suppress("DEPRECATION")
    fun collectTopMobileDataApps(): List<AppNetworkUsage> {
        if (!hasUsageStatsPermission()) return emptyList()
        val endTime = System.currentTimeMillis()
        val startTime = endTime - 24L * 60L * 60L * 1000L
        val byUid = mutableMapOf<Int, Pair<Long, Long>>() // uid -> (fg, bg)

        runCatching {
            val stats = networkStatsManager.querySummary(
                ConnectivityManager.TYPE_MOBILE,
                null,
                startTime,
                endTime
            )
            val bucket = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                stats.getNextBucket(bucket)
                val uid = bucket.uid
                if (uid < 10_000) continue
                val total = bucket.rxBytes + bucket.txBytes
                val current = byUid[uid] ?: (0L to 0L)
                val updated = if (bucket.state == NetworkStats.Bucket.STATE_FOREGROUND) {
                    (current.first + total) to current.second
                } else {
                    current.first to (current.second + total)
                }
                byUid[uid] = updated
            }
            stats.close()
        }

        val pm = context.packageManager
        return byUid.entries
            .sortedByDescending { it.value.first + it.value.second }
            .take(8)
            .mapNotNull { (uid, bytesPair) ->
                val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: return@mapNotNull null
                val label = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }.getOrDefault(pkg.substringAfterLast('.'))
                AppNetworkUsage(
                    packageName = pkg,
                    appName = label,
                    foregroundBytes = bytesPair.first,
                    backgroundBytes = bytesPair.second
                )
            }
    }
}
