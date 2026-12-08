package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AppNetworkUsage
import com.example.model.SimRfTelemetry
import com.example.model.TelemetrySnapshot
import com.example.ui.components.ObsidianGlassCard
import com.example.ui.theme.BalancedEmerald
import com.example.ui.theme.CoolCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalViolet
import com.example.ui.theme.TabularMonoMedium
import com.example.ui.theme.TabularMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalCrimson
import com.example.ui.theme.WarmAmber

@Composable
fun ModemScreen(
    snapshot: TelemetrySnapshot,
    hasUsageStatsPermission: Boolean,
    onOpenMobileNetworkSettings: () -> Unit,
    onOpenSetupChecklist: () -> Unit,
    contentPadding: PaddingValues
) {
    val maxRisk = snapshot.maxModemHeatRisk
    val riskColor = when {
        maxRisk >= 65 -> ThermalCrimson
        maxRisk >= 40 -> WarmAmber
        else -> BalancedEmerald
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Cellular RF & Modem Heat",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Dual-SIM RSRP/RSRQ/SINR diagnostics & PA transmit overdrive detector",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Modem Overdrive Heat Risk Meter
        item {
            ObsidianGlassCard(
                modifier = Modifier.fillMaxWidth(),
                accentBorderColor = riskColor
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CellTower,
                            contentDescription = "Modem Overdrive Detector",
                            tint = riskColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "MODEM HEAT RISK SCORE",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    Text(
                        text = "$maxRisk / 100",
                        style = TabularMonoMedium,
                        color = riskColor,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = { (maxRisk / 100f).coerceIn(0.02f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    color = riskColor,
                    trackColor = Color.White.copy(alpha = 0.08f)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = when {
                        maxRisk >= 65 -> "High PA transmit overdrive detected (weak RSRP/SINR or rapid 5G/4G handoffs). Locking LTE cuts modem wattage sharply."
                        maxRisk >= 40 -> "Moderate RF path loss. Keep an eye on 5G fringe signal drain."
                        else -> "Clean cellular RF link — modem power amplifier operating in low-heat envelope."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onOpenMobileNetworkSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("modem_open_network_settings_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoolCyan,
                        contentColor = ObsidianVoid
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SettingsInputAntenna,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Open Mobile Network Settings (5G → LTE)",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Dual-SIM RF Telemetry Cards
        items(snapshot.sims, key = { "${it.slotIndex}_${it.subscriptionId}" }) { sim ->
            SimTelemetryCard(sim = sim)
        }

        // Wi-Fi RF Telemetry Card
        item {
            val wifi = snapshot.wifi
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = "Wi-Fi RF",
                            tint = CoolCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "WI-FI RADIO TELEMETRY",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                            Text(
                                text = if (wifi.isConnected) wifi.ssid else "Not Connected",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                        }
                    }

                    Text(
                        text = if (wifi.isConnected) wifi.bandLabel else "OFF",
                        style = TabularMonoSmall,
                        color = if (wifi.isConnected) BalancedEmerald else TextMuted
                    )
                }

                if (wifi.isConnected) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SmallRfStat("RSSI", "${wifi.rssiDbm} dBm")
                        SmallRfStat("Frequency", "${wifi.frequencyMhz} MHz")
                        SmallRfStat("Link Speed", "${wifi.linkSpeedMbps} Mbps")
                    }
                }
            }
        }

        // Per-App Mobile Data Usage (NetworkStatsManager)
        item {
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.DataUsage,
                            contentDescription = "Mobile Data Usage",
                            tint = SignalViolet,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TOP MOBILE DATA APPS (24H)",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    if (!hasUsageStatsPermission) {
                        Text(
                            text = "Grant Access",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoolCyan
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (!hasUsageStatsPermission) {
                    Text(
                        text = "Enable Usage Access (PACKAGE_USAGE_STATS) in Setup Checklist to inspect per-app foreground vs background cellular traffic.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onOpenSetupChecklist,
                        modifier = Modifier.testTag("modem_grant_usage_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignalViolet.copy(alpha = 0.22f),
                            contentColor = TextPrimary
                        )
                    ) {
                        Text("Open Setup Checklist")
                    }
                } else if (snapshot.topMobileDataApps.isEmpty()) {
                    Text(
                        text = "No mobile data traffic recorded in the last 24 hours.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        snapshot.topMobileDataApps.forEach { app ->
                            AppNetworkRow(app = app)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimTelemetryCard(sim: SimRfTelemetry) {
    val rsrpNorm = sim.rsrpDbm?.let { ((it + 135f) / 65f).coerceIn(0.05f, 1f) } ?: 0.05f
    val rsrqNorm = sim.rsrqDb?.let { ((it + 22f) / 18f).coerceIn(0.05f, 1f) } ?: 0.05f
    val sinrNorm = sim.sinrDb?.let { ((it + 10f) / 35f).coerceIn(0.05f, 1f) } ?: 0.05f

    val rsrpColor = when {
        sim.rsrpDbm == null -> TextMuted
        sim.rsrpDbm <= -110 -> ThermalCrimson
        sim.rsrpDbm <= -100 -> WarmAmber
        else -> BalancedEmerald
    }
    val sinrColor = when {
        sim.sinrDb == null -> TextMuted
        sim.sinrDb < 0 -> ThermalCrimson
        sim.sinrDb < 8 -> WarmAmber
        else -> CoolCyan
    }

    ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.NetworkCell,
                    contentDescription = "SIM Slot ${sim.slotIndex + 1}",
                    tint = CoolCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "SIM ${sim.slotIndex + 1} • ${sim.carrierName}",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Data: ${sim.dataActivity} • Handoffs (5m): ${sim.handoffsLast5Min}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(CoolCyan.copy(alpha = 0.16f))
                    .border(1.dp, CoolCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = sim.networkGeneration,
                    style = TabularMonoSmall,
                    color = CoolCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            MiniSignalArc(
                label = "RSRP",
                valueText = sim.rsrpDbm?.let { "$it" } ?: "--",
                unit = "dBm",
                progress = rsrpNorm,
                color = rsrpColor
            )
            MiniSignalArc(
                label = "RSRQ",
                valueText = sim.rsrqDb?.let { "$it" } ?: "--",
                unit = "dB",
                progress = rsrqNorm,
                color = SignalViolet
            )
            MiniSignalArc(
                label = "SINR",
                valueText = sim.sinrDb?.let { "$it" } ?: "--",
                unit = "dB",
                progress = sinrNorm,
                color = sinrColor
            )
        }
    }
}

@Composable
private fun MiniSignalArc(
    label: String,
    valueText: String,
    unit: String,
    progress: Float,
    color: Color
) {
    val animProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.05f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "rf_mini_arc"
    )
    Box(
        modifier = Modifier.size(88.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 6.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val sz = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                color = Color.White.copy(alpha = 0.08f),
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = sz,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = 140f,
                sweepAngle = 260f * animProgress,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = sz,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text(text = valueText, style = TabularMonoMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            Text(text = unit, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

@Composable
private fun SmallRfStat(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(text = value, style = TabularMonoSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AppNetworkRow(app: AppNetworkUsage) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = app.appName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 1)
            Text(
                text = "FG ${formatBytes(app.foregroundBytes)} • BG ${formatBytes(app.backgroundBytes)}",
                style = TabularMonoSmall,
                color = TextMuted
            )
        }
        Text(
            text = formatBytes(app.totalBytes),
            style = TabularMonoSmall,
            color = SignalViolet,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun formatBytes(bytes: Long): String {
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1024.0 -> "${"%.2f".format(mb / 1024.0)} GB"
        mb >= 1.0 -> "${"%.1f".format(mb)} MB"
        else -> "${"%.0f".format(kb)} KB"
    }
}
