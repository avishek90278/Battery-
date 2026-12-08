package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.db.ThermalIncidentEntity
import com.example.model.AiActionItem
import com.example.model.AiDiagnosisResult
import com.example.model.AiDiagnosisUiState
import com.example.model.UserSettings
import com.example.ui.components.ObsidianGlassCard
import com.example.ui.components.ShimmerLoadingCard
import com.example.ui.theme.BalancedEmerald
import com.example.ui.theme.CoolCyan
import com.example.ui.theme.GlassCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalViolet
import com.example.ui.theme.TabularMonoMedium
import com.example.ui.theme.TabularMonoSmall
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThermalCrimson
import com.example.ui.theme.WarmAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AiDoctorScreen(
    aiState: AiDiagnosisUiState,
    hasApiKey: Boolean,
    settings: UserSettings,
    incidents: List<ThermalIncidentEntity>,
    onRunDiagnosis: () -> Unit,
    onExecuteAiAction: (AiActionItem) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onClearIncidents: () -> Unit,
    contentPadding: PaddingValues
) {
    val haptic = LocalHapticFeedback.current
    var showKeySettingsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Thermal Doctor",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = if (hasApiKey) {
                            "Gemini REST (${settings.selectedGeminiModel}) • Keystore Encrypted"
                        } else {
                            "Offline Heuristic Engine Active • Add Gemini Key for Cloud AI"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                IconButton(
                    onClick = { showKeySettingsDialog = true },
                    modifier = Modifier.testTag("ai_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Gemini API Key & Model Settings",
                        tint = CoolCyan
                    )
                }
            }
        }

        // Model Selector & Primary Run Diagnosis CTA
        item {
            ObsidianGlassCard(modifier = Modifier.fillMaxWidth(), accentBorderColor = SignalViolet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("gemini-2.5-flash", "gemini-2.5-pro").forEach { modelId ->
                        val selected = settings.selectedGeminiModel == modelId
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectModel(modelId) },
                            label = {
                                Text(
                                    text = if (modelId == "gemini-2.5-flash") "2.5 Flash" else "2.5 Pro",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SignalViolet.copy(alpha = 0.25f),
                                selectedLabelColor = TextPrimary
                            )
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = if (hasApiKey) "Key Set" else "No Key",
                        style = TabularMonoSmall,
                        color = if (hasApiKey) BalancedEmerald else WarmAmber,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showKeySettingsDialog = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRunDiagnosis()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("run_ai_diagnosis_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalViolet,
                        contentColor = ObsidianVoid
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (hasApiKey) "Run Gemini Deep Diagnosis" else "Run Instant Heuristic Diagnosis",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Dynamic Diagnosis Result / Loading Shimmer
        item {
            when (aiState) {
                is AiDiagnosisUiState.Idle -> {
                    ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Ready to Inspect 15-Minute Telemetry Snapshot",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Packages multi-zone temps, wattage curve, 30s thermal headroom, Dual-SIM RSRP/SINR & handoffs, top CPU processes, and active wakelocks into a structured diagnostic report with 1-tap fix buttons.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                is AiDiagnosisUiState.Loading -> {
                    ShimmerLoadingCard(stageLabel = aiState.stage)
                }
                is AiDiagnosisUiState.Success -> {
                    DiagnosisResultCard(
                        result = aiState.result,
                        warningBanner = null,
                        onExecuteAction = onExecuteAiAction
                    )
                }
                is AiDiagnosisUiState.Error -> {
                    if (aiState.fallbackResult != null) {
                        DiagnosisResultCard(
                            result = aiState.fallbackResult,
                            warningBanner = aiState.message,
                            onExecuteAction = onExecuteAiAction
                        )
                    } else {
                        ObsidianGlassCard(modifier = Modifier.fillMaxWidth(), accentBorderColor = ThermalCrimson) {
                            Text(text = aiState.message, style = MaterialTheme.typography.bodySmall, color = ThermalCrimson)
                        }
                    }
                }
            }
        }

        // Thermal Incident Timeline (Room DB)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "THERMAL INCIDENT TIMELINE (${incidents.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                if (incidents.isNotEmpty()) {
                    IconButton(onClick = onClearIncidents) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear incident timeline",
                            tint = TextMuted
                        )
                    }
                }
            }
        }

        if (incidents.isEmpty()) {
            item {
                ObsidianGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No thermal incidents or Turbo Cooldown sessions logged yet. Completed cooldowns and overheating spikes appear here automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }
        } else {
            items(incidents, key = { it.id }) { incident ->
                IncidentTimelineCard(incident = incident)
            }
        }
    }

    if (showKeySettingsDialog) {
        var keyInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showKeySettingsDialog = false },
            containerColor = GlassCardElevated,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.Key, contentDescription = null, tint = CoolCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Gemini API Key (Encrypted)", color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Stored locally via Android Keystore EncryptedSharedPreferences. Leave blank to use the built-in Offline Heuristic Engine.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text(if (hasApiKey) "Replace saved API key" else "Enter Gemini API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_api_key_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveApiKey(keyInput)
                        showKeySettingsDialog = false
                    },
                    modifier = Modifier.testTag("save_gemini_key_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = CoolCyan, contentColor = ObsidianVoid)
                ) {
                    Text("Save Key")
                }
            },
            dismissButton = {
                Row {
                    if (hasApiKey) {
                        TextButton(onClick = {
                            onSaveApiKey("")
                            showKeySettingsDialog = false
                        }) {
                            Text("Clear", color = ThermalCrimson)
                        }
                    }
                    TextButton(onClick = { showKeySettingsDialog = false }) {
                        Text("Close", color = TextSecondary)
                    }
                }
            }
        )
    }
}

