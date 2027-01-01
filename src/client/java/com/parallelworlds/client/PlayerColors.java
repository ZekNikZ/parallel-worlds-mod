package com.parallelworlds.client;

import com.parallelworlds.ParallelWorlds;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

final class PlayerColors {
    static final List<ColorChoice> PALETTE = List.of(
            new ColorChoice("Red", 0xffff6262), new ColorChoice("Orange", 0xffffa351),
            new ColorChoice("Yellow", 0xffffe066), new ColorChoice("Lime", 0xffa7e952),
            new ColorChoice("Mint", 0xff52eba7), new ColorChoice("Cyan", 0xff55e1ef),
            new ColorChoice("Blue", 0xff79a7ff), new ColorChoice("Purple", 0xffbf8cff),
            new ColorChoice("Pink", 0xffff8bd5), new ColorChoice("White", 0xffefefef)
    );
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("parallelworlds-colors.properties");
    private static final Properties choices = load();

    private PlayerColors() {}

    static int color(UUID player) {
        return choice(player).argb();
    }

    static ColorChoice choice(UUID player) {
        return PALETTE.get(index(player));
    }

    static void choose(UUID player, int index) {
        choices.setProperty(player.toString(), Integer.toString(index));
        save();
    }

    enum BlockMode { FILL, OUTLINE, SOLID }

    static BlockMode blockMode(UUID player) {
        var modes = BlockMode.values();
        return modes[Math.floorMod(parseIndex(choices.getProperty(player + ".blockMode"), 0), modes.length)];
    }

    static void cycleBlockMode(UUID player) {
        choices.setProperty(player + ".blockMode",
                Integer.toString((blockMode(player).ordinal() + 1) % BlockMode.values().length));
        save();
    }

    static boolean showsBlocks(UUID player) { return isShown(player, ".blocks"); }
    static boolean showsPlayer(UUID player) { return isShown(player, ".player"); }
    static boolean showsMobs(UUID player) { return isShown(player, ".mobs"); }
    static boolean showsEntities(UUID player) { return isShown(player, ".entities"); }

    static void toggleBlocks(UUID player) { toggle(player, ".blocks"); }
    static void togglePlayer(UUID player) { toggle(player, ".player"); }
    static void toggleMobs(UUID player) { toggle(player, ".mobs"); }
    static void toggleEntities(UUID player) { toggle(player, ".entities"); }

    private static boolean isShown(UUID player, String suffix) {
        return Boolean.parseBoolean(choices.getProperty(player + suffix, "true"));
    }

    private static void toggle(UUID player, String suffix) {
        choices.setProperty(player + suffix, Boolean.toString(!isShown(player, suffix)));
        save();
    }

    private static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (var output = Files.newOutputStream(FILE)) {
                choices.store(output, "Parallel Worlds overlay preferences");
            }
        } catch (IOException error) {
            ParallelWorlds.LOGGER.warn("Could not save overlay preferences", error);
        }
    }

    private static int index(UUID player) {
        return Math.floorMod(parseIndex(choices.getProperty(player.toString()), player.hashCode()), PALETTE.size());
    }

    private static int parseIndex(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static Properties load() {
        var result = new Properties();
        if (Files.exists(FILE)) {
            try (var input = Files.newInputStream(FILE)) {
                result.load(input);
            } catch (IOException | IllegalArgumentException error) {
                ParallelWorlds.LOGGER.warn("Could not load overlay preferences", error);
            }
        }
        return result;
    }

    record ColorChoice(String name, int argb) {}
}
