package com.parallelworlds.client;

import com.parallelworlds.network.RemotePlayerSnapshot;
import net.minecraft.world.phys.Vec3;

record RemotePlayerTrack(RemotePlayerSnapshot latest, PositionBlend blend, long receivedAt) {
    static RemotePlayerTrack update(RemotePlayerTrack previous, RemotePlayerSnapshot snapshot, long now) {
        var target = new Vec3(snapshot.x(), snapshot.y(), snapshot.z());
        var previousBlend = previous != null && previous.latest.worldId().equals(snapshot.worldId())
                ? previous.blend : null;
        return new RemotePlayerTrack(snapshot, PositionBlend.update(previousBlend, target, now), now);
    }

    Vec3 positionAt(long now) {
        return blend.positionAt(now);
    }
}
