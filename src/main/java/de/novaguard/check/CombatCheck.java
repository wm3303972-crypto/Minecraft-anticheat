package de.novaguard.check;

import de.novaguard.NovaGuard;
import de.novaguard.PlayerData;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** Reach, KillAura (Winkel, Wände, mehrere Ziele) und AutoClicker. */
public final class CombatCheck implements Listener {

    private final NovaGuard plugin;

    public CombatCheck(NovaGuard plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        // Nur direkte Schläge, keine Pfeile oder Schwertschwung-Nebenschäden
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || !(event.getDamager() instanceof Player player)
                || plugin.isBypassing(player) || player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        Entity victim = event.getEntity();
        PlayerData data = plugin.data(player);

        boolean cancel = false;
        Location eye = player.getEyeLocation();
        BoundingBox box = victim.getBoundingBox();
        // Speere haben eine eigene, größere Reichweite
        boolean spear = player.getInventory().getItemInMainHand().getType().name().endsWith("_SPEAR");

        if (plugin.isEnabled("reach") && !spear) {
            AttributeInstance attribute = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
            double range = attribute == null ? 3.0 : attribute.getValue();
            double max = range + plugin.getConfig().getDouble("checks.reach.leniency", 0.6)
                    + Math.min(player.getPing(), 300) / 1000.0 * 3.0;
            double distance = distance(eye.toVector(), box);
            if (distance > max) {
                cancel |= plugin.alerts().flag(player, "reach",
                        String.format("%.2f Blöcke, Ping %d", distance, player.getPing()));
            }
        }

        Vector toTarget = box.getCenter().subtract(eye.toVector());
        if (plugin.isEnabled("angle") && !spear && Math.hypot(toTarget.getX(), toTarget.getZ()) > 1.2) {
            double angle = Math.toDegrees(eye.getDirection().angle(toTarget));
            if (angle > plugin.getConfig().getDouble("checks.angle.max-degrees", 100)) {
                cancel |= plugin.alerts().flag(player, "angle", String.format("Winkel %.0f°", angle));
            }
        }

        if (plugin.isEnabled("walls") && !canSee(eye, box)) {
            cancel |= plugin.alerts().flag(player, "walls", "Ziel ist verdeckt");
        }

        if (plugin.isEnabled("multiaura") && !spear) {
            long now = System.currentTimeMillis();
            data.recentTargets.values().removeIf(time -> now - time > 100);
            data.recentTargets.put(victim.getUniqueId(), now);
            if (data.recentTargets.size() >= 3) {
                cancel |= plugin.alerts().flag(player, "multiaura",
                        data.recentTargets.size() + " Ziele in 0,1 s");
                data.recentTargets.clear();
            }
        }

        if (cancel) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSwing(PlayerInteractEvent event) {
        if (event.getAction() == Action.LEFT_CLICK_AIR && !plugin.isBypassing(event.getPlayer())) {
            countClick(event.getPlayer(), plugin.data(event.getPlayer()));
        }
    }

    @EventHandler
    public void onAttackClick(PrePlayerAttackEntityEvent event) {
        if (!plugin.isBypassing(event.getPlayer())) {
            countClick(event.getPlayer(), plugin.data(event.getPlayer()));
        }
    }

    private void countClick(Player player, PlayerData data) {
        if (!plugin.isEnabled("autoclicker")) {
            return;
        }
        int cps = PlayerData.count(data.clicks, 1000);
        if (cps > plugin.getConfig().getInt("checks.autoclicker.max-cps", 22)) {
            data.clicks.clear();
            plugin.alerts().flag(player, "autoclicker", cps + " Klicks pro Sekunde");
        }
    }

    private static double distance(Vector point, BoundingBox box) {
        double x = Math.max(0, Math.max(box.getMinX() - point.getX(), point.getX() - box.getMaxX()));
        double y = Math.max(0, Math.max(box.getMinY() - point.getY(), point.getY() - box.getMaxY()));
        double z = Math.max(0, Math.max(box.getMinZ() - point.getZ(), point.getZ() - box.getMaxZ()));
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Sichtbar, wenn irgendein Punkt des Ziels ohne Block dazwischen erreichbar ist. */
    private static boolean canSee(Location eye, BoundingBox box) {
        double[] heights = {0.1, 0.5, 0.9};
        for (double height : heights) {
            Vector target = new Vector(box.getCenterX(), box.getMinY() + box.getHeight() * height, box.getCenterZ());
            Vector direction = target.subtract(eye.toVector());
            double length = direction.length();
            if (length < 0.5) {
                return true;
            }
            if (eye.getWorld().rayTraceBlocks(eye, direction.normalize(), length,
                    FluidCollisionMode.NEVER, true) == null) {
                return true;
            }
        }
        return false;
    }
}
