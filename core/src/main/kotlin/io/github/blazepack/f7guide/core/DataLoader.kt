package io.github.blazepack.f7guide.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.Reader

/** Parses the bundled JSON data (objectives, strat packs). */
object DataLoader {
    fun objectives(reader: Reader): ObjectiveTable {
        val root = JsonParser.parseReader(reader).asJsonObject
        return ObjectiveTable(root.getAsJsonArray("objectives").map { el ->
            val o = el.asJsonObject
            Objective(
                id = o.get("id").asString,
                section = o.get("section").asInt,
                kind = ObjectiveKind.valueOf(o.get("kind").asString),
                pos = pos(o, "pos")!!,
            )
        })
    }

    /**
     * Strat pack format:
     * { "id", "name", "routes": { "TANK": { "TERMINALS:1": [ step, ... ], "STORM": [ ... ] } } }
     * where a step is { "do": "OBJECTIVE|GOTO|LEAP|SWAP|INFO", "label", "target"?, "pos"?, "radius"?, "leapTo"?, "item"?,
     * "leaps"? + "crystalRounds"? (HOLD), "from"? + "to"? (an area to highlight, both corners included) }.
     * Order inside a list is the order to do things in.
     */
    fun stratPack(reader: Reader): StratPack {
        val root = JsonParser.parseReader(reader).asJsonObject
        val steps = mutableListOf<StratStep>()
        for ((className, slots) in root.getAsJsonObject("routes").entrySet()) {
            val clazz = DungeonClass.valueOf(className)
            for ((slot, list) in slots.asJsonObject.entrySet()) {
                val parts = slot.split(':')
                val phase = Phase.valueOf(parts[0])
                val section = parts.getOrNull(1)?.toInt() ?: 0
                list.asJsonArray.forEachIndexed { i, el ->
                    val o = el.asJsonObject
                    steps += StratStep(
                        clazz = clazz,
                        phase = phase,
                        section = section,
                        order = i,
                        action = StepAction.valueOf(o.get("do").asString),
                        label = o.get("label").asString,
                        target = o.get("target")?.asString,
                        pos = pos(o, "pos"),
                        radius = o.get("radius")?.asDouble ?: 3.0,
                        leapTo = o.get("leapTo")?.asString?.let(DungeonClass::valueOf),
                        item = o.get("item")?.asString,
                        leaps = o.get("leaps")?.asInt ?: 0,
                        crystalRounds = o.get("crystalRounds")?.asInt ?: 0,
                        area = pos(o, "from")?.let { from -> pos(o, "to")?.let { to -> Area(from, to) } },
                    )
                }
            }
        }
        return StratPack(root.get("id").asString, root.get("name").asString, steps)
    }

    private fun pos(o: JsonObject, key: String): BlockPos3? {
        val a = o.getAsJsonArray(key) ?: return null
        return BlockPos3(a[0].asInt, a[1].asInt, a[2].asInt)
    }
}
