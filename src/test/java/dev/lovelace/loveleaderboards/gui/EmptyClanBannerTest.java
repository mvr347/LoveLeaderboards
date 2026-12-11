package dev.lovelace.loveleaderboards.gui;

import org.bukkit.DyeColor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EmptyClanBannerTest {
    @Test
    void layersAreInTheOwnersOrder() {
        List<String> expected = List.of("stripe_top:BLACK", "rhombus:WHITE", "stripe_downleft:BLACK",
                "half_horizontal_bottom:WHITE", "triangle_bottom:BLACK", "stripe_middle:WHITE", "stripe_bottom:WHITE",
                "curly_border:WHITE");
        assertEquals(expected, EmptyClanBanner.LAYERS.stream().map(l -> l.pattern() + ":" + l.color()).toList());
    }

    @Test
    void colourNamesAreDyeColours() {
        for (var layer : EmptyClanBanner.LAYERS) {
            assertDoesNotThrow(() -> DyeColor.valueOf(layer.color()));
        }
    }
}
