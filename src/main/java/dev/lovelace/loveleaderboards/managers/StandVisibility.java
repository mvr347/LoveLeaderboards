package dev.lovelace.loveleaderboards.managers;

import dev.lovelace.loveleaderboards.LoveLeaderboards;
import dev.lovelace.loveleaderboards.models.LeaderboardStand;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hides stand holograms and banners from players who only "see" them through a wall (owner, 2026-12-14).
 * A text display ignores walls by itself (client renders it as long as it is in range), so the server decides per player:
 * a ray from the eyes to three points of the hologram; blocked by a solid block on all three means hidden.
 * Main thread only (ray tracing reads the world); the check is cheap because it runs only for players near a stand.
 */
public final class StandVisibility {
    private final LoveLeaderboards plugin;
    private final HallOfFameManager halls;
    /** Entities currently hidden from a player. */
    private final Map<UUID, Set<UUID>> hidden = new ConcurrentHashMap<>();
    private BukkitTask task;

    public StandVisibility(LoveLeaderboards plugin, HallOfFameManager halls) {
        this.plugin = plugin;
        this.halls = halls;
    }

    public void start() {
        stop();
        if (!plugin.getConfig().getBoolean("hall-of-fame.hologram.hide-behind-walls", true)) return;
        long interval = Math.max(2L, plugin.getConfig().getLong("hall-of-fame.hologram.visibility-interval-ticks", 10L));
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, interval);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    public void forget(Player player) {
        hidden.remove(player.getUniqueId());
    }

    /** A freshly spawned visual must not flash through a wall for the first few ticks. */
    public void onSpawned(Entity entity) {
        if (task == null) return;
        for (Player p : entity.getWorld().getPlayers()) {
            if (shouldHide(p, entity)) {
                p.hideEntity(plugin, entity);
                hidden.computeIfAbsent(p.getUniqueId(), k -> ConcurrentHashMap.newKeySet()).add(entity.getUniqueId());
            }
        }
    }

    private void tick() {
        double range = plugin.getConfig().getDouble("hall-of-fame.hologram.visibility-range", 32.0);
        double rangeSq = range * range;
        Set<UUID> live = new HashSet<>();
        // Players per world are read once per tick, not once per visual: getPlayers() allocates a list every call.
        Map<World, List<Player>> playersByWorld = new HashMap<>();
        for (LeaderboardStand stand : halls.getAllStands()) {
            Location base = stand.getLocation();
            World world = base.getWorld();
            if (world == null) continue;
            List<Player> players = playersByWorld.computeIfAbsent(world, World::getPlayers);
            // Nobody to hide from: skip the chunk entity scan of visualsOf. Hidden sets are cleaned by the
            // retainAll/removeIf below, and a player who left the world is dropped from the map there too.
            if (players.isEmpty()) {
                keepLive(stand, live);
                continue;
            }
            for (Entity e : halls.visualsOf(stand)) {
                live.add(e.getUniqueId());
                Location at = e.getLocation();
                for (Player p : players) {
                    boolean near = p.getLocation().distanceSquared(at) <= rangeSq;
                    Set<UUID> mine = hidden.computeIfAbsent(p.getUniqueId(), k -> ConcurrentHashMap.newKeySet());
                    boolean isHidden = mine.contains(e.getUniqueId());
                    // Out of range: show again, the client culls by distance itself and a stale "hidden" would persist.
                    boolean hide = near && shouldHide(p, e);
                    if (hide && !isHidden) {
                        p.hideEntity(plugin, e);
                        mine.add(e.getUniqueId());
                    } else if (!hide && isHidden) {
                        p.showEntity(plugin, e);
                        mine.remove(e.getUniqueId());
                    }
                }
            }
        }
        // Entities that no longer exist: drop them from the sets so the maps do not grow with every respawn.
        hidden.values().forEach(set -> set.retainAll(live));
        hidden.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    /** Visuals of an unobserved stand stay "live" so their hidden entries are not pruned by mistake. */
    private void keepLive(LeaderboardStand stand, Set<UUID> live) {
        for (Set<UUID> set : hidden.values()) live.addAll(set);
    }

    private boolean shouldHide(Player player, Entity entity) {
        if (player.getWorld() != entity.getWorld()) return false;
        Location eye = player.getEyeLocation();
        Location c = entity.getLocation();
        // Three sample points: the middle and a bit above/below, so a hologram peeking over a fence is not cut.
        double[] dy = {0.0, 0.35, -0.35};
        for (double off : dy) {
            Location target = c.clone().add(0, off + 0.3, 0);
            Vector dir = target.toVector().subtract(eye.toVector());
            double dist = dir.length();
            if (dist < 0.5) return false;
            RayTraceResult hit = eye.getWorld().rayTraceBlocks(eye, dir.normalize(), dist - 0.2,
                    FluidCollisionMode.NEVER, true);
            if (hit == null) return false;
        }
        return true;
    }
}
