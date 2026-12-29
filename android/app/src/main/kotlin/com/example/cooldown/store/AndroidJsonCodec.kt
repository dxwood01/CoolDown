package com.example.cooldown.store

import com.example.cooldown.core.ActiveApp
import com.example.cooldown.core.AppRules
import com.example.cooldown.core.AppUsage
import com.example.cooldown.core.ClockState
import com.example.cooldown.core.Config
import com.example.cooldown.core.Usage
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class AndroidJsonCodec : StorageCodec {
    override fun encodeConfig(value: Config): String = JSONObject().apply {
        put("resetTime", value.resetTime)
        put("apps", JSONObject().apply {
            value.apps.forEach { (packageName, rules) ->
                put(packageName, rules.toJson())
            }
        })
    }.toString()

    override fun decodeConfig(json: String): Config = decode("config") {
        val root = JSONObject(json)
        val resetTime = root.requiredString("resetTime")
        if (!RESET_TIME.matches(resetTime)) corrupt("Invalid reset time.")
        val appsJson = root.requiredObject("apps")
        val apps = mutableMapOf<String, AppRules>()
        for (packageName in appsJson.keys()) {
            if (packageName.isBlank()) corrupt("Invalid package name.")
            val rules = appsJson.requiredObject(packageName)
            val daily = rules.optionalLong("daily")
            val continuous = rules.optionalLong("continuous")
            val breakSeconds = rules.requiredLong("breakSeconds")
            val awayRefill = rules.requiredLong("awayRefill")
            if (
                (daily != null && daily <= 0) ||
                    (continuous != null && continuous <= 0) ||
                    (daily == null && continuous == null) ||
                    breakSeconds <= 0 ||
                    awayRefill <= 0
            ) {
                corrupt("Invalid app rules.")
            }
            apps[packageName] = AppRules(
                label = rules.requiredString("label"),
                daily = daily,
                continuous = continuous,
                breakSeconds = breakSeconds,
                awayRefill = awayRefill,
                activated = rules.requiredBoolean("activated"),
                lockedUntilElapsedMs = rules.optionalLong("lockedUntilElapsedMs"),
                lockedUntilWallMs = rules.optionalLong("lockedUntilWallMs"),
                lockBootCount = rules.optionalLong("lockBootCount"),
            )
        }
        Config(resetTime, apps)
    }

    override fun encodeUsage(value: Usage): String = JSONObject().apply {
        put("dayStart", value.dayStart)
        put("active", value.active?.let { active ->
            JSONObject().apply {
                put("package", active.packageName)
                put("sinceElapsedMs", active.sinceElapsedMs)
                put("bootCount", active.bootCount)
            }
        } ?: JSONObject.NULL)
        put("apps", JSONObject().apply {
            value.apps.forEach { (packageName, usage) ->
                put(packageName, usage.toJson())
            }
        })
    }.toString()

    override fun decodeUsage(json: String): Usage = decode("usage") {
        val root = JSONObject(json)
        val activeValue = root.opt("active")
        val active = if (activeValue == null || activeValue === JSONObject.NULL) {
            null
        } else {
            val activeJson = activeValue as? JSONObject ?: corrupt("Invalid active app.")
            ActiveApp(
                packageName = activeJson.requiredString("package"),
                sinceElapsedMs = activeJson.requiredLong("sinceElapsedMs"),
                bootCount = activeJson.requiredLong("bootCount"),
            )
        }
        val appsJson = root.requiredObject("apps")
        val apps = mutableMapOf<String, AppUsage>()
        for (packageName in appsJson.keys()) {
            if (packageName.isBlank()) corrupt("Invalid package name.")
            val usage = appsJson.requiredObject(packageName)
            apps[packageName] = AppUsage(
                daily = usage.requiredDouble("daily"),
                continuous = usage.requiredDouble("continuous"),
                breakUntilElapsedMs = usage.requiredLong("breakUntilElapsedMs"),
                breakUntilWallMs = usage.requiredLong("breakUntilWallMs"),
                breakBootCount = usage.requiredLong("breakBootCount"),
                lastActiveElapsedMs = usage.requiredLong("lastActiveElapsedMs"),
                lastActiveBootCount = usage.requiredLong("lastActiveBootCount"),
            )
        }
        Usage(root.requiredLong("dayStart"), active, apps)
    }

    override fun encodeClock(value: ClockState, bootCount: Long): String =
        JSONObject()
            .put("highWaterWallMs", value.highWaterWallMs)
            .put("bootCount", bootCount)
            .toString()

    override fun decodeClock(json: String): Pair<ClockState, Long> = decode("clock") {
        val root = JSONObject(json)
        ClockState(root.requiredLong("highWaterWallMs")) to root.requiredLong("bootCount")
    }

    override fun encodeEvents(value: List<StoredEvent>): String = JSONArray().apply {
        value.takeLast(MAX_EVENTS).forEach { event ->
            put(JSONObject().put("type", event.type).put("wallMs", event.wallMs))
        }
    }.toString()

    override fun decodeEvents(json: String): MutableList<StoredEvent> = decode("events") {
        val array = JSONArray(json)
        MutableList(array.length()) { index ->
            val item = array.optJSONObject(index) ?: corrupt("Invalid event.")
            StoredEvent(item.requiredString("type"), item.requiredLong("wallMs"))
        }.takeLast(MAX_EVENTS).toMutableList()
    }

    override fun encodeState(value: StoredState): String = JSONObject()
        .put("config", JSONObject(encodeConfig(value.config)))
        .put("usage", JSONObject(encodeUsage(value.usage)))
        .put("clock", JSONObject(encodeClock(value.clock, value.bootCount)))
        .put("events", JSONArray(encodeEvents(value.events)))
        .toString()

    private fun AppRules.toJson(): JSONObject = JSONObject().apply {
        put("label", label)
        put("daily", daily ?: JSONObject.NULL)
        put("continuous", continuous ?: JSONObject.NULL)
        put("breakSeconds", breakSeconds)
        put("awayRefill", awayRefill)
        put("activated", activated)
        put("lockedUntilElapsedMs", lockedUntilElapsedMs ?: JSONObject.NULL)
        put("lockedUntilWallMs", lockedUntilWallMs ?: JSONObject.NULL)
        put("lockBootCount", lockBootCount ?: JSONObject.NULL)
    }

    private fun AppUsage.toJson(): JSONObject = JSONObject().apply {
        put("daily", daily)
        put("continuous", continuous)
        put("breakUntilElapsedMs", breakUntilElapsedMs)
        put("breakUntilWallMs", breakUntilWallMs)
        put("breakBootCount", breakBootCount)
        put("lastActiveElapsedMs", lastActiveElapsedMs)
        put("lastActiveBootCount", lastActiveBootCount)
    }

    private fun JSONObject.requiredObject(key: String): JSONObject =
        opt(key) as? JSONObject ?: corrupt("Missing or invalid '$key' object.")

    private fun JSONObject.requiredString(key: String): String =
        opt(key) as? String ?: corrupt("Missing or invalid '$key' string.")

    private fun JSONObject.requiredBoolean(key: String): Boolean =
        opt(key) as? Boolean ?: corrupt("Missing or invalid '$key' boolean.")

    private fun JSONObject.requiredLong(key: String): Long {
        val number = numberValue(key)
        val value = number.toLong()
        if (number.toDouble() != value.toDouble()) {
            corrupt("Missing or invalid '$key' integer.")
        }
        return value
    }

    private fun JSONObject.optionalLong(key: String): Long? {
        val value = opt(key)
        if (value == null || value === JSONObject.NULL) return null
        val number = value as? Number ?: corrupt("Invalid '$key' integer.")
        val longValue = number.toLong()
        if (number.toDouble() != longValue.toDouble()) corrupt("Invalid '$key' integer.")
        return longValue
    }

    private fun JSONObject.requiredDouble(key: String): Double {
        val number = numberValue(key).toDouble()
        if (!number.isFinite() || number < 0) corrupt("Invalid '$key' number.")
        return number
    }

    private fun JSONObject.numberValue(key: String): Number =
        opt(key) as? Number ?: corrupt("Missing or invalid '$key' number.")

    private inline fun <T> decode(name: String, block: () -> T): T = try {
        block()
    } catch (exception: CorruptStoredDataException) {
        throw exception
    } catch (exception: JSONException) {
        throw CorruptStoredDataException("Invalid $name JSON.", exception)
    } catch (exception: ClassCastException) {
        throw CorruptStoredDataException("Invalid $name data.", exception)
    } catch (exception: IllegalArgumentException) {
        throw CorruptStoredDataException("Invalid $name data.", exception)
    }

    private fun corrupt(message: String): Nothing = throw CorruptStoredDataException(message)

    private companion object {
        const val MAX_EVENTS = 50
        val RESET_TIME = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    }
}
