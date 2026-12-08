package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.ThermoPulseApp
import com.example.cooling.TurboCooldownRequest
import com.example.model.TelemetrySnapshot
import com.example.model.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Persistent Foreground Service driving live thermal/wattage notifications,
 * Auto-Thermal Guard overheating alerts (with 1-tap Turbo Cooldown action),
 * and the optional Floating Telemetry HUD overlay.
 */
class TelemetryForegroundService : Service() {

    companion object {
        const val CHANNEL_TELEMETRY = "thermopulse_live_telemetry"
        const val CHANNEL_THERMAL_ALERT = "thermopulse_thermal_guard_alert"
        const val NOTIF_ID_ONGOING = 1001
        const val NOTIF_ID_ALERT = 1002

        const val ACTION_START = "com.thermopulse.monitor.action.START"
        const val ACTION_TRIGGER_QUICK_COOL = "com.thermopulse.monitor.action.QUICK_COOL"
        const val ACTION_STOP_SERVICE = "com.thermopulse.monitor.action.STOP"

        fun start(context: Context) {
            val intent = Intent(context, TelemetryForegroundService::class.java).apply {
                action = ACTION_START
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var notificationManager: NotificationManager
    private var hudOverlay: FloatingHudOverlayManager? = null
    private var lastAlertTimeMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannels()

        val app = application as ThermoPulseApp
        app.telemetryRepository.startSampling()

        hudOverlay = FloatingHudOverlayManager(
            context = this,
            onQuickCoolClick = { triggerQuickCool() },
            onOpenAppClick = {
                val launch = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(launch)
            }
        )

        observeStreams(app)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TRIGGER_QUICK_COOL -> {
                triggerQuickCool()
            }
        }

        val initialNotif = buildLiveNotification((application as ThermoPulseApp).telemetryRepository.snapshot.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID_ONGOING,
                initialNotif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID_ONGOING,
                initialNotif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID_ONGOING, initialNotif)
        }
        return START_STICKY
    }

    private fun observeStreams(app: ThermoPulseApp) {
        serviceScope.launch {
            combine(
                app.telemetryRepository.snapshot,
                app.telemetryRepository.chartHistory,
                app.settingsRepository.settingsFlow
            ) { snap, history, settings ->
                Triple(snap, history, settings)
            }.collect { (snap, history, settings) ->
                notificationManager.notify(NOTIF_ID_ONGOING, buildLiveNotification(snap))

                // Sync Floating HUD overlay on main thread
                mainHandler.post {
                    if (settings.floatingHudEnabled && Settings.canDrawOverlays(this@TelemetryForegroundService)) {
                        if (hudOverlay?.isShowing != true) {
                            hudOverlay?.show()
                        }
                        hudOverlay?.update(snap, history)
                    } else if (hudOverlay?.isShowing == true) {
                        hudOverlay?.hide()
                    }
                }

                // Evaluate Auto-Thermal Guard
                evaluateThermalGuard(snap, settings, app)
            }
        }
    }

    private fun evaluateThermalGuard(
        snap: TelemetrySnapshot,
        settings: UserSettings,
        app: ThermoPulseApp
    ) {
        if (!settings.autoGuardEnabled) return
        val crossedTemp = snap.power.batteryTempC >= settings.autoGuardTempThresholdC
        val crossedStatus = snap.power.thermalStatusCode >= settings.autoGuardThermalStatusThreshold
        if (!crossedTemp && !crossedStatus) return

        val now = System.currentTimeMillis()
        // Cooldown guard alerts to once every 3 minutes
        if (now - lastAlertTimeMs < 180_000L) return
        lastAlertTimeMs = now

        if (settings.autoGuardAutoMitigate && !app.coolingOrchestrator.session.value.isActive) {
            triggerQuickCool()
        }
        postThermalAlertNotification(snap, settings.autoGuardAutoMitigate)
    }

    private fun triggerQuickCool() {
        val app = application as ThermoPulseApp
        val snap = app.telemetryRepository.snapshot.value
        val culprits = snap.topProcesses
            .filter { it.isUserApp && it.packageName != null && it.packageName != packageName && it.cpuPercent >= 10f }
            .take(3)
            .mapNotNull { it.packageName }

        app.coolingOrchestrator.startTurboCooldown(
            TurboCooldownRequest(
                packagesToForceStop = culprits,
                enableLowPowerCap = true,
                dimScreenBrightness = true,
                triggerDeepDoze = false,
                targetTempC = 36.0f
            )
        )
    }

    private fun buildLiveNotification(snap: TelemetrySnapshot): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val coolIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TelemetryForegroundService::class.java).apply {
                action = ACTION_TRIGGER_QUICK_COOL
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val tempStr = "${"%.1f".format(snap.power.batteryTempC)}°C"
        val wattStr = "${"%.2f".format(snap.power.wattageW)}W"
        val rsrpStr = snap.primaryRsrpDbm?.let { " • ${it}dBm" } ?: ""
        val title = "$tempStr • $wattStr$rsrpStr"
        val text = "${snap.heatClassification.primaryCause.shortBadge} • ${snap.power.chargingType}"

        return NotificationCompat.Builder(this, CHANNEL_TELEMETRY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_quick_cool), coolIntent)
            .build()
    }

    private fun postThermalAlertNotification(snap: TelemetrySnapshot, autoMitigated: Boolean) {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val coolIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, TelemetryForegroundService::class.java).apply {
                action = ACTION_TRIGGER_QUICK_COOL
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = "Thermal Guard: ${"%.1f".format(snap.power.batteryTempC)}°C (${snap.power.thermalStatusLabel})"
        val body = if (autoMitigated) {
            "Auto-Cooldown initiated for ${snap.heatClassification.primaryCause.title}."
        } else {
            "${snap.heatClassification.primaryCause.title} • Tap Turbo Cooldown to mitigate now."
        }

        val notif = NotificationCompat.Builder(this, CHANNEL_THERMAL_ALERT)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_turbo_cooldown), coolIntent)
            .build()

        notificationManager.notify(NOTIF_ID_ALERT, notif)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val liveChannel = NotificationChannel(
                CHANNEL_TELEMETRY,
                getString(R.string.notification_channel_telemetry),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent live temperature, wattage, and RF telemetry readout."
                setShowBadge(false)
            }

            val alertChannel = NotificationChannel(
                CHANNEL_THERMAL_ALERT,
                getString(R.string.notification_channel_thermal_alert),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "High-priority alerts when device crosses thermal guard thresholds."
            }

            notificationManager.createNotificationChannel(liveChannel)
            notificationManager.createNotificationChannel(alertChannel)
        }
    }

    override fun onDestroy() {
        mainHandler.post { hudOverlay?.hide() }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
