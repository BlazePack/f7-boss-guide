package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.DataLoader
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
        return stream.reader().use(DataLoader::objectives)
    }
}
