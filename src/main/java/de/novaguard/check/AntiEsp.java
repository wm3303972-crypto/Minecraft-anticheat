package de.novaguard.check;

import de.novaguard.NovaGuard;
import de.novaguard.Sight;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.BoundingBox;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Anti-ESP: Spieler, die man nicht sehen kann, werden gar nicht erst an den Client geschickt.
 * Was der Client nicht kennt, kann ein ESP auch nicht anzeigen.
 */
public final class AntiEsp implements Listener, Runnable {

    private final NovaGuard plugin;
    /** Zuschauer -> Spieler, die wir vor ihm verstecken. */
    private final Map<UUID, Set<UUID>> hidden = new HashMap<>();
    /** "Zuschauer:Ziel" -> wann zuletzt gesehen. */
    private final Map<String, Long> lastSeen = new HashMap<>();
    private int ticks;

    public AntiEsp(NovaGuard plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        var config = plugin.getConfig();
        if (++ticks < Math.max(1, config.getInt("anti-esp.check-every-ticks", 3))) {
            return;
        }
        ticks = 0;
        if (!config.getBoolean("anti-esp.enabled", true)) {
            showAll();
            return;
        }
        double near = config.getDouble("anti-esp.always-visible-distance", 6);
        double far = config.getDouble("anti-esp.max-distance", 128);
        long delay = config.getLong("anti-esp.hide-delay-ms", 750);
        long now = System.currentTimeMillis();

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            boolean seesAll = plugin.isBypassing(viewer) || viewer.getGameMode() == GameMode.SPECTATOR
                    || viewer.getGameMode() == GameMode.CREATIVE;
            Location eye = viewer.getEyeLocation();
            for (Player target : Bukkit.getOnlinePlayers()) {
                if (target.equals(viewer)) {
                    continue;
                }
                boolean visible = seesAll || target.isGlowing() || target.getWorld() != viewer.getWorld();
                if (!visible) {
                    double distance = eye.distance(target.getLocation());
                    visible = distance <= near || distance > far || canSee(eye, target.getBoundingBox());
                }
                String pair = viewer.getUniqueId() + ":" + target.getUniqueId();
                if (visible) {
                    lastSeen.put(pair, now);
                    show(viewer, target);
                } else if (now - lastSeen.getOrDefault(pair, 0L) > delay) {
                    hide(viewer, target);
                }
            }
        }
    }

    private boolean canSee(Location eye, BoundingBox box) {
        World world = eye.getWorld();
        Sight.Wall wall = (x, y, z) -> world.isChunkLoaded(x >> 4, z >> 4)
                && world.getType(x, y, z).isOccluding();
        // Etwas größer als der Spieler, damit niemand erst spät hinter einer Ecke auftaucht
        double[] xs = {box.getCenterX(), box.getMinX() - 0.5, box.getMaxX() + 0.5};
        double[] ys = {box.getMaxY() - 0.2, box.getCenterY(), box.getMinY() + 0.1, box.getMaxY() + 0.4};
        double[] zs = {box.getCenterZ(), box.getMinZ() - 0.5, box.getMaxZ() + 0.5};
        for (double y : ys) {
            for (double x : xs) {
                for (double z : zs) {
                    if (Sight.clear(eye.getX(), eye.getY(), eye.getZ(), x, y, z, wall)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void hide(Player viewer, Player target) {
        if (hidden.computeIfAbsent(viewer.getUniqueId(), id -> new HashSet<>()).add(target.getUniqueId())) {
            viewer.hideEntity(plugin, target);
        }
    }

    private void show(Player viewer, Player target) {
        Set<UUID> set = hidden.get(viewer.getUniqueId());
        if (set != null && set.remove(target.getUniqueId())) {
            viewer.showEntity(plugin, target);
        }
    }

    public void showAll() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            for (Player target : Bukkit.getOnlinePlayers()) {
                show(viewer, target);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player gone = event.getPlayer();
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            show(viewer, gone);
            show(gone, viewer);
        }
        hidden.remove(gone.getUniqueId());
        lastSeen.keySet().removeIf(pair -> pair.contains(gone.getUniqueId().toString()));
    }
}
