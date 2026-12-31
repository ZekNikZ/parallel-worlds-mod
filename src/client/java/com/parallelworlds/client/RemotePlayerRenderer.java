package com.parallelworlds.client;

import java.util.List;
import com.parallelworlds.network.session.SessionWire.BlockEdit;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.minecraft.core.BlockPos;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws remote snapshots as client-side markers using world coordinates. */
final class RemotePlayerRenderer {
    private static final double RANGE = 128;

    private static volatile List<BlockEdit> visibleEdits = List.of();

    private RemotePlayerRenderer() {}

    static void extractBlockOverlays(LevelExtractionContext context) {
        var level = context.level();
        String dimension = level.dimension().identifier().toString();
        Vec3 camera = context.camera().position();
        visibleEdits = ConnectionManager.get().blockOverlays().stream().filter(edit -> {
            if (!dimension.equals(edit.dimension()) || !PlayerColors.showsBlocks(edit.playerId())) return false;
            if (camera.distanceToSqr(new Vec3(edit.x() + 0.5, edit.y() + 0.5, edit.z() + 0.5)) > 64 * 64) return false;
            var pos = new BlockPos(edit.x(), edit.y(), edit.z());
            if (!level.isLoaded(pos)) return false;
            var local = RemoteBlockOverlays.stateKey(level.getBlockState(pos));
            if (local.equals(edit.after())) return false;
            // Removing a temporary placement in an originally empty cell is not terrain damage.
            return !RemoteBlockOverlays.AIR.equals(edit.after()) || !RemoteBlockOverlays.AIR.equals(edit.before());
        }).toList();
    }

    static void render(LevelSubmitContext context) {
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        if (level == null) return;

        String dimension = level.dimension().identifier().toString();
        Vec3 camera = context.levelState().cameraRenderState.pos;
        var connection = ConnectionManager.get();
        var players = connection.playerTracks();
        var edits = visibleEdits;
        var entities = connection.entityOverlays();
        if (players.isEmpty() && edits.isEmpty() && entities.isEmpty()) return;
        long now = System.nanoTime();

        try (var ignored = context.levelRenderer().collectPerFrameRenderThreadGizmos()) {
            for (var track : players) {
                var player = track.latest();
                if (!dimension.equals(player.worldId()) || !PlayerColors.showsPlayer(player.playerId())) continue;
                var feet = track.positionAt(now);
                if (camera.distanceToSqr(feet) > RANGE * RANGE) continue;

                int color = PlayerColors.color(player.playerId());
                int fill = (color & 0xffffff) | 0x44000000;
                var style = GizmoStyle.strokeAndFill(color, 2, fill);
                Gizmos.cuboid(new AABB(-0.30, 0, -0.30, 0.30, 1.38, 0.30).move(feet), style).setAlwaysOnTop();
                Gizmos.cuboid(new AABB(-0.24, 1.38, -0.24, 0.24, 1.86, 0.24).move(feet), style).setAlwaysOnTop();
                Gizmos.billboardText(player.displayName(), feet.add(0, 2.1, 0),
                        TextGizmo.Style.forColorAndCentered(color)).setAlwaysOnTop();
            }
            for (var batch : entities) {
                if (!dimension.equals(batch.sample().dimension())) continue;
                var id = batch.sample().playerId();
                boolean showMobs = PlayerColors.showsMobs(id);
                boolean showEntities = PlayerColors.showsEntities(id);
                int color = PlayerColors.color(id);
                for (var track : batch.entities().values()) {
                    var entity = track.entity();
                    if (entity.mob() ? !showMobs : !showEntities) continue;
                    var feet = track.blend().positionAt(now);
                    double distance = camera.distanceToSqr(feet);
                    if (distance > 64 * 64) continue;
                    double half = Math.max(0.14, entity.width() / 2.0);
                    double height = Math.max(0.25, entity.height());
                    int fill = (color & 0xffffff) | (entity.droppedItem() ? 0x66000000 : 0x28000000);
                    Gizmos.cuboid(new AABB(-half, 0, -half, half, height, half).move(feet),
                            GizmoStyle.strokeAndFill(color, entity.droppedItem() ? 2 : 1, fill)).setAlwaysOnTop();
                    if (distance <= 24 * 24 && !entity.name().isEmpty()) {
                        Gizmos.billboardText(entity.name(), feet.add(0, height + 0.16, 0),
                                TextGizmo.Style.forColorAndCentered(color)).setAlwaysOnTop();
                    }
                }
            }
            for (var edit : edits) {
                if (!dimension.equals(edit.dimension())) continue;
                var center = new Vec3(edit.x() + 0.5, edit.y() + 0.5, edit.z() + 0.5);
                if (camera.distanceToSqr(center) > 64 * 64) continue;

                int color = PlayerColors.color(edit.playerId());
                var box = new AABB(-0.505, -0.505, -0.505, 0.505, 0.505, 0.505).move(center);
                if (!RemoteBlockOverlays.AIR.equals(edit.after())) {
                    Gizmos.cuboid(box, GizmoStyle.strokeAndFill(color, 2, (color & 0xffffff) | 0x44000000));
                } else {
                    Gizmos.cuboid(box, GizmoStyle.stroke(color, 1)).setAlwaysOnTop();
                    Gizmos.line(new Vec3(box.minX, box.minY, box.minZ),
                            new Vec3(box.maxX, box.maxY, box.maxZ), color, 2).setAlwaysOnTop();
                    Gizmos.line(new Vec3(box.minX, box.maxY, box.maxZ),
                            new Vec3(box.maxX, box.minY, box.minZ), color, 2).setAlwaysOnTop();
                }
            }
        }
    }

}
