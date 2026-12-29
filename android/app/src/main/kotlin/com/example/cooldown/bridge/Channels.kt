package com.example.cooldown.bridge

import android.content.Context
import android.content.pm.ApplicationInfo
import com.example.cooldown.apps.InstalledApps
import com.example.cooldown.core.AppRules
import com.example.cooldown.core.RuleException
import com.example.cooldown.state.StateHolder
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

object Channels {
    private const val METHOD_CHANNEL = "cooldown/core"
    private const val EVENT_CHANNEL = "cooldown/state"

    fun configure(flutterEngine: FlutterEngine, context: Context) {
        val installedApps = InstalledApps(context)
        val isDebugBuild =
            context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            METHOD_CHANNEL,
        ).setMethodCallHandler { call, result ->
            try {
                when (call.method) {
                    "getState" -> result.success(StateHolder.stateJson())
                    "listInstalledApps" -> result.success(
                        installedApps.list().map { app ->
                            mapOf(
                                "packageName" to app.packageName,
                                "label" to app.label,
                                "icon" to app.iconPng,
                            )
                        },
                    )
                    "saveApp" -> result.success(
                        StateHolder.saveApp(
                            call.requiredString("package"),
                            call.rules(),
                        ),
                    )
                    "removeApp" -> result.success(
                        StateHolder.removeApp(call.requiredString("package")),
                    )
                    "lockApp" -> result.success(
                        StateHolder.lockApp(
                            call.requiredString("package"),
                            call.requiredInt("days"),
                        ),
                    )
                    "extendLock" -> result.success(
                        StateHolder.extendLock(
                            call.requiredString("package"),
                            call.requiredInt("days"),
                        ),
                    )
                    "setResetTime" -> result.success(
                        StateHolder.setResetTime(call.requiredString("resetTime")),
                    )
                    "getProtectionStatus" -> result.success(StateHolder.getProtectionStatus())
                    "openAccessibilitySettings" -> {
                        StateHolder.openAccessibilitySettings()
                        result.success(null)
                    }
                    "openAppInfo" -> {
                        StateHolder.openAppInfo()
                        result.success(null)
                    }
                    "openBatterySettings" -> {
                        StateHolder.openBatterySettings()
                        result.success(null)
                    }
                    "debugLockAppMinutes" -> {
                        if (!isDebugBuild) {
                            result.notImplemented()
                        } else {
                            result.success(
                                StateHolder.debugLockAppMinutes(
                                    call.requiredString("package"),
                                    call.requiredInt("minutes"),
                                ),
                            )
                        }
                    }
                    else -> result.notImplemented()
                }
            } catch (exception: RuleException) {
                result.error("rule", exception.message, null)
            } catch (exception: IllegalArgumentException) {
                result.error("invalid_argument", exception.message, null)
            }
        }

        EventChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            EVENT_CHANNEL,
        ).setStreamHandler(object : EventChannel.StreamHandler {
            private var listener: ((String) -> Unit)? = null

            override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                val stateListener: (String) -> Unit = events::success
                listener = stateListener
                StateHolder.addListener(stateListener)
                events.success(StateHolder.stateJson())
            }

            override fun onCancel(arguments: Any?) {
                listener?.let(StateHolder::removeListener)
                listener = null
            }
        })
    }

    private fun MethodCall.requiredString(key: String): String =
        (arguments as? Map<*, *>)?.get(key) as? String
            ?: throw IllegalArgumentException("Missing or invalid '$key' argument.")

    private fun MethodCall.requiredInt(key: String): Int {
        val value = (arguments as? Map<*, *>)?.get(key) as? Number
            ?: throw IllegalArgumentException("Missing or invalid '$key' argument.")
        val integer = value.toInt()
        if (value.toDouble() != integer.toDouble()) {
            throw IllegalArgumentException("'$key' must be a whole number.")
        }
        return integer
    }

    private fun MethodCall.rules(): AppRules {
        val values = (arguments as? Map<*, *>)?.get("rules") as? Map<*, *>
            ?: throw IllegalArgumentException("Missing or invalid 'rules' argument.")
        return AppRules(
            label = values["label"] as? String
                ?: throw IllegalArgumentException("Missing or invalid app label."),
            daily = values.optionalLong("daily"),
            continuous = values.optionalLong("continuous"),
            breakSeconds = values.requiredLong("breakSeconds"),
            awayRefill = values.requiredLong("awayRefill"),
        )
    }

    private fun Map<*, *>.requiredLong(key: String): Long {
        val value = this[key] as? Number
            ?: throw IllegalArgumentException("Missing or invalid '$key' rule.")
        val integer = value.toLong()
        if (value.toDouble() != integer.toDouble()) {
            throw IllegalArgumentException("'$key' must be a whole number.")
        }
        return integer
    }

    private fun Map<*, *>.optionalLong(key: String): Long? {
        val value = this[key] ?: return null
        if (value !is Number) {
            throw IllegalArgumentException("'$key' must be a whole number or null.")
        }
        val integer = value.toLong()
        if (value.toDouble() != integer.toDouble()) {
            throw IllegalArgumentException("'$key' must be a whole number.")
        }
        return integer
    }
}
