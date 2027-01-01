package com.parallelworlds.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.parallelworlds.ParallelWorlds;
import com.parallelworlds.network.RemotePlayerSnapshot;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.io.IOException;
import java.util.Comparator;

public final class ParallelWorldsClient implements ClientModInitializer {
    private static final int DEFAULT_PORT = 25576;

    @Override
    public void onInitializeClient() {
        LevelRenderEvents.COLLECT_SUBMITS.register(RemotePlayerRenderer::submitModels);
        LevelRenderEvents.BEFORE_GIZMOS.register(RemotePlayerRenderer::render);
        LevelExtractionEvents.END_EXTRACTION.register(RemotePlayerRenderer::extractBlockOverlays);
        LevelExtractionEvents.END_EXTRACTION.register(RemoteEntityModels::extract);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> ConnectionManager.get().leave());
        ClientTickEvents.END_CLIENT_TICK.register(client -> ConnectionManager.get().tick(client));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(
                ClientCommands.literal("pw")
                        .then(ClientCommands.literal("host")
                                .executes(context -> host(DEFAULT_PORT))
                                .then(ClientCommands.argument("port", IntegerArgumentType.integer(1024, 65535))
                                        .executes(context -> host(IntegerArgumentType.getInteger(context, "port")))))
                        .then(ClientCommands.literal("join")
                                .then(ClientCommands.argument("inviteCode", StringArgumentType.greedyString())
                                        .executes(context -> join(StringArgumentType.getString(context, "inviteCode")))))
                        .then(ClientCommands.literal("leave").executes(context -> leave()))
                        .then(ClientCommands.literal("status").executes(context -> status()))
                        .then(ClientCommands.literal("players").executes(context -> players()))
                        .then(ClientCommands.literal("world").executes(context -> ConnectionManager.get().showWorldCompatibility()))
        ));
        ParallelWorlds.LOGGER.info("Parallel Worlds client initialized. Use /pw host or /pw join.");
    }

    private static int host(int port) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return error("Enter a world before hosting.");
        try {
            String invite = ConnectionManager.get().host(port, mc.player.getUUID(), mc.player.getName().getString());
            feedback("Hosting on TCP port " + port + ". Open chat and click an invite to copy it:");
            String portAndToken = invite.substring(invite.indexOf(':'));
            for (String address : ConnectionManager.localAddresses()) {
                String code = address + portAndToken;
                feedback(Component.literal("  ").append(Component.literal(code).withStyle(style -> style
                        .withColor(ChatFormatting.AQUA)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent.CopyToClipboard(code))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy invite"))))));
            }
            feedback("For internet friends, use your public IP and forward TCP port " + port + " to this computer.");
            feedback("Do not share your invite code publicly. Use /pw status for connection status.");
            return 1;
        } catch (IOException error) {
            return error("Could not host: " + error.getMessage());
        }
    }

    private static int join(String invite) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return error("Enter a world before joining.");
        try {
            ConnectionManager.get().join(invite, mc.player.getUUID(), mc.player.getName().getString());
            feedback("Connecting... Use /pw status to check the connection.");
            return 1;
        } catch (Exception error) {
            return error("Invalid invite: " + error.getMessage());
        }
    }

    private static int leave() {
        ConnectionManager.get().leave();
        feedback("Disconnected from Parallel Worlds session.");
        return 1;
    }

    private static int status() {
        ConnectionManager manager = ConnectionManager.get();
        feedback("Status: " + manager.state() + " — " + manager.detail());
        if (manager.inviteCode() != null) feedback("Invite template: " + manager.inviteCode());
        if (manager.peerCount() >= 0) feedback("Connected remote players: " + manager.peerCount());
        feedback("Remote players with a position: " + manager.remotePlayers().size());
        long skipped = manager.skippedBlockEdits();
        if (skipped > 0) feedback(Component.literal("Older block updates skipped under load: " + skipped).withColor(0xffff55));
        return 1;
    }

    private static int players() {
        var snapshots = ConnectionManager.get().remotePlayers().stream()
                .sorted(Comparator.comparing(RemotePlayerSnapshot::displayName)).toList();
        if (snapshots.isEmpty()) {
            feedback("No remote player snapshots received yet.");
            return 1;
        }
        feedback("Remote players (position updates up to 20 Hz):");
        for (RemotePlayerSnapshot player : snapshots) {
            feedback(player.displayName() + " @ " + player.worldId() + " ("
                    + String.format("%.1f, %.1f, %.1f", player.x(), player.y(), player.z()) + ")"
                    + ConnectionManager.get().playerOverlayDetails(player.playerId()));
        }
        return 1;
    }

    private static int error(String message) {
        Minecraft.getInstance().gui.chatListener().handleSystemMessage(Component.literal("[Parallel Worlds] ERROR: " + message), false);
        return 0;
    }
    static void feedback(String message) {
        feedback(Component.literal(message));
    }

    static void feedback(Component message) {
        Minecraft.getInstance().gui.chatListener().handleSystemMessage(
                Component.literal("[Parallel Worlds] ").append(message), false);
    }
}
