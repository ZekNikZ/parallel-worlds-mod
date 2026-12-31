package com.parallelworlds.network.session;

import com.parallelworlds.network.session.SessionWire.BlockEdit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Stores only the most recent edit at each position for each remote player. */
public final class BlockEditHistory {
    private final int limit;
    private long evicted;
    private List<BlockEdit> cachedSnapshot;
    private final LinkedHashMap<Key, BlockEdit> edits = new LinkedHashMap<>();

    public BlockEditHistory() {
        this(8192);
    }

    public BlockEditHistory(int limit) {
        this.limit = limit;
    }

    public synchronized void update(BlockEdit edit) {
        var key = new Key(edit.playerId(), edit.dimension(), edit.x(), edit.y(), edit.z());
        var previous = edits.remove(key);
        if (previous != null) {
            edit = new BlockEdit(edit.playerId(), edit.dimension(), edit.x(), edit.y(), edit.z(),
                    previous.before(), edit.after());
        }
        edits.put(key, edit);
        cachedSnapshot = null;
        if (edits.size() > limit) {
            edits.pollFirstEntry();
            evicted++;
        }
    }

    public synchronized void removePlayer(UUID id) {
        if (edits.keySet().removeIf(key -> key.playerId().equals(id))) cachedSnapshot = null;
    }

    public synchronized List<BlockEdit> snapshot() {
        if (cachedSnapshot == null) cachedSnapshot = List.copyOf(edits.values());
        return cachedSnapshot;
    }

    public synchronized List<BlockEdit> drain(int maximum) {
        var batch = new ArrayList<BlockEdit>(Math.min(maximum, edits.size()));
        while (batch.size() < maximum && !edits.isEmpty()) {
            batch.add(edits.pollFirstEntry().getValue());
        }
        if (!batch.isEmpty()) cachedSnapshot = null;
        return batch;
    }

    public synchronized int size() { return edits.size(); }
    public synchronized long evicted() { return evicted; }

    synchronized void clear() {
        edits.clear();
        cachedSnapshot = null;
    }

    private record Key(UUID playerId, String dimension, int x, int y, int z) {}
}
