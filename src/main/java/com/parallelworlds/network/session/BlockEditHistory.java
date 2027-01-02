package com.parallelworlds.network.session;

import com.parallelworlds.network.session.SessionWire.BlockEdit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.UUID;

/** Stores only the most recent edit at each position for each remote player. */
public final class BlockEditHistory {
    private final int limit;
    private long evicted;
    private List<BlockEdit> cachedSnapshot;
    private final LinkedHashMap<Key, BlockEdit> edits = new LinkedHashMap<>();

    private final LinkedHashSet<Key> live = new LinkedHashSet<>();

    public BlockEditHistory() {
        this(8192);
    }

    public BlockEditHistory(int limit) {
        this.limit = limit;
    }

    public synchronized BlockEdit update(BlockEdit edit) {
        var key = new Key(edit.playerId(), edit.dimension(), edit.x(), edit.y(), edit.z());
        var previous = edits.remove(key);
        if (previous != null) {
            boolean olderReplay = edit.replay() && !previous.replay();
            edit = new BlockEdit(edit.playerId(), edit.dimension(), edit.x(), edit.y(), edit.z(),
                    olderReplay ? edit.before() : previous.before(),
                    olderReplay ? previous.after() : edit.after(), previous.replay() && edit.replay());
        }
        edits.put(key, edit);
        if (!edit.replay()) live.add(key);
        cachedSnapshot = null;
        if (edits.size() > limit) {
            live.remove(edits.pollFirstEntry().getKey());
            evicted++;
        }
        return edit;
    }

    public synchronized void removePlayer(UUID id) {
        live.removeIf(key -> key.playerId().equals(id));
        if (edits.keySet().removeIf(key -> key.playerId().equals(id))) cachedSnapshot = null;
    }

    public synchronized List<BlockEdit> snapshot() {
        if (cachedSnapshot == null) cachedSnapshot = List.copyOf(edits.values());
        return cachedSnapshot;
    }

    public synchronized List<BlockEdit> drain(int maximum) {
        var batch = new ArrayList<BlockEdit>(Math.min(maximum, edits.size()));
        while (batch.size() < maximum && !edits.isEmpty()) {
            batch.add(live.isEmpty() ? edits.pollFirstEntry().getValue() : edits.remove(live.removeFirst()));
        }
        if (!batch.isEmpty()) cachedSnapshot = null;
        return batch;
    }

    public synchronized boolean hasLive() { return !live.isEmpty(); }

    public synchronized int size() { return edits.size(); }
    public synchronized long evicted() { return evicted; }

    synchronized void clear() {
        edits.clear();
        live.clear();
        cachedSnapshot = null;
    }

    private record Key(UUID playerId, String dimension, int x, int y, int z) {}
}
