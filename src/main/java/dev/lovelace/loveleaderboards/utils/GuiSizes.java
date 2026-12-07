package dev.lovelace.loveleaderboards.utils;

/** gui_gen v2.1: a chest menu is 27, 36, 45 or 54 slots; anything from a config file is snapped to the nearest allowed size. */
public final class GuiSizes {

    private static final int[] ALLOWED = {27, 36, 45, 54};

    private GuiSizes() {}

    public static int clamp(int requested) {
        int best = ALLOWED[0];
        for (int size : ALLOWED) {
            if (Math.abs(size - requested) < Math.abs(best - requested)) best = size;
        }
        return best;
    }
}
