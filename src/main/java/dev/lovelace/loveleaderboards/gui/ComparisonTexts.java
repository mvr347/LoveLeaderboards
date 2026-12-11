package dev.lovelace.loveleaderboards.gui;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Texts of the comparison menu. Every line comes from {@code gui.comparison.*} in config.yml; the built-in default of the
 * same key is used when the server's config predates the key, so an old config.yml keeps working. Lore follows the GUI
 * style standard: a dark-gray subtitle first, a separator only in front of click lines.
 */
public final class ComparisonTexts {
    public static final String SEPARATOR = "&8&m─────────────────────";

    private static final Map<String, List<String>> DEFAULTS = Map.ofEntries(
            Map.entry("back.name", List.of("&cНазад")),
            Map.entry("back.lore", List.of("&8Предыдущее меню", "", SEPARATOR, "&aЛКМ &8— &7вернуться назад")),
            Map.entry("close.name", List.of("&cЗакрыть")),
            Map.entry("close.lore", List.of("&8Текущее окно", "", SEPARATOR, "&aЛКМ &8— &7закрыть меню")),
            Map.entry("player-self.name", List.of("&e%name%")),
            Map.entry("player-self.lore", List.of("&8Ваш профиль", "",
                    "&8▪ &7Категория: &f%category%", "&8▪ &7Период: %period%", "",
                    "&8▪ &7Ваш ранг: &e#%rank%", "&8▪ &7%unit%: &a%score%")),
            Map.entry("player-target.name", List.of("&c%name%")),
            Map.entry("player-target.lore", List.of("&8Соперник", "",
                    "&8▪ &7Категория: &f%category%", "&8▪ &7Период: %period%", "",
                    "&8▪ &7Ранг: &c#%rank%", "&8▪ &7%unit%: &c%score%")),
            Map.entry("clan-self.name", List.of("&eКлан: &f%name%")),
            Map.entry("clan-self.lore", List.of("&8Ваш клан", "",
                    "&8▪ &7Категория: &f%category%", "&8▪ &7Период: %period%", "",
                    "&8▪ &7Ранг клана: &e#%rank%", "&8▪ &7%unit%: &a%score%")),
            Map.entry("clan-target.name", List.of("&cКлан: &f%name%")),
            Map.entry("clan-target.lore", List.of("&8Клан соперника", "",
                    "&8▪ &7Категория: &f%category%", "&8▪ &7Период: %period%", "",
                    "&8▪ &7Ранг клана: &c#%rank%", "&8▪ &7%unit%: &c%score%")),
            Map.entry("summary.name", List.of("&6Итог сравнения")),
            Map.entry("summary.lore", List.of("&8Кто впереди", "",
                    "&8▪ &e%left% &7против &c%right%",
                    "&8▪ &7Ранг: &e#%left_rank% &8| &c#%right_rank%",
                    "&8▪ &7%unit%: &e%left_score% &8| &c%right_score%", "", "%diff%")),
            Map.entry("diff.equal", List.of("&7Показатели одинаковы")),
            Map.entry("diff.ahead", List.of("&aВы опережаете на %delta% %unit%")),
            Map.entry("diff.behind", List.of("&cВы отстаёте на %delta% %unit%")),
            Map.entry("no-rank", List.of("не в топе")),
            Map.entry("no-clan", List.of("Без клана")));

    private ComparisonTexts() {
    }

    /** Default of a key (the shipped config.yml carries the same text). */
    public static List<String> defaults(String key) {
        return DEFAULTS.getOrDefault(key, List.of(key));
    }

    public static java.util.Set<String> keys() {
        return DEFAULTS.keySet();
    }

    /** Lines of {@code gui.comparison.<key>} (a string or a list), or the default. */
    public static List<String> lines(ConfigurationSection config, String key) {
        if (config != null) {
            String path = "gui.comparison." + key;
            if (config.isList(path)) {
                List<String> list = config.getStringList(path);
                if (!list.isEmpty()) return list;
            } else if (config.isString(path)) {
                return List.of(config.getString(path));
            }
        }
        return defaults(key);
    }

    public static String line(ConfigurationSection config, String key) {
        List<String> lines = lines(config, key);
        return lines.isEmpty() ? "" : lines.get(0);
    }

    /** Replaces every {@code %name%} of {@code values}. Unknown placeholders stay as written. */
    public static String apply(String template, Map<String, String> values) {
        String result = template;
        for (Map.Entry<String, String> e : values.entrySet()) {
            result = result.replace("%" + e.getKey() + "%", e.getValue());
        }
        return result;
    }

    public static List<String> apply(List<String> templates, Map<String, String> values) {
        List<String> out = new ArrayList<>(templates.size());
        for (String t : templates) out.add(apply(t, values));
        return out;
    }

    /** Which diff key explains {@code delta} (positive = viewer ahead). */
    public static String diffKey(double delta) {
        return delta == 0 ? "diff.equal" : delta > 0 ? "diff.ahead" : "diff.behind";
    }
}
