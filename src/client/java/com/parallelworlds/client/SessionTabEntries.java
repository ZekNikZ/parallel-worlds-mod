package com.parallelworlds.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;

import java.util.UUID;

/** Player-list entries only. They are never added to the game's player connection. */
public final class SessionTabEntries {
    private SessionTabEntries() {}

    public static PlayerInfo entry(UUID id, String name) {
        return new Entry(new GameProfile(id, name));
    }

    public static void update(PlayerInfo info) {
        ((Entry) info).updateLatency(ConnectionManager.get().latency(info.getProfile().id()));
        info.setTabListDisplayName(Component.literal("▪ ").withColor(PlayerColors.color(info.getProfile().id()) & 0xffffff)
                .append(Component.literal(info.getProfile().name()).withColor(0xffffff)));
    }

    public static boolean isRemote(PlayerInfo info) { return info instanceof Entry; }

    private static final class Entry extends PlayerInfo {
        private void updateLatency(int latency) { setLatency(latency); }

        private Entry(GameProfile profile) {
            super(profile, false);
            setGameMode(GameType.SURVIVAL);
            setLatency(-1);
        }
    }
}