@Composable
private fun DiagnosisResultCard(
    result: AiDiagnosisResult,
    warningBanner: String?,
    onExecuteAction: (AiActionItem) -> Unit
) {
    val riskColor = when {
        result.thermalRiskScore >= 8 -> ThermalCrimson
        result.thermalRiskScore >= 5 -> WarmAmber
        else -> BalancedEmerald
    }
    val badgeScale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "risk_badge_scale"
    )

    ObsidianGlassCard(modifier = Modifier.fillMaxWidth(), accentBorderColor = riskColor) {
        if (warningBanner != null) {
            Text(
                text = warningBanner,
                style = MaterialTheme.typography.labelSmall,
                color = WarmAmber,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.engineLabel.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = CoolCyan
                )
                Text(
                    text = result.primaryRootCause,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }

            Box(
                modifier = Modifier
                    .scale(badgeScale)
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(riskColor.copy(alpha = 0.16f))
                    .border(1.5.dp, riskColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${result.thermalRiskScore}/10",
                        style = TabularMonoSmall,
                        color = riskColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(text = "RISK", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = result.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary
        )

        if (result.hardwareBreakdown.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                result.hardwareBreakdown.forEach { bullet ->
                    Text(
                        text = "• $bullet",
                        style = TabularMonoSmall,
                        color = TextSecondary
                    )
                }
            }
        }

        if (result.actions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "1-TAP RECOMMENDED FIXES",
                style = MaterialTheme.typography.labelMedium,
                color = CoolCyan
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                result.actions.forEachIndexed { idx, action ->
                    OutlinedButton(
                        onClick = { onExecuteAction(action) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_fix_action_$idx"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = action.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                                if (action.description.isNotBlank()) {
                                    Text(
                                        text = action.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Execute ${action.title}",
                                tint = CoolCyan
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IncidentTimelineCard(incident: ThermalIncidentEntity) {
    val formatter = remember { SimpleDateFormat("MMM dd • HH:mm", Locale.getDefault()) }
    ObsidianGlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = incident.primaryRootCause,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatter.format(Date(incident.timestampMs)),
                style = TabularMonoSmall,
                color = TextMuted
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        val endStr = incident.endTempC?.let { " → ${"%.1f".format(it)}°C" } ?: ""
        val velStr = incident.coolingVelocityCPerMin?.let { " • ${"%.2f".format(it)}°C/min" } ?: ""
        Text(
            text = "${"%.1f".format(incident.peakTempC)}°C$endStr • ${"%.1f".format(incident.wattageStartW)}W$velStr",
            style = TabularMonoMedium,
            color = CoolCyan
        )
        if (incident.actionsTakenSummary.isNotBlank()) {
            Text(
                text = incident.actionsTakenSummary,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}
