package com.parallelworlds.client;

import com.mojang.authlib.services.ProfileResult;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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

    private static final Map<UUID, CompletableFuture<PlayerSkin>> skins = new HashMap<>();
    private static final LinkedHashMap<String, Optional<BlockState>> blockStates = new LinkedHashMap<>();
    private static final BlockDisplayContext blockDisplay = BlockDisplayContext.create();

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
                    if (!RemoteEntityModels.hasModel(id, entity.id())) Gizmos.cuboid(new AABB(-half, 0, -half, half, height, half).move(feet),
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
                    var mode = PlayerColors.blockMode(edit.playerId());
                    if (mode == PlayerColors.BlockMode.SOLID) continue;
                    var style = switch (mode) {
                        case OUTLINE -> GizmoStyle.stroke(color, 2);
                        case FILL -> GizmoStyle.strokeAndFill(color, 2, (color & 0xffffff) | 0x44000000);
                        case SOLID -> throw new IllegalStateException("Solid blocks use textured models");
                    };
                    Gizmos.cuboid(box, style);
                } else if (PlayerColors.blockMode(edit.playerId()) != PlayerColors.BlockMode.SOLID) {
                    Gizmos.cuboid(box, GizmoStyle.stroke(color, 1)).setAlwaysOnTop();
                    Gizmos.line(new Vec3(box.minX, box.minY, box.minZ),
                            new Vec3(box.maxX, box.maxY, box.maxZ), color, 2).setAlwaysOnTop();
                    Gizmos.line(new Vec3(box.minX, box.maxY, box.maxZ),
                            new Vec3(box.maxX, box.minY, box.minZ), color, 2).setAlwaysOnTop();
                }
            }
        }
    }

    static void submitModels(LevelSubmitContext context) {
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        if (level == null) return;
        var connection = ConnectionManager.get();
        var players = connection.playerTracks();
        String dimension = level.dimension().identifier().toString();
        Vec3 camera = context.levelState().cameraRenderState.pos;
        long now = System.nanoTime();
        skins.keySet().removeIf(id -> players.stream().noneMatch(track -> track.latest().playerId().equals(id)));
        for (var track : players) {
            var player = track.latest();
            if (!dimension.equals(player.worldId()) || !PlayerColors.showsPlayer(player.playerId())) continue;
            var feet = track.positionAt(now);
            if (camera.distanceToSqr(feet) > RANGE * RANGE) continue;
            var avatar = new AvatarRenderState();
            avatar.entityType = EntityTypes.PLAYER;
            avatar.skin = skins.computeIfAbsent(player.playerId(), id -> loadSkin(minecraft, id))
                    .getNow(DefaultPlayerSkin.get(player.playerId()));
            avatar.pose = Pose.STANDING;
            avatar.scale = avatar.ageScale = 1;
            avatar.bodyRot = player.yaw();
            avatar.xRot = player.pitch();
            double movement = track.blend().from().distanceTo(track.blend().target());
            double remaining = feet.distanceTo(track.blend().target());
            avatar.walkAnimationSpeed = remaining > 0.001 ? (float) Math.min(1, movement * 3) : 0;
            avatar.walkAnimationPos = (float) ((now % 10_000_000_000L) / 65_000_000.0);
            avatar.lightCoords = LightCoordsUtil.FULL_BRIGHT;
            avatar.showHat = avatar.showJacket = true;
            avatar.showLeftPants = avatar.showRightPants = true;
            avatar.showLeftSleeve = avatar.showRightSleeve = true;
            avatar.x = feet.x;
            avatar.y = feet.y;
            avatar.z = feet.z;
            Vec3 relative = feet.subtract(camera);
            minecraft.getEntityRenderDispatcher().submit(avatar, context.levelState().cameraRenderState,
                    relative.x, relative.y, relative.z, context.poseStack(), context.submitNodeCollector());
        }
        RemoteEntityModels.submit(context, minecraft, camera, now);
        for (var edit : visibleEdits) {
            if (!dimension.equals(edit.dimension()) || RemoteBlockOverlays.AIR.equals(edit.after())
                    || PlayerColors.blockMode(edit.playerId()) != PlayerColors.BlockMode.SOLID) continue;
            if (camera.distanceToSqr(edit.x() + 0.5, edit.y() + 0.5, edit.z() + 0.5) <= 64 * 64) {
                submitBlock(context, minecraft, edit, camera);
            }
        }
    }

    private static CompletableFuture<PlayerSkin> loadSkin(Minecraft minecraft, UUID id) {
        var fallback = DefaultPlayerSkin.get(id);
        return CompletableFuture.supplyAsync(() -> minecraft.services().sessionService().fetchProfile(id, true),
                        net.minecraft.util.Util.backgroundExecutor())
                .thenCompose(result -> Optional.ofNullable(result).map(ProfileResult::profile)
                        .map(minecraft.getSkinManager()::get)
                        .orElseGet(() -> CompletableFuture.completedFuture(Optional.empty())))
                .handle((skin, error) -> error == null ? skin.filter(PlayerSkin::secure).orElse(fallback) : fallback);
    }

    private static Optional<BlockState> blockState(BlockEdit edit) {
        var state = blockStates.computeIfAbsent(edit.after(), RemotePlayerRenderer::parseBlock);
        if (blockStates.size() > 1024) blockStates.pollFirstEntry();
        return state;
    }

    private static void submitBlock(LevelSubmitContext context, Minecraft minecraft, BlockEdit edit, Vec3 camera) {
        var state = blockState(edit).orElse(null);
        if (state == null) return;
        var model = new BlockModelRenderState();
        new BlockModelResolver(minecraft.getModelManager()).update(model, state, blockDisplay);
        if (model.isEmpty()) return;
        var pose = context.poseStack();
        pose.pushPose();
        pose.translate(edit.x() - camera.x, edit.y() - camera.y, edit.z() - camera.z);
        model.submit(pose, context.submitNodeCollector(), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }

    private static Optional<BlockState> parseBlock(String key) {
        if (!key.startsWith("Block{")) return Optional.empty();
        int end = key.indexOf('}');
        if (end < 0) return Optional.empty();
        try {
            return Optional.of(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK,
                    key.substring(6, end) + key.substring(end + 1), false).blockState());
        } catch (CommandSyntaxException error) {
            return Optional.empty();
        }
    }
}
