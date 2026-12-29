package com.example.cooldown.store

import com.example.cooldown.core.AppRules
import com.example.cooldown.core.ClockState
import com.example.cooldown.core.Config
import com.example.cooldown.core.Usage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun savesAndReloadsStateWithoutLeavingTemporaryFiles() {
        val directory = temporaryFolder.newFolder()
        val codec = InMemoryCodec()
        val storage = Storage(directory, codec)
        val state = StoredState(
            config = Config(
                resetTime = "04:00",
                apps = mutableMapOf(
                    "example.app" to AppRules(
                        label = "Example",
                        daily = 3600,
                        continuous = null,
                        breakSeconds = 60,
                        awayRefill = 90,
                    ),
                ),
            ),
            usage = Usage(dayStart = 1234),
            clock = ClockState(highWaterWallMs = 9876),
            bootCount = 3,
            events = mutableListOf(StoredEvent("created", 4321)),
        )

        storage.save(state)

        val loaded = storage.load()
        assertEquals("04:00", loaded.config.resetTime)
        assertEquals(3600L, loaded.config.apps["example.app"]?.daily)
        assertEquals(1234L, loaded.usage.dayStart)
        assertEquals(9876L, loaded.clock.highWaterWallMs)
        assertEquals(3L, loaded.bootCount)
        assertEquals(listOf(StoredEvent("created", 4321)), loaded.events)
        assertFalse(File(directory, "config.json.tmp").exists())
    }

    @Test
    fun corruptDocumentStartsEmptyAndAddsAnEvent() {
        val directory = temporaryFolder.newFolder()
        val codec = InMemoryCodec()
        File(directory, "config.json").writeText("broken")

        val loaded = Storage(directory, codec).load()

        assertTrue(loaded.config.apps.isEmpty())
        assertEquals("storage_corrupt", loaded.events.single().type)
    }

    private class InMemoryCodec : StorageCodec {
        private val values = mutableMapOf<String, Any>()
        private var nextId = 0

        override fun encodeConfig(value: Config): String = save(value)
        override fun decodeConfig(json: String): Config = read(json)
        override fun encodeUsage(value: Usage): String = save(value)
        override fun decodeUsage(json: String): Usage = read(json)
        override fun encodeClock(value: ClockState, bootCount: Long): String =
            save(value to bootCount)

        override fun decodeClock(json: String): Pair<ClockState, Long> = read(json)
        override fun encodeEvents(value: List<StoredEvent>): String = save(value.toList())
        override fun decodeEvents(json: String): MutableList<StoredEvent> =
            read<List<StoredEvent>>(json).toMutableList()

        override fun encodeState(value: StoredState): String = save(value)

        private fun save(value: Any): String {
            val id = "stored-${nextId++}"
            values[id] = value
            return id
        }

        @Suppress("UNCHECKED_CAST")
        private inline fun <reified T : Any> read(json: String): T {
            if (json == "broken") throw CorruptStoredDataException("Invalid test JSON.")
            return values[json] as? T
                ?: throw CorruptStoredDataException("Unknown test value.")
        }
    }
}
