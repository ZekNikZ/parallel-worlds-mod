package com.parallelworlds.network.session;

import com.parallelworlds.network.session.SessionWire.BlockEdit;
import com.parallelworlds.network.session.SessionWire.Message;
import com.parallelworlds.network.session.SessionWire.PlayerState;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Keeps control traffic moving while coalescing block bursts by their coordinates. */
final class SessionOutbox {
    private static final int MAX_CONTROLS = 4096;
    private static final int MAX_PENDING_BLOCKS = 16_384;
    private final ArrayDeque<Message> controls = new ArrayDeque<>();
    private final LinkedHashMap<UUID, PlayerState> positions = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, SessionWire.EntityBatch> entities = new LinkedHashMap<>();
    private final BlockEditHistory blocks = new BlockEditHistory(MAX_PENDING_BLOCKS);

    private int nextLane;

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
        if (controls.isEmpty() && positions.isEmpty() && entities.isEmpty() && blocks.size() == 0) wait(timeoutMillis);
        if (!controls.isEmpty()) return controls.removeFirst();
        for (int checked = 0; checked < 3; checked++) {
            int lane = nextLane;
            nextLane = (lane + 1) % 3;
            if (lane == 0 && !positions.isEmpty()) return positions.pollFirstEntry().getValue();
            if (lane == 1 && !entities.isEmpty()) return entities.pollFirstEntry().getValue();
            if (lane == 2 && blocks.size() != 0) return new SessionWire.BlockBatch(blocks.drain(SessionWire.MAX_BATCH_EDITS));
        }
        return null;
    }

    synchronized long droppedBlocks() {
        return blocks.evicted();
    }

    static void addBatches(List<Message> messages, List<BlockEdit> edits) {
        for (int start = 0; start < edits.size(); start += SessionWire.MAX_BATCH_EDITS) {
            messages.add(new SessionWire.BlockBatch(
                    edits.subList(start, Math.min(start + SessionWire.MAX_BATCH_EDITS, edits.size()))));
        }
    }
}
