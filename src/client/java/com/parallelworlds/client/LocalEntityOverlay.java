package com.parallelworlds.client;

import com.parallelworlds.network.session.SessionWire;
import com.parallelworlds.network.session.SessionWire.EntityBatch;
import com.parallelworlds.network.session.SessionWire.EntityView;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;
import java.util.stream.StreamSupport;

final class LocalEntityOverlay {
    private static final int RANGE = 64;

    private LocalEntityOverlay() {}

    static EntityBatch capture(Minecraft minecraft, String dimension) {
        var player = minecraft.player;
        var position = player.position();
        var entities = StreamSupport.stream(minecraft.level.entitiesForRendering().spliterator(), false)
                .filter(entity -> !(entity instanceof Player) && !entity.isRemoved() && entity.isAlive())
                .filter(entity -> entity.position().distanceToSqr(position) <= RANGE * RANGE)
                .sorted(Comparator.comparingDouble(entity -> entity.position().distanceToSqr(position)))
                .limit(SessionWire.MAX_ENTITIES)
                .map(LocalEntityOverlay::view)
                .toList();
        return new EntityBatch(player.getUUID(), dimension, entities);
    }

    private static EntityView view(Entity entity) {
        String name = entity.getName().getString();
        boolean dropped = entity instanceof ItemEntity;
        String itemId = "";
        if (entity instanceof ItemEntity item) {
            var stack = item.getItem();
            itemId = wireId(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            name = stack.getHoverName().getString() + (stack.getCount() > 1 ? " ×" + stack.getCount() : "");
        }
        int end = name.offsetByCodePoints(0, Math.min(24, name.codePointCount(0, name.length())));
        return new EntityView(entity.getUUID(), name.substring(0, end), entity.getX(), entity.getY(), entity.getZ(),
                Math.clamp(entity.getBbWidth(), 0, 32), Math.clamp(entity.getBbHeight(), 0, 32), dropped, entity instanceof Mob,
                wireId(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()), itemId,
                entity.getYRot(), entity.getXRot());
    }
    private static String wireId(String id) {
        return id.length() <= 80 ? id : "";
    }
}
