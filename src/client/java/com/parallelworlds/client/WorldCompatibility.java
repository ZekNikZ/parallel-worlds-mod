package com.parallelworlds.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.parallelworlds.ParallelWorlds;
import com.parallelworlds.network.session.SessionWire.WorldProfile;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModEnvironment;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.LevelStem;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class WorldCompatibility {
    private static final Set<String> CORE_MODS = Set.of("fabricloader", "java", "minecraft", "parallelworlds");

    private WorldCompatibility() {}

    static WorldProfile capture(MinecraftServer server, UUID player, String name, String token) {
        var worldGen = server.getWorldGenSettings();
        String seed = fingerprint(token, "seed")
                .add(Long.toString(worldGen.options().seed())).finish();
        String generation;
        try {
            var registries = server.registryAccess();
            var ops = RegistryOps.create(JsonOps.INSTANCE, registries);
            var digest = fingerprint(token, "generation").add(Boolean.toString(worldGen.options().generateStructures()))
                    .add(Boolean.toString(worldGen.options().generateBonusChest()));
            worldGen.dimensions().dimensions().entrySet().stream()
                    .sorted(Comparator.comparing(entry -> entry.getKey().identifier().toString()))
                    .forEach(entry -> {
                        digest.add(entry.getKey().identifier().toString());
                        digest.add(LevelStem.CODEC.encodeStart(ops, entry.getValue()).getOrThrow());
                    });
            var config = server.getWorldData().getDataConfiguration();
            config.dataPacks().getEnabled().forEach(digest::add);
            digest.add(net.minecraft.world.flag.FeatureFlags.CODEC.encodeStart(JsonOps.INSTANCE,
                    config.enabledFeatures()).getOrThrow());
            for (var registry : RegistryDataLoader.WORLD_REGISTRIES) {
                addRegistry(digest, registry, registries, ops);
            }
            generation = digest.finish();
        } catch (RuntimeException error) {
            ParallelWorlds.LOGGER.warn("Could not compare this world's generation settings", error);
            generation = "";
        }
        var mods = fingerprint(token, "mods");
        FabricLoader.getInstance().getAllMods().stream().map(container -> container.getMetadata())
                .filter(mod -> mod.getEnvironment() != ModEnvironment.CLIENT && !CORE_MODS.contains(mod.getId()))
                .sorted(Comparator.comparing(mod -> mod.getId()))
                .forEach(mod -> mods.add(mod.getId()).add(mod.getVersion().getFriendlyString()));
        return new WorldProfile(player, name, seed, generation, mods.finish());
    }

    record Difference(String message, int color) {}

    static List<Difference> differences(WorldProfile local, WorldProfile remote) {
        var results = new ArrayList<Difference>();
        compare(results, local.seed(), remote.seed(), "world seeds", 0xff5555);
        compare(results, local.generation(), remote.generation(), "world-generation settings", 0xffaa55);
        compare(results, local.mods(), remote.mods(), "installed non-client mod lists", 0xffff55);
        return results;
    }

    private static void compare(List<Difference> results, String local, String remote, String label, int color) {
        if (local.isEmpty() || remote.isEmpty()) results.add(new Difference("could not compare " + label, 0xffff55));
        else if (!local.equals(remote)) results.add(new Difference(label + " differ", color));
    }

    private static <T> void addRegistry(Fingerprint digest, RegistryDataLoader.RegistryData<T> data,
                                        RegistryAccess registries, RegistryOps<JsonElement> ops) {
        var registry = registries.lookup(data.key());
        if (registry.isEmpty()) return;
        digest.add(data.key().identifier().toString());
        registry.get().entrySet().stream().sorted(Comparator.comparing(entry -> entry.getKey().identifier().toString()))
                .forEach(entry -> {
                    digest.add(entry.getKey().identifier().toString());
                    digest.add(data.elementCodec().encodeStart(ops, entry.getValue()).getOrThrow());
                });
        registry.get().getTags().sorted(Comparator.comparing(tag -> tag.key().location().toString()))
                .forEach(tag -> {
                    digest.add(tag.key().location().toString());
                    tag.stream().forEach(holder -> digest.add(holder.unwrapKey().orElseThrow().identifier().toString()));
                });
    }

    private static Fingerprint fingerprint(String token, String field) {
        return new Fingerprint().add("Parallel Worlds compatibility v1").add(token).add(field);
    }

    private static JsonElement canonicalize(JsonElement value) {
        if (value.isJsonObject()) {
            var sorted = new JsonObject();
            value.getAsJsonObject().entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> sorted.add(entry.getKey(), canonicalize(entry.getValue())));
            return sorted;
        }
        if (value.isJsonArray()) {
            var ordered = new com.google.gson.JsonArray();
            value.getAsJsonArray().forEach(item -> ordered.add(canonicalize(item)));
            return ordered;
        }
        return value;
    }

    private static final class Fingerprint {
        private final MessageDigest digest;

        Fingerprint() {
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException error) {
                throw new IllegalStateException(error);
            }
        }

        Fingerprint add(String value) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
            digest.update(bytes);
            return this;
        }

        void add(JsonElement value) {
            add(canonicalize(value).toString());
        }

        String finish() {
            return HexFormat.of().formatHex(digest.digest());
        }
    }
}
