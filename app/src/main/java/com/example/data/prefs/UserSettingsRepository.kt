package com.example.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

private val Context.thermoDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "thermopulse_settings"
)

class UserSettingsRepository(private val context: Context) {

    private object Keys {
        val AUTO_GUARD_ENABLED = booleanPreferencesKey("auto_guard_enabled")
        val AUTO_GUARD_TEMP = floatPreferencesKey("auto_guard_temp_c")
        val AUTO_GUARD_THERMAL_STATUS = intPreferencesKey("auto_guard_thermal_status")
        val AUTO_GUARD_AUTO_MITIGATE = booleanPreferencesKey("auto_guard_auto_mitigate")
        val TARGET_COOLDOWN_TEMP = floatPreferencesKey("target_cooldown_temp_c")
        val GEMINI_MODEL = stringPreferencesKey("selected_gemini_model")
        val FLOATING_HUD_ENABLED = booleanPreferencesKey("floating_hud_enabled")
        val RESTRICTED_PACKAGES = stringSetPreferencesKey("restricted_packages")
    }

    private companion object {
        const val SECURE_PREFS_NAME = "thermopulse_secure_keys"
        const val KEY_GEMINI_API = "user_gemini_api_key"
    }

    @Suppress("DEPRECATION")
    private val securePrefs: SharedPreferences? by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                SECURE_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrNull()
    }

    private val _hasGeminiApiKey = MutableStateFlow(getGeminiApiKey().isNotBlank())
    val hasGeminiApiKey: StateFlow<Boolean> = _hasGeminiApiKey.asStateFlow()

    val settingsFlow: Flow<UserSettings> = context.thermoDataStore.data.map { prefs ->
        UserSettings(
            autoGuardEnabled = prefs[Keys.AUTO_GUARD_ENABLED] ?: true,
            autoGuardTempThresholdC = prefs[Keys.AUTO_GUARD_TEMP] ?: 41.0f,
            autoGuardThermalStatusThreshold = prefs[Keys.AUTO_GUARD_THERMAL_STATUS] ?: 2,
            autoGuardAutoMitigate = prefs[Keys.AUTO_GUARD_AUTO_MITIGATE] ?: false,
            targetCooldownTempC = prefs[Keys.TARGET_COOLDOWN_TEMP] ?: 36.0f,
            selectedGeminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-2.5-flash",
            floatingHudEnabled = prefs[Keys.FLOATING_HUD_ENABLED] ?: false,
            restrictedPackages = prefs[Keys.RESTRICTED_PACKAGES] ?: emptySet()
        )
    }

    fun getGeminiApiKey(): String {
        return securePrefs?.getString(KEY_GEMINI_API, "")?.trim().orEmpty()
    }

    fun saveGeminiApiKey(key: String) {
        val trimmed = key.trim()
        securePrefs?.edit()?.apply {
            if (trimmed.isEmpty()) remove(KEY_GEMINI_API) else putString(KEY_GEMINI_API, trimmed)
            apply()
        }
        _hasGeminiApiKey.value = trimmed.isNotBlank()
    }

    suspend fun setAutoGuardEnabled(enabled: Boolean) {
        context.thermoDataStore.edit { it[Keys.AUTO_GUARD_ENABLED] = enabled }
    }

    suspend fun setAutoGuardTempThreshold(tempC: Float) {
        context.thermoDataStore.edit { it[Keys.AUTO_GUARD_TEMP] = tempC.coerceIn(36f, 48f) }
    }

    suspend fun setAutoGuardAutoMitigate(enabled: Boolean) {
        context.thermoDataStore.edit { it[Keys.AUTO_GUARD_AUTO_MITIGATE] = enabled }
    }

    suspend fun setTargetCooldownTemp(tempC: Float) {
        context.thermoDataStore.edit { it[Keys.TARGET_COOLDOWN_TEMP] = tempC.coerceIn(30f, 40f) }
    }

    suspend fun setGeminiModel(model: String) {
        val safeModel = if (model == "gemini-2.5-pro") "gemini-2.5-pro" else "gemini-2.5-flash"
        context.thermoDataStore.edit { it[Keys.GEMINI_MODEL] = safeModel }
    }

    suspend fun setFloatingHudEnabled(enabled: Boolean) {
        context.thermoDataStore.edit { it[Keys.FLOATING_HUD_ENABLED] = enabled }
    }

    suspend fun addRestrictedPackage(packageName: String) {
        context.thermoDataStore.edit { prefs ->
            val current = prefs[Keys.RESTRICTED_PACKAGES] ?: emptySet()
            prefs[Keys.RESTRICTED_PACKAGES] = current + packageName
        }
    }

    suspend fun removeRestrictedPackage(packageName: String) {
        context.thermoDataStore.edit { prefs ->
            val current = prefs[Keys.RESTRICTED_PACKAGES] ?: emptySet()
            prefs[Keys.RESTRICTED_PACKAGES] = current - packageName
        }
    }
}
