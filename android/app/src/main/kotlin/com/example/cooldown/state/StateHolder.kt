package com.example.cooldown.state

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.app.NotificationManager
import com.example.cooldown.core.AppRules
import com.example.cooldown.core.Clock
import com.example.cooldown.core.Engine
import com.example.cooldown.core.RuleException
import com.example.cooldown.store.AndroidJsonCodec
import com.example.cooldown.store.Storage
import com.example.cooldown.store.StoredState
import java.util.concurrent.CopyOnWriteArraySet

object StateHolder {
    private val listeners = CopyOnWriteArraySet<(String) -> Unit>()
    private lateinit var context: Context
    private lateinit var storage: Storage
    private lateinit var storedState: StoredState
    private lateinit var engine: Engine
    private lateinit var clock: AndroidClock

    @Synchronized
    fun initialize(context: Context) {
        if (::engine.isInitialized) return

        this.context = context.applicationContext
        storage = Storage(this.context.filesDir, AndroidJsonCodec())
        clock = AndroidClock(this.context)
        storedState = storage.load()
        storedState.bootCount = clock.bootCount()
        engine = Engine(
            config = storedState.config,
            usage = storedState.usage,
            clock = clock,
            clockState = storedState.clock,
        )
        engine.settle()
        saveAndNotify()
    }

    @Synchronized
    fun stateJson(): String {
        ensureInitialized()
        return storage.encodeState(storedState)
    }

    @Synchronized
    fun addListener(listener: (String) -> Unit) {
        ensureInitialized()
        listeners += listener
    }

    fun removeListener(listener: (String) -> Unit) {
        listeners -= listener
    }

    @Synchronized
    fun saveApp(packageName: String, rules: AppRules): String {
        ensureInitialized()
        engine.saveApp(packageName, rules)
        saveAndNotify()
        return stateJson()
    }

    @Synchronized
    fun removeApp(packageName: String): String {
        ensureInitialized()
        engine.removeApp(packageName)
        saveAndNotify()
        return stateJson()
    }

    @Synchronized
    fun lockApp(packageName: String, days: Int): String {
        ensureInitialized()
        engine.lockApp(packageName, days)
        saveAndNotify()
        return stateJson()
    }

    @Synchronized
    fun extendLock(packageName: String, days: Int): String {
        ensureInitialized()
        engine.extendLock(packageName, days)
        saveAndNotify()
        return stateJson()
    }

    @Synchronized
    fun setResetTime(resetTime: String): String {
        ensureInitialized()
        engine.setResetTime(resetTime)
        saveAndNotify()
        return stateJson()
    }

    @Synchronized
    fun debugLockAppMinutes(packageName: String, minutes: Int): String {
        ensureInitialized()
        if (minutes < 1) throw RuleException("Lock period must be at least 1 minute.")
        val app = engine.config.apps[packageName]
            ?: throw RuleException("$packageName is not in the list.")
        if (engine.isLocked(packageName)) throw RuleException("$packageName is locked.")

        val durationMs = minutes * 60_000L
        val wallMs = maxOf(clock.wall(), storedState.clock.highWaterWallMs)
        app.activated = true
        app.lockedUntilElapsedMs = clock.elapsed() + durationMs
        app.lockedUntilWallMs = wallMs + durationMs
        app.lockBootCount = clock.bootCount()
        saveAndNotify()
        return stateJson()
    }

    fun getProtectionStatus(): Map<String, Any?> {
        ensureInitialized()
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        val serviceComponent = ComponentName(
            context.packageName,
            "${context.packageName}.service.GuardService",
        ).flattenToString()
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return mapOf(
            "accessibilityEnabled" to enabledServices.split(':').contains(serviceComponent),
            "batteryUnrestricted" to powerManager.isIgnoringBatteryOptimizations(context.packageName),
            "notificationsAllowed" to notificationManager.areNotificationsEnabled(),
            "lastServiceStart" to null,
        )
    }

    fun openAccessibilitySettings() {
        ensureInitialized()
        openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openAppInfo() {
        ensureInitialized()
        openSettings(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ),
        )
    }

    fun openBatterySettings() {
        ensureInitialized()
        openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun openSettings(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun saveAndNotify() {
        storedState.bootCount = clock.bootCount()
        storage.save(storedState)
        val json = storage.encodeState(storedState)
        listeners.forEach { it(json) }
    }

    private fun ensureInitialized() {
        check(::engine.isInitialized) { "StateHolder has not been initialized." }
    }

    private class AndroidClock(private val context: Context) : Clock {
        override fun elapsed(): Long = android.os.SystemClock.elapsedRealtime()

        override fun wall(): Long = System.currentTimeMillis()

        override fun bootCount(): Long = Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.BOOT_COUNT,
        ).toLong()
    }
}
