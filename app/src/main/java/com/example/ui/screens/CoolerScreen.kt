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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cooling.TurboCooldownRequest
import com.example.model.CooldownSessionState
import com.example.model.CooldownStepStatus
import com.example.model.TelemetrySnapshot
import com.example.model.UserSettings
import com.example.ui.components.CryogenicCooldownCanvas
import com.example.ui.components.ObsidianGlassCard
import com.example.ui.theme.BalancedEmerald
import com.example.ui.theme.CoolCyan
import com.example.ui.theme.GlassCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TabularMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalCrimson
import com.example.ui.theme.WarmAmber
import kotlin.math.roundToInt

@Composable
fun CoolerScreen(
    snapshot: TelemetrySnapshot,
    session: CooldownSessionState,
    settings: UserSettings,
    onStartTurboCooldown: (TurboCooldownRequest) -> Unit,
    onStopAndRevert: () -> Unit,
    onTriggerDeepDoze: () -> Unit,
    onToggleAutoGuard: (Boolean) -> Unit,
    onAutoGuardTempChange: (Float) -> Unit,
    onToggleAutoMitigate: (Boolean) -> Unit,
    onTargetTempChange: (Float) -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onOpenAirplaneSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    contentPadding: PaddingValues
) {
    val haptic = LocalHapticFeedback.current
    var showCulpritDialog by remember { mutableStateOf(false) }

    val startTemp = if (session.isActive || session.isCompleted) session.startTempC else snapshot.power.batteryTempC
    val currentTemp = if (session.isActive) session.currentTempC else snapshot.power.batteryTempC
    val wattageLabel = if (session.isActive || session.isCompleted) {
        "${"%.1f".format(session.startWattageW)}W → ${"%.1f".format(session.currentWattageW)}W"
    } else {
        "Live ${"%.2f".format(snapshot.power.wattageW)}W"
    }
    val velocityLabel = if (session.isActive || session.isCompleted) {
        "${"%.2f".format(session.coolingVelocityCPerMin)} °C/min"
    } else {
        "Ready"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Smart Active Cooler",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Real reversible Shizuku mitigation & live °C/min cooling velocity",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Cryogenic Live Cooldown Canvas
        item {
            CryogenicCooldownCanvas(
                isActive = session.isActive,
                startTempC = startTemp,
                currentTempC = currentTemp,
                targetTempC = settings.targetCooldownTempC,
                wattageDropLabel = wattageLabel,
                velocityLabel = velocityLabel
            )
        }

        // Primary Launch or Revert Action
        item {
            if (session.isActive) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStopAndRevert()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("stop_revert_cooldown_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ThermalCrimson,
                        contentColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Stop & Revert Temporary Power Limits", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showCulpritDialog = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("launch_turbo_cooldown_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoolCyan,
                        contentColor = ObsidianVoid
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(imageVector = Icons.Default.AcUnit, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Launch Turbo Cooldown", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Live Step-by-Step Pipeline Execution Log
        if (session.steps.isNotEmpty()) {
            item {
                ObsidianGlassCard(modifier = Modifier.fillMaxWidth(), accentBorderColor = CoolCyan) {
                    Text(
                        text = "COOLDOWN PIPELINE EXECUTION",
                        style = MaterialTheme.typography.labelMedium,
                        color = CoolCyan
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        session.steps.forEach { step ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                when (step.status) {
                                    CooldownStepStatus.RUNNING -> CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = CoolCyan
                                    )
                                    CooldownStepStatus.COMPLETED -> Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Completed",
                                        tint = BalancedEmerald,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    CooldownStepStatus.FAILED -> Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = "Failed",
                                        tint = ThermalCrimson,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    else -> Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(TextMuted)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = step.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = step.detail,
                                        style = TabularMonoSmall,
                                        color = TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1-Tap Hardware Cooling Shortcuts
        item {
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "1-TAP THERMAL MITIGATION SHORTCUTS",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CoolingShortcutButton(
                        icon = Icons.Default.NetworkCell,
                        label = "5G → LTE",
                        onClick = onOpenNetworkSettings,
                        modifier = Modifier.weight(1f).testTag("shortcut_5g_lte")
                    )
                    CoolingShortcutButton(
                        icon = Icons.Default.AirplanemodeActive,
                        label = "Airplane",
                        onClick = onOpenAirplaneSettings,
                        modifier = Modifier.weight(1f).testTag("shortcut_airplane")
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CoolingShortcutButton(
                        icon = Icons.Default.LocationOn,
                        label = "Location",
                        onClick = onOpenLocationSettings,
                        modifier = Modifier.weight(1f).testTag("shortcut_location")
                    )
                    CoolingShortcutButton(
                        icon = Icons.Default.Bedtime,
                        label = "Deep Doze",
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTriggerDeepDoze()
                        },
                        modifier = Modifier.weight(1f).testTag("shortcut_deep_doze")
                    )
                }
            }
        }

        // Auto-Thermal Guard Rules
        item {
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "Auto-Thermal Guard",
                            tint = WarmAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Auto-Thermal Guard",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "Alert with 1-tap Cooldown at ≥ ${"%.1f".format(settings.autoGuardTempThresholdC)}°C or MODERATE",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                    Switch(
                        checked = settings.autoGuardEnabled,
                        onCheckedChange = onToggleAutoGuard,
                        modifier = Modifier.testTag("auto_guard_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = WarmAmber,
                            checkedTrackColor = WarmAmber.copy(alpha = 0.25f)
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Alert Threshold: ${"%.1f".format(settings.autoGuardTempThresholdC)}°C",
                    style = TabularMonoSmall,
                    color = WarmAmber
                )
                Slider(
                    value = settings.autoGuardTempThresholdC,
                    onValueChange = { onAutoGuardTempChange((it * 2).roundToInt() / 2f) },
                    valueRange = 37f..46f,
                    colors = SliderDefaults.colors(thumbColor = WarmAmber, activeTrackColor = WarmAmber)
                )

                Text(
                    text = "Target Cooldown Temp: ${"%.1f".format(settings.targetCooldownTempC)}°C",
                    style = TabularMonoSmall,
                    color = CoolCyan
                )
                Slider(
                    value = settings.targetCooldownTempC,
                    onValueChange = { onTargetTempChange((it * 2).roundToInt() / 2f) },
                    valueRange = 32f..39f,
                    colors = SliderDefaults.colors(thumbColor = CoolCyan, activeTrackColor = CoolCyan)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Apply Reversible CPU Cap",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Off by default: sends high-priority alert with 1-tap action instead.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    Switch(
                        checked = settings.autoGuardAutoMitigate,
                        onCheckedChange = onToggleAutoMitigate,
                        modifier = Modifier.testTag("auto_mitigate_switch")
                    )
                }
            }
        }
    }

    if (showCulpritDialog) {
        val candidateCulprits = snapshot.topProcesses
            .filter { it.packageName != null && it.packageName != "com.thermopulse.monitor" && it.isUserApp }
            .take(5)
        val selectedPkgs = remember(candidateCulprits) {
            mutableStateListOf<String>().apply {
                addAll(candidateCulprits.filter { it.cpuPercent >= 12f }.mapNotNull { it.packageName })
            }
        }
        var enableLowPower by remember { mutableStateOf(true) }
        var dimBrightness by remember { mutableStateOf(true) }
        var triggerDoze by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showCulpritDialog = false },
            containerColor = GlassCardElevated,
            title = {
                Text("Turbo Cooldown Checklist", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Detected Root Cause: ${snapshot.heatClassification.primaryCause.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = CoolCyan
                    )
                    if (candidateCulprits.isNotEmpty()) {
                        Text("Force-stop detected apps (Shizuku):", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        candidateCulprits.forEach { proc ->
                            val pkg = proc.packageName ?: return@forEach
                            val checked = pkg in selectedPkgs
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selectedPkgs.remove(pkg) else selectedPkgs.add(pkg)
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = {
                                    if (it) selectedPkgs.add(pkg) else selectedPkgs.remove(pkg)
                                })
                                Text(
                                    text = "${proc.appLabel} (${"%.1f".format(proc.cpuPercent)}% CPU)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "No runaway user apps detected (or Shizuku inactive). System power optimizations can still run.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { enableLowPower = !enableLowPower },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = enableLowPower, onCheckedChange = { enableLowPower = it })
                        Text("Temporary CPU cap (auto-reverts when cool)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { dimBrightness = !dimBrightness },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = dimBrightness, onCheckedChange = { dimBrightness = it })
                        Text("Step down display brightness to 30%", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { triggerDoze = !triggerDoze },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = triggerDoze, onCheckedChange = { triggerDoze = it })
                        Text("Trigger Deep Doze (force-idle)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCulpritDialog = false
                        onStartTurboCooldown(
                            TurboCooldownRequest(
                                packagesToForceStop = selectedPkgs.toList(),
                                enableLowPowerCap = enableLowPower,
                                dimScreenBrightness = dimBrightness,
                                triggerDeepDoze = triggerDoze,
                                targetTempC = settings.targetCooldownTempC
                            )
                        )
                    },
                    modifier = Modifier.testTag("confirm_turbo_cooldown_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = CoolCyan, contentColor = ObsidianVoid)
                ) {
                    Text("Execute Cooldown")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCulpritDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun CoolingShortcutButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = CoolCyan, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextPrimary, maxLines = 1)
    }
}
