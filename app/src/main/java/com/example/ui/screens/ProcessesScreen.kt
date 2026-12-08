package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.model.ProcessCpuInfo
import com.example.model.ShizukuStatus
import com.example.model.TelemetrySnapshot
import com.example.model.WakelockInfo
import com.example.ui.components.ObsidianGlassCard
import com.example.ui.theme.BalancedEmerald
import com.example.ui.theme.CoolCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TabularMonoMedium
import com.example.ui.theme.TabularMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalCrimson
import com.example.ui.theme.WarmAmber

@Composable
fun ProcessesScreen(
    snapshot: TelemetrySnapshot,
    shizukuStatus: ShizukuStatus,
    restrictedPackages: Set<String>,
    onConnectShizuku: () -> Unit,
    onForceStop: (String, String) -> Unit,
    onRestrict: (String, String) -> Unit,
    onRestore: (String) -> Unit,
    contentPadding: PaddingValues
) {
    val haptic = LocalHapticFeedback.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "CPU Processes & Wakelocks",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Live UID 2000 process profiler, partial wakelocks & reversible restrictions",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        if (!shizukuStatus.isPrivilegedActive) {
            item {
                ObsidianGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentBorderColor = WarmAmber
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.DeveloperBoard,
                            contentDescription = "Shizuku Required",
                            tint = WarmAmber,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Shizuku UID 2000 Required for Live Top & Wakelocks",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Android restricts /proc CPU% and dumpsys power wakelocks from standard apps. Connect Shizuku to inspect live processes and execute 1-tap Force-Stop / Restrict commands.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onConnectShizuku,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("processes_connect_shizuku_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WarmAmber,
                            contentColor = ObsidianVoid
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Connect Shizuku Now", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Wakelock & Hidden Drain Summary
        item {
            val summary = snapshot.drainSummary
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.LockOpen,
                        contentDescription = "Wakelock Inspector",
                        tint = CoolCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "WAKELOCK & HIDDEN DRAIN SUMMARY",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DrainStatCol("Active Locks", "${snapshot.activeWakelocks.size}")
                    DrainStatCol("Deep Doze", summary.deepDozeLabel.take(16))
                    DrainStatCol("Radio Active", summary.mobileRadioActiveLabel.take(16))
                }
            }
        }

        // Top CPU% Processes List
        item {
            Text(
                text = "TOP LIVE CPU PROCESSES (${snapshot.topProcesses.size})",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }

        if (snapshot.topProcesses.isEmpty()) {
            item {
                ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (shizukuStatus.isPrivilegedActive) {
                            "Sampling live process table via Shizuku top..."
                        } else {
                            "No process rows available until Shizuku UID 2000 bridge is connected."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }
        } else {
            items(snapshot.topProcesses, key = { "${it.pid}_${it.processName}" }) { proc ->
                ProcessRowCard(
                    proc = proc,
                    isRestricted = proc.packageName != null && proc.packageName in restrictedPackages,
                    onForceStop = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        proc.packageName?.let { onForceStop(it, proc.appLabel) }
                    },
                    onRestrict = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        proc.packageName?.let { onRestrict(it, proc.appLabel) }
                    }
                )
            }
        }

        // Active Wakelocks List
        if (snapshot.activeWakelocks.isNotEmpty()) {
            item {
                Text(
                    text = "ACTIVE WAKELOCKS (${snapshot.activeWakelocks.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }
            items(snapshot.activeWakelocks.take(10), key = { "${it.type}_${it.tag}_${it.uid}" }) { lock ->
                WakelockRowCard(lock = lock)
            }
        }

        // Restricted Apps Manager (1-Tap Restore)
        item {
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RESTRICTED APPS MANAGER (${restrictedPackages.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = "1-Tap Restore",
                        style = MaterialTheme.typography.labelSmall,
                        color = BalancedEmerald
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (restrictedPackages.isEmpty()) {
                    Text(
                        text = "Apps restricted via RUN_IN_BACKGROUND ignore will appear here so you can restore them anytime in 1 tap.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        restrictedPackages.sorted().forEach { pkg ->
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
                                    text = pkg,
                                    style = TabularMonoSmall,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = { onRestore(pkg) },
                                    modifier = Modifier.testTag("restore_pkg_$pkg"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Restore,
                                        contentDescription = "Restore $pkg",
                                        tint = BalancedEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Restore", color = BalancedEmerald, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProcessRowCard(
    proc: ProcessCpuInfo,
    isRestricted: Boolean,
    onForceStop: () -> Unit,
    onRestrict: () -> Unit
) {
    val cpuColor = when {
        proc.cpuPercent >= 40f -> ThermalCrimson
        proc.cpuPercent >= 20f -> WarmAmber
        else -> CoolCyan
    }

    ObsidianGlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = proc.appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1
                )
                Text(
                    text = "PID ${proc.pid} • RAM ${proc.ramDisplay} • ${proc.packageName ?: proc.processName}",
                    style = TabularMonoSmall,
                    color = TextMuted,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(cpuColor.copy(alpha = 0.16f))
                    .border(1.dp, cpuColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${"%.1f".format(proc.cpuPercent)}%",
                    style = TabularMonoMedium,
                    color = cpuColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (proc.packageName != null && proc.packageName != "com.thermopulse.monitor") {
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onForceStop,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("force_stop_${proc.packageName}"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.StopCircle,
                        contentDescription = "Force stop ${proc.appLabel}",
                        tint = ThermalCrimson,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Force Stop", color = ThermalCrimson, style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onRestrict,
                    enabled = !isRestricted,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("restrict_${proc.packageName}"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = "Restrict ${proc.appLabel}",
                        tint = if (isRestricted) TextMuted else WarmAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isRestricted) "Restricted" else "Restrict BG",
                        color = if (isRestricted) TextMuted else WarmAmber,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun WakelockRowCard(lock: WakelockInfo) {
    ObsidianGlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lock.tag,
                    style = TabularMonoSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = "${lock.type} • ${lock.packageName ?: "UID ${lock.uid ?: "--"}"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1
                )
            }
            Text(
                text = lock.durationLabel,
                style = TabularMonoSmall,
                color = WarmAmber
            )
        }
    }
}

@Composable
private fun DrainStatCol(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(text = value, style = TabularMonoSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
    }
}
