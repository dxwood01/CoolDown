package com.example.cooldown.store

import com.example.cooldown.core.ClockState
import com.example.cooldown.core.Config
import com.example.cooldown.core.Usage
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class StoredEvent(val type: String, val wallMs: Long)

data class StoredState(
    val config: Config = Config(),
    val usage: Usage = Usage(),
    val clock: ClockState = ClockState(),
    var bootCount: Long = 0,
    val events: MutableList<StoredEvent> = mutableListOf(),
)

class CorruptStoredDataException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

interface StorageCodec {
    fun encodeConfig(value: Config): String
    fun decodeConfig(json: String): Config
    fun encodeUsage(value: Usage): String
    fun decodeUsage(json: String): Usage
    fun encodeClock(value: ClockState, bootCount: Long): String
    fun decodeClock(json: String): Pair<ClockState, Long>
    fun encodeEvents(value: List<StoredEvent>): String
    fun decodeEvents(json: String): MutableList<StoredEvent>
    fun encodeState(value: StoredState): String
}

class Storage(
    private val filesDir: File,
    private val codec: StorageCodec,
) {
    fun load(): StoredState {
        val events = mutableListOf<StoredEvent>()
        events += read("events.json", mutableListOf(), codec::decodeEvents) {
            events += StoredEvent("storage_corrupt", System.currentTimeMillis())
        }
        val state = StoredState(
            config = read("config.json", Config(), codec::decodeConfig) {
                events += StoredEvent("storage_corrupt", System.currentTimeMillis())
            },
            usage = read("usage.json", Usage(), codec::decodeUsage) {
                events += StoredEvent("storage_corrupt", System.currentTimeMillis())
            },
            clock = ClockState(),
            events = events,
        )
        val clock = read("clock.json", ClockState() to 0L, codec::decodeClock) {
            events += StoredEvent("storage_corrupt", System.currentTimeMillis())
        }
        state.clock.highWaterWallMs = clock.first.highWaterWallMs
        state.bootCount = clock.second
        return state
    }

    fun save(state: StoredState) {
        state.events.trimToLast(MAX_EVENTS)
        writeAtomically("config.json", codec.encodeConfig(state.config))
        writeAtomically("usage.json", codec.encodeUsage(state.usage))
        writeAtomically("clock.json", codec.encodeClock(state.clock, state.bootCount))
        writeAtomically("events.json", codec.encodeEvents(state.events))
    }

    fun encodeState(state: StoredState): String = codec.encodeState(state)

    private fun <T> read(
        name: String,
        empty: T,
        decode: (String) -> T,
        onCorrupt: () -> Unit,
    ): T {
        val file = File(filesDir, name)
        if (!file.exists()) return empty
        return try {
            decode(file.readText(Charsets.UTF_8))
        } catch (exception: CorruptStoredDataException) {
            onCorrupt()
            empty
        }
    }

    private fun writeAtomically(name: String, contents: String) {
        if (!filesDir.exists() && !filesDir.mkdirs()) {
            throw IOException("Could not create app storage directory.")
        }
        val destination = File(filesDir, name)
        val temporary = File(filesDir, "$name.tmp")
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(contents.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (exception: AtomicMoveNotSupportedException) {
                if (!temporary.renameTo(destination)) {
                    throw IOException("Could not replace stored file $name.", exception)
                }
            }
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                throw IOException("Could not remove temporary storage file for $name.")
            }
        }
    }

    private fun MutableList<StoredEvent>.trimToLast(maximum: Int) {
        if (size > maximum) {
            subList(0, size - maximum).clear()
        }
    }

    private companion object {
        const val MAX_EVENTS = 50
    }
}
