package com.example.cooldown.core

data class Config(
    var resetTime: String = "00:00",
    val apps: MutableMap<String, AppRules> = mutableMapOf(),
)

data class AppRules(
    val label: String,
    val daily: Long?,
    val continuous: Long?,
    val breakSeconds: Long,
    val awayRefill: Long,
    var activated: Boolean = false,
    var lockedUntilElapsedMs: Long? = null,
    var lockedUntilWallMs: Long? = null,
    var lockBootCount: Long? = null,
)

data class ActiveApp(
    val packageName: String,
    val sinceElapsedMs: Long,
    val bootCount: Long,
)

data class AppUsage(
    var daily: Double = 0.0,
    var continuous: Double = 0.0,
    var breakUntilElapsedMs: Long = 0,
    var breakUntilWallMs: Long = 0,
    var breakBootCount: Long = 0,
    var lastActiveElapsedMs: Long = 0,
    var lastActiveBootCount: Long = 0,
)

data class Usage(
    var dayStart: Long = 0,
    var active: ActiveApp? = null,
    val apps: MutableMap<String, AppUsage> = mutableMapOf(),
)

data class ClockState(var highWaterWallMs: Long = 0)

data class Remaining(val daily: Double?, val continuous: Double?)

data class Block(val reason: BlockReason, val untilWallMs: Long, val untilElapsedMs: Long?)

enum class BlockReason {
    DAILY,
    BREAK,
}

class RuleException(message: String) : IllegalArgumentException(message)
