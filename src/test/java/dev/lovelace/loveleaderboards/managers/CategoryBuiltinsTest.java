package dev.lovelace.loveleaderboards.managers;

import dev.lovelace.loveleaderboards.models.Category;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** The built-in categories must match the shipped config.yml and decide their entity type correctly. */
class CategoryBuiltinsTest {

    @Test
    void shippedConfigHasEveryBuiltinWithTheSameMetric() {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(
                new InputStreamReader(getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
        for (CategoryManager.Builtin b : CategoryManager.BUILTINS) {
            assertEquals(b.metric(), cfg.getString("categories." + b.id() + ".integration"), b.id());
            assertEquals(b.unit(), cfg.getString("categories." + b.id() + ".score-unit"), b.id());
            assertTrue(cfg.contains("categories." + b.iconFrom() + ".head-b64"), "icon source of " + b.id());
        }
    }

    @Test
    void clanMetricsAreClanCategories() {
        for (CategoryManager.Builtin b : CategoryManager.BUILTINS) {
            Category c = new Category(b.id(), b.name(), b.description(), true, b.order(), b.period(), b.metric(), b.unit(), null, null);
            assertEquals(b.metric().startsWith("clan."), c.isClanCategory(), b.id());
        }
    }

    @Test
    void builtinIdsAreUniqueAndSortAfterTheOriginalSeven() {
        long distinct = CategoryManager.BUILTINS.stream().map(CategoryManager.Builtin::id).distinct().count();
        assertEquals(CategoryManager.BUILTINS.size(), distinct);
        assertTrue(CategoryManager.BUILTINS.stream().allMatch(b -> b.order() > 7));
    }
}
