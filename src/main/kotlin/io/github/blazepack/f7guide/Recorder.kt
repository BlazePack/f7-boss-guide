package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.RecordEntry
import io.github.blazepack.f7guide.core.Recording
import net.fabricmc.loader.api.FabricLoader
import java.io.BufferedWriter
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Writes runs to .minecraft/f7guide/recordings/run-<time>.log (format in core Recording).
 * Records every chat line, not only known triggers, so we can learn what a practice server sends.
 */
object Recorder {
    private var writer: BufferedWriter? = null
    var file: Path? = null
        private set

    val active: Boolean get() = writer != null

    fun start(reason: String): Path? {
        if (active) return file
        return try {
            val dir = FabricLoader.getInstance().gameDir.resolve("f7guide").resolve("recordings")
            Files.createDirectories(dir)
            val name = "run-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".log"
            val path = dir.resolve(name)
            writer = Files.newBufferedWriter(path)
            file = path
            val server = F7GuideMod.mc.currentServer?.ip ?: "singleplayer"
            write(RecordEntry.Note(TickSource.now, "start ($reason) server=$server serverTicks=${TickSource.usingServerTicks}"))
            path
        } catch (e: Exception) {
            F7GuideMod.logger.warn("Could not start recording", e)
            null
        }
    }

    fun write(entry: RecordEntry) {
        val w = writer ?: return
        try {
            w.write(Recording.format(entry))
            w.newLine()
        } catch (e: Exception) {
            F7GuideMod.logger.warn("Recording write failed, stopping", e)
            stop()
        }
    }

    fun stop(): Path? {
        val path = file
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        writer = null
        file = null
        return path
    }
}
