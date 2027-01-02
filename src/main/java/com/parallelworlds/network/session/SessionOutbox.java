package com.parallelworlds.network.session;

import com.parallelworlds.network.session.SessionWire.BlockEdit;
import com.parallelworlds.network.session.SessionWire.Message;
import com.parallelworlds.network.session.SessionWire.PlayerState;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.UUID;

/** Keeps control traffic moving while coalescing block bursts by their coordinates. */
final class SessionOutbox {
    private static final int MAX_CONTROLS = 4096;
    private static final int MAX_PENDING_BLOCKS = 16_384;
    private final ArrayDeque<Message> controls = new ArrayDeque<>();
    private final LinkedHashMap<UUID, PlayerState> positions = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, SessionWire.EntityBatch> entities = new LinkedHashMap<>();
    private final BlockEditHistory blocks = new BlockEditHistory(MAX_PENDING_BLOCKS);

    private static final long BLOCK_BATCH_INTERVAL = 20_000_000L;
    private long lastBlockBatch;
    private boolean entityTurn;

    synchronized boolean offer(Message message) {
        if (message instanceof PlayerState state) {
            positions.put(state.snapshot().playerId(), state);
        } else if (message instanceof SessionWire.EntityBatch batch) {
            entities.put(batch.playerId(), batch);
        } else if (message instanceof BlockEdit edit) {
            blocks.update(edit);
        } else {
            if (controls.size() >= MAX_CONTROLS) return false;
            if (message instanceof SessionWire.PeerLeft left) {
                positions.remove(left.playerId());
                entities.remove(left.playerId());
                blocks.removePlayer(left.playerId());
            }
            controls.addLast(message);
        }
        notifyAll();
        return true;
    }

    synchronized Message poll(long timeoutMillis) throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        for (;;) {
            if (!controls.isEmpty()) return controls.removeFirst();
            if (!positions.isEmpty()) return positions.pollFirstEntry().getValue();
            long now = System.nanoTime();
            long untilBlocks = BLOCK_BATCH_INTERVAL - (now - lastBlockBatch);
            boolean blocksReady = blocks.size() != 0 && (untilBlocks <= 0
                    || (blocks.hasLive() && blocks.size() <= SessionWire.MAX_BATCH_EDITS && now - lastBlockBatch >= 5_000_000L));
            if (!entities.isEmpty() && (entityTurn || !blocksReady)) {
                entityTurn = false;
                return entities.pollFirstEntry().getValue();
            }
            if (blocksReady) {
                lastBlockBatch = now;
                entityTurn = true;
                return new SessionWire.BlockBatch(blocks.drain(SessionWire.MAX_BATCH_EDITS));
            }
            long remaining = deadline - now;
            if (remaining <= 0) return null;
            if (blocks.size() != 0) {
                long untilLive = 5_000_000L - (now - lastBlockBatch);
                remaining = Math.min(remaining, blocks.hasLive() && blocks.size() <= SessionWire.MAX_BATCH_EDITS ? untilLive : untilBlocks);
            }
            wait(remaining / 1_000_000L, (int) (remaining % 1_000_000L));
        }
    }

    synchronized long droppedBlocks() {
        return blocks.evicted();
    }
}
