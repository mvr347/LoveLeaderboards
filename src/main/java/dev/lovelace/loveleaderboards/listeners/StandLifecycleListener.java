package dev.lovelace.loveleaderboards.listeners;

import dev.lovelace.loveleaderboards.LoveLeaderboards;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.WorldLoadEvent;

/**
 * Brings stand visuals back after a restart (owner, 2026-12-14: "holograms vanished after the restart").
 * Holograms are non-persistent, so every start they are built again; waiting for the 30 s refresh left them missing
 * until it happened to run on a chunk whose entities were already loaded.
 */
public final class StandLifecycleListener implements Listener {
    private final LoveLeaderboards plugin;

    public StandLifecycleListener(LoveLeaderboards plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        plugin.getHallOfFameManager().onEntitiesLoaded(event.getWorld(), event.getChunk().getX(), event.getChunk().getZ());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (plugin.getStandVisibility() != null) plugin.getStandVisibility().forget(event.getPlayer());
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        plugin.getHallOfFameManager().onWorldLoaded(event.getWorld());
    }
}
