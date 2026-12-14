package dev.lovelace.loveleaderboards.managers;

import dev.lovelace.loveleaderboards.LoveLeaderboards;
import dev.lovelace.loveleaderboards.models.Category;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class CategoryManager {
    private final LoveLeaderboards plugin;
    private final Map<String, Category> categories = new HashMap<>();

    public CategoryManager(LoveLeaderboards plugin) {
        this.plugin = plugin;
    }

    public void loadCategories() {
        categories.clear();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("categories");
        if (section == null) {
            section = plugin.getConfig().createSection("categories");
        }
        addBuiltins(section);

        for (String key : section.getKeys(false)) {
            String name = key.toLowerCase();
            String displayName = section.getString(key + ".display-name", name);
            String description = section.getString(key + ".description", "");
            boolean enabled = section.getBoolean(key + ".enabled", true);
            int sortOrder = section.getInt(key + ".sort-order", 0);
            String timePeriod = section.getString(key + ".time-period", "both");
            String integration = section.getString(key + ".integration", "none");
            String scoreUnit = section.getString(key + ".score-unit", null);
            String entityType = section.getString(key + ".entity-type", null);
            String icon = section.getString(key + ".icon", null);
            if (icon == null || icon.isEmpty()) {
                icon = section.getString(key + ".head-b64", null);
            }
            if ((icon == null || icon.isEmpty()) && plugin.getHeadManager() != null) {
                icon = plugin.getHeadManager().getHead(name);
            }

            Category category = new Category(
                name, displayName, description, enabled, sortOrder,
                timePeriod, integration, scoreUnit, entityType, icon
            );
            categories.put(name, category);
        }
        
        plugin.getLogger().info("Loaded " + categories.size() + " categories from config.");
    }

    /**
     * One category the plugin adds itself when the live config.yml does not have it (2026-12-14). Bukkit fills only
     * ABSENT keys and an existing {@code categories:} section is not merged with the jar's, so categories added by an
     * update never reached servers that already had a config. A category the owner wrote (or disabled) is never touched.
     */
    record Builtin(String id, String name, String description, int order, String period, String metric, String unit, String iconFrom) {
    }

    static final List<Builtin> BUILTINS = List.of(
            new Builtin("beverages-brewed", "&6Сварено напитков", "Сколько напитков сварил игрок", 8, "both", "brewer.beverages", "Напитков", "best-brewer"),
            new Builtin("trades-completed", "&6Сделки между игроками", "Завершённые обмены через LoveTrades", 9, "both", "trades.completed", "Сделок", "contracts-completed"),
            new Builtin("clan-wars-won", "&6Победы клана в войнах", "Выигранные кланом войны", 10, "alltime", "clan.wars.won", "Побед", "kills"),
            new Builtin("clan-territories", "&6Земли клана", "Сколько территорий держит клан", 11, "alltime", "clan.territories", "Территорий", "clan-power"));

    private void addBuiltins(ConfigurationSection section) {
        for (Builtin b : BUILTINS) {
            if (section.contains(b.id())) continue;
            // The icon is borrowed from a sibling category whose texture is already verified; no new hash is invented.
            String icon = section.getString(b.iconFrom() + ".head-b64", null);
            if ((icon == null || icon.isEmpty()) && plugin.getHeadManager() != null) {
                icon = plugin.getHeadManager().getHead(b.iconFrom());
            }
            section.set(b.id() + ".display-name", b.name());
            section.set(b.id() + ".description", b.description());
            section.set(b.id() + ".enabled", true);
            section.set(b.id() + ".sort-order", b.order());
            section.set(b.id() + ".time-period", b.period());
            section.set(b.id() + ".integration", b.metric());
            section.set(b.id() + ".score-unit", b.unit());
            if (icon != null && !icon.isEmpty()) section.set(b.id() + ".head-b64", icon);
        }
    }

    public Optional<Category> getCategory(String name) {
        if (name == null) return Optional.empty();
        return Optional.ofNullable(categories.get(name.toLowerCase()));
    }

    public Collection<Category> getAllCategories() {
        return categories.values();
    }

    public String getNextCategory(String currentCategory, String entityType, boolean forward) {
        String targetType = entityType != null ? entityType : "player";
        List<Category> matching = categories.values().stream()
            .filter(Category::enabled)
            .filter(c -> c.getEntityType().equalsIgnoreCase(targetType))
            .sorted(Comparator.comparingInt(Category::sortOrder))
            .toList();

        if (matching.isEmpty()) return currentCategory;

        int currentIndex = -1;
        for (int i = 0; i < matching.size(); i++) {
            if (matching.get(i).name().equalsIgnoreCase(currentCategory)) {
                currentIndex = i;
                break;
            }
        }

        if (currentIndex == -1) return matching.get(0).name();

        int nextIndex;
        if (forward) {
            nextIndex = (currentIndex + 1) % matching.size();
        } else {
            nextIndex = (currentIndex - 1 + matching.size()) % matching.size();
        }
        return matching.get(nextIndex).name();
    }
}
