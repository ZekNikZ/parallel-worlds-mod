package com.parallelworlds.world;

import java.util.Objects;
import java.util.UUID;

/**
 * Shared metadata only: records that a chunk coordinate has been generated in a
 * particular world identity/version. This is NOT chunk data and must never be
 * written into another player's save.
 */
public record ChunkHistoryEntry(
        String worldId,
        int chunkX,
        int chunkZ,
        String minecraftVersion,
        UUID generatedBy,
        long generatedAtMillis
) {
    public ChunkHistoryEntry {
        Objects.requireNonNull(worldId, "worldId");
        Objects.requireNonNull(minecraftVersion, "minecraftVersion");
        Objects.requireNonNull(generatedBy, "generatedBy");
    }
}
