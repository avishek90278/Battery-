package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.PermissionChecklistState
import com.example.model.ShizukuConnectionState
import com.example.ui.theme.BalancedEmerald
import com.example.ui.theme.CoolCyan
import com.example.ui.theme.GlassCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupChecklistSheet(
    permissions: PermissionChecklistState,
    onDismiss: () -> Unit,
    onConnectShizuku: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onRequestPhoneAndLocation: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenUsageStatsSettings: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = GlassCardElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Hardware Access Checklist",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                text = "Grant Shizuku and Android telemetry permissions for full UID 2000 sensors, dual-SIM RF metrics, active cooling, and Floating HUD.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(4.dp))

            val shizukuSubtitle = when (permissions.shizukuStatus.state) {
                ShizukuConnectionState.CONNECTED -> "Connected (UID ${permissions.shizukuStatus.remoteUid})"
                ShizukuConnectionState.PERMISSION_REQUIRED -> "Shizuku running — tap Authorize"
                ShizukuConnectionState.CONNECTING -> "Binding AIDL UserService..."
                ShizukuConnectionState.STOPPED -> "Shizuku installed but stopped — start via Wireless Debugging"
                ShizukuConnectionState.NOT_INSTALLED -> "Shizuku not detected — fallback standard APIs active"
            }
            ChecklistRow(
                title = "Shizuku Privileged Bridge (UID 2000)",
                subtitle = shizukuSubtitle,
                granted = permissions.shizukuStatus.isPrivilegedActive,
                actionLabel = if (permissions.shizukuStatus.state == ShizukuConnectionState.STOPPED) "Open" else "Connect",
                tag = "checklist_shizuku",
                onAction = {
                    if (permissions.shizukuStatus.state == ShizukuConnectionState.STOPPED) {
                        onOpenShizukuApp()
                    } else {
                        onConnectShizuku()
                    }
                }
            )

            ChecklistRow(
                title = "Phone State (Dual-SIM RSRP/SINR)",
                subtitle = "READ_PHONE_STATE for live per-SIM carrier & RF metrics",
                granted = permissions.hasPhoneState,
                actionLabel = "Grant",
                tag = "checklist_phone",
                onAction = onRequestPhoneAndLocation
            )

            ChecklistRow(
                title = "Fine Location (Cell Info & Wi-Fi)",
                subtitle = "ACCESS_FINE_LOCATION for cellular tower & Wi-Fi telemetry",
                granted = permissions.hasFineLocation,
                actionLabel = "Grant",
                tag = "checklist_location",
                onAction = onRequestPhoneAndLocation
            )

            ChecklistRow(
                title = "Usage Access (24h Mobile Data)",
                subtitle = "PACKAGE_USAGE_STATS for per-app foreground/background traffic",
                granted = permissions.hasUsageStats,
                actionLabel = "Settings",
                tag = "checklist_usage",
                onAction = onOpenUsageStatsSettings
            )

            ChecklistRow(
                title = "Thermal Guard Notifications",
                subtitle = "POST_NOTIFICATIONS for live readout & overheating alerts",
                granted = permissions.hasPostNotifications,
                actionLabel = "Grant",
                tag = "checklist_notif",
                onAction = onRequestNotifications
            )

            ChecklistRow(
                title = "Modify System Settings",
                subtitle = "WRITE_SETTINGS for brightness cooling step-down",
                granted = permissions.hasWriteSettings,
                actionLabel = "Settings",
                tag = "checklist_write_settings",
                onAction = onOpenWriteSettings
            )

            ChecklistRow(
                title = "Floating Telemetry HUD Overlay",
                subtitle = "SYSTEM_ALERT_WINDOW for draggable live pill",
                granted = permissions.hasOverlayPermission,
                actionLabel = "Settings",
                tag = "checklist_overlay",
                onAction = onOpenOverlaySettings
            )
        }
    }
}

@Composable
private fun ChecklistRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    tag: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(
                1.dp,
                if (granted) BalancedEmerald.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(14.dp)
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (granted) "Granted" else "Not granted",
                tint = if (granted) BalancedEmerald else WarmAmber,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }

        if (!granted) {
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onAction,
                modifier = Modifier.testTag(tag),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CoolCyan,
                    contentColor = ObsidianVoid
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
