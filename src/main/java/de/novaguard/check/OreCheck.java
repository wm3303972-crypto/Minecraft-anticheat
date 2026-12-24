package de.novaguard.check;

import de.novaguard.DigData;
import de.novaguard.NovaGuard;
import de.novaguard.PlayerData;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Meldet Spieler, die auffällig viele Erze abbauen (X-Ray Verdacht). */
public final class OreCheck implements Listener {

    private record Group(String id, String name, int max) {
    }

    private final NovaGuard plugin;
    private final Map<Material, Group> ores = new EnumMap<>(Material.class);
    private final Map<String, Group> groups = new LinkedHashMap<>();

    /** Von Spielern gesetzte Erze (z.B. mit Behutsamkeit) zählen nicht. */
    private final Set<String> placed = Collections.newSetFromMap(new LinkedHashMap<String, Boolean>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > 20_000;
        }
    });

    public OreCheck(NovaGuard plugin) {
        this.plugin = plugin;
    }

    public void load() {
        ores.clear();
        groups.clear();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("ores.groups");
        if (section == null) {
            return;
        }
        for (String id : section.getKeys(false)) {
            Group group = new Group(id, section.getString(id + ".name", id),
                    Math.max(1, section.getInt(id + ".max", 20)));
            groups.put(id, group);
            for (String name : section.getStringList(id + ".blocks")) {
                Material material = Material.matchMaterial(name);
                if (material == null) {
                    plugin.getLogger().warning("Unbekannter Block in der config.yml: " + name);
                } else {
                    ores.put(material, group);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (ores.containsKey(event.getBlockPlaced().getType())) {
            placed.add(key(event.getBlockPlaced()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Group group = ores.get(block.getType());
        Player player = event.getPlayer();
        boolean wasPlaced = placed.remove(key(block));
        if (plugin.isBypassing(player) || player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        PlayerData data = plugin.data(player);
        // Zuerst den Grabweg merken, damit die Erz-Meldung ihn schon enthält
        if (plugin.isEnabled("tunnel")) {
            trackDigging(player, data, block, wasPlaced ? null : group);
        }
        if (group == null || wasPlaced || !plugin.isEnabled("xray")) {
            return;
        }
        long window = window();
        int amount = PlayerData.count(data.ores.computeIfAbsent(group.id(), id -> new ArrayDeque<>()), window);
        report(player, data, group.id(), amount, group.max(), group.name());

        int total = counts(data).values().stream().mapToInt(Integer::intValue).sum();
        report(player, data, "total", total, plugin.getConfig().getInt("ores.total-max", 120), "Erze insgesamt");
    }

    /** Meldet beim Erreichen der Grenze und danach bei jeder weiteren halben Grenze. */
    private void report(Player player, PlayerData data, String id, int amount, int max, String name) {
        if (amount < max) {
            data.oreReported.remove(id);
            return;
        }
        Integer last = data.oreReported.get(id);
        if (last != null && amount < last + Math.max(1, max / 2)) {
            return;
        }
        data.oreReported.put(id, amount);
        // Jede Erz-Meldung soll ankommen, auch kurz nach der vorherigen
        data.lastAlert.remove("xray");
        plugin.alerts().flag(player, "xray", amount + "x " + name + " in "
                + plugin.getConfig().getInt("ores.window-minutes", 10) + " Min, Höhe Y="
                + player.getLocation().getBlockY() + pathSummary(data));
    }

    private void trackDigging(Player player, PlayerData data, Block block, Group group) {
        long now = System.currentTimeMillis();
        Material type = block.getType();
        boolean stone = Tag.BASE_STONE_OVERWORLD.isTagged(type) || Tag.BASE_STONE_NETHER.isTagged(type)
                || Tag.DIRT.isTagged(type) || type == Material.GRAVEL || type == Material.SANDSTONE;
        DigData.Point point = point(block);
        data.dig.dug(block.getWorld().getName(), point, stone, now);

        if (group == null || data.dig.isKnownOre(point)
                || !plugin.getConfig().getStringList("path-analysis.groups").contains(group.id())) {
            return;
        }
        List<Block> vein = vein(block, group);
        data.dig.found(vein.stream().map(OreCheck::point).toList(), point, isOpen(vein, data), now);

        DigData.Result result = analyse(data);
        if (result != null && result.score() >= plugin.getConfig().getInt("path-analysis.alert-score", 70)) {
            plugin.alerts().flag(player, "tunnel", describe(result));
        }
    }

    /** Alle zusammenhängenden Erzblöcke derselben Gruppe. */
    private List<Block> vein(Block first, Group group) {
        List<Block> found = new ArrayList<>();
        found.add(first);
        for (int i = 0; i < found.size() && found.size() < 32; i++) {
            Block current = found.get(i);
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        Block next = current.getRelative(x, y, z);
                        if (ores.get(next.getType()) == group && !found.contains(next)) {
                            found.add(next);
                        }
                    }
                }
            }
        }
        return found;
    }

    /** Lag die Ader offen (Höhle, Lava, Wasser), ohne dass der Spieler sie freigegraben hat? */
    private boolean isOpen(List<Block> vein, PlayerData data) {
        BlockFace[] sides = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
                BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        for (Block block : vein) {
            for (BlockFace side : sides) {
                Block next = block.getRelative(side);
                if ((next.getType().isAir() || next.isLiquid()) && !data.dig.wasMined(point(next))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** @return null, wenn noch zu wenig Daten da sind */
    public DigData.Result analyse(PlayerData data) {
        long window = Math.max(1, plugin.getConfig().getInt("path-analysis.window-minutes", 30)) * 60_000L;
        return data.dig.result(window, plugin.getConfig().getInt("path-analysis.min-veins", 3),
                System.currentTimeMillis());
    }

    public static String describe(DigData.Result result) {
        return "Grabweg " + result.score() + "% " + result.level()
                + ": " + result.hidden() + " von " + result.veins() + " Adern versteckt, "
                + "im Schnitt " + result.averageStone() + " Steine pro Ader, "
                + result.aimed() + "x gezielt hingegraben, "
                + result.descent() + " Blöcke runtergegraben";
    }

    private String pathSummary(PlayerData data) {
        if (!plugin.isEnabled("tunnel")) {
            return "";
        }
        DigData.Result result = analyse(data);
        return result == null ? ", Grabweg: noch zu wenig Daten" : ", " + describe(result);
    }

    private static DigData.Point point(Block block) {
        return new DigData.Point(block.getX(), block.getY(), block.getZ());
    }

    /** Anzahl abgebauter Erze im Zeitfenster, pro Gruppe (mit Anzeigename). */
    public Map<String, Integer> counts(PlayerData data) {
        Map<String, Integer> result = new LinkedHashMap<>();
        long oldest = System.currentTimeMillis() - window();
        data.ores.forEach((id, times) -> {
            PlayerData.prune(times, oldest);
            Group group = groups.get(id);
            if (group != null && !times.isEmpty()) {
                result.put(group.name(), times.size());
            }
        });
        return result;
    }

    private long window() {
        return Math.max(1, plugin.getConfig().getInt("ores.window-minutes", 10)) * 60_000L;
    }

    private static String key(Block block) {
        return block.getWorld().getName() + ':' + block.getX() + ':' + block.getY() + ':' + block.getZ();
    }
}
