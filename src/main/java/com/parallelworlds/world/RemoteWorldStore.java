package com.parallelworlds.world;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory remote metadata/cache boundary. Intentionally has no reference to
 * Minecraft's Level, ServerLevel, ChunkAccess, or local save APIs.
 *
 * Later milestones will persist this cache under the mod's own config/data
 * directory, never inside another player's world save.
 */
public final class RemoteWorldStore {
    private final Map<UUID, Object> remotePlayerSnapshots = new ConcurrentHashMap<>();
    private final Map<ChunkKey, ChunkHistoryEntry> chunkHistory = new ConcurrentHashMap<>();

    public void recordChunk(ChunkHistoryEntry entry) {
        chunkHistory.put(new ChunkKey(entry.worldId(), entry.chunkX(), entry.chunkZ()), entry);
    }

    public boolean wasGenerated(String worldId, int chunkX, int chunkZ) {
        return chunkHistory.containsKey(new ChunkKey(worldId, chunkX, chunkZ));
    }

    public int knownChunkCount() {
        return chunkHistory.size();
    }

    private record ChunkKey(String worldId, int x, int z) {}
}
