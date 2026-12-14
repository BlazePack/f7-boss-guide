package io.github.blazepack.f7guide

import io.github.blazepack.f7guide.core.BossEvent
import io.github.blazepack.f7guide.core.BossTracker
import io.github.blazepack.f7guide.core.Phase
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import org.slf4j.LoggerFactory

/**
 * Entry point. This mod only reads chat, ticks and world state and only draws on screen.
 * It never clicks, moves, swaps items or sends packets for the player. See README "Rules".
 */
object F7GuideMod : ClientModInitializer {
    const val MOD_ID = "f7guide"
    val logger = LoggerFactory.getLogger(MOD_ID)
    val mc: Minecraft get() = Minecraft.getInstance()

    val tracker = BossTracker()

    /**
     * Client tick counter. Milestone 1 replaces this with a server-tick counter
     * (from the server's ping/time packets) so timers do not drift on lag.
     */
    var tick: Long = 0
        private set

    override fun onInitializeClient() {
        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            if (overlay) return@register
            val events = tracker.onChat(message.string, tick)
            events.forEach(::onBossEvent)
        }

        ClientTickEvents.END_CLIENT_TICK.register { _ -> tick++ }

        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> tracker.reset() }

        HudElementRegistry.attachElementBefore(
            VanillaHudElements.SLEEP,
            Identifier.fromNamespaceAndPath(MOD_ID, "debug_hud"),
            DebugHud::render,
        )

        logger.info("F7 Boss Guide loaded")
    }

    private fun onBossEvent(event: BossEvent) {
        // Milestone 0: log every event so real runs can be checked against the tracker.
        logger.info("[boss] {} (phase={}, section={})", event, tracker.phase, tracker.section)
        if (event is BossEvent.PhaseChanged && event.to == Phase.NONE) tracker.reset()
    }
}
