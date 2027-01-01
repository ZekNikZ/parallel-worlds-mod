package com.parallelworlds.client;

import net.minecraft.world.phys.Vec3;

/** Blends between received snapshots on the renderer's clock. */
record PositionBlend(Vec3 from, Vec3 target, long receivedAt) {
    private static final long BLEND_NANOS = 100_000_000L;

    static PositionBlend update(PositionBlend previous, Vec3 target, long now) {
        if (previous != null && previous.target.equals(target)) return previous;
        var start = previous != null && previous.target.distanceToSqr(target) <= 64
                ? previous.positionAt(now) : target;
        return new PositionBlend(start, target, now);
    }

    Vec3 positionAt(long now) {
        double progress = Math.clamp((double) (now - receivedAt) / BLEND_NANOS, 0, 1);
        return from.lerp(target, progress);
    }
}
