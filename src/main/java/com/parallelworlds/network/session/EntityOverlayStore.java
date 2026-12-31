package com.parallelworlds.network.session;

import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Last complete entity sample from each peer. Unrefreshed samples expire. */
final class EntityOverlayStore {
    private static final long EXPIRY_NANOS = 2_000_000_000L;
    private final ConcurrentHashMap<UUID, Sample> samples = new ConcurrentHashMap<>();

    void update(SessionWire.EntityBatch batch) {
        samples.put(batch.playerId(), new Sample(batch, System.nanoTime()));
    }

    void remove(UUID id) {
        samples.remove(id);
    }

    void clear() {
        samples.clear();
    }

    Collection<SessionWire.EntityBatch> visible() {
        long now = System.nanoTime();
        return samples.values().stream().filter(sample -> now - sample.receivedAt() <= EXPIRY_NANOS)
                .map(Sample::batch).toList();
    }

    private record Sample(SessionWire.EntityBatch batch, long receivedAt) {}
}
