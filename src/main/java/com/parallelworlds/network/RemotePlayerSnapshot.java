package com.parallelworlds.network;

import java.util.Objects;
import java.util.UUID;

/**
 * A display-only snapshot of a remote player. It is deliberately not a Minecraft
 * Player/Entity and has no connection to local world mutation APIs.
 */
public record RemotePlayerSnapshot(
        UUID playerId,
        String displayName,
        String worldId,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        long capturedAtMillis
) {
    public RemotePlayerSnapshot {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(worldId, "worldId");
        if (displayName.length() > 64 || worldId.length() > 128) {
            throw new IllegalArgumentException("Remote player metadata is too long");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            throw new IllegalArgumentException("Snapshot contains non-finite coordinates");
        }
    }
}
