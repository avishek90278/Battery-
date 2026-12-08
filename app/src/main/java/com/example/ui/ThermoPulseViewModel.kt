package com.example.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ThermoPulseApp
import com.example.cooling.TurboCooldownRequest
import com.example.data.db.ThermalIncidentEntity
import com.example.model.AiDiagnosisUiState
import com.example.model.ChartSamplePoint
import com.example.model.CooldownSessionState
import com.example.model.PermissionChecklistState
import com.example.model.ShizukuStatus
import com.example.model.TelemetrySnapshot
import com.example.model.ThermoPulseTab
import com.example.model.UserSettings
import com.example.service.TelemetryForegroundService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ThermoPulseViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ThermoPulseApp
    private val shizukuBridge = app.shizukuBridge
    private val telemetryRepo = app.telemetryRepository
    private val settingsRepo = app.settingsRepository
    private val coolingOrchestrator = app.coolingOrchestrator
    private val aiDoctorRepo = app.aiDoctorRepository
    private val dao = app.database.dao()

    val telemetrySnapshot: StateFlow<TelemetrySnapshot> = telemetryRepo.snapshot
    val chartHistory: StateFlow<List<ChartSamplePoint>> = telemetryRepo.chartHistory
    val shizukuStatus: StateFlow<ShizukuStatus> = shizukuBridge.status
    val cooldownSession: StateFlow<CooldownSessionState> = coolingOrchestrator.session
    val hasGeminiApiKey: StateFlow<Boolean> = settingsRepo.hasGeminiApiKey

    val settings: StateFlow<UserSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UserSettings()
    )

    val incidentHistory: StateFlow<List<ThermalIncidentEntity>> = dao.observeIncidents().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _activeTab = MutableStateFlow(ThermoPulseTab.PULSE)
    val activeTab: StateFlow<ThermoPulseTab> = _activeTab.asStateFlow()

    private val _aiState = MutableStateFlow<AiDiagnosisUiState>(AiDiagnosisUiState.Idle)
    val aiState: StateFlow<AiDiagnosisUiState> = _aiState.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionChecklistState())
    val permissions: StateFlow<PermissionChecklistState> = _permissions.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        telemetryRepo.startSampling()
        TelemetryForegroundService.start(application)
        refreshPermissions()
        viewModelScope.launch {
            shizukuStatus.collect { status ->
                _permissions.value = _permissions.value.copy(shizukuStatus = status)
            }
        }
    }

    fun selectTab(tab: ThermoPulseTab) {
        _activeTab.value = tab
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val hasPhone = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        val hasLoc = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true

        shizukuBridge.refreshStatus()
        _permissions.value = PermissionChecklistState(
            shizukuStatus = shizukuBridge.status.value,
            hasUsageStats = telemetryRepo.hasUsageStatsPermission(),
            hasPhoneState = hasPhone,
            hasFineLocation = hasLoc,
            hasPostNotifications = hasNotif,
            hasWriteSettings = Settings.System.canWrite(ctx),
            hasOverlayPermission = Settings.canDrawOverlays(ctx)
        )
    }

    fun requestShizukuConnection() {
        shizukuBridge.requestPermissionOrBind()
        refreshPermissions()
    }

    fun forceStopPackage(packageName: String, label: String) {
        viewModelScope.launch {
            if (!shizukuStatus.value.isPrivilegedActive) {
                _snackbarEvents.tryEmit("Connect Shizuku to force-stop $label")
                return@launch
            }
            val ok = shizukuBridge.forceStopPackage(packageName)
            if (ok) {
                telemetryRepo.forceRefreshShizukuNow()
                _snackbarEvents.tryEmit("Force-stopped $label")
            } else {
                _snackbarEvents.tryEmit("Unable to force-stop $label (protected or unavailable)")
            }
        }
    }

    fun restrictPackage(packageName: String, label: String) {
        viewModelScope.launch {
            if (!shizukuStatus.value.isPrivilegedActive) {
                _snackbarEvents.tryEmit("Connect Shizuku to restrict $label")
                return@launch
            }
            val ok = shizukuBridge.setBackgroundRestriction(packageName, ignore = true)
            if (ok) {
                settingsRepo.addRestrictedPackage(packageName)
                _snackbarEvents.tryEmit("Restricted $label background execution")
            } else {
                _snackbarEvents.tryEmit("Failed to restrict $label")
            }
        }
    }

    fun restorePackage(packageName: String) {
        viewModelScope.launch {
            if (!shizukuStatus.value.isPrivilegedActive) {
                _snackbarEvents.tryEmit("Connect Shizuku to restore $packageName")
                return@launch
            }
            val ok = shizukuBridge.setBackgroundRestriction(packageName, ignore = false)
            if (ok) {
                settingsRepo.removeRestrictedPackage(packageName)
                _snackbarEvents.tryEmit("Restored background execution for $packageName")
            } else {
                _snackbarEvents.tryEmit("Unable to restore $packageName")
            }
        }
    }

    fun startTurboCooldown(request: TurboCooldownRequest) {
        coolingOrchestrator.startTurboCooldown(request)
        _activeTab.value = ThermoPulseTab.COOLER
    }

    fun stopAndRevertCooldown() {
        coolingOrchestrator.stopAndRevertSession()
        _snackbarEvents.tryEmit("Cooldown stopped and temporary power limits reverted")
    }

    fun triggerDeepDozeOnce() {
        viewModelScope.launch {
            if (!shizukuStatus.value.isPrivilegedActive) {
                _snackbarEvents.tryEmit("Connect Shizuku to trigger Deep Doze")
                return@launch
            }
            val ok = shizukuBridge.forceDeviceIdle(true)
            _snackbarEvents.tryEmit(if (ok) "Deep Doze force-idle triggered" else "Deep Doze command rejected")
        }
    }

    fun setAutoGuardEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoGuardEnabled(enabled) }
    }

    fun setAutoGuardTemp(tempC: Float) {
        viewModelScope.launch { settingsRepo.setAutoGuardTempThreshold(tempC) }
    }

    fun setAutoGuardAutoMitigate(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoGuardAutoMitigate(enabled) }
    }

    fun setTargetCooldownTemp(tempC: Float) {
        viewModelScope.launch { settingsRepo.setTargetCooldownTemp(tempC) }
    }

    fun setFloatingHudEnabled(enabled: Boolean) {
        val ctx = getApplication<Application>()
        if (enabled && !Settings.canDrawOverlays(ctx)) {
            _snackbarEvents.tryEmit("Grant Overlay permission in Setup Checklist first")
            return
        }
        viewModelScope.launch {
            settingsRepo.setFloatingHudEnabled(enabled)
            if (enabled) {
                TelemetryForegroundService.start(ctx)
                _snackbarEvents.tryEmit("Floating Telemetry HUD active")
            } else {
                _snackbarEvents.tryEmit("Floating Telemetry HUD hidden")
            }
        }
    }

    fun saveGeminiApiKey(key: String) {
        settingsRepo.saveGeminiApiKey(key)
        _snackbarEvents.tryEmit(
            if (key.isBlank()) "Gemini API key cleared (Offline Heuristic Engine active)"
            else "Gemini API key saved securely in Android Keystore"
        )
    }

    fun selectGeminiModel(model: String) {
        viewModelScope.launch { settingsRepo.setGeminiModel(model) }
    }

    fun runAiDiagnosis() {
        viewModelScope.launch {
            val apiKey = settingsRepo.getGeminiApiKey()
            val model = settings.value.selectedGeminiModel
            _aiState.value = AiDiagnosisUiState.Loading(
                stage = if (apiKey.isNotBlank()) {
                    "Packaging 15-min telemetry & querying $model..."
                } else {
                    "Analyzing hardware telemetry with Offline Heuristic Engine..."
                }
            )
            val snap = telemetrySnapshot.value
            val result = aiDoctorRepo.runDiagnosis(snap, apiKey, model)
            result.onSuccess { diagnosis ->
                _aiState.value = AiDiagnosisUiState.Success(diagnosis)
            }.onFailure { err ->
                val fallback = aiDoctorRepo.runOfflineHeuristicEngine(snap)
                _aiState.value = AiDiagnosisUiState.Error(
                    message = "Gemini API unavailable (${err.message ?: "network error"}). Showing Offline Heuristic diagnosis.",
                    fallbackResult = fallback
                )
            }
        }
    }

    fun clearIncidentHistory() {
        viewModelScope.launch {
            dao.clearIncidents()
            _snackbarEvents.tryEmit("Thermal incident timeline cleared")
        }
    }
}
