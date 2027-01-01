package com.parallelworlds.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Mouse-driven roster controls drawn entirely in Minecraft's HUD. */
public final class SessionTabControls {
    private static final int COLOR_WIDTH = 11;
    private static final int MODE_WIDTH = 28;
    private static final int GAP = 2;
    private static final int COMPACT_WIDTH = 16;
    private static final List<Toggle> TOGGLES = List.of(
            new Toggle("Blocks", "B", 36, PlayerColors::showsBlocks, PlayerColors::toggleBlocks),
            new Toggle("Player", "P", 36, PlayerColors::showsPlayer, PlayerColors::togglePlayer),
            new Toggle("Mobs", "M", 30, PlayerColors::showsMobs, PlayerColors::toggleMobs),
            new Toggle("Entities", "E", 42, PlayerColors::showsEntities, PlayerColors::toggleEntities));
    private static final int ROW_HEIGHT = 9;
    private static final int PALETTE_CELL_SIZE = 16;
    private static final int PALETTE_COLUMNS = 5;
    private final List<Row> rows = new ArrayList<>();
    private Palette palette;

    public void beginRows() {
        rows.clear();
    }

    public static boolean compact(int screenWidth, int playerCount) {
        int columns = Math.max(1, (playerCount + 19) / 20);
        return (screenWidth - 50) / columns < 285;
    }

    public static int rowWidth(boolean compact) {
        int width = COLOR_WIDTH + GAP + modeWidth(compact);
        for (var toggle : TOGGLES) width += GAP + toggle.width(compact);
        return width;
    }

    public static void drawRow(GuiGraphicsExtractor graphics, Font font, UUID id, int x, int y,
                               boolean compact, SessionTabControls controls) {
        if (controls != null) controls.rows.add(new Row(id, x, y, compact));
        swatch(graphics, x, y, COLOR_WIDTH, ROW_HEIGHT, PlayerColors.color(id), controls != null);
        int left = x + COLOR_WIDTH + GAP;
        for (var button : TOGGLES) {
            int width = button.width(compact);
            boolean enabled = button.visibility().test(id);
            toggle(graphics, font, left, y, width, compact ? button.shortLabel() : button.label(),
                    enabled, controls != null);
            if (compact && controls != null && inside(graphics.mouseX(), graphics.mouseY(), left, y, width, ROW_HEIGHT)) {
                graphics.setTooltipForNextFrame(Component.literal(button.label() + (enabled ? " on" : " off")),
                        graphics.mouseX(), graphics.mouseY());
            }
            left += width + GAP;
        }
        var mode = PlayerColors.blockMode(id);
        int modeWidth = modeWidth(compact);
        toggle(graphics, font, left, y, modeWidth, compact ? "≡" : "Style", true, controls != null);
        if (controls != null && inside(graphics.mouseX(), graphics.mouseY(), left, y, modeWidth, ROW_HEIGHT)) {
            String label = switch (mode) {
                case FILL -> "Translucent fill";
                case OUTLINE -> "Outlines";
                case SOLID -> "Solid";
            };
            graphics.setTooltipForNextFrame(Component.literal("Overlay style: " + label),
                    graphics.mouseX(), graphics.mouseY());
        }
    }

    private static int modeWidth(boolean compact) { return compact ? COMPACT_WIDTH : MODE_WIDTH; }

    private static void toggle(GuiGraphicsExtractor graphics, Font font, int x, int y, int width,
                               String label, boolean enabled, boolean interactive) {
        face(graphics, x, y, width, ROW_HEIGHT, !enabled, interactive);
        graphics.centeredText(font, label, x + width / 2, y, enabled ? 0xffffffff : 0xffc5c5c5);
    }

    private static void swatch(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                               int color, boolean interactive) {
        face(graphics, x, y, width, height, false, interactive);
        int size = Math.min(width, height) - 4;
        int left = x + (width - size) / 2;
        int top = y + (height - size) / 2;
        graphics.fill(left - 1, top - 1, left + size + 1, top + size + 1, 0xff282828);
        graphics.fill(left, top, left + size, top + size, color);
    }

