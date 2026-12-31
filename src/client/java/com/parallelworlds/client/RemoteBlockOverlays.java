package com.parallelworlds.client;

import net.minecraft.world.level.block.state.BlockState;

final class RemoteBlockOverlays {
    static final String AIR = "minecraft:air";

    private RemoteBlockOverlays() {}

    static String stateKey(BlockState state) {
        return state.isAir() ? AIR : state.toString();
    }
}
