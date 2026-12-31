package com.parallelworlds.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.parallelworlds.client.SessionRosterHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class TabMouseHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void parallelworlds$unlockTabCursor(long window, MouseButtonInfo button, int action, CallbackInfo callback) {
        if (window != minecraft.getWindow().handle() || action != InputConstants.PRESS || !button.isRightMouse()) return;
        if (SessionRosterHud.tryUnlockControls(minecraft)) callback.cancel();
    }
}
