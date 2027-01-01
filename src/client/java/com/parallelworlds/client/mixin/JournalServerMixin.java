package com.parallelworlds.client.mixin;

import com.parallelworlds.client.ConnectionManager;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
abstract class JournalServerMixin {
    @Inject(method = "saveAllChunks", at = @At("RETURN"))
    private void saveOverlayJournal(boolean silent, boolean flush, boolean force, CallbackInfoReturnable<Boolean> result) {
        ConnectionManager.saveLocalJournal((MinecraftServer) (Object) this);
    }
}
