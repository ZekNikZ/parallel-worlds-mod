package com.parallelworlds.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Gives the native Tab rows normal system-cursor input without adding another panel. */
public final class SessionPlayersScreen extends Screen {
    private final SessionTabControls controls = new SessionTabControls();

    SessionPlayersScreen() {
        super(Component.literal("Parallel Worlds overlay controls"));
    }

    SessionTabControls controls() {
        return controls;
    }

    @Override
    public void tick() {
        if (!SessionRosterHud.isActive(minecraft) || !minecraft.isWindowActive()) onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!event.buttonInfo().isLeftMouse()) return false;
        controls.click(event.x(), event.y(), width, height);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!minecraft.options.keyPlayerList.matchesMouse(event)) return false;
        minecraft.options.keyPlayerList.setDown(false);
        onClose();
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {}

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
