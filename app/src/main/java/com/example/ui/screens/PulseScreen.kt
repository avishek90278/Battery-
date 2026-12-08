package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ChartSamplePoint
import com.example.model.HeatRootCause
import com.example.model.PermissionChecklistState
import com.example.model.ShizukuStatus
import com.example.model.TelemetrySnapshot
import com.example.model.ThermalZoneReading
import com.example.model.UserSettings
import com.example.ui.components.GlowingBezierTelemetryChart
import com.example.ui.components.ObsidianGlassCard
import com.example.ui.components.SpringHeroArcGauge
import com.example.ui.theme.BalancedEmerald
import com.example.ui.theme.CoolCyan
import com.example.ui.theme.LocalThermalAccent
import com.example.ui.theme.TabularMonoMedium
import com.example.ui.theme.TabularMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalCrimson
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WattageGold
import com.example.ui.theme.thermalAccentForTemp

@Composable
fun PulseScreen(
    snapshot: TelemetrySnapshot,
    chartHistory: List<ChartSamplePoint>,
    shizukuStatus: ShizukuStatus,
    permissions: PermissionChecklistState,
    settings: UserSettings,
    onOpenSetupChecklist: () -> Unit,
    onJumpToCooler: () -> Unit,
    onToggleFloatingHud: (Boolean) -> Unit,
    contentPadding: PaddingValues
) {
    val thermalAccent = LocalThermalAccent.current
    val haptic = LocalHapticFeedback.current
    val power = snapshot.power
    val heat = snapshot.heatClassification

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Shizuku / Setup Status Pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ThermoPulse AI",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = if (shizukuStatus.isPrivilegedActive) {
                            "Shizuku UID ${shizukuStatus.remoteUid} • Full HAL Telemetry"
                        } else {
                            "Standard Sensor Mode • Tap Setup for UID 2000"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                val pillColor = if (shizukuStatus.isPrivilegedActive) BalancedEmerald else WarmAmber
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(pillColor.copy(alpha = 0.14f))
                        .border(1.dp, pillColor.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenSetupChecklist()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("setup_shizuku_pill"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(pillColor)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (shizukuStatus.isPrivilegedActive) {
                            "UID ${shizukuStatus.remoteUid}"
                        } else {
                            "Connect Shizuku"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = pillColor,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!permissions.isAllReady) {
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "${permissions.grantedCount}/${permissions.totalCount}",
                            style = TabularMonoSmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // Instant Heat Culprit Pill
        item {
            val isElevated = heat.primaryCause != HeatRootCause.BALANCED
            val badgeColor = if (isElevated) thermalAccent else BalancedEmerald
            ObsidianGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onJumpToCooler()
                    }
                    .testTag("heat_culprit_card"),
                accentBorderColor = badgeColor,
                contentPadding = 14.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(badgeColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isElevated) Icons.Default.Warning else Icons.Default.Shield,
                                contentDescription = "Heat Culprit Status",
                                tint = badgeColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = heat.primaryCause.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = heat.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 2
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(CoolCyan.copy(alpha = 0.14f))
                            .border(1.dp, CoolCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AcUnit,
                                contentDescription = "Cooler",
                                tint = CoolCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Cool",
                                style = MaterialTheme.typography.labelMedium,
                                color = CoolCyan
                            )
                        }
                    }
                }
            }
        }

        // Hero Arc Gauges (Battery/Core Temp + Live Electrical Wattage)
        item {
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpringHeroArcGauge(
                        title = "Battery Temp",
                        valueText = "%.1f".format(power.batteryTempC),
                        unitText = "°C",
                        subtitle = "Status: ${power.thermalStatusLabel}",
                        progress = ((power.batteryTempC - 20f) / 30f).coerceIn(0.05f, 1f),
                        accentColor = thermalAccent
                    )

                    SpringHeroArcGauge(
                        title = if (power.isCharging) "Charge Power" else "Power Draw",
                        valueText = "%.2f".format(power.wattageW),
                        unitText = "W",
                        subtitle = "${"%.0f".format(power.instantCurrentMa)} mA • ${power.batteryLevelPct}%",
                        progress = (power.wattageW / if (power.isCharging) 45f else 12f).coerceIn(0.05f, 1f),
                        accentColor = if (power.isCharging) BalancedEmerald else WattageGold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 30-Second Thermal Headroom Forecast Bar
                val headroomText = power.thermalHeadroom30s?.let { h ->
                    val pct = (h * 100f).toInt().coerceIn(0, 150)
                    "$pct% of throttle ceiling (30s forecast)"
                } ?: "Thermal headroom forecast active on Android 11+"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "30s Forecast",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = headroomText,
                        style = TabularMonoSmall,
                        color = if ((power.thermalHeadroom30s ?: 0f) >= 0.85f) ThermalCrimson else thermalAccent
                    )
                }
            }
        }

        // Live Glowing Multi-Series Bezier Chart
        item {
            GlowingBezierTelemetryChart(samples = chartHistory)
        }

        // Multi-Zone Hardware Thermals Strip (Shizuku HAL dumpsys thermalservice)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HARDWARE THERMAL ZONES",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = if (snapshot.thermalZones.isNotEmpty()) {
                            "${snapshot.thermalZones.size} HAL sensors"
                        } else {
                            "Requires Shizuku"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                if (snapshot.thermalZones.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(snapshot.thermalZones.take(10), key = { it.name }) { zone ->
                            ThermalZoneChip(zone = zone)
                        }
                    }
                } else {
                    ObsidianGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSetupChecklist() },
                        contentPadding = 12.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = "Multi-zone sensors",
                                tint = CoolCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Connect Shizuku to unlock live CPU, GPU, Skin, Modem/PA, and Charger HAL sensors.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Electrical Power & Battery Diagnostics Grid
        item {
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = "Power telemetry",
                        tint = WattageGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ELECTRICAL POWER TELEMETRY",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        label = "Voltage",
                        value = "${power.voltageMv} mV",
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Avg Current",
                        value = "${"%.0f".format(power.averageCurrentMa)} mA",
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Charge Mode",
                        value = power.chargingType,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        label = "Capacity Now",
                        value = if (power.chargeCounterMah > 0) "${power.chargeCounterMah} mAh" else "${power.batteryLevelPct}%",
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Health / Cycles",
                        value = power.cycleCount?.let { "${power.healthLabel} ($it)" } ?: power.healthLabel,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Screen-On Drain",
                        value = power.screenOnDrainPctPerHr?.let { "${"%.1f".format(it)}%/hr" } ?: "Measuring...",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Quick Floating Telemetry HUD Toggle Card
        item {
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = "Floating HUD Overlay",
                            tint = CoolCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Floating Telemetry HUD",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "Draggable pill with live temp, W, dBm, CPU% & Quick Cool",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                    Switch(
                        checked = settings.floatingHudEnabled,
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFloatingHud(it)
                        },
                        modifier = Modifier.testTag("pulse_floating_hud_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CoolCyan,
                            checkedTrackColor = CoolCyan.copy(alpha = 0.25f)
                        )
                    )
                }
            }
        }

        // Setup Checklist Quick Row if permissions remain
        if (!permissions.isAllReady) {
            item {
                ObsidianGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSetupChecklist() }
                        .testTag("open_checklist_banner"),
                    contentPadding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Setup Checklist",
                                tint = WarmAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Hardware Access Checklist (${permissions.grantedCount}/${permissions.totalCount} ready)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = "Configure",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoolCyan
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThermalZoneChip(zone: ThermalZoneReading) {
    val color = thermalAccentForTemp(zone.temperatureC)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = zone.category.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "${"%.1f".format(zone.temperatureC)}°C",
            style = TabularMonoMedium,
            color = TextPrimary
        )
        Text(
            text = zone.name.take(14),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .padding(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = TabularMonoSmall,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
