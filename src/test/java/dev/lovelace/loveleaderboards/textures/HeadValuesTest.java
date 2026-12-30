package dev.lovelace.loveleaderboards.textures;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeadValuesTest {

    private static String head(String hash) {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash + "\"}}}";
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void realTexturePasses() {
        assertFalse(HeadValues.broken(head("8aa187fede88de002cbd930575eb7ba48d3b1a06d961bdc535800750af764926")));
    }

    @Test
    void impossibleHashAndDamagedBase64AreBroken() {
        // 65 characters: the "next page" arrow that shipped in several plugins
        assertTrue(HeadValues.broken(head("9c8c2a011be8e26498b036bc407977408873a61a742612c497a225359a30b4cd3")));
        assertTrue(HeadValues.broken("eyJ0ZXh0!!"));
    }

    @Test
    void repairTakesTheBundledValueForADeadOne() {
        String good = head("8aa187fede88de002cbd930575eb7ba48d3b1a06d961bdc535800750af764926");
        String dead = head("95eb3e81b21a2d941c4aa2112ce5d13cf8b5b4c86d15bffe3d65f245b3sfb");
        YamlConfiguration live = new YamlConfiguration();
        live.set("categories.clan-wealth.head-b64", dead);
        live.set("categories.own.head-b64", dead);
        YamlConfiguration bundled = new YamlConfiguration();
        bundled.set("categories.clan-wealth.head-b64", good);

        HeadValues.repair(live, bundled);

        assertEquals(good, live.getString("categories.clan-wealth.head-b64"));
        assertEquals("", live.getString("categories.own.head-b64"));
    }

    @Test
    void otherFormatsAreLeftAlone() {
        assertFalse(HeadValues.broken("basehead-abc"));
        assertFalse(HeadValues.broken(""));
        assertFalse(HeadValues.broken(null));
    }
}
