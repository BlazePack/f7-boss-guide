package io.github.blazepack.f7guide.mixin;

import io.github.blazepack.f7guide.boot.Boot;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hypixel sends a ping packet every server tick; counting them gives lag-proof timers
 * (same approach as Skyblocker and Odin). Read-only: the packet is not changed or cancelled.
 * Goes through the loader so a live update gets the pings too.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public class ServerTickMixin {
    @Inject(method = "handlePing", at = @At("RETURN"), require = 0)
    private void f7guide$onServerTick(ClientboundPingPacket packet, CallbackInfo ci) {
        Boot.onServerPing();
    }
}
