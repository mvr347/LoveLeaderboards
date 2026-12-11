package dev.lovelace.loveleaderboards.gui;

import dev.lovelace.loveleaderboards.LoveLeaderboards;
import dev.lovelace.loveleaderboards.models.Category;
import dev.lovelace.loveleaderboards.models.Comparison;
import dev.lovelace.loveleaderboards.models.PlayerStats;
import dev.lovelace.loveleaderboards.models.TimePeriod;
import dev.lovelace.loveleaderboards.utils.ItemBuilder;
import dev.lovelace.loveleaderboards.utils.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class PlayerComparisonGui extends BaseGui {
    private final LoveLeaderboards plugin;
    private final Player viewer;
    private final OfflinePlayer targetPlayer;
    private final String viewerClanName;
    private final String targetClanName;
    private final String entityType; // "player" or "clan"
    private final String currentCategory;
    private final TimePeriod currentPeriod;

    // Constructor for Player vs Player comparison
    public PlayerComparisonGui(LoveLeaderboards plugin, Player viewer, OfflinePlayer target) {
        this(
            plugin,
            viewer,
            target,
            plugin.getCategoryManager().getAllCategories().stream()
                .filter(Category::enabled)
                .filter(c -> "player".equalsIgnoreCase(c.getEntityType()))
                .findFirst().map(Category::name).orElse("kills"),
            TimePeriod.ALL_TIME
        );
    }

    public PlayerComparisonGui(LoveLeaderboards plugin, Player viewer, OfflinePlayer target, String category, TimePeriod period) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.targetPlayer = target;
        this.viewerClanName = null;
        this.targetClanName = null;
        this.entityType = "player";
        this.currentCategory = category != null ? category : "kills";
        this.currentPeriod = period != null ? period : TimePeriod.ALL_TIME;

        String title = plugin.getConfig().getString("gui.comparison.title", "&6Сравнение игроков");
        int size = dev.lovelace.loveleaderboards.utils.GuiSizes.clamp(plugin.getConfig().getInt("gui.comparison.size", 27));
        this.inventory = Bukkit.createInventory(this, size, TextUtil.parse(title));
        setup();
    }

    // Constructor for Clan vs Clan comparison
    public PlayerComparisonGui(LoveLeaderboards plugin, Player viewer, String viewerClanName, String targetClanName, String category, TimePeriod period) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.targetPlayer = null;
        this.viewerClanName = viewerClanName;
        this.targetClanName = targetClanName;
        this.entityType = "clan";
        this.currentCategory = category != null ? category : "clan.wealth";
        this.currentPeriod = period != null ? period : TimePeriod.ALL_TIME;

        String title = plugin.getConfig().getString("gui.comparison.clan-title", "&6Сравнение кланов");
        int size = dev.lovelace.loveleaderboards.utils.GuiSizes.clamp(plugin.getConfig().getInt("gui.comparison.size", 27));
        this.inventory = Bukkit.createInventory(this, size, TextUtil.parse(title));
        setup();
    }

    private void setup() {
        boolean isClanMode = "clan".equalsIgnoreCase(entityType);

        // Slot 0 is plain header glass (owner request 2026-12-10: the profile button was removed; the cards below show both sides).
        // Header controls: 2 buttons -> slots 3 and 5 (gui_gen rule 8); 1, 2, 4, 6, 7, 8 glass.
        // The opponent is shown in the work zone (slot 15), so slot 8 stays glass.
        for (int i : new int[] {0, 1, 2, 4, 6, 7, 8}) {
            inventory.setItem(i, new ItemBuilder(Material.GRAY_STAINED_GLASS_PANE).name(" ").build());
        }

        // Slot 3: Period switcher
        inventory.setItem(3, new ItemBuilder(Material.PLAYER_HEAD)
            .base64Head(getButtonHead(plugin, "period"))
            .name(periodSwitchName(currentPeriod))
            .lore(periodSwitchLore(currentPeriod))
            .build());

        // Slot 5: Category switcher
        inventory.setItem(5, new ItemBuilder(Material.PLAYER_HEAD)
            .base64Head(getButtonHead(plugin, "category"))
            .name(categorySwitchName(plugin, currentCategory))
            .lore(categorySwitchLore(plugin, currentCategory, entityType))
            .build());

        // Footer (18-26) for 27-slot menu (gui-gen-4 Rule 7)
        for (int i = 18; i < 25; i++) {
            inventory.setItem(i, new ItemBuilder(Material.GRAY_STAINED_GLASS_PANE).name(" ").build());
        }

        // Slot 25: Back button (only with a parent menu)
        if (GuiNavigationManager.hasHistory(viewer)) {
            inventory.setItem(25, new ItemBuilder(Material.PLAYER_HEAD)
                .base64Head(getButtonHead(plugin, "back"))
                .name(text("back.name"))
                .lore(texts("back.lore"))
                .build());
        } else {
            inventory.setItem(25, new ItemBuilder(Material.GRAY_STAINED_GLASS_PANE).name(" ").build());
        }

        // Slot 26: Close button (always last slot in 27-slot menu)
        inventory.setItem(26, new ItemBuilder(Material.PLAYER_HEAD)
            .base64Head(getButtonHead(plugin, "close"))
            .name(text("close.name"))
            .lore(texts("close.lore"))
            .build());

        loadContent();
    }

    private String text(String key) {
        return ComparisonTexts.line(plugin.getConfig(), key);
    }

    private List<String> texts(String key) {
        return ComparisonTexts.lines(plugin.getConfig(), key);
    }

    private String rankText(int rank) {
        return rank > 0 ? String.valueOf(rank) : text("no-rank");
    }

    /** Name and lore of one side's card; {@code kind} is player-self, player-target, clan-self or clan-target. */
    private ItemBuilder card(ItemBuilder base, String kind, String name, String catName, String unit, PlayerStats stats) {
        Map<String, String> values = Map.of(
            "name", name,
            "category", catName,
            "period", currentPeriod.getDisplayName(),
            "unit", unit,
            "rank", rankText(stats.rank()),
            "score", String.valueOf((long) stats.score()));
        return base.name(ComparisonTexts.apply(text(kind + ".name"), values))
            .lore(ComparisonTexts.apply(texts(kind + ".lore"), values));
    }

    private void loadContent() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean isClanMode = "clan".equalsIgnoreCase(entityType);
            Comparison comp;

            if (isClanMode) {
                String vClan = viewerClanName != null ? viewerClanName : "Empty";
                String tClan = targetClanName != null ? targetClanName : "Empty";
                String vId = plugin.getPlayerClanId(viewer.getUniqueId());
                if (vId == null) vId = vClan;
                String tId = tClan;

                comp = plugin.getLeaderboardManager().compareEntities("clan", vId, vClan, tId, tClan, currentCategory, currentPeriod.getDbKey());
            } else {
                String tName = targetPlayer != null && targetPlayer.getName() != null ? targetPlayer.getName() : "Unknown";
                UUID tUuid = targetPlayer != null ? targetPlayer.getUniqueId() : viewer.getUniqueId();

                comp = plugin.getLeaderboardManager().compareWithPlayer(viewer.getUniqueId(), viewer.getName(), tUuid, tName, currentCategory, currentPeriod.getDbKey());
            }

            PlayerStats s1 = comp.stats1();
            PlayerStats s2 = comp.stats2();

            Optional<Category> catOpt = plugin.getCategoryManager().getCategory(currentCategory);
            String catName = catOpt.map(Category::displayName).orElse(currentCategory);
            String scoreUnit = catOpt.map(Category::getScoreUnit).orElse(isClanMode ? "Мощь" : "Очки");

            double diff = s1.score() - s2.score();
            String diffStr = ComparisonTexts.apply(text(ComparisonTexts.diffKey(diff)),
                Map.of("delta", String.valueOf((long) Math.abs(diff)), "unit", scoreUnit));
            String leftName = isClanMode ? (viewerClanName != null ? viewerClanName : text("no-clan")) : viewer.getName();
            String rightName = isClanMode ? (targetClanName != null ? targetClanName : "Unknown")
                : (targetPlayer != null && targetPlayer.getName() != null ? targetPlayer.getName() : "Unknown");

            Bukkit.getScheduler().runTask(plugin, () -> {
                // Clear the work area (row 9-17) before drawing the three cards on slots 11, 13 and 15.
                for (int i = 9; i <= 17; i++) {
                    inventory.setItem(i, null);
                }

                if (isClanMode) {
                    inventory.setItem(11, card(new ItemBuilder(Material.RED_BANNER), "clan-self", leftName, catName, scoreUnit, s1).build());
                    inventory.setItem(15, card(new ItemBuilder(Material.RED_BANNER), "clan-target", rightName, catName, scoreUnit, s2).build());
                } else {
                    // Skins come from the cached profile textures: no Mojang lookup, nothing blocks the main thread.
                    inventory.setItem(11, card(new ItemBuilder(Material.PLAYER_HEAD).playerSkin(viewer), "player-self", leftName, catName, scoreUnit, s1).build());
                    OfflinePlayer opponent = targetPlayer != null ? targetPlayer : viewer;
                    inventory.setItem(15, card(new ItemBuilder(Material.PLAYER_HEAD).playerSkin(opponent), "player-target", rightName, catName, scoreUnit, s2).build());
                }

                Map<String, String> summary = Map.of(
                    "left", leftName, "right", rightName, "unit", scoreUnit,
                    "left_rank", s1.rank() > 0 ? String.valueOf(s1.rank()) : "N/A",
                    "right_rank", s2.rank() > 0 ? String.valueOf(s2.rank()) : "N/A",
                    "left_score", String.valueOf((long) s1.score()),
                    "right_score", String.valueOf((long) s2.score()),
                    "diff", diffStr);
                inventory.setItem(13, new ItemBuilder(Material.PAPER)
                    .name(text("summary.name"))
                    .lore(ComparisonTexts.apply(texts("summary.lore"), summary))
                    .build());
            });
        });
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int slot = event.getSlot();
        boolean isClanMode = "clan".equalsIgnoreCase(entityType);

        if (slot == 3) {
            TimePeriod nextPeriod = cyclePeriod(currentPeriod, event.isRightClick());
            if (isClanMode) {
                viewer.openInventory(new PlayerComparisonGui(plugin, viewer, viewerClanName, targetClanName, currentCategory, nextPeriod).getInventory());
            } else {
                viewer.openInventory(new PlayerComparisonGui(plugin, viewer, targetPlayer, currentCategory, nextPeriod).getInventory());
            }
            return;
        }

        if (slot == 5) {
            // Cycle category in-place for active entityType
            boolean forward = !event.isRightClick();
            String nextCat = plugin.getCategoryManager().getNextCategory(currentCategory, entityType, forward);
            if (isClanMode) {
                viewer.openInventory(new PlayerComparisonGui(plugin, viewer, viewerClanName, targetClanName, nextCat, currentPeriod).getInventory());
            } else {
                viewer.openInventory(new PlayerComparisonGui(plugin, viewer, targetPlayer, nextCat, currentPeriod).getInventory());
            }
            return;
        }

        if (slot == 25) {
            if (GuiNavigationManager.hasHistory(viewer)) {
                GuiNavigationManager.goBack(plugin, viewer);
            }
            return;
        }

        if (slot == 26) {
            GuiNavigationManager.clearHistory(viewer);
            viewer.closeInventory();
        }
    }
}
