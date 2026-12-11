package dev.lovelace.loveleaderboards.gui;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ComparisonTextsTest {
    private YamlConfiguration shipped() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                getClass().getResourceAsStream("/config.yml"), java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void shippedConfigCarriesEveryDefault() {
        YamlConfiguration cfg = shipped();
        for (String key : ComparisonTexts.keys()) {
            assertEquals(ComparisonTexts.defaults(key), ComparisonTexts.lines(cfg, key), key);
            assertTrue(cfg.contains("gui.comparison." + key), "config.yml lacks gui.comparison." + key);
        }
        assertEquals("&6Сравнение кланов", cfg.getString("gui.comparison.clan-title"));
    }

    @Test
    void missingKeyFallsBackToDefault() {
        assertEquals(ComparisonTexts.defaults("back.name"), ComparisonTexts.lines(new YamlConfiguration(), "back.name"));
    }

    @Test
    void loreFollowsStyle() {
        for (String key : ComparisonTexts.keys()) {
            if (!key.endsWith(".lore")) continue;
            List<String> lore = ComparisonTexts.defaults(key);
            assertTrue(lore.get(0).startsWith("&8"), key + " subtitle");
            boolean click = lore.stream().anyMatch(l -> l.startsWith("&aЛКМ &8— &7"));
            int sep = lore.indexOf(ComparisonTexts.SEPARATOR);
            if (click) {
                assertTrue(sep > 0, key + " separator before clicks");
                assertTrue(sep < lore.size() - 1, key + " click after separator");
            } else {
                assertEquals(-1, sep, key + " no separator without clicks");
            }
        }
    }

    @Test
    void diffKey() {
        assertEquals("diff.equal", ComparisonTexts.diffKey(0));
        assertEquals("diff.ahead", ComparisonTexts.diffKey(3));
        assertEquals("diff.behind", ComparisonTexts.diffKey(-3));
    }
}
