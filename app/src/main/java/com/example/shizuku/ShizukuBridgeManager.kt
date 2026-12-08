package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.example.BuildConfig
import com.example.model.ShizukuConnectionState
import com.example.model.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Manages Shizuku binder lifecycle, permission requests, and AIDL UserService binding.
 * Gracefully degrades to fallback state when Shizuku is stopped or unavailable.
 */
class ShizukuBridgeManager(private val context: Context) {

    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 4201
        private const val SHIZUKU_MANAGER_PKG = "moe.shizuku.privileged.api"
    }

    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var remoteBridge: IHardwareBridge? = null

    private var listenersRegistered = false

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, HardwareUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("hardware_bridge")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null && service.pingBinder()) {
                val bridge = IHardwareBridge.Stub.asInterface(service)
                remoteBridge = bridge
                val uid = runCatching { bridge.uid }.getOrDefault(-1)
                _status.value = ShizukuStatus(
                    state = ShizukuConnectionState.CONNECTED,
                    remoteUid = uid,
                    lastError = null
                )
            } else {
                remoteBridge = null
                _status.value = ShizukuStatus(
                    state = ShizukuConnectionState.STOPPED,
                    lastError = "Shizuku binder ping failed"
                )
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteBridge = null
            refreshStatus()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
        if (hasPermission()) {
            bindServiceIfReady()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        remoteBridge = null
        refreshStatus()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindServiceIfReady()
                } else {
                    _status.value = ShizukuStatus(
                        state = ShizukuConnectionState.PERMISSION_REQUIRED,
                        lastError = "Shizuku permission denied"
                    )
                }
            }
        }

    fun initialize() {
        if (!listenersRegistered) {
            try {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
                listenersRegistered = true
            } catch (_: Throwable) {
                // Safe fallback when Shizuku runtime is absent
            }
        }
        refreshStatus()
        if (hasPermission()) {
            bindServiceIfReady()
        }
    }

    fun refreshStatus() {
        val installed = isShizukuInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            remoteBridge = null
            _status.value = ShizukuStatus(
                state = if (installed) ShizukuConnectionState.STOPPED else ShizukuConnectionState.NOT_INSTALLED,
                remoteUid = -1
            )
            return
        }
        if (!hasPermission()) {
            _status.value = ShizukuStatus(
                state = ShizukuConnectionState.PERMISSION_REQUIRED,
                remoteUid = -1
            )
            return
        }
        val activeBridge = remoteBridge
        if (activeBridge != null && activeBridge.asBinder().pingBinder()) {
            val uid = runCatching { activeBridge.uid }.getOrDefault(2000)
            _status.value = ShizukuStatus(
                state = ShizukuConnectionState.CONNECTED,
                remoteUid = uid
            )
        } else {
            bindServiceIfReady()
        }
    }

    fun requestPermissionOrBind() {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            refreshStatus()
            return
        }
        if (hasPermission()) {
            bindServiceIfReady()
        } else {
            runCatching {
                if (Shizuku.shouldShowRequestPermissionRationale()) {
                    _status.value = ShizukuStatus(
                        state = ShizukuConnectionState.PERMISSION_REQUIRED,
                        lastError = "Open Shizuku app and authorize ThermoPulse AI"
                    )
                }
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }.onFailure { err ->
                _status.value = ShizukuStatus(
                    state = ShizukuConnectionState.PERMISSION_REQUIRED,
                    lastError = err.message
                )
            }
        }
    }

    private fun bindServiceIfReady() {
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) return
        if (!hasPermission()) return
        if (remoteBridge?.asBinder()?.pingBinder() == true) return

        _status.value = ShizukuStatus(state = ShizukuConnectionState.CONNECTING)
        runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }.onFailure { err ->
            _status.value = ShizukuStatus(
                state = ShizukuConnectionState.STOPPED,
                lastError = err.message
            )
        }
    }

    fun release() {
        runCatching {
            if (remoteBridge != null) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            }
            if (listenersRegistered) {
                Shizuku.removeBinderReceivedListener(binderReceivedListener)
                Shizuku.removeBinderDeadListener(binderDeadListener)
                Shizuku.removeRequestPermissionResultListener(permissionResultListener)
                listenersRegistered = false
            }
        }
        remoteBridge = null
    }

    fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_MANAGER_PKG, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun hasPermission(): Boolean {
        return runCatching {
            Shizuku.pingBinder() &&
                !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    private suspend fun <T> withBridge(fallback: T, block: (IHardwareBridge) -> T): T =
        withContext(Dispatchers.IO) {
            val bridge = remoteBridge
            if (bridge == null || !bridge.asBinder().pingBinder()) {
                return@withContext fallback
            }
            runCatching { block(bridge) }.getOrElse { fallback }
        }

    suspend fun getThermalDump(): String = withBridge("") { it.runThermalDump() }

    suspend fun getTopProcessesRaw(): String = withBridge("") { it.runTopProcesses() }

    suspend fun getPowerDump(): String = withBridge("") { it.runPowerDump() }

    suspend fun getBatteryStatsSummaryRaw(): String = withBridge("") { it.runBatteryStatsSummary() }

    suspend fun getBatteryDump(): String = withBridge("") { it.runBatteryDump() }

    suspend fun getTelephonyDump(): String = withBridge("") { it.runTelephonyDump() }

    suspend fun forceStopPackage(packageName: String): Boolean =
        withBridge(false) { it.forceStopPackage(packageName) }

    suspend fun setBackgroundRestriction(packageName: String, ignore: Boolean): Boolean =
        withBridge(false) { it.setBackgroundRestriction(packageName, ignore) }

    suspend fun setLowPowerMode(enabled: Boolean): Boolean =
        withBridge(false) { it.setLowPowerMode(enabled) }

    suspend fun forceDeviceIdle(enableIdle: Boolean): Boolean =
        withBridge(false) { it.forceDeviceIdle(enableIdle) }
}
