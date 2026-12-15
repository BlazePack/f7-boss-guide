package io.github.blazepack.f7guide

import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import io.github.blazepack.f7guide.core.HoldUntil
import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.core.Phase
import io.github.blazepack.f7guide.core.RecordEntry
import io.github.blazepack.f7guide.gear.GearScreen
import io.github.blazepack.f7guide.gear.GearSheets
import io.github.blazepack.f7guide.gear.ItemScanner
import io.github.blazepack.f7guide.gear.ProfileApi
import com.mojang.brigadier.CommandDispatcher
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.network.chat.Component

/**
 * /f7guide commands. Mostly for testing on practice servers. They only change this mod's own
 * state; nothing is sent to the server.
 *
 * The tree lives in its own dispatcher: the loader registers `/f7guide` with Minecraft once and
 * hands every call to [dispatcher], so a live update brings its own commands. `/f7guide update`
 * itself is handled by the loader (boot/Boot.kt).
 */
object Commands {
    var dispatcher = CommandDispatcher<FabricClientCommandSource>()
        private set

    private fun CommandContext<FabricClientCommandSource>.reply(text: String): Int {
        source.sendFeedback(Component.literal("§6[F7 Guide] §r$text"))
        return 1
    }

    fun build() {
        dispatcher = CommandDispatcher<FabricClientCommandSource>().apply {
            register(
                literal("f7guide")
                    .executes { openGear(it, null) }
                    .then(literal("status").executes { it.reply(F7GuideMod.statusText()) })
                    .then(literal("testmode")
                        .then(literal("on").executes { setTestMode(it, true) })
                        .then(literal("off").executes { setTestMode(it, false) }))
                    .then(literal("class")
                        .then(literal("auto").executes { setClass(it, null) })
                        .then(argument("name", StringArgumentType.word())
                            .suggests { _, b ->
                                listOf("archer", "berserk", "healer", "mage", "tank").filter { n -> n.startsWith(b.remainingLowerCase) }.forEach { n -> b.suggest(n) }
                                b.buildFuture()
                            }
                            .executes {
                            setClass(it, StringArgumentType.getString(it, "name"))
                        }))
                    .then(literal("floor")
                        .then(literal("auto").executes { setFloor(it, null) })
                        .then(argument("floor", StringArgumentType.word()).executes {
                            setFloor(it, StringArgumentType.getString(it, "floor"))
                        }))
                    .then(literal("phase")
                        .then(argument("phase", StringArgumentType.word())
                            .executes { setPhase(it, StringArgumentType.getString(it, "phase"), 1) }
                            .then(argument("section", IntegerArgumentType.integer(1, 4)).executes {
                                setPhase(it, StringArgumentType.getString(it, "phase"), IntegerArgumentType.getInteger(it, "section"))
                            })))
                    .then(literal("reset").executes {
                        F7GuideMod.resetRun()
                        it.reply("Boss state reset.")
                    })
                    .then(literal("sim")
                        .then(argument("line", StringArgumentType.greedyString()).executes {
                            val line = StringArgumentType.getString(it, "line")
                            F7GuideMod.handleChat(line, simulated = true)
                            it.reply("Simulated: $line → ${F7GuideMod.tracker.phase.label}")
                        }))
                    .then(literal("record")
                        .then(literal("on").executes {
                            val path = Recorder.start("manual")
                            it.reply(if (path != null) "Recording to ${path.fileName}" else "Could not start recording, see the log.")
                        })
                        .then(literal("off").executes {
                            val path = Recorder.stop()
                            it.reply(if (path != null) "Saved ${path.toAbsolutePath()}" else "Not recording.")
                        })
                        .then(literal("auto")
                            .then(literal("on").executes { setAutoRecord(it, true) })
                            .then(literal("off").executes { setAutoRecord(it, false) })))
                    .then(literal("note")
                        .then(argument("text", StringArgumentType.greedyString()).executes {
                            if (!Recorder.active) return@executes it.reply("Not recording. Use /f7guide record on first.")
                            Recorder.write(RecordEntry.Note(TickSource.now, StringArgumentType.getString(it, "text")))
                            it.reply("Note added.")
                        }))
                    .then(literal("pos").executes { it.reply(F7GuideMod.positionText()) })
                    .then(literal("hud")
                        .then(literal("on").executes { setHud(it, true) })
                        .then(literal("off").executes { setHud(it, false) }))
                    .then(literal("guide")
                        .then(literal("on").executes { toggle(it, "Guide", true) { v -> F7GuideMod.config.guide = v } })
                        .then(literal("off").executes { toggle(it, "Guide", false) { v -> F7GuideMod.config.guide = v } }))
                    .then(literal("holduntil")
                        .executes { it.reply("Stand-spot steps end on: ${Guidance.guide.holdUntil.name.lowercase()}. Use /f7guide holduntil leaps|crystals.") }
                        .then(literal("leaps").executes { setHoldUntil(it, HoldUntil.LEAPS) })
                        .then(literal("crystals").executes { setHoldUntil(it, HoldUntil.CRYSTALS) }))
                    .then(literal("upcoming")
                        .then(literal("on").executes { toggle(it, "Upcoming boxes", true) { v -> F7GuideMod.config.showUpcoming = v } })
                        .then(literal("off").executes { toggle(it, "Upcoming boxes", false) { v -> F7GuideMod.config.showUpcoming = v } }))
                    .then(literal("alerts")
                        .then(literal("on").executes { toggle(it, "Alerts", true) { v -> F7GuideMod.config.alerts = v } })
                        .then(literal("off").executes { toggle(it, "Alerts", false) { v -> F7GuideMod.config.alerts = v } }))
                    .then(literal("dungeonhud")
                        .then(literal("move").executes {
                            F7GuideMod.pendingScreen = { F7GuideMod.mc.setScreenAndShow(HudEditScreen()) }
                            1
                        })
                        .then(literal("on").executes { toggle(it, "Dungeon card", true) { v -> F7GuideMod.config.dungeonHud = v } })
                        .then(literal("off").executes { toggle(it, "Dungeon card", false) { v -> F7GuideMod.config.dungeonHud = v } }))
                    .then(literal("skip").executes {
                        val step = Guidance.skipCurrent()
                        it.reply(if (step != null) "Skipped: ${step.label}" else "No current step.")
                    })
                    .then(literal("gear")
                        .executes { openGear(it, null) }
                        .then(literal("reload").executes { it.reply("Loaded ${GearSheets.reload()} gear lists.") })
                        .then(literal("refresh").executes {
                            ProfileApi.refresh(maxAgeMs = 0, tell = true)
                            it.reply("Reading your profile from the Hypixel API...")
                        })
                        .then(literal("forget").executes {
                            ItemScanner.clear()
                            it.reply("Forgot every scanned item. Open your menus again to rescan.")
                        })
                        .then(argument("class", StringArgumentType.word())
                            .suggests { _, b ->
                                GearSheets.classes.map { c -> c.name.lowercase() }.filter { n -> n.startsWith(b.remainingLowerCase) }.forEach { n -> b.suggest(n) }
                                b.buildFuture()
                            }
                            .executes { openGear(it, StringArgumentType.getString(it, "class")) }))
                    .then(literal("strat")
                        .then(literal("reload").executes { it.reply("Loaded strat pack: ${Guidance.reloadPack()}") }))
            )
        }
    }

