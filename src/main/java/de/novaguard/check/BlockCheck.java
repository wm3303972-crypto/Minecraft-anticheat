package de.novaguard.check;

import de.novaguard.NovaGuard;
import de.novaguard.PlayerData;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockPlaceEvent;

/** FastBreak, Block-Reichweite, Nuker, FastPlace und Scaffold. */
public final class BlockCheck implements Listener {

    private final NovaGuard plugin;

    public BlockCheck(NovaGuard plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStartDigging(BlockDamageEvent event) {
        PlayerData data = plugin.data(event.getPlayer());
        data.digStart = System.currentTimeMillis();
        data.digSpeed = event.getBlock().getBreakSpeed(event.getPlayer());
        data.digBlock = key(event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (plugin.isBypassing(player) || player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        PlayerData data = plugin.data(player);
        Block block = event.getBlock();
        boolean cancel = false;

        if (plugin.isEnabled("blockreach")) {
            AttributeInstance attribute = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
            double max = (attribute == null ? 4.5 : attribute.getValue()) + 2.0;
            double distance = player.getEyeLocation().distance(block.getLocation().add(0.5, 0.5, 0.5));
            if (distance > max) {
                cancel |= plugin.alerts().flag(player, "blockreach", String.format("%.1f Blöcke", distance));
            }
        }

        float speed = block.getBreakSpeed(player);
        boolean sameBlock = key(block).equals(data.digBlock);
        if (sameBlock) {
            speed = Math.max(speed, data.digSpeed);
        }
        boolean instant = speed >= 1.0f;

        if (!instant && speed > 0) {
            if (plugin.isEnabled("fastbreak") && sameBlock) {
                long expected = (long) Math.ceil(1.0f / speed) * 50L;
                long actual = System.currentTimeMillis() - data.digStart;
                if (expected >= 250 && actual < expected * 0.6 - 60) {
                    cancel |= plugin.alerts().flag(player, "fastbreak",
                            actual + " ms statt " + expected + " ms");
                }
            }
            if (plugin.isEnabled("nuker")) {
                int amount = PlayerData.count(data.breaks, 1000);
                if (amount > plugin.getConfig().getInt("checks.nuker.max-per-second", 15)) {
                    cancel |= plugin.alerts().flag(player, "nuker", amount + " Blöcke in 1 s");
                }
            }
        }

        if (cancel) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (plugin.isBypassing(player) || player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        PlayerData data = plugin.data(player);
        boolean cancel = false;

        if (plugin.isEnabled("fastplace")) {
            int amount = PlayerData.count(data.places, 1000);
            if (amount > plugin.getConfig().getInt("checks.fastplace.max-per-second", 14)) {
                cancel |= plugin.alerts().flag(player, "fastplace", amount + " Blöcke in 1 s");
            }
        }

        Block placed = event.getBlockPlaced();
        Block against = event.getBlockAgainst();
        boolean sideways = placed.getY() == against.getY();
        boolean belowFeet = placed.getY() == player.getLocation().getBlockY() - 1
                && Math.abs(placed.getX() + 0.5 - player.getLocation().getX()) < 1.3
                && Math.abs(placed.getZ() + 0.5 - player.getLocation().getZ()) < 1.3;
        if (plugin.isEnabled("scaffold") && sideways && belowFeet && player.getLocation().getPitch() < 30) {
            if (PlayerData.count(data.scaffold, 3000) >= 3) {
                cancel |= plugin.alerts().flag(player, "scaffold",
                        String.format("Blickwinkel %.0f°", player.getLocation().getPitch()));
            }
        }

        if (cancel) {
            event.setCancelled(true);
        }
    }

    private static String key(Block block) {
        return block.getWorld().getName() + ':' + block.getX() + ':' + block.getY() + ':' + block.getZ();
    }
}
