package io.github.blazepack.f7guide

import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents

/** On-screen title and a UI sound. Purely informational. */
object Alerts {
    fun show(title: String, subtitle: String? = null, sound: Boolean = true) {
        if (!F7GuideMod.config.alerts) return
        val mc = F7GuideMod.mc
        mc.execute {
            mc.gui.hud.setTimes(0, 30, 8)
            mc.gui.hud.setTitle(Component.literal(title))
            mc.gui.hud.setSubtitle(Component.literal(subtitle ?: ""))
            if (sound) mc.soundManager.playDelayed(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.5f, 1f), 0)
        }
    }
}
