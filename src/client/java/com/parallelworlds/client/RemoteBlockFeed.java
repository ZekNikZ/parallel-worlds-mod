package com.parallelworlds.client;

import com.parallelworlds.network.session.BlockEditHistory;
import com.parallelworlds.network.session.SessionWire.BlockEdit;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Stages saved edits by chunk so individual packets do not look like live activity. */
final class RemoteBlockFeed {
    private static final long QUIET_NANOS = 120_000_000L;
    private static final long MAX_HOLD_NANOS = 500_000_000L;
    private final BlockEditHistory visible = new BlockEditHistory();
    private int pendingCount;
    private final Map<Chunk, Window> windows = new HashMap<>();

    synchronized void update(BlockEdit edit) {
        if (!edit.replay()) {
            visible.update(edit);
            return;
        }
        long now = System.nanoTime();
        var window = windows.computeIfAbsent(Chunk.of(edit), ignored -> new Window(now));
        window.last = now;
        window.edits.add(edit);
        if (++pendingCount >= 8192) flush(now, true);
    }

    synchronized void removePlayer(UUID id) {
        visible.removePlayer(id);
        windows.entrySet().removeIf(entry -> {
            if (!entry.getKey().player().equals(id)) return false;
            pendingCount -= entry.getValue().edits.size();
            return true;
        });
    }

    synchronized List<BlockEdit> snapshot() {
        flush(System.nanoTime(), false);
        return visible.snapshot();
    }

    private void flush(long now, boolean force) {
        windows.values().removeIf(window -> {
            if (!force && now - window.last < QUIET_NANOS && now - window.first < MAX_HOLD_NANOS) return false;
            window.edits.forEach(visible::update);
            pendingCount -= window.edits.size();
            return true;
        });
    }

    private static final class Window {
        final long first;
        long last;
        final List<BlockEdit> edits = new java.util.ArrayList<>();

        Window(long first) {
            this.first = first;
        }
    }

    private record Chunk(UUID player, String dimension, int x, int z) {
        static Chunk of(BlockEdit edit) {
            return new Chunk(edit.playerId(), edit.dimension(), edit.x() >> 4, edit.z() >> 4);
        }
    }
}
