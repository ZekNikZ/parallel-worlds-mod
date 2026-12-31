package com.parallelworlds.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.parallelworlds.client.SessionPlayersScreen;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class TabKeyboardHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void parallelworlds$interceptTabInput(long window, int action, KeyEvent event, CallbackInfo callback) {
        if (window != minecraft.getWindow().handle()
                || !(minecraft.gui.screen() instanceof SessionPlayersScreen screen)) return;
        boolean listKey = minecraft.options.keyPlayerList.matches(event);
        if (!listKey && !event.isCycleFocus()) return;

        // Vanilla hides the system cursor on Tab before dispatching the event to the screen.
        callback.cancel();
        if (listKey && action == InputConstants.RELEASE) {
            minecraft.options.keyPlayerList.setDown(false);
            screen.onClose();
        }
    }
}
