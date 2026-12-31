package com.parallelworlds;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ParallelWorlds implements ModInitializer {
    public static final String MOD_ID = "parallelworlds";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("Parallel Worlds foundation initialized.");
        LOGGER.info("Remote-world data is designed to remain separate from the local save.");
    }
}