    private fun openGear(ctx: CommandContext<FabricClientCommandSource>, name: String?): Int {
        val clazz = name?.let { DungeonClass.parse(it) }
        if (clazz == DungeonClass.UNKNOWN) return ctx.reply("§cUnknown class '$name'. Use archer, berserk, healer, mage or tank.")
        F7GuideMod.pendingScreen = { GearScreen.open(clazz) }
        return 1
    }

    private fun setTestMode(ctx: CommandContext<FabricClientCommandSource>, on: Boolean): Int {
        F7GuideMod.config.testMode = on
        F7GuideMod.config.save()
        return ctx.reply("Test mode ${if (on) "§aon§r: works on any server" else "§coff§r: Hypixel only"}.")
    }

    private fun setClass(ctx: CommandContext<FabricClientCommandSource>, name: String?): Int {
        if (name != null && DungeonClass.parse(name) == DungeonClass.UNKNOWN) {
            return ctx.reply("§cUnknown class '$name'. Use archer, berserk, healer, mage, tank or auto.")
        }
        F7GuideMod.config.classOverride = name?.uppercase()
        F7GuideMod.config.save()
        F7GuideMod.applyOverrides()
        return ctx.reply(if (name == null) "Class: read from tab list." else "Class forced to ${name.uppercase()}.")
    }

    private fun setFloor(ctx: CommandContext<FabricClientCommandSource>, floor: String?): Int {
        F7GuideMod.config.floorOverride = floor?.uppercase()
        F7GuideMod.config.save()
        F7GuideMod.applyOverrides()
        return ctx.reply(if (floor == null) "Floor: read from scoreboard." else "Floor forced to ${floor.uppercase()}.")
    }

    private fun setPhase(ctx: CommandContext<FabricClientCommandSource>, text: String, section: Int): Int {
        val phase = Phase.parse(text) ?: return ctx.reply("§cUnknown phase '$text'. Use p1, p2, p3, core, p4, p5 or none.")
        F7GuideMod.forcePhase(phase, section)
        return ctx.reply("Phase forced to ${phase.label}" + if (phase == Phase.TERMINALS) " section $section." else ".")
    }

    private fun setAutoRecord(ctx: CommandContext<FabricClientCommandSource>, on: Boolean): Int {
        F7GuideMod.config.recordRuns = on
        F7GuideMod.config.save()
        return ctx.reply("Auto recording ${if (on) "on: every boss run is saved" else "off"}.")
    }

    private fun setHoldUntil(ctx: CommandContext<FabricClientCommandSource>, mode: HoldUntil): Int {
        F7GuideMod.config.holdUntil = mode.name
        F7GuideMod.config.save()
        Guidance.applyConfig()
        return ctx.reply(
            when (mode) {
                HoldUntil.LEAPS -> "Stand-spot steps now end on the second Spirit Leap onto you."
                HoldUntil.CRYSTALS -> "Stand-spot steps now end when both crystals are placed for the second time."
            }
        )
    }

    private fun toggle(ctx: CommandContext<FabricClientCommandSource>, name: String, on: Boolean, set: (Boolean) -> Unit): Int {
        set(on)
        F7GuideMod.config.save()
        return ctx.reply("$name ${if (on) "on" else "off"}.")
    }

    private fun setHud(ctx: CommandContext<FabricClientCommandSource>, on: Boolean): Int {
        F7GuideMod.config.debugHud = on
        F7GuideMod.config.save()
        return ctx.reply("Debug HUD ${if (on) "on" else "off"}.")
    }
}
