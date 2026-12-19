package dev.lovelace.loveleaderboards.managers;

import dev.lovelace.loveleaderboards.LoveLeaderboards;
import dev.lovelace.loveleaderboards.integrations.StandNpcs;
import dev.lovelace.loveleaderboards.models.Category;
import dev.lovelace.loveleaderboards.models.LeaderboardEntry;
import dev.lovelace.loveleaderboards.models.LeaderboardStand;
import dev.lovelace.loveleaderboards.utils.NpcKeys;
import dev.lovelace.loveleaderboards.utils.TextUtil;
import net.kyori.adventure.text.Component;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Material;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class HallOfFameManager {
    private final LoveLeaderboards plugin;
    /** Warn once per run when the core refuses chunk access (shutdown on Soulshale). */
    private boolean chunkSweepWarned;
    private final File standsFile;
    private YamlConfiguration standsConfig;
    private final Object fileLock = new Object();
    private final StandNpcs standNpcs;
    private final Map<String, LeaderboardStand> stands = new ConcurrentHashMap<>();
    private org.bukkit.scheduler.BukkitTask refreshTask;
    private StandVisibility visibility;
    /** Scoreboard tags of the stand visuals (value = stand id): visuals are found again by tag, never by a stored UUID. */
    public static final String HOLO_TAG = "lb_holo:", BANNER_TAG = "lb_banner:", CLICK_TAG = "lb_click:";
    /** Stands of worlds that are not loaded yet: kept raw so a save never erases them (2026-12-14), restored on WorldLoadEvent. */
    private final Map<String, Map<String, Object>> pendingStands = new ConcurrentHashMap<>();

    public HallOfFameManager(LoveLeaderboards plugin) {
        this.plugin = plugin;
        this.standNpcs = new StandNpcs(plugin);
        this.standsFile = new File(plugin.getDataFolder(), "stands.yml");
    }

    public void loadStands() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        stands.clear();
        pendingStands.clear();
        boolean migratedNpcKeys = false;
        if (!standsFile.exists()) {
            try {
                standsFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Failed to create stands.yml: " + e.getMessage());
            }
        }
        standsConfig = YamlConfiguration.loadConfiguration(standsFile);

        ConfigurationSection section = standsConfig.getConfigurationSection("stands");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                ConfigurationSection one = section.getConfigurationSection(key);
                if (one == null) continue;
                NpcKeys.Stored npc = NpcKeys.read(one);
                if (npc.migrated()) {
                    migratedNpcKeys = true;
                }
                String foreign = NpcKeys.foreignProvider(one);
                if (foreign != null) {
                    plugin.getLogger().warning("Stand '" + key + "' was bound under provider '" + foreign
                            + "'; its key '" + npc.key() + "' is now read as a LoveEssential NPC number. "
                            + "Check that this NPC exists in LoveEssential, or re-bind the stand.");
                }
                var stand = parseStand(key, one);
                if (stand != null) {
                    stands.put(key, stand);
                } else if (one.getString("world") != null) {
                    // The world is not loaded yet (a world plugin loads it later): keep the raw entry instead of dropping it.
                    pendingStands.put(key, new LinkedHashMap<>(one.getValues(true)));
                }
            }
        }
        plugin.getLogger().info("Loaded " + stands.size() + " Hall of Fame stands.");
        if (migratedNpcKeys) {
            migrateLegacyNpcIds();
        }
        
        // Schedule periodic refresh of stands (holograms & skins)
        refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, this::updateAllStands, 100L, 600L);
    }

    /** One stand from its stands.yml section; null when its world is not loaded. */
    private LeaderboardStand parseStand(String key, ConfigurationSection s) {
        String worldName = s.getString("world");
        World world = worldName == null ? null : Bukkit.getWorld(worldName);
        if (world == null) return null;
        String holoUuidStr = s.getString("hologram-uuid", null);
        UUID holoUuid = null;
        if (holoUuidStr != null) {
            try {
                holoUuid = UUID.fromString(holoUuidStr);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Stand '" + key + "' in stands.yml has an invalid hologram-uuid ('"
                        + holoUuidStr + "') — ignoring it; a new hologram will be spawned.");
            }
        }
        NpcKeys.Stored npc = NpcKeys.read(s);
        Location loc = new Location(world, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
        return new LeaderboardStand(key, loc, s.getString("category", "kills"), s.getInt("position", 1),
                s.getString("type", "all"), s.getString("period", "alltime"), npc.key(), npc.provider(), holoUuid);
    }

    /** A world finished loading: the stands that waited for it come alive. */
    public void onWorldLoaded(World world) {
        boolean any = false;
        for (var it = pendingStands.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            if (!world.getName().equals(String.valueOf(entry.getValue().get("world")))) continue;
            var cfg = new YamlConfiguration();
            entry.getValue().forEach(cfg::set);
            var stand = parseStand(entry.getKey(), cfg);
            if (stand == null) continue;
            stands.put(entry.getKey(), stand);
            it.remove();
            any = true;
        }
        if (any) {
            plugin.getLogger().info("Стенды мира '" + world.getName() + "' подключены после его загрузки.");
            updateAllStands();
        }
    }

    /** Entities of a chunk finished loading: the holograms and banners of its stands are (re)built at once, not at the next refresh. */
    public void onEntitiesLoaded(World world, int chunkX, int chunkZ) {
        for (LeaderboardStand stand : stands.values()) {
            var l = stand.getLocation();
            if (l.getWorld() != null && l.getWorld().equals(world) && (l.getBlockX() >> 4) == chunkX && (l.getBlockZ() >> 4) == chunkZ) updateStand(stand);
        }
    }

    /**
     * One-time rewrite of the legacy {@code npc-id: <int>} to {@code npc-key}/{@code npc-provider}. The old file is
     * kept next to it as a backup so a downgrade does not lose the Citizens ids.
     */
    private void migrateLegacyNpcIds() {
        File backup = new File(plugin.getDataFolder(), "stands.yml.pre-npc-key");
        if (!backup.exists()) {
            try {
                java.nio.file.Files.copy(standsFile.toPath(), backup.toPath());
            } catch (IOException e) {
                plugin.getLogger().warning("Не удалось сделать резервную копию stands.yml: " + e.getMessage());
            }
        }
        // Rewrite only the NPC fields of the loaded file instead of re-serialising the in-memory stands: stands in
        // worlds that are not loaded yet are not in memory, and a full snapshot would drop them.
        ConfigurationSection section = standsConfig.getConfigurationSection("stands");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection stand = section.getConfigurationSection(id);
                if (stand == null || !NpcKeys.read(stand).migrated()) {
                    continue;
                }
                NpcKeys.Stored npc = NpcKeys.read(stand);
                stand.set("npc-key", npc.key());
                stand.set("npc-provider", npc.provider());
                stand.set("npc-id", null);
            }
        }
        writeStandsFile(standsConfig.saveToString());
        plugin.getLogger().info("stands.yml: числовые npc-id мигрированы в npc-key (провайдер loveessential).");
    }

    /** Saves stands.yml: snapshot is serialized on the calling (main) thread, the disk write goes async. */
    public void saveStands() {
        saveStands(true);
    }

    /** Use {@code async=false} only from onDisable, where the scheduler is no longer usable. */
    public void saveStands(boolean async) {
        // Build a fresh config instead of mutating the shared one: no race with async writers.
        YamlConfiguration snapshot = new YamlConfiguration();
        for (LeaderboardStand stand : stands.values()) {
            String key = "stands." + stand.getId();
            snapshot.set(key + ".category", stand.getCategory());
            snapshot.set(key + ".position", stand.getPosition());
            snapshot.set(key + ".type", stand.getType());
            snapshot.set(key + ".period", stand.getCurrentPeriod());
            snapshot.set(key + ".npc-key", stand.getNpcKey());
            snapshot.set(key + ".npc-provider", stand.getNpcProvider());
            snapshot.set(key + ".hologram-uuid", stand.getHologramEntityUuid() != null ? stand.getHologramEntityUuid().toString() : null);

            Location loc = stand.getLocation();
            snapshot.set(key + ".world", loc.getWorld().getName());
            snapshot.set(key + ".x", loc.getX());
            snapshot.set(key + ".y", loc.getY());
            snapshot.set(key + ".z", loc.getZ());
            snapshot.set(key + ".yaw", loc.getYaw());
            snapshot.set(key + ".pitch", loc.getPitch());
        }
        // Stands of worlds that are not loaded yet are written back as they were.
        pendingStands.forEach((id, values) -> values.forEach((k, v) -> {
            if (!(v instanceof ConfigurationSection)) snapshot.set("stands." + id + "." + k, v);
        }));
        final String data = snapshot.saveToString();
        if (async && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeStandsFile(data));
        } else {
            writeStandsFile(data);
        }
    }

    private void writeStandsFile(String data) {
        synchronized (fileLock) {
            try {
                java.nio.file.Files.writeString(standsFile.toPath(), data, java.nio.charset.StandardCharsets.UTF_8);
            } catch (IOException e) {
                plugin.getLogger().severe("Failed to save stands.yml: " + e.getMessage());
            }
        }
    }

    /** Smallest positive integer not used as a stand id yet: ids stay short ("1", "2", ...) and freed numbers are reused. */
    public String nextFreeId() {
        int n = 1;
        while (stands.containsKey(String.valueOf(n)) || pendingStands.containsKey(String.valueOf(n))) n++;
        return String.valueOf(n);
    }

    /** Smallest top position of the category that has no stand yet (1 when none exist). */
    public int nextFreePosition(String category) {
        int p = 1;
        while (true) {
            final int pos = p;
            boolean taken = stands.values().stream().anyMatch(st -> st.getCategory().equalsIgnoreCase(category) && st.getPosition() == pos);
            if (!taken) return p;
            p++;
        }
    }

    /** Clan categories get a banner instead of an NPC (owner, 2026-12-14). */
    public boolean isClanStand(LeaderboardStand stand) {
        return plugin.getCategoryManager().getCategory(stand.getCategory()).map(Category::isClanCategory).orElse(false);
    }

    public boolean createStand(String id, Location location, String category, int position, String type) {
        if (stands.containsKey(id) || pendingStands.containsKey(id)) return false;

        LeaderboardStand stand = new LeaderboardStand(id, location, category, position, type, null, null, null, null);
        if (!isClanStand(stand)) {
            // NPC through the LoveEssential NpcProvider; the stand works without one.
            String provider = standNpcs.configuredProvider();
            boolean updateSkin = plugin.getConfig().getBoolean("hall-of-fame.npc.update-skin", true);
            String fallbackSkin = plugin.getConfig().getString("hall-of-fame.npc.fallback-skin", "Steve");
            String npcKey = standNpcs.create(stand, TextUtil.parse("&e[# " + position + "]"), updateSkin ? fallbackSkin : null);
            if (npcKey != null) {
                stand.setNpc(npcKey, provider);
            }
        }
        stands.put(id, stand);

        updateStand(stand);
        saveStands();
        return true;
    }

    /** Moves a stand to a new place: NPC and visuals follow on the next update. */
    public boolean moveStand(String id, Location to) {
        LeaderboardStand stand = stands.get(id);
        if (stand == null) return false;
        removeVisuals(stand);
        stand.setLocation(to);
        if (stand.hasNpc()) {
            // The provider has no "move": the NPC is recreated at the new place (its key changes).
            standNpcs.remove(stand);
            String provider = standNpcs.configuredProvider();
            boolean updateSkin = plugin.getConfig().getBoolean("hall-of-fame.npc.update-skin", true);
            String fallbackSkin = plugin.getConfig().getString("hall-of-fame.npc.fallback-skin", "Steve");
            String npcKey = standNpcs.create(stand, TextUtil.parse("&e[# " + stand.getPosition() + "]"), updateSkin ? fallbackSkin : null);
            stand.setNpc(npcKey, npcKey == null ? null : provider);
        }
        updateStand(stand);
        saveStands();
        return true;
    }

    public boolean removeStand(String id) {
        LeaderboardStand stand = stands.remove(id);
        if (stand == null) {
            return pendingStands.remove(id) != null && saveAndTrue();
        }
        standNpcs.remove(stand);
        removeVisuals(stand);
        saveStands();
        return true;
    }

    private boolean saveAndTrue() {
        saveStands();
        return true;
    }

    /** Removes the hologram, banner and click entities of a stand: by stored UUID and by tag in the loaded chunk. */
    private void removeVisuals(LeaderboardStand stand) {
        World w = stand.getLocation().getWorld();
        int cx = stand.getLocation().getBlockX() >> 4, cz = stand.getLocation().getBlockZ() >> 4;
        try {
            if (stand.getHologramEntityUuid() != null) {
                Entity entity = Bukkit.getEntity(stand.getHologramEntityUuid());
                if (entity != null) entity.remove();
                stand.setHologramEntityUuid(null);
            }
            if (w == null || !w.isChunkLoaded(cx, cz)) return;
            for (Entity e : w.getChunkAt(cx, cz).getEntities()) {
                if (e.getScoreboardTags().contains(HOLO_TAG + stand.getId())
                        || e.getScoreboardTags().contains(BANNER_TAG + stand.getId())
                        || e.getScoreboardTags().contains(CLICK_TAG + stand.getId())) {
                    e.remove();
                }
            }
        } catch (IllegalStateException ex) {
            // Some cores (Soulshale) own the world on another task during shutdown and refuse entity/chunk access
            // from onDisable. The displays are not persistent, so skipping cleanup loses nothing.
            stand.setHologramEntityUuid(null);
            if (!chunkSweepWarned) {
                chunkSweepWarned = true;
                plugin.getLogger().warning("Visual cleanup skipped (" + ex.getMessage() + "); stand visuals are not persistent.");
            }
        }
    }

    public void updateAllStands() {
        for (LeaderboardStand stand : stands.values()) {
            updateStand(stand);
        }
    }

    public void updateStand(LeaderboardStand stand) {
        Optional<Category> catOpt = plugin.getCategoryManager().getCategory(stand.getCategory());
        String entityType = catOpt.map(Category::getEntityType).orElse("player");
        String periodDbKey = dev.lovelace.loveleaderboards.models.TimePeriod.fromString(stand.getCurrentPeriod()).getDbKey();

        if (Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                List<LeaderboardEntry> top = plugin.getDatabaseManager().getTopByCategory(
                    stand.getCategory(), entityType, periodDbKey, stand.getPosition()
                );
                LeaderboardEntry targetEntry = (!top.isEmpty() && top.size() >= stand.getPosition()) ? top.get(stand.getPosition() - 1) : null;
                Bukkit.getScheduler().runTask(plugin, () -> applyStandUpdate(stand, targetEntry));
            });
        } else {
            List<LeaderboardEntry> top = plugin.getDatabaseManager().getTopByCategory(
                stand.getCategory(), entityType, periodDbKey, stand.getPosition()
            );
            LeaderboardEntry targetEntry = (!top.isEmpty() && top.size() >= stand.getPosition()) ? top.get(stand.getPosition() - 1) : null;
            Bukkit.getScheduler().runTask(plugin, () -> applyStandUpdate(stand, targetEntry));
        }
    }

    private void applyStandUpdate(LeaderboardStand stand, LeaderboardEntry targetEntry) {
        String emptyPlayerName = plugin.getConfig().getString("hall-of-fame.hologram.empty-player-name", "Свободно");
        String playerName = targetEntry != null && !targetEntry.entityId().equals("empty") ? targetEntry.entityName() : emptyPlayerName;
        double score = targetEntry != null ? targetEntry.score() : 0;

        boolean clanStand = isClanStand(stand);
        if (clanStand && stand.hasNpc()) {
            // The category became a clan one (or the stand predates banners): the NPC is replaced by the banner.
            standNpcs.remove(stand);
            stand.setNpc(null, null);
            saveStands();
        }
        // 1. Update the stand NPC's skin and name through its NpcProvider
        if (!clanStand && stand.hasNpc()) {
            boolean updateSkin = plugin.getConfig().getBoolean("hall-of-fame.npc.update-skin", true);
            String fallbackSkin = plugin.getConfig().getString("hall-of-fame.npc.fallback-skin", "Steve");
            String emptyNpcName = plugin.getConfig().getString("hall-of-fame.npc.empty-name", "&7[Свободно]");
            String nameFormat = plugin.getConfig().getString("hall-of-fame.npc.name-format", "&e%player_name%");
            boolean alltime = stand.getType().equals("alltime");

            if (!playerName.equals(emptyPlayerName) && targetEntry != null) {
                // Empty name for alltime stands
                Component name = alltime ? Component.empty() : TextUtil.parse(nameFormat.replace("%player_name%", playerName));
                standNpcs.apply(stand, name, updateSkin ? playerName : null);
            } else {
                Component name = alltime ? Component.empty() : TextUtil.parse(emptyNpcName);
                standNpcs.apply(stand, name, updateSkin ? fallbackSkin : null);
            }
        }

        // 2. Update Hologram Text
        spawnOrUpdateHologram(stand, playerName, score);
        if (clanStand) {
            updateBanner(stand, targetEntry != null && !targetEntry.entityId().equals("empty"));
        }
    }

    /**
     * World#isChunkLoaded that treats a core refusing the question as "not loaded". Soulshale throws
     * IllegalStateException("Chunk state: not loaded or not found") for a chunk it does not hold, which killed the
     * visibility timer every tick.
     */
    private boolean chunkLoaded(World w, int cx, int cz) {
        try {
            return w.isChunkLoaded(cx, cz);
        } catch (IllegalStateException e) {
            return false;
        }
    }

    /** True when the chunk of the location and its entities are loaded, so a lookup by tag is reliable. */
    private boolean entitiesReady(Location loc) {
        World w = loc.getWorld();
        if (w == null) return false;
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        return chunkLoaded(w, cx, cz) && w.getChunkAt(cx, cz, false).isEntitiesLoaded();
    }

    /** The one entity of this type with this tag near the location; duplicates are removed. */
    private <T extends Entity> T findTagged(Location loc, String tag, Class<T> type) {
        T found = null;
        for (Entity e : loc.getWorld().getChunkAt(loc.getBlockX() >> 4, loc.getBlockZ() >> 4, false).getEntities()) {
            if (!type.isInstance(e) || !e.getScoreboardTags().contains(tag)) continue;
            if (found == null) found = type.cast(e);
            else e.remove();
        }
        return found;
    }

    /**
     * Clan stand: a banner in place of the NPC and an invisible interaction box over it for clicks.
     * The real banner design of a clan is not available from LoveClans, so a place with a clan shows a plain red banner
     * and a free place shows the white "free place" banner of the ranking menu.
     */
    private void updateBanner(LeaderboardStand stand, boolean occupied) {
        Location base = stand.getLocation().clone();
        if (!entitiesReady(base)) return;
        ItemStack item = occupied
                ? new ItemStack(Material.RED_BANNER)
                : new dev.lovelace.loveleaderboards.utils.ItemBuilder(Material.WHITE_BANNER)
                        .bannerLayers(dev.lovelace.loveleaderboards.gui.EmptyClanBanner.LAYERS).build();
        Location at = base.clone().add(0, plugin.getConfig().getDouble("hall-of-fame.banner.height-offset", 1.0), 0);
        ItemDisplay display = findTagged(base, BANNER_TAG + stand.getId(), ItemDisplay.class);
        boolean spawned = display == null;
        if (spawned) {
            display = base.getWorld().spawn(at, ItemDisplay.class, e -> {
                e.setPersistent(false);
                e.addScoreboardTag(BANNER_TAG + stand.getId());
            });
        }
        if (spawned && visibility != null) visibility.onSpawned(display);
        display.teleport(at);
        display.setItemStack(item);
        float scale = (float) plugin.getConfig().getDouble("hall-of-fame.banner.scale", 1.6);
        display.setTransformation(new org.bukkit.util.Transformation(
                new org.joml.Vector3f(0, 0, 0), new org.joml.AxisAngle4f(), new org.joml.Vector3f(scale, scale, scale), new org.joml.AxisAngle4f()));
        Interaction click = findTagged(base, CLICK_TAG + stand.getId(), Interaction.class);
        if (click == null) {
            click = base.getWorld().spawn(base, Interaction.class, e -> {
                e.setPersistent(false);
                e.addScoreboardTag(CLICK_TAG + stand.getId());
            });
        }
        click.teleport(base);
        click.setInteractionWidth(1.0f);
        click.setInteractionHeight((float) (plugin.getConfig().getDouble("hall-of-fame.banner.height-offset", 1.0) * 2));
    }

    public void togglePeriod(LeaderboardStand stand) {
        stand.cycleNextPeriod();
        updateStand(stand);
        // Players can trigger this on every shift-right-click; saveStands() does synchronous
        // YAML disk I/O, so keep it off the main thread on this hot, player-driven path instead
        // of blocking the event handler on every click.
        saveStands();
    }

    private void spawnOrUpdateHologram(LeaderboardStand stand, String playerName, double score) {
        double heightOffset = plugin.getConfig().getDouble("hall-of-fame.hologram.height-offset", 2.3);
        Location holoLoc = stand.getLocation().clone().add(0, heightOffset, 0);

        String categoryDisplayName = plugin.getCategoryManager().getCategory(stand.getCategory())
                .map(Category::displayName).orElse(stand.getCategory());

        String periodKey = stand.getCurrentPeriod().toLowerCase();
        String periodDisplayName = plugin.getConfig().getString("hall-of-fame.periods." + periodKey,
                switch (periodKey) {
                    case "monthly" -> "За месяц";
                    case "weekly" -> "За неделю";
                    case "yearly" -> "За год";
                    default -> "За всё время";
                });

        List<String> linesTemplate = plugin.getConfig().getStringList("hall-of-fame.hologram.lines");
        if (linesTemplate.isEmpty()) {
            linesTemplate = plugin.getConfig().getStringList("hall-of-fame.hologram-lines");
        }
        if (linesTemplate.isEmpty()) {
            linesTemplate = List.of(
                    "&e&l★ ЗАЛ СЛАВЫ ★",
                    "&fКатегория: &a%category_name%",
                    "&fПериод: &6%time_period%",
                    "&fЛидер #%position%: &b%player_name%",
                    "&fОчки: &e%score%",
                    "&eShift &8+ &6ПКМ &8— &7сменить период",
                    "&6ПКМ &8— &7открыть меню"
            );
        }

        List<String> formattedLines = new ArrayList<>();
        for (String line : linesTemplate) {
            if (line.contains("★ ЗАЛ СЛАВЫ ★")) {
                if (stand.getType().equals("temporary") || stand.getType().equals("all")) {
                    line = "&e&lЛучший " + periodDisplayName.toLowerCase();
                }
            }
            // The Shift click hint is the only template line that mentions Shift; skip it for alltime.
            if (stand.getType().equals("alltime") && line.contains("Shift")) {
                continue;
            }
            String formatted = line
                    .replace("%category_name%", categoryDisplayName)
                    .replace("%time_period%", periodDisplayName)
                    .replace("%position%", String.valueOf(stand.getPosition()))
                    .replace("%player_name%", playerName)
                    .replace("%clan_name%", playerName)
                    .replace("%clan%", playerName)
                    .replace("%score%", String.valueOf((long) score));

            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                formatted = PlaceholderAPI.setPlaceholders(null, formatted);
            }
            formattedLines.add(TextUtil.colorize(formatted));
        }

        String fullText = String.join("\n", formattedLines);

        // Native TextDisplay entity management: found by scoreboard tag (never by a stored UUID or by "any display nearby").
        if (!entitiesReady(holoLoc)) {
            // Entities not loaded yet: the existing hologram may be there, spawning now would duplicate it.
            // onEntitiesLoaded() redoes this the moment they arrive.
            return;
        }
        final String holoTag = HOLO_TAG + stand.getId();
        TextDisplay textDisplay = findTagged(holoLoc, holoTag, TextDisplay.class);
        if (textDisplay == null) {
            // Non-persistent: never saved to the chunk, so crashes/restarts cannot leave orphan duplicates.
            TextDisplay newTd = holoLoc.getWorld().spawn(holoLoc, TextDisplay.class, e -> {
                e.setPersistent(false);
                e.addScoreboardTag(holoTag);
            });
            String billboardStr = plugin.getConfig().getString("hall-of-fame.hologram.billboard", "CENTER");
            try {
                newTd.setBillboard(Display.Billboard.valueOf(billboardStr.toUpperCase()));
            } catch (IllegalArgumentException e) {
                newTd.setBillboard(Display.Billboard.CENTER);
            }
            newTd.setSeeThrough(plugin.getConfig().getBoolean("hall-of-fame.hologram.see-through", false));
            newTd.setShadowed(plugin.getConfig().getBoolean("hall-of-fame.hologram.shadowed", true));
            textDisplay = newTd;
            if (visibility != null) visibility.onSpawned(newTd);
        }
        stand.setHologramEntityUuid(textDisplay.getUniqueId());

        textDisplay.teleport(holoLoc);
        textDisplay.setText(fullText);
    }

    /** The live visual entities of a stand (hologram, banner), looked up by tag in its chunk. */
    public List<Entity> visualsOf(LeaderboardStand stand) {
        Location loc = stand.getLocation();
        World w = loc.getWorld();
        List<Entity> out = new ArrayList<>(2);
        if (w == null) return out;
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        if (!chunkLoaded(w, cx, cz)) return out;
        for (Entity e : w.getChunkAt(cx, cz, false).getEntities()) {
            if (e.getScoreboardTags().contains(HOLO_TAG + stand.getId()) || e.getScoreboardTags().contains(BANNER_TAG + stand.getId())) {
                out.add(e);
            }
        }
        return out;
    }

    public void setVisibility(StandVisibility visibility) {
        this.visibility = visibility;
    }

    public StandNpcs getStandNpcs() {
        return standNpcs;
    }

    public LeaderboardStand getStandById(String id) {
        return stands.get(id);
    }

    public LeaderboardStand getStandByNpc(String providerId, String npcKey) {
        for (LeaderboardStand stand : stands.values()) {
            if (stand.hasNpc() && stand.getNpcKey().equals(npcKey) && stand.getNpcProvider().equals(providerId)) {
                return stand;
            }
        }
        return null;
    }

    /** Stand a clicked visual entity belongs to: by tag first (holograms, banners and click boxes), then by stored UUID. */
    public LeaderboardStand getStandByEntity(Entity entity) {
        for (String tag : entity.getScoreboardTags()) {
            for (String prefix : new String[]{HOLO_TAG, BANNER_TAG, CLICK_TAG}) {
                if (tag.startsWith(prefix)) {
                    LeaderboardStand st = stands.get(tag.substring(prefix.length()));
                    if (st != null) return st;
                }
            }
        }
        return getStandByHologramUuid(entity.getUniqueId());
    }

    public LeaderboardStand getStandByHologramUuid(UUID uuid) {
        for (LeaderboardStand stand : stands.values()) {
            if (uuid.equals(stand.getHologramEntityUuid())) {
                return stand;
            }
        }
        return null;
    }

    public Collection<LeaderboardStand> getAllStands() {
        return stands.values();
    }

    public void removeAllHolograms() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        for (LeaderboardStand stand : stands.values()) {
            removeVisuals(stand);
        }
    }
}
