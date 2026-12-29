package com.example.cooldown.core

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private const val APP_ONE = "com.example.social"
private const val APP_TWO = "com.example.video"
private const val DAY_MS = 24 * 60 * 60 * 1_000L
private const val BASE_WALL = 1_794_301_200_000L // 2026-11-10T09:00:00Z
private val UTC = ZoneId.of("UTC")

private class FakeClock(
    var elapsedMs: Long = 0,
    var wallMs: Long = BASE_WALL,
    var boot: Long = 1,
) : Clock {
    override fun elapsed(): Long = elapsedMs
    override fun wall(): Long = wallMs
    override fun bootCount(): Long = boot

    fun advance(millis: Long) {
        elapsedMs += millis
        wallMs += millis
    }
}

private data class Fixture(
    val engine: Engine,
    val clock: FakeClock,
)

private val baseRules = AppRules(
    label = "Example app",
    daily = 3_600,
    continuous = 1_200,
    breakSeconds = 3_600,
    awayRefill = 3_600,
)

private fun fixture(
    rules: AppRules = baseRules,
    packageName: String = APP_ONE,
    resetTime: String = "00:00",
    startWall: Long = BASE_WALL,
): Fixture {
    val clock = FakeClock(wallMs = startWall)
    val engine = Engine(Config(resetTime), Usage(), clock, UTC)
    engine.saveApp(packageName, rules)
    engine.lockApp(packageName, 7)
    engine.settle()
    return Fixture(engine, clock)
}

private fun use(fixture: Fixture, seconds: Int, packageName: String = APP_ONE) {
    fixture.engine.setActive(packageName)
    var left = seconds
    while (left > 0) {
        val slice = minOf(60, left)
        fixture.clock.advance(slice * 1_000L)
        fixture.engine.credit()
        left -= slice
    }
}

private fun appUsage(fixture: Fixture, packageName: String = APP_ONE): AppUsage =
    fixture.engine.usage.apps.getValue(packageName)

private fun at(hour: Int, minute: Int = 0, dayOffset: Long = 0): Long =
    BASE_WALL + dayOffset * DAY_MS + (hour * 60L + minute) * 60_000L - 9 * 60 * 60_000L

class EngineTest {
    @Test
    fun `daily reset boundaries follow configured time`() {
        assertEquals(at(4, dayOffset = -1), lastReset(at(3), "04:00", UTC))
        assertEquals(at(4), lastReset(at(5), "04:00", UTC))
        assertEquals(at(4), nextReset(at(3), "04:00", UTC))
        assertEquals(at(4, dayOffset = 1), nextReset(at(5), "04:00", UTC))
    }

    @Test
    fun `reaching continuous limit starts a break and clears the session`() {
        val fixture = fixture()
        use(fixture, 1_200)

        assertEquals(0.0, appUsage(fixture).continuous, 0.0)
        assertEquals(1_200.0, appUsage(fixture).daily, 0.0)
        assertEquals(
            Block(BlockReason.BREAK, BASE_WALL + 20 * 60_000L + 3_600_000L, fixture.clock.elapsedMs + 3_600_000L),
            fixture.engine.blockStatus(APP_ONE),
        )
    }

    @Test
    fun `finished break unblocks app without restoring daily allowance`() {
        val fixture = fixture()
        use(fixture, 1_200)
        fixture.clock.advance(3_600_000)
        fixture.engine.settle()

        assertNull(fixture.engine.blockStatus(APP_ONE))
        assertEquals(1_200.0, appUsage(fixture).daily, 0.0)
    }

    @Test
    fun `daily limit blocks until next reset and reset restores allowance`() {
        val fixture = fixture(baseRules.copy(daily = 600, continuous = null))
        use(fixture, 600)

        assertEquals(
            Block(BlockReason.DAILY, at(0, dayOffset = 1), null),
            fixture.engine.blockStatus(APP_ONE),
        )
        fixture.clock.advance(at(0, dayOffset = 1) - fixture.clock.wallMs)
        fixture.engine.settle()

        assertEquals(0.0, appUsage(fixture).daily, 0.0)
        assertNull(fixture.engine.blockStatus(APP_ONE))
    }

    @Test
    fun `break remains active across daily reset`() {
        val fixture = fixture(baseRules.copy(continuous = 60, breakSeconds = 7_200), startWall = at(23, 30))
        use(fixture, 60)
        fixture.clock.advance(35 * 60_000L)
        fixture.engine.settle()

        assertEquals(0.0, appUsage(fixture).daily, 0.0)
        assertEquals(
            Block(
                BlockReason.BREAK,
                at(23, 30) + 60_000L + 7_200_000L,
                60_000L + 7_200_000L,
            ),
            fixture.engine.blockStatus(APP_ONE),
        )
    }

