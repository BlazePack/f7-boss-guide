package io.github.blazepack.f7guide

import com.google.gson.JsonParser
import io.github.blazepack.f7guide.core.BlockPos3
import io.github.blazepack.f7guide.core.Objective
import io.github.blazepack.f7guide.core.ObjectiveKind
import io.github.blazepack.f7guide.core.ObjectiveTable
import net.minecraft.world.scores.DisplaySlot

/** Reads the sidebar, tab list and bundled data. Read-only. */
object WorldReader {
    fun sidebarLines(): List<String> {
        val level = F7GuideMod.mc.level ?: return emptyList()
        val scoreboard = level.scoreboard
        val objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
        val lines = mutableListOf<String>()
        for (holder in scoreboard.trackedPlayers) {
            if (!scoreboard.listPlayerScores(holder).containsKey(objective)) continue
            val team = scoreboard.getPlayersTeam(holder.scoreboardName) ?: continue
            val line = team.playerPrefix.string + team.playerSuffix.string
            if (line.isNotBlank()) lines += line
        }
        return lines
    }

    fun tabLines(): List<String> {
        val connection = F7GuideMod.mc.connection ?: return emptyList()
        return connection.onlinePlayers.mapNotNull { it.tabListDisplayName?.string?.trim() }
    }

    fun loadObjectives(): ObjectiveTable {
        val stream = WorldReader::class.java.getResourceAsStream("/assets/f7guide/data/goldor_objectives.json")
            ?: return ObjectiveTable(emptyList()).also { F7GuideMod.logger.warn("goldor_objectives.json missing") }
        val root = stream.reader().use { JsonParser.parseReader(it).asJsonObject }
        val list = root.getAsJsonArray("objectives").map { el ->
            val o = el.asJsonObject
            val pos = o.getAsJsonArray("pos")
            Objective(
                id = o.get("id").asString,
                section = o.get("section").asInt,
                kind = ObjectiveKind.valueOf(o.get("kind").asString),
                pos = BlockPos3(pos[0].asInt, pos[1].asInt, pos[2].asInt),
            )
        }
        return ObjectiveTable(list)
    }
}