    private static void face(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                             boolean pressed, boolean interactive) {
        boolean hovered = interactive && inside(graphics.mouseX(), graphics.mouseY(), x, y, width, height);
        int fill = pressed ? (hovered ? 0xff686868 : 0xff484848) : (hovered ? 0xff969696 : 0xff6c6c6c);
        int light = pressed ? 0xff292929 : 0xffaaaaaa;
        int dark = pressed ? 0xff747474 : 0xff303030;
        graphics.fill(x, y, x + width, y + height, fill);
        graphics.fill(x, y, x + width, y + 1, light);
        graphics.fill(x, y + 1, x + 1, y + height - 1, light);
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, dark);
        graphics.fill(x, y + height - 1, x + width, y + height, dark);
    }

    public void finishRows(GuiGraphicsExtractor graphics) {
        if (palette != null && rows.stream().noneMatch(row -> row.player().equals(palette.player()))) {
            palette = null;
        }
        if (palette != null) drawPalette(graphics);
    }

    private void drawPalette(GuiGraphicsExtractor graphics) {
        graphics.nextStratum();
        int cell = PALETTE_CELL_SIZE;
        int left = paletteLeft(graphics.guiWidth());
        int top = paletteTop(graphics.guiHeight());
        graphics.fill(left - 2, top - 2, left + PALETTE_COLUMNS * cell + 1, top + 2 * cell + 1, 0xee101010);
        for (int i = 0; i < PlayerColors.PALETTE.size(); i++) {
            swatch(graphics, left + i % PALETTE_COLUMNS * cell, top + i / PALETTE_COLUMNS * cell,
                    cell - 1, cell - 1, PlayerColors.PALETTE.get(i).argb(), true);
        }
    }

    void click(double x, double y, int width, int height) {
        if (palette != null) {
            var open = palette;
            int cell = PALETTE_CELL_SIZE;
            int left = paletteLeft(width);
            int top = paletteTop(height);
            palette = null;
            if (inside(x, y, left, top, PALETTE_COLUMNS * cell, 2 * cell)) {
                int localX = (int) (x - left);
                int localY = (int) (y - top);
                if (localX % cell == cell - 1 || localY % cell == cell - 1) return;
                int color = localX / cell + PALETTE_COLUMNS * (localY / cell);
                if (rows.stream().anyMatch(row -> row.player().equals(open.player()))) {
                    PlayerColors.choose(open.player(), color);
                }
                return;
            }
        }
        for (var row : rows) {
            if (!inside(x, y, row.x(), row.y(), rowWidth(row.compact()), ROW_HEIGHT)) continue;
            if (x < row.x() + COLOR_WIDTH) {
                palette = new Palette(row.player(), row.x(), row.y() + ROW_HEIGHT + GAP);
                return;
            }
            int left = row.x() + COLOR_WIDTH + GAP;
            for (var button : TOGGLES) {
                int buttonWidth = button.width(row.compact());
                if (x >= left && x < left + buttonWidth) {
                    button.action().accept(row.player());
                    return;
                }
                left += buttonWidth + GAP;
            }
            if (x >= left) PlayerColors.cycleBlockMode(row.player());
            return;
        }
    }

    private int paletteLeft(int width) {
        return Math.clamp(palette.x(), 2, Math.max(2, width - PALETTE_CELL_SIZE * PALETTE_COLUMNS - 2));
    }

    private int paletteTop(int height) {
        return Math.clamp(palette.y(), 2, Math.max(2, height - 2 * PALETTE_CELL_SIZE - 2));
    }

    private static boolean inside(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    private record Toggle(String label, String shortLabel, int wide, Predicate<UUID> visibility, Consumer<UUID> action) {
        int width(boolean compact) {
            return compact ? COMPACT_WIDTH : wide;
        }
    }

    private record Row(UUID player, int x, int y, boolean compact) {}
    private record Palette(UUID player, int x, int y) {}
}
