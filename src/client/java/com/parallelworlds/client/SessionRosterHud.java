package com.parallelworlds.client;

import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;

public final class SessionRosterHud {
    private SessionRosterHud() {}

    public static boolean isActive(Minecraft client) {
        var state = ConnectionManager.get().state();
        return client.hasSingleplayerServer() && client.player != null
                && (state == ConnectionManager.State.HOSTING || state == ConnectionManager.State.CONNECTED);
    }

    public static SessionTabControls controls(Minecraft client) {
        return client.gui.screen() instanceof SessionPlayersScreen screen ? screen.controls() : null;
    }

    public static boolean tryUnlockControls(Minecraft client) {
        if (!isActive(client) || !client.options.keyPlayerList.isDown() || !client.isWindowActive()
                || !client.mouseHandler.isMouseGrabbed() || client.gui.screen() != null
                || client.gui.overlay() != null) return false;
        client.setLastInputType(InputType.MOUSE);
        client.gui.setScreen(new SessionPlayersScreen());
        return true;
    }
}
