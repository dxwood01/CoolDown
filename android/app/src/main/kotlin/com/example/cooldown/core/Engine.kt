package com.example.cooldown.core

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

private const val MAX_CREDIT_MILLIS = 90_000L
private const val MILLIS_PER_SECOND = 1_000L
private const val MILLIS_PER_DAY = 24 * 60 * 60 * MILLIS_PER_SECOND
private val RESET_TIME_PATTERN = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

fun lastReset(nowWallMs: Long, resetTime: String, zoneId: ZoneId = ZoneId.systemDefault()): Long {
    val time = LocalTime.parse(resetTime, DateTimeFormatter.ofPattern("HH:mm"))
    val now = Instant.ofEpochMilli(nowWallMs).atZone(zoneId)
    val today = now.toLocalDate().atTime(time).atZone(zoneId).toInstant().toEpochMilli()
    return if (today <= nowWallMs) today else now.toLocalDate().minusDays(1)
        .atTime(time).atZone(zoneId).toInstant().toEpochMilli()
}

fun nextReset(nowWallMs: Long, resetTime: String, zoneId: ZoneId = ZoneId.systemDefault()): Long {
    val time = LocalTime.parse(resetTime, DateTimeFormatter.ofPattern("HH:mm"))
    val now = Instant.ofEpochMilli(nowWallMs).atZone(zoneId)
    val today = now.toLocalDate().atTime(time).atZone(zoneId).toInstant().toEpochMilli()
    return if (today > nowWallMs) today else now.toLocalDate().plusDays(1)
        .atTime(time).atZone(zoneId).toInstant().toEpochMilli()
}

