package de.novaguard.check;

import de.novaguard.NovaGuard;
import de.novaguard.PlayerData;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.AbstractWindCharge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

/** Fly, Speed, NoFall, Jesus und Timer. */
public final class MovementCheck implements Listener {

    private final NovaGuard plugin;

    public MovementCheck(NovaGuard plugin) {
        this.plugin = plugin;
    }

    /** Was sich rund um den Spieler befindet. */
    private static final class Surroundings {
        boolean supported;
        boolean liquid;
        boolean climbable;
        boolean sticky;
        boolean bouncy;
        boolean ice;
        boolean ceiling;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event instanceof PlayerTeleportEvent) {
            return;
        }
        Player player = event.getPlayer();
        if (plugin.isBypassing(player)) {
            return;
        }
        PlayerData data = plugin.data(player);
        Location from = event.getFrom();
        Location to = event.getTo();
        long now = System.currentTimeMillis();

        if (data.lastSafe == null || data.lastSafe.getWorld() != to.getWorld()) {
            data.lastSafe = from.clone();
            data.groundY = from.getY();
        }

        GameMode mode = player.getGameMode();
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR || player.isInsideVehicle() || player.isDead()) {
            reset(data, to, true);
            data.timerLast = 0;
            return;
        }

        if (checkTimer(player, data)) {
            setBack(event, data);
            return;
        }

        Surroundings around = scan(player, to);
        if (around.ice) {
            data.iceUntil = now + 2000;
        }
        if (around.bouncy) {
            data.exempt(2500);
        }

        boolean special = player.getAllowFlight() || player.isFlying() || player.isGliding()
                || player.isRiptiding() || player.hasPotionEffect(PotionEffectType.LEVITATION)
                || now < data.exemptUntil;
        if (special) {
            reset(data, to, around.supported);
            return;
        }

        double dy = to.getY() - from.getY();
        double horizontal = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());

        if (checkSpeed(player, data, around, horizontal, now)
                || checkJesus(player, data, around, to, dy, horizontal)
                || checkFly(player, data, around, to, dy)
                || checkNoFall(player, data, around, dy)) {
            setBack(event, data);
        }
    }

    private boolean checkTimer(Player player, PlayerData data) {
        if (!plugin.isEnabled("timer")) {
            return false;
        }
        long now = System.nanoTime();
        if (data.timerLast != 0) {
            float tickRate = Bukkit.getServerTickManager().getTickRate();
            long expected = (long) (1_000_000_000L / tickRate);
            data.timerBalance += expected - (now - data.timerLast);
            data.timerBalance = Math.max(data.timerBalance, -1_000_000_000L);
        }
        data.timerLast = now;
        if (data.timerBalance > 1_000_000_000L) {
            data.timerBalance = 0;
            return plugin.alerts().flag(player, "timer", "Spiel läuft zu schnell");
        }
        return false;
    }

    private boolean checkSpeed(Player player, PlayerData data, Surroundings around, double horizontal, long now) {
        if (!plugin.isEnabled("speed")) {
            return false;
        }
        if (around.liquid || player.isSwimming()) {
            data.windowStart = 0;
            return false;
        }
        if (data.windowStart == 0 || now - data.lastMoveMillis > 500) {
            data.windowStart = now;
            data.lastMoveMillis = now;
            data.distance = 0;
            return false;
        }
        data.lastMoveMillis = now;
        data.distance += horizontal;
        long elapsed = now - data.windowStart;
        if (elapsed < 1000) {
            return false;
        }

        double speed = data.distance / (elapsed / 1000.0);
        data.windowStart = now;
        data.distance = 0;

        double limit = plugin.getConfig().getDouble("checks.speed.max-blocks-per-second", 9.0);
        AttributeInstance attribute = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attribute != null) {
            limit *= Math.max(1.0, attribute.getValue() / 0.13);
        }
        if (now < data.iceUntil) {
            limit *= 2.2;
        }
        if (around.ceiling) {
            limit *= 1.4;
        }

        if (speed <= limit) {
            data.speedBuffer = Math.max(0, data.speedBuffer - 1);
            return false;
        }
        if (++data.speedBuffer < 2) {
            return false;
        }
        return plugin.alerts().flag(player, "speed",
                String.format("%.1f Blöcke/s, erlaubt %.1f", speed, limit));
    }

    private boolean checkJesus(Player player, PlayerData data, Surroundings around, Location to,
                               double dy, double horizontal) {
        if (!plugin.isEnabled("jesus")) {
            return false;
        }
        Block feet = to.getBlock();
        Block below = to.clone().subtract(0, 0.1, 0).getBlock();
        boolean onSurface = !around.supported && below.isLiquid() && feet.getType().isAir()
                && Math.abs(dy) < 0.02 && horizontal > 0.1 && !nearStandableEntity(player);
        if (!onSurface) {
            data.jesusTicks = 0;
            return false;
        }
        if (++data.jesusTicks < 12) {
            return false;
        }
        data.jesusTicks = 0;
        return plugin.alerts().flag(player, "jesus", "steht auf " + below.getType().name().toLowerCase());
    }

    private boolean checkFly(Player player, PlayerData data, Surroundings around, Location to, double dy) {
        if (around.supported || around.liquid || around.climbable || around.sticky || around.bouncy
                || nearStandableEntity(player)) {
            data.airTicks = 0;
            data.hoverTicks = 0;
            data.noFallTicks = 0;
            data.groundY = to.getY();
            if (around.supported && !around.liquid) {
                data.lastSafe = to.clone();
            }
            return false;
        }

        data.airTicks++;
        if (!plugin.isEnabled("fly") || player.hasPotionEffect(PotionEffectType.SLOW_FALLING)) {
            return false;
        }

        PotionEffect jump = player.getPotionEffect(PotionEffectType.JUMP_BOOST);
        int jumpLevel = jump == null ? 0 : jump.getAmplifier() + 1;
        AttributeInstance strength = player.getAttribute(Attribute.JUMP_STRENGTH);
        AttributeInstance gravity = player.getAttribute(Attribute.GRAVITY);
        // Von anderen Plugins oder Befehlen veränderte Werte nicht prüfen
        if (jumpLevel > 4 || (strength != null && strength.getValue() > 0.43)
                || (gravity != null && gravity.getValue() < 0.079)) {
            return false;
        }

        double rise = to.getY() - data.groundY;
        double maxRise = 1.35 + jumpLevel * 0.9;
        if (dy > 0 && rise > maxRise) {
            return plugin.alerts().flag(player, "fly", String.format("%.1f Blöcke hochgeflogen", rise));
        }

        if (data.airTicks > 20 + jumpLevel * 6 && dy > -0.15) {
            if (++data.hoverTicks >= 6) {
                data.hoverTicks = 0;
                return plugin.alerts().flag(player, "fly", "schwebt in der Luft");
            }
        } else {
            data.hoverTicks = 0;
        }
        return false;
    }

    @SuppressWarnings("deprecation") // isOnGround kommt vom Client, genau das wird hier geprüft
    private boolean checkNoFall(Player player, PlayerData data, Surroundings around, double dy) {
        if (!plugin.isEnabled("nofall") || around.supported || around.liquid || around.climbable
                || around.sticky || around.bouncy) {
            return false;
        }
        if (player.isOnGround() && dy < -0.6 && !nearStandableEntity(player)) {
            if (++data.noFallTicks >= 3) {
                data.noFallTicks = 0;
                return plugin.alerts().flag(player, "nofall", "meldet Boden mitten im Fall");
            }
        }
        return false;
    }

    private Surroundings scan(Player player, Location to) {
        Surroundings result = new Surroundings();
        World world = to.getWorld();
        BoundingBox box = player.getBoundingBox();
        double halfX = box.getWidthX() / 2 + 0.05;
        double halfZ = box.getWidthZ() / 2 + 0.05;
        int minX = (int) Math.floor(to.getX() - halfX);
        int maxX = (int) Math.floor(to.getX() + halfX);
        int minZ = (int) Math.floor(to.getZ() - halfZ);
        int maxZ = (int) Math.floor(to.getZ() + halfZ);
        // Ohne Rand: eine Wand, an der man nur lehnt, ist kein Boden
        double standX = box.getWidthX() / 2 - 0.001;
        double standZ = box.getWidthZ() / 2 - 0.001;
        int standMinX = (int) Math.floor(to.getX() - standX);
        int standMaxX = (int) Math.floor(to.getX() + standX);
        int standMinZ = (int) Math.floor(to.getZ() - standZ);
        int standMaxZ = (int) Math.floor(to.getZ() + standZ);
        int lowest = (int) Math.floor(to.getY() - 0.6);
        int feet = (int) Math.floor(to.getY() + 0.01);
        int head = (int) Math.floor(to.getY() + box.getHeight());
        int above = (int) Math.floor(to.getY() + box.getHeight() + 0.5);

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = lowest; y <= above; y++) {
                    Block block = world.getBlockAt(x, y, z);
                    Material type = block.getType();
                    if (type.isAir()) {
                        continue;
                    }
                    if (y > head) {
                        result.ceiling |= !block.isPassable();
                        continue;
                    }
                    boolean underPlayer = x >= standMinX && x <= standMaxX && z >= standMinZ && z <= standMaxZ;
                    if (underPlayer && y <= feet && !block.isPassable()
                            && (block.getBoundingBox().getMaxY() <= to.getY() + 0.05 || Tag.STAIRS.isTagged(type))) {
                        result.supported = true;
                    }
                    result.liquid |= block.isLiquid() || type == Material.BUBBLE_COLUMN
                            || type == Material.KELP || type == Material.KELP_PLANT
                            || type == Material.SEAGRASS || type == Material.TALL_SEAGRASS
                            || (block.getBlockData() instanceof Waterlogged water && water.isWaterlogged());
                    result.climbable |= Tag.CLIMBABLE.isTagged(type) || type == Material.SCAFFOLDING;
                    result.sticky |= type == Material.COBWEB || type == Material.POWDER_SNOW
                            || type == Material.SWEET_BERRY_BUSH || type == Material.HONEY_BLOCK
                            || type == Material.LILY_PAD;
                    result.bouncy |= type == Material.SLIME_BLOCK || Tag.BEDS.isTagged(type);
                    result.ice |= Tag.ICE.isTagged(type);
                }
            }
        }
        return result;
    }

    private boolean nearStandableEntity(Player player) {
        for (Entity entity : player.getNearbyEntities(1.5, 2.0, 1.5)) {
            if (entity instanceof Boat || entity instanceof Shulker || entity.getType() == EntityType.HAPPY_GHAST) {
                return true;
            }
        }
        return false;
    }

    private void reset(PlayerData data, Location to, boolean safe) {
        data.airTicks = 0;
        data.hoverTicks = 0;
        data.noFallTicks = 0;
        data.jesusTicks = 0;
        data.windowStart = 0;
        data.groundY = to.getY();
        if (safe) {
            data.lastSafe = to.clone();
        }
    }

    private void setBack(PlayerMoveEvent event, PlayerData data) {
        Location target = data.lastSafe.clone();
        if (target.getWorld() != event.getTo().getWorld() || target.distanceSquared(event.getTo()) > 100 * 100) {
            target = event.getFrom().clone();
        }
        target.setYaw(event.getTo().getYaw());
        target.setPitch(event.getTo().getPitch());
        data.airTicks = 0;
        data.hoverTicks = 0;
        data.windowStart = 0;
        data.groundY = target.getY();
        data.setbackTarget = target.clone();
        event.setTo(target);
    }

    // ----- Situationen, in denen ungewöhnliche Bewegung erlaubt ist -----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        PlayerData data = plugin.data(event.getPlayer());
        Location setback = data.setbackTarget;
        data.setbackTarget = null;
        if (setback != null && setback.getWorld() == event.getTo().getWorld()
                && setback.distanceSquared(event.getTo()) < 0.01) {
            return; // unser eigenes Zurücksetzen gibt keine Schonfrist
        }
        data.exempt(1500);
        data.lastSafe = event.getTo().clone();
        data.groundY = event.getTo().getY();
        data.timerBalance = 0;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        PlayerData data = plugin.data(event.getPlayer());
        data.lastSafe = null;
        data.timerLast = 0;
        data.timerBalance = 0;
        data.windowStart = 0;
        data.exempt(3000);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        plugin.data(event.getPlayer()).exempt(3000);
    }

    @EventHandler
    public void onGameMode(PlayerGameModeChangeEvent event) {
        plugin.data(event.getPlayer()).exempt(3000);
    }

    @EventHandler
    public void onFlightToggle(PlayerToggleFlightEvent event) {
        plugin.data(event.getPlayer()).exempt(2000);
    }

    @EventHandler
    public void onRiptide(PlayerRiptideEvent event) {
        plugin.data(event.getPlayer()).exempt(4000);
    }

    @EventHandler
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.getEntity() instanceof Player player) {
            plugin.data(player).exempt(2500);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        plugin.data(event.getPlayer()).exempt(1000 + (long) (event.getVelocity().length() * 1000));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent event) {
        if (event.getEntity() instanceof Player player) {
            plugin.data(player).exempt(1500);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player
                && (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || event.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION)) {
            plugin.data(player).exempt(3000);
        }
    }

    /** Streitkolben (Windstoß) und Speer (Ausfall) stoßen den Angreifer selbst an. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAttackWithMovingWeapon(PrePlayerAttackEntityEvent event) {
        exemptForWeapon(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJab(PlayerInteractEvent event) {
        if (event.getAction() == Action.LEFT_CLICK_AIR || event.getAction() == Action.LEFT_CLICK_BLOCK) {
            exemptForWeapon(event.getPlayer());
        }
    }

    private void exemptForWeapon(Player player) {
        Material item = player.getInventory().getItemInMainHand().getType();
        if (item == Material.MACE) {
            plugin.data(player).exempt(2500);
        } else if (item.name().endsWith("_SPEAR")) {
            plugin.data(player).exempt(1200);
        }
    }

    @EventHandler
    public void onWindCharge(ProjectileHitEvent event) {
        if (event.getEntity() instanceof AbstractWindCharge charge) {
            for (Entity entity : charge.getNearbyEntities(5, 5, 5)) {
                if (entity instanceof Player player) {
                    plugin.data(player).exempt(3000);
                }
            }
        }
    }
}
