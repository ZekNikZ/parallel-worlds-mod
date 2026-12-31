package com.parallelworlds.overlay;

/**
 * Per-viewer presentation settings. RGB identifies the remote player; opacity
 * affects only the remote overlay and never the local world.
 */
public record OverlayStyle(
        int red,
        int green,
        int blue,
        float fillOpacity,
        float outlineOpacity,
        boolean showFill,
        boolean showOutline
) {
    public OverlayStyle {
        if (!channel(red) || !channel(green) || !channel(blue)) {
            throw new IllegalArgumentException("RGB channels must be between 0 and 255");
        }
        if (!unit(fillOpacity) || !unit(outlineOpacity)) {
            throw new IllegalArgumentException("Opacity must be between 0.0 and 1.0");
        }
    }

    private static boolean channel(int value) { return value >= 0 && value <= 255; }
    private static boolean unit(float value) { return Float.isFinite(value) && value >= 0f && value <= 1f; }

    public static OverlayStyle defaultBlue() {
        return new OverlayStyle(65, 145, 255, 0.28f, 0.95f, true, true);
    }
}
