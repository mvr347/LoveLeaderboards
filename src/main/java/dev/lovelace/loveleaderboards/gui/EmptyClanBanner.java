package dev.lovelace.loveleaderboards.gui;

import java.util.List;

/**
 * The banner shown on a free place of the clan ranking: a white banner with eight layers, in this exact order
 * (owner's {@code /give} command, 2026-12-10). Kept as plain keys so the order can be tested without a running server;
 * the menu turns them into {@code Pattern}s through the banner-pattern registry.
 */
public final class EmptyClanBanner {
    /** One layer: registry key of the pattern and the colour name of the dye. */
    public record Layer(String pattern, String color) {
    }

    public static final List<Layer> LAYERS = List.of(
            new Layer("stripe_top", "BLACK"),
            new Layer("rhombus", "WHITE"),
            new Layer("stripe_downleft", "BLACK"),
            new Layer("half_horizontal_bottom", "WHITE"),
            new Layer("triangle_bottom", "BLACK"),
            new Layer("stripe_middle", "WHITE"),
            new Layer("stripe_bottom", "WHITE"),
            new Layer("curly_border", "WHITE"));

    private EmptyClanBanner() {
    }
}
