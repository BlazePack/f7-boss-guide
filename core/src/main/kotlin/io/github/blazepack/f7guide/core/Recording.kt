package io.github.blazepack.f7guide.core

/**
 * Plain-text run recording, one entry per line, tab separated:
 *
 *     <tick>\tCHAT\t<chat line with colour codes>
 *     <tick>\tPOS\t<x>\t<y>\t<z>
 *     <tick>\tNOTE\t<free text>
 *
 * Simple on purpose so a recording from a real run (or a practice server) can be read by eye,
 * shared, and replayed in tests.
 */
sealed interface RecordEntry {
    val tick: Long

    data class Chat(override val tick: Long, val line: String) : RecordEntry
    data class Pos(override val tick: Long, val x: Double, val y: Double, val z: Double) : RecordEntry
    data class Note(override val tick: Long, val text: String) : RecordEntry
}

object Recording {
    fun format(entry: RecordEntry): String = when (entry) {
        is RecordEntry.Chat -> "${entry.tick}\tCHAT\t${entry.line.replace('\n', ' ').replace('\t', ' ')}"
        is RecordEntry.Pos -> "${entry.tick}\tPOS\t${"%.2f".format(entry.x)}\t${"%.2f".format(entry.y)}\t${"%.2f".format(entry.z)}"
        is RecordEntry.Note -> "${entry.tick}\tNOTE\t${entry.text.replace('\n', ' ').replace('\t', ' ')}"
    }

    fun parse(line: String): RecordEntry? {
        val parts = line.split('\t')
        if (parts.size < 3) return null
        val tick = parts[0].toLongOrNull() ?: return null
        return when (parts[1]) {
            "CHAT" -> RecordEntry.Chat(tick, parts.drop(2).joinToString("\t"))
            "POS" -> if (parts.size >= 5) RecordEntry.Pos(
                tick,
                parts[2].toDoubleOrNull() ?: return null,
                parts[3].toDoubleOrNull() ?: return null,
                parts[4].toDoubleOrNull() ?: return null,
            ) else null
            "NOTE" -> RecordEntry.Note(tick, parts.drop(2).joinToString("\t"))
            else -> null
        }
    }

    /** Replays chat entries into a fresh tracker and returns every event with its tick. */
    fun replay(lines: Sequence<String>, tracker: BossTracker = BossTracker()): List<Pair<Long, BossEvent>> {
        val out = mutableListOf<Pair<Long, BossEvent>>()
        for (line in lines) {
            val entry = parse(line) as? RecordEntry.Chat ?: continue
            tracker.onChat(entry.line, entry.tick).forEach { out += entry.tick to it }
        }
        return out
    }
}