    @Test
    fun `unfinished session refills only after away time`() {
        val fixture = fixture()
        use(fixture, 300)
        fixture.clock.advance(3_599_000)
        fixture.engine.settle()
        assertEquals(300.0, appUsage(fixture).continuous, 0.0)

        fixture.clock.advance(1_000)
        fixture.engine.settle()
        assertEquals(0.0, appUsage(fixture).continuous, 0.0)
    }

    @Test
    fun `credit is capped and never negative`() {
        val fixture = fixture()
        fixture.engine.setActive(APP_ONE)
        fixture.clock.advance(60 * 60_000L)
        fixture.engine.credit()
        assertEquals(90.0, appUsage(fixture).daily, 0.0)

        fixture.clock.elapsedMs -= 60 * 60_000L
        fixture.engine.credit()
        assertEquals(90.0, appUsage(fixture).daily, 0.0)
    }

    @Test
    fun `seconds until limit is the nearer enabled limit`() {
        val fixture = fixture()
        assertEquals(1_200.0, fixture.engine.secondsUntilLimit(APP_ONE), 0.0)
        appUsage(fixture).daily = 3_500.0
        assertEquals(100.0, fixture.engine.secondsUntilLimit(APP_ONE), 0.0)
    }

    @Test
    fun `next event is active limit or end of a block`() {
        val fixture = fixture()
        assertNull(fixture.engine.nextEvent())
        fixture.engine.setActive(APP_ONE)
        assertEquals(1_200_000L, fixture.engine.nextEvent())
        fixture.engine.setActive(null)
        appUsage(fixture).breakUntilElapsedMs = fixture.clock.elapsedMs + 60_000L
        appUsage(fixture).breakUntilWallMs = fixture.clock.wallMs + 60_000L
        appUsage(fixture).breakBootCount = fixture.clock.boot
        assertEquals(fixture.clock.elapsedMs + 60_000L, fixture.engine.nextEvent())
    }

    @Test
    fun `saving validates rules and package names are independent`() {
        val fixture = fixture()
        assertThrows(RuleException::class.java) {
            fixture.engine.saveApp(APP_TWO, baseRules.copy(daily = null, continuous = null))
        }
        assertThrows(RuleException::class.java) {
            fixture.engine.saveApp(APP_TWO, baseRules.copy(breakSeconds = 0))
        }
        assertThrows(RuleException::class.java) {
            fixture.engine.saveApp(APP_TWO, baseRules.copy(awayRefill = -1))
        }
        assertThrows(RuleException::class.java) {
            fixture.engine.saveApp(" ", baseRules)
        }
        fixture.engine.saveApp(APP_TWO, baseRules.copy(label = "Video"))
        fixture.engine.saveApp(APP_TWO, baseRules.copy(label = "Updated video", daily = 1_800))
        assertTrue(fixture.engine.config.apps.containsKey(APP_TWO))
        assertEquals(1_800L, fixture.engine.config.apps.getValue(APP_TWO).daily)
        assertFalse(fixture.engine.isLocked(APP_TWO))
        assertFalse(fixture.engine.isLocked("$APP_TWO.child"))
    }

    @Test
    fun `locked apps cannot be replaced or removed`() {
        val fixture = fixture()
        assertThrows(RuleException::class.java) { fixture.engine.saveApp(APP_ONE, baseRules) }
        assertThrows(RuleException::class.java) { fixture.engine.removeApp(APP_ONE) }
        assertThrows(RuleException::class.java) { fixture.engine.lockApp(APP_ONE, 7) }
    }

    @Test
    fun `reset time changes only when no app is locked`() {
        val fixture = fixture()
        assertThrows(RuleException::class.java) { fixture.engine.setResetTime("04:00") }
        fixture.clock.advance(7 * DAY_MS)
        fixture.engine.settle()
        fixture.engine.setResetTime("04:00")
        assertEquals("04:00", fixture.engine.config.resetTime)
        assertThrows(RuleException::class.java) { fixture.engine.setResetTime("25:00") }
    }

    @Test
    fun `lock blocks edits until expiry then permits editing and removal`() {
        val fixture = fixture()
        fixture.engine.saveApp(APP_TWO, baseRules)
        fixture.engine.lockApp(APP_TWO, 1)
        fixture.clock.advance(DAY_MS - 1)
        assertTrue(fixture.engine.isLocked(APP_TWO))
        assertThrows(RuleException::class.java) {
            fixture.engine.saveApp(APP_TWO, baseRules.copy(label = "Changed"))
        }

        fixture.clock.advance(1)
        assertFalse(fixture.engine.isLocked(APP_TWO))
        fixture.engine.saveApp(APP_TWO, baseRules.copy(label = "Changed"))
        fixture.engine.removeApp(APP_TWO)
        assertFalse(fixture.engine.config.apps.containsKey(APP_TWO))
    }

