package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cooling.TurboCooldownRequest
import com.example.model.AiActionType
import com.example.model.ThermoPulseTab
import com.example.ui.ThermoPulseViewModel
import com.example.ui.components.SetupChecklistSheet
import com.example.ui.screens.AiDoctorScreen
import com.example.ui.screens.CoolerScreen
import com.example.ui.screens.ModemScreen
import com.example.ui.screens.ProcessesScreen
import com.example.ui.screens.PulseScreen
import com.example.ui.theme.GlassBorderBright
import com.example.ui.theme.GlassCardElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.ThermoPulseTheme
import com.example.ui.theme.thermalAccentForTemp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            ThermoPulseRoot()
        }
    }
}

@Composable
private fun ThermoPulseRoot(
    viewModel: ThermoPulseViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    val snapshot by viewModel.telemetrySnapshot.collectAsStateWithLifecycle()
    val chartHistory by viewModel.chartHistory.collectAsStateWithLifecycle()
    val shizukuStatus by viewModel.shizukuStatus.collectAsStateWithLifecycle()
    val cooldownSession by viewModel.cooldownSession.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasGeminiApiKey.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val incidents by viewModel.incidentHistory.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()

    var showSetupChecklist by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Smooth thermal-reactive ambient theme color based on live battery temperature
    val targetAccent = thermalAccentForTemp(snapshot.power.batteryTempC)
    val animatedThermalAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 800),
        label = "thermal_reactive_accent"
    )

    // Refresh permissions & Shizuku automatically on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Back press from secondary tabs returns to Pulse home tab
    BackHandler(enabled = activeTab != ThermoPulseTab.PULSE) {
        viewModel.selectTab(ThermoPulseTab.PULSE)
    }

    // Runtime permission launchers
    val phoneLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    fun safeStartActivity(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }

    fun openMobileNetworkSettings() {
        safeStartActivity(
            Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    ThermoPulseTheme(thermalAccent = animatedThermalAccent) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianVoid)
                .drawBehind {
                    // Thermal-reactive ambient top radial glow
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animatedThermalAccent.copy(alpha = 0.22f),
                                animatedThermalAccent.copy(alpha = 0.05f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, 0f),
                            radius = size.width * 0.95f
                        )
                    )
                },
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = 84.dp)
                )
            }
        ) { _ ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                val screenContentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 112.dp
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .statusBarsPadding()
                ) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                        },
                        label = "tab_content_transition"
                    ) { tab ->
                        when (tab) {
                            ThermoPulseTab.PULSE -> PulseScreen(
                                snapshot = snapshot,
                                chartHistory = chartHistory,
                                shizukuStatus = shizukuStatus,
                                permissions = permissions,
                                settings = settings,
                                onOpenSetupChecklist = { showSetupChecklist = true },
                                onJumpToCooler = { viewModel.selectTab(ThermoPulseTab.COOLER) },
                                onToggleFloatingHud = { enabled ->
                                    if (enabled && !permissions.hasOverlayPermission) {
                                        showSetupChecklist = true
                                    } else {
                                        viewModel.setFloatingHudEnabled(enabled)
                                    }
                                },
                                contentPadding = screenContentPadding
                            )

                            ThermoPulseTab.MODEM -> ModemScreen(
                                snapshot = snapshot,
                                hasUsageStatsPermission = permissions.hasUsageStats,
                                onOpenMobileNetworkSettings = { openMobileNetworkSettings() },
                                onOpenSetupChecklist = { showSetupChecklist = true },
                                contentPadding = screenContentPadding
                            )

                            ThermoPulseTab.PROCESSES -> ProcessesScreen(
                                snapshot = snapshot,
                                shizukuStatus = shizukuStatus,
                                restrictedPackages = settings.restrictedPackages,
                                onConnectShizuku = { showSetupChecklist = true },
                                onForceStop = { pkg, label -> viewModel.forceStopPackage(pkg, label) },
                                onRestrict = { pkg, label -> viewModel.restrictPackage(pkg, label) },
                                onRestore = { pkg -> viewModel.restorePackage(pkg) },
                                contentPadding = screenContentPadding
                            )

                            ThermoPulseTab.COOLER -> CoolerScreen(
                                snapshot = snapshot,
                                session = cooldownSession,
                                settings = settings,
                                onStartTurboCooldown = { req -> viewModel.startTurboCooldown(req) },
                                onStopAndRevert = { viewModel.stopAndRevertCooldown() },
                                onTriggerDeepDoze = { viewModel.triggerDeepDozeOnce() },
                                onToggleAutoGuard = { viewModel.setAutoGuardEnabled(it) },
                                onAutoGuardTempChange = { viewModel.setAutoGuardTemp(it) },
                                onToggleAutoMitigate = { viewModel.setAutoGuardAutoMitigate(it) },
                                onTargetTempChange = { viewModel.setTargetCooldownTemp(it) },
                                onOpenNetworkSettings = { openMobileNetworkSettings() },
                                onOpenAirplaneSettings = {
                                    safeStartActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
                                },
                                onOpenLocationSettings = {
                                    safeStartActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                },
                                contentPadding = screenContentPadding
                            )

                            ThermoPulseTab.AI_DOCTOR -> AiDoctorScreen(
                                aiState = aiState,
                                hasApiKey = hasApiKey,
                                settings = settings,
                                incidents = incidents,
                                onRunDiagnosis = { viewModel.runAiDiagnosis() },
                                onExecuteAiAction = { action ->
                                    when (action.actionType) {
                                        AiActionType.FORCE_STOP_PACKAGE -> {
                                            action.targetPackage?.let { pkg ->
                                                viewModel.forceStopPackage(pkg, action.title)
                                            }
                                        }
                                        AiActionType.RESTRICT_PACKAGE -> {
                                            action.targetPackage?.let { pkg ->
                                                viewModel.restrictPackage(pkg, action.title)
                                            }
                                        }
                                        AiActionType.OPEN_MOBILE_NETWORK_SETTINGS -> {
                                            openMobileNetworkSettings()
                                        }
                                        AiActionType.START_TURBO_COOLDOWN -> {
                                            val culprits = snapshot.topProcesses
                                                .filter { it.isUserApp && it.packageName != null && it.cpuPercent >= 12f }
                                                .take(3)
                                                .mapNotNull { it.packageName }
                                            viewModel.startTurboCooldown(
                                                TurboCooldownRequest(
                                                    packagesToForceStop = culprits,
                                                    enableLowPowerCap = true,
                                                    dimScreenBrightness = true,
                                                    triggerDeepDoze = false,
                                                    targetTempC = settings.targetCooldownTempC
                                                )
                                            )
                                        }
                                        AiActionType.OPEN_DISPLAY_SETTINGS -> {
                                            safeStartActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                                        }
                                        AiActionType.OPEN_BATTERY_SETTINGS -> {
                                            safeStartActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
                                        }
                                    }
                                },
                                onSaveApiKey = { viewModel.saveGeminiApiKey(it) },
                                onSelectModel = { viewModel.selectGeminiModel(it) },
                                onClearIncidents = { viewModel.clearIncidentHistory() },
                                contentPadding = screenContentPadding
                            )
                        }
                    }
                }

                // 5-Tab Floating Glass Bottom Bar
                FloatingGlassBottomBar(
                    activeTab = activeTab,
                    accentColor = animatedThermalAccent,
                    onSelectTab = { tab ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.selectTab(tab)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .widthIn(max = 560.dp)
                )
            }
        }

        if (showSetupChecklist) {
            SetupChecklistSheet(
                permissions = permissions,
                onDismiss = { showSetupChecklist = false },
                onConnectShizuku = { viewModel.requestShizukuConnection() },
                onOpenShizukuApp = {
                    val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                    if (launch != null) {
                        safeStartActivity(launch)
                    } else {
                        safeStartActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
                        )
                    }
                },
                onRequestPhoneAndLocation = {
                    phoneLocationLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_PHONE_STATE,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                },
                onRequestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.refreshPermissions()
                    }
                },
                onOpenUsageStatsSettings = {
                    safeStartActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                },
                onOpenWriteSettings = {
                    safeStartActivity(
                        Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                },
                onOpenOverlaySettings = {
                    safeStartActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun FloatingGlassBottomBar(
    activeTab: ThermoPulseTab,
    accentColor: Color,
    onSelectTab: (ThermoPulseTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(GlassCardElevated)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(accentColor.copy(alpha = 0.4f), GlassBorderBright)
                ),
                shape = shape
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ThermoPulseTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val icon: ImageVector = when (tab) {
                ThermoPulseTab.PULSE -> if (selected) Icons.Filled.MonitorHeart else Icons.Outlined.MonitorHeart
                ThermoPulseTab.MODEM -> if (selected) Icons.Filled.CellTower else Icons.Outlined.CellTower
                ThermoPulseTab.PROCESSES -> if (selected) Icons.Filled.Memory else Icons.Outlined.Memory
                ThermoPulseTab.COOLER -> if (selected) Icons.Filled.AcUnit else Icons.Outlined.AcUnit
                ThermoPulseTab.AI_DOCTOR -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
            }

            val pillBg by animateColorAsState(
                targetValue = if (selected) accentColor.copy(alpha = 0.16f) else Color.Transparent,
                animationSpec = tween(220),
                label = "nav_pill_bg"
            )
            val contentTint by animateColorAsState(
                targetValue = if (selected) accentColor else TextMuted,
                animationSpec = tween(220),
                label = "nav_pill_tint"
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(pillBg)
                    .clickable { onSelectTab(tab) }
                    .testTag("nav_tab_${tab.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = tab.label,
                    tint = contentTint,
                    modifier = Modifier.size(21.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentTint,
                    maxLines = 1
                )
            }
        }
    }
}
