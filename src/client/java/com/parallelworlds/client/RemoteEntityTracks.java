package com.parallelworlds.client;

import com.parallelworlds.network.session.SessionWire.EntityBatch;
import com.parallelworlds.network.session.SessionWire.EntityView;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The client tick publishes one immutable entity view for the renderer. */
final class RemoteEntityTracks {
    private Map<UUID, PeerTrack> peers = Map.of();
    private volatile List<PeerTrack> frame = List.of();

    void update(Collection<EntityBatch> batches, long now) {
        var next = new HashMap<UUID, PeerTrack>();
        for (var batch : batches) {
            var previous = peers.get(batch.playerId());
            if (previous != null && previous.sample().equals(batch)) {
                next.put(batch.playerId(), previous);
                continue;
            }
            var oldEntities = previous != null && previous.sample().dimension().equals(batch.dimension())
                    ? previous.entities() : Map.<UUID, Track>of();
            var entities = new HashMap<UUID, Track>();
            for (var entity : batch.entities()) {
                var old = oldEntities.get(entity.id());
                if (old != null && old.entity().equals(entity)) {
                    entities.put(entity.id(), old);
                    continue;
                }
                var target = new Vec3(entity.x(), entity.y(), entity.z());
                var blend = PositionBlend.update(old == null ? null : old.blend(), target, now);
                entities.put(entity.id(), new Track(entity, blend));
            }
            next.put(batch.playerId(), new PeerTrack(batch, Map.copyOf(entities)));
        }
        peers = next;
        frame = List.copyOf(next.values());
    }

    List<PeerTrack> frame() {
        return frame;
    }

    record Track(EntityView entity, PositionBlend blend) {}
    record PeerTrack(EntityBatch sample, Map<UUID, Track> entities) {}
}