    @Test
    fun `extending a lock adds time and invalid periods are rejected`() {
        val fixture = fixture()
        val initialEnd = fixture.engine.config.apps.getValue(APP_ONE).lockedUntilElapsedMs
        fixture.engine.extendLock(APP_ONE, 7)
        assertEquals(initialEnd!! + 7 * DAY_MS, fixture.engine.config.apps.getValue(APP_ONE).lockedUntilElapsedMs)
        assertThrows(RuleException::class.java) { fixture.engine.extendLock(APP_ONE, 0) }
        assertThrows(RuleException::class.java) { fixture.engine.lockApp(APP_ONE, 0) }
        assertThrows(RuleException::class.java) { fixture.engine.lockApp(APP_ONE, 366) }
    }

    @Test
    fun `lock deadline survives reboot and remains monotonic within new boot`() {
        val fixture = fixture()
        fixture.clock.advance(2 * DAY_MS)
        fixture.clock.boot += 1
        fixture.clock.elapsedMs = 10
        assertTrue(fixture.engine.isLocked(APP_ONE))
        val rebasedEnd = fixture.engine.config.apps.getValue(APP_ONE).lockedUntilElapsedMs

        fixture.clock.wallMs += 10 * DAY_MS
        assertTrue(fixture.engine.isLocked(APP_ONE))
        assertEquals(rebasedEnd, fixture.engine.config.apps.getValue(APP_ONE).lockedUntilElapsedMs)
        fixture.clock.elapsedMs = requireNotNull(rebasedEnd)
        assertFalse(fixture.engine.isLocked(APP_ONE))
    }

    @Test
    fun `wall clock changes do not alter credited usage`() {
        val fixture = fixture()
        fixture.engine.setActive(APP_ONE)
        fixture.clock.elapsedMs += 60_000
        fixture.clock.wallMs -= 2 * DAY_MS
        fixture.engine.credit()
        fixture.clock.elapsedMs += 60_000
        fixture.clock.wallMs += 100 * DAY_MS
        fixture.engine.credit()

        assertEquals(120.0, appUsage(fixture).daily, 0.0)
        assertEquals(120.0, appUsage(fixture).continuous, 0.0)
    }

    @Test
    fun `break remains active after reboot and then uses elapsed time`() {
        val fixture = fixture(baseRules.copy(continuous = 60))
        use(fixture, 60)
        fixture.clock.advance(10 * 60_000L)
        fixture.clock.boot += 1
        fixture.clock.elapsedMs = 5
        fixture.engine.settle()
        assertEquals(BlockReason.BREAK, fixture.engine.blockStatus(APP_ONE)?.reason)

        val rebasedEnd = appUsage(fixture).breakUntilElapsedMs
        fixture.clock.wallMs += 2 * DAY_MS
        fixture.clock.elapsedMs += 60_000
        fixture.engine.settle()
        assertEquals(rebasedEnd, appUsage(fixture).breakUntilElapsedMs)
        assertEquals(BlockReason.BREAK, fixture.engine.blockStatus(APP_ONE)?.reason)
    }

    @Test
    fun `daily reset while active preserves session and credits new day`() {
        val fixture = fixture(baseRules.copy(continuous = 3_600), startWall = at(23, 30))
        fixture.engine.setActive(APP_ONE)
        fixture.clock.advance(31 * 60_000L)
        fixture.engine.settle()

        assertEquals(0.0, appUsage(fixture).daily, 0.0)
        assertEquals(APP_ONE, fixture.engine.usage.active?.packageName)
        fixture.clock.advance(10_000)
        fixture.engine.credit()
        assertEquals(10.0, appUsage(fixture).daily, 0.0)
        assertEquals(100.0, appUsage(fixture).continuous, 0.0)
    }

    @Test
    fun `rapid app switching credits each app once`() {
        val fixture = fixture()
        fixture.engine.saveApp(APP_TWO, baseRules.copy(label = "Video"))
        fixture.engine.lockApp(APP_TWO, 7)

        fixture.engine.setActive(APP_ONE)
        fixture.clock.advance(10_000)
        fixture.engine.setActive(APP_TWO)
        fixture.clock.advance(20_000)
        fixture.engine.setActive(APP_ONE)
        fixture.clock.advance(5_000)
        fixture.engine.setActive(null)

        assertEquals(15.0, appUsage(fixture, APP_ONE).daily, 0.0)
        assertEquals(20.0, appUsage(fixture, APP_TWO).daily, 0.0)
        assertNull(fixture.engine.usage.active)
    }
}
