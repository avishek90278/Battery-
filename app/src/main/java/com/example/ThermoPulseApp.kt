package com.example

import android.app.Application
import com.example.ai.AiDoctorRepository
import com.example.cooling.ActiveCoolingOrchestrator
import com.example.data.db.ThermoPulseDatabase
import com.example.data.prefs.UserSettingsRepository
import com.example.shizuku.ShizukuBridgeManager
import com.example.telemetry.TelemetryRepository

/**
 * Application-scoped dependency container shared cleanly between MainActivity,
 * ThermoPulseViewModel, and TelemetryForegroundService.
 */
class ThermoPulseApp : Application() {

    lateinit var shizukuBridge: ShizukuBridgeManager
        private set

    lateinit var database: ThermoPulseDatabase
        private set

    lateinit var settingsRepository: UserSettingsRepository
        private set

    lateinit var telemetryRepository: TelemetryRepository
        private set

    lateinit var coolingOrchestrator: ActiveCoolingOrchestrator
        private set

    lateinit var aiDoctorRepository: AiDoctorRepository
        private set

    override fun onCreate() {
        super.onCreate()
        shizukuBridge = ShizukuBridgeManager(this)
        database = ThermoPulseDatabase.getInstance(this)
        settingsRepository = UserSettingsRepository(this)
        telemetryRepository = TelemetryRepository(this, shizukuBridge, database.dao())
        coolingOrchestrator = ActiveCoolingOrchestrator(this, shizukuBridge, telemetryRepository, database.dao())
        aiDoctorRepository = AiDoctorRepository(database.dao())
    }
}