class Engine(
    val config: Config,
    val usage: Usage,
    clock: Clock,
    private val zoneId: ZoneId? = null,
    val clockState: ClockState = ClockState(),
) {
    private val time = TrustedTime(clock, clockState)

    fun saveApp(packageName: String, rules: AppRules) {
        if (packageName.isBlank()) throw RuleException("Enter a valid app package name.")
        validateRules(rules)

        val existing = config.apps[packageName]
        if (existing != null && isLocked(packageName)) {
            throw RuleException("$packageName is locked.")
        }

        config.apps[packageName] = rules.copy(
            activated = existing?.activated ?: false,
            lockedUntilElapsedMs = existing?.lockedUntilElapsedMs,
            lockedUntilWallMs = existing?.lockedUntilWallMs,
            lockBootCount = existing?.lockBootCount,
        )
    }

    fun removeApp(packageName: String) {
        requireUnlocked(packageName)
        config.apps.remove(packageName)
        usage.apps.remove(packageName)
        if (usage.active?.packageName == packageName) usage.active = null
    }

    fun lockApp(packageName: String, days: Int) {
        validateLockDays(days)
        val app = config.apps[packageName] ?: throw RuleException("$packageName is not in the list.")
        if (isLocked(packageName)) throw RuleException("$packageName is locked.")

        val nowElapsed = time.elapsed()
        val nowWall = time.wall()
        val durationMs = days * MILLIS_PER_DAY
        app.activated = true
        app.lockedUntilElapsedMs = nowElapsed + durationMs
        app.lockedUntilWallMs = nowWall + durationMs
        app.lockBootCount = time.bootCount()
    }

    fun extendLock(packageName: String, days: Int) {
        validateLockDays(days)
        val app = config.apps[packageName] ?: throw RuleException("$packageName is not in the list.")
        if (!isLocked(packageName)) throw RuleException("$packageName is not locked.")

        val durationMs = days * MILLIS_PER_DAY
        app.lockedUntilElapsedMs = requireNotNull(app.lockedUntilElapsedMs) + durationMs
        app.lockedUntilWallMs = requireNotNull(app.lockedUntilWallMs) + durationMs
    }

    fun isLocked(packageName: String): Boolean {
        val app = config.apps[packageName] ?: return false
        if (!app.activated) return false

        val untilElapsed = app.lockedUntilElapsedMs ?: return false
        val untilWall = app.lockedUntilWallMs ?: return false
        val lockBootCount = app.lockBootCount ?: return false
        val nowElapsed = time.elapsed()
        val nowWall = time.wall()
        val bootCount = time.bootCount()

        if (lockBootCount == bootCount) return nowElapsed < untilElapsed

        val remainingMs = untilWall - nowWall
        if (remainingMs <= 0) return false
        app.lockedUntilElapsedMs = nowElapsed + remainingMs
        app.lockBootCount = bootCount
        return true
    }

    fun setResetTime(resetTime: String) {
        if (config.apps.keys.any(::isLocked)) {
            throw RuleException("The reset time is locked while an app's lock is running.")
        }
        if (!RESET_TIME_PATTERN.matches(resetTime)) {
            throw RuleException("Enter a valid reset time.")
        }
        config.resetTime = resetTime
    }

    fun remaining(packageName: String): Remaining {
        val rules = config.apps[packageName] ?: throw RuleException("$packageName is not in the list.")
        val appUsage = usage.apps[packageName] ?: AppUsage()
        return Remaining(
            daily = rules.daily?.let { maxOf(0.0, it - appUsage.daily) },
            continuous = rules.continuous?.let { maxOf(0.0, it - appUsage.continuous) },
        )
    }

    fun secondsUntilLimit(packageName: String): Double {
        val remaining = remaining(packageName)
        return minOf(
            remaining.daily ?: Double.POSITIVE_INFINITY,
            remaining.continuous ?: Double.POSITIVE_INFINITY,
        )
    }

    fun credit() {
        val active = usage.active ?: return
        if (active.bootCount != time.bootCount()) {
            usage.active = null
            return
        }
        val rules = config.apps[active.packageName]
        if (rules == null || !rules.activated) {
            usage.active = active.copy(sinceElapsedMs = time.elapsed())
            return
        }

        val nowElapsed = time.elapsed()
        val creditEnd = minOf(nowElapsed, active.sinceElapsedMs + MAX_CREDIT_MILLIS)
        creditInterval(active, creditEnd, time.wall())
        usage.active = active.copy(sinceElapsedMs = nowElapsed)
    }

    fun setActive(packageName: String?) {
        settle()
        credit()
        if (packageName == null) {
            usage.active = null
            return
        }

        val app = config.apps[packageName]
        if (app == null || !app.activated) {
            throw RuleException("$packageName is not an activated app.")
        }
        val current = usage.active
        if (current?.packageName == packageName && current.bootCount == time.bootCount()) return
        usage.active = ActiveApp(packageName, time.elapsed(), time.bootCount())
    }

    fun settle() {
        val nowElapsed = time.elapsed()
        val nowWall = time.wall()
        val bootCount = time.bootCount()
        val active = usage.active
        if (active != null && active.bootCount != bootCount) {
            usage.active = null
            usage.apps.values.forEach { appUsage ->
                if (appUsage.continuous > 0 && appUsage.lastActiveBootCount != bootCount) {
                    appUsage.lastActiveElapsedMs = nowElapsed
                    appUsage.lastActiveBootCount = bootCount
                }
            }
        }

        val currentDayStart = lastReset(nowWall, config.resetTime, zoneId ?: ZoneId.systemDefault())
        if (usage.dayStart < currentDayStart) {
            creditAcrossReset(nowElapsed, nowWall, currentDayStart)
            usage.dayStart = currentDayStart
            config.apps.filterValues { it.activated }.keys.forEach { packageName ->
                usage.apps.getOrPut(packageName) { AppUsage() }.daily = 0.0
            }
            usage.active?.let { activeAfterReset ->
                usage.active = activeAfterReset.copy(sinceElapsedMs = nowElapsed)
            }
        }

        config.apps.filterValues { it.activated }.forEach { (packageName, rules) ->
            val appUsage = usage.apps.getOrPut(packageName) { AppUsage() }
            settleBreak(appUsage, nowElapsed, nowWall, bootCount)
            if (appUsage.continuous > 0) {
                if (appUsage.lastActiveBootCount != bootCount) {
                    appUsage.lastActiveElapsedMs = nowElapsed
                    appUsage.lastActiveBootCount = bootCount
                } else if (nowElapsed - appUsage.lastActiveElapsedMs >= rules.awayRefill * MILLIS_PER_SECOND) {
                    appUsage.continuous = 0.0
                }
            }
        }
    }

    fun blockStatus(packageName: String): Block? {
        val rules = config.apps[packageName] ?: return null
        if (!rules.activated) return null
        val appUsage = usage.apps.getOrPut(packageName) { AppUsage() }
        val nowElapsed = time.elapsed()
        val nowWall = time.wall()
        settleBreak(appUsage, nowElapsed, nowWall, time.bootCount())

        if (rules.daily != null && appUsage.daily >= rules.daily) {
            return Block(
                BlockReason.DAILY,
                nextReset(nowWall, config.resetTime, zoneId ?: ZoneId.systemDefault()),
                null,
            )
        }
        if (appUsage.breakUntilElapsedMs > nowElapsed) {
            return Block(
                BlockReason.BREAK,
                appUsage.breakUntilWallMs,
                appUsage.breakUntilElapsedMs,
            )
        }
        return null
    }

    fun nextEvent(): Long? {
        val nowElapsed = time.elapsed()
        val nowWall = time.wall()
        val nextEvents = mutableListOf<Long>()

        config.apps.filterValues { it.activated }.forEach { (packageName, _) ->
            val block = blockStatus(packageName)
            if (block != null) {
                nextEvents += block.untilElapsedMs
                    ?: nowElapsed + maxOf(0L, block.untilWallMs - nowWall)
            } else if (usage.active?.packageName == packageName) {
                val seconds = secondsUntilLimit(packageName)
                if (seconds.isFinite()) {
                    nextEvents += nowElapsed + ceil(seconds * MILLIS_PER_SECOND).toLong()
                }
            }
        }
        return nextEvents.minOrNull()
    }

    private fun requireUnlocked(packageName: String) {
        if (!config.apps.containsKey(packageName)) {
            throw RuleException("$packageName is not in the list.")
        }
        if (isLocked(packageName)) throw RuleException("$packageName is locked.")
    }

    private fun validateLockDays(days: Int) {
        if (days !in 1..365) {
            throw RuleException("Lock period must be a whole number of days from 1 to 365.")
        }
    }

    private fun validateRules(rules: AppRules) {
        val valid =
            (rules.daily == null || rules.daily > 0) &&
                (rules.continuous == null || rules.continuous > 0) &&
                (rules.daily != null || rules.continuous != null) &&
                rules.breakSeconds > 0 &&
                rules.awayRefill > 0
        if (!valid) {
            throw RuleException(
                "Use whole numbers, turn on at least one limit, and set break and away-refill to 1 second or more.",
            )
        }
    }

    private fun creditAcrossReset(nowElapsed: Long, nowWall: Long, dayStart: Long) {
        val active = usage.active ?: return
        if (active.bootCount != time.bootCount()) return

        val creditEnd = minOf(nowElapsed, active.sinceElapsedMs + MAX_CREDIT_MILLIS)
        val elapsedAtReset = nowElapsed - maxOf(0L, nowWall - dayStart)
        if (elapsedAtReset < active.sinceElapsedMs) {
            config.apps[active.packageName]?.takeIf { it.activated }?.let {
                creditInterval(active, creditEnd, nowWall)
            }
            return
        }

        if (elapsedAtReset > creditEnd) {
            config.apps[active.packageName]?.takeIf { it.activated }?.let {
                creditInterval(active, creditEnd, dayStart)
            }
            return
        }

        config.apps[active.packageName]?.takeIf { it.activated }?.let {
            creditInterval(active, elapsedAtReset, dayStart)
            val afterReset = active.copy(sinceElapsedMs = elapsedAtReset)
            creditInterval(afterReset, creditEnd, nowWall)
        }
    }

    private fun creditInterval(active: ActiveApp, endElapsedMs: Long, endWallMs: Long) {
        val rules = config.apps[active.packageName] ?: return
        if (!rules.activated) return

        val appUsage = usage.apps.getOrPut(active.packageName) { AppUsage() }
        if (
            appUsage.breakBootCount == time.bootCount() &&
            appUsage.breakUntilElapsedMs > active.sinceElapsedMs
        ) {
            return
        }
        if (rules.daily != null && appUsage.daily >= rules.daily) return

        val elapsedMs = maxOf(0L, endElapsedMs - active.sinceElapsedMs)
        val seconds = minOf(elapsedMs / MILLIS_PER_SECOND.toDouble(), 90.0)
        appUsage.daily += seconds
        appUsage.lastActiveElapsedMs = endElapsedMs
        appUsage.lastActiveBootCount = time.bootCount()
        if (rules.continuous == null) return

        appUsage.continuous += seconds
        if (appUsage.continuous >= rules.continuous) {
            val breakMs = rules.breakSeconds * MILLIS_PER_SECOND
            appUsage.continuous = 0.0
            appUsage.breakUntilElapsedMs = endElapsedMs + breakMs
            appUsage.breakUntilWallMs = endWallMs + breakMs
            appUsage.breakBootCount = time.bootCount()
        }
    }

    private fun settleBreak(appUsage: AppUsage, nowElapsed: Long, nowWall: Long, bootCount: Long) {
        if (appUsage.breakUntilElapsedMs <= 0) return
        if (appUsage.breakBootCount == bootCount) {
            if (appUsage.breakUntilElapsedMs <= nowElapsed) clearBreak(appUsage)
            return
        }

        val remainingMs = appUsage.breakUntilWallMs - nowWall
        if (remainingMs <= 0) {
            clearBreak(appUsage)
            return
        }
        appUsage.breakUntilElapsedMs = nowElapsed + remainingMs
        appUsage.breakBootCount = bootCount
    }

    private fun clearBreak(appUsage: AppUsage) {
        appUsage.breakUntilElapsedMs = 0
        appUsage.breakUntilWallMs = 0
        appUsage.breakBootCount = 0
    }
}
