package com.parallelworlds.client;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.EntitySpawnRequest;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class RemoteEntityModels {
    private static final Map<Key, Model> models = new HashMap<>();
    private static final Set<Key> drawn = new HashSet<>();
    private static ClientLevel level;
    private static int nextRenderId = -1;
    private static volatile List<RenderModel> frame = List.of();

    private RemoteEntityModels() {}

    static boolean hasModel(UUID owner, UUID entity) {
        return drawn.contains(new Key(owner, entity));
    }

    static void extract(LevelExtractionContext context) {
        var minecraft = Minecraft.getInstance();
        String dimension = context.level().dimension().identifier().toString();
        Vec3 camera = context.camera().position();
        var batches = ConnectionManager.get().entityOverlays();
        long now = System.nanoTime();
        var next = new ArrayList<RenderModel>();
        if (level != minecraft.level) {
            models.clear();
            nextRenderId = -1;
            level = minecraft.level;
        }
        var active = new HashSet<Key>();
        var dispatcher = minecraft.getEntityRenderDispatcher();
        for (var batch : batches) {
            if (!dimension.equals(batch.sample().dimension())) continue;
            var owner = batch.sample().playerId();
            for (var track : batch.entities().values()) {
                var sample = track.entity();
                if (sample.mob() ? !PlayerColors.showsMobs(owner) : !PlayerColors.showsEntities(owner)) continue;
                Vec3 feet = track.blend().positionAt(now);
                if (camera.distanceToSqr(feet) > 64 * 64) continue;
                var key = new Key(owner, sample.id());
                active.add(key);
                var model = models.get(key);
                if (model == null || !model.type().equals(sample.type()) || !model.item().equals(sample.item())) {
                    model = new Model(sample.type(), sample.item(), create(sample.type(), sample.item()));
                    models.put(key, model);
                }
                var entity = model.entity();
                if (entity == null) continue;
                try {
                    entity.setPos(feet);
                    entity.setYRot(sample.yaw());
                    entity.setXRot(sample.pitch());
                    entity.tickCount = (int) ((now / 50_000_000L) & 0xffff);
                    if (entity instanceof LivingEntity living) {
                        living.setYHeadRot(sample.yaw());
                        living.setYBodyRot(sample.yaw());
                    }
                    var state = dispatcher.extractEntity(entity, 1);
                    state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
                    next.add(new RenderModel(key, state, track.blend(), sample.mob()));
                } catch (RuntimeException unsupported) {
                    com.parallelworlds.ParallelWorlds.LOGGER.warn("Could not render remote entity", unsupported);
                    models.put(key, new Model(sample.type(), sample.item(), null));
                }
            }
        }
        models.keySet().retainAll(active);
        frame = List.copyOf(next);
    }

    static void submit(LevelSubmitContext context, Minecraft minecraft, Vec3 camera, long now) {
        drawn.clear();
        var dispatcher = minecraft.getEntityRenderDispatcher();
        for (var model : frame) {
            var owner = model.key().owner();
            if (model.mob() ? !PlayerColors.showsMobs(owner) : !PlayerColors.showsEntities(owner)) continue;
            var relative = model.position().positionAt(now).subtract(camera);
            dispatcher.submit(model.state(), context.levelState().cameraRenderState,
                    relative.x, relative.y, relative.z, context.poseStack(), context.submitNodeCollector());
            drawn.add(model.key());
        }
    }

    private static Entity create(String typeId, String itemId) {
        var id = Identifier.tryParse(typeId);
        if (id == null || !"minecraft".equals(id.getNamespace())) return null;
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null || type == EntityTypes.PLAYER) return null;
        try {
            // Detached render inputs. They are never added to a level or ticked.
            var entity = type.create(level, new EntitySpawnRequest(EntitySpawnReason.LOAD, true));
            if (entity == null) return null;
            entity.setId(nextRenderId--);
            if (entity instanceof ItemEntity itemEntity) {
                var itemKey = Identifier.tryParse(itemId);
                if (itemKey == null) return null;
                var item = BuiltInRegistries.ITEM.getOptional(itemKey).orElse(null);
                if (item == null) return null;
                itemEntity.setItem(new ItemStack(item));
            }
            return entity;
        } catch (RuntimeException unsupported) {
            com.parallelworlds.ParallelWorlds.LOGGER.warn("Could not render remote entity", unsupported);
            return null;
        }
    }

    private record RenderModel(Key key, EntityRenderState state, PositionBlend position, boolean mob) {}
    private record Key(UUID owner, UUID entity) {}
    private record Model(String type, String item, Entity entity) {}
}
