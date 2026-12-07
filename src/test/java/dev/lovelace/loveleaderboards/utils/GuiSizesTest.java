package dev.lovelace.loveleaderboards.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GuiSizesTest {
    @Test
    void allowedSizesPassThrough() {
        for (int size : new int[] {27, 36, 45, 54}) assertEquals(size, GuiSizes.clamp(size));
    }

    @Test
    void forbiddenSizesSnapToAnAllowedOne() {
        assertEquals(27, GuiSizes.clamp(9));
        assertEquals(27, GuiSizes.clamp(18));
        assertEquals(54, GuiSizes.clamp(63));
        assertEquals(27, GuiSizes.clamp(0));
        assertEquals(27, GuiSizes.clamp(-5));
    }
}
