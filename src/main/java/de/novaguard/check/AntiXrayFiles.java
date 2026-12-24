package de.novaguard.check;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ändert nur den Abschnitt anticheat.anti-xray und legt vorher eine Sicherung an. */
final class AntiXrayFiles {

    private AntiXrayFiles() {
    }

    static Map<String, Object> overworld(boolean hideCaveOres) {
        return settings(64, hideCaveOres,
                List.of("copper_ore", "deepslate_copper_ore", "raw_copper_block", "diamond_ore",
                        "deepslate_diamond_ore", "gold_ore", "deepslate_gold_ore", "iron_ore",
                        "deepslate_iron_ore", "raw_iron_block", "lapis_ore", "deepslate_lapis_ore",
                        "redstone_ore", "deepslate_redstone_ore"),
                List.of("chest", "amethyst_block", "andesite", "budding_amethyst", "calcite", "coal_ore",
                        "deepslate_coal_ore", "deepslate", "diorite", "dirt", "emerald_ore",
                        "deepslate_emerald_ore", "granite", "gravel", "oak_planks", "smooth_basalt",
                        "stone", "tuff"));
    }

    static Map<String, Object> nether(boolean hideCaveOres) {
        return settings(128, hideCaveOres,
                List.of("ancient_debris", "bone_block", "glowstone", "magma_block", "nether_bricks",
                        "nether_gold_ore", "nether_quartz_ore", "polished_blackstone_bricks"),
                List.of("basalt", "blackstone", "gravel", "netherrack", "soul_sand", "soul_soil"));
    }

    static Map<String, Object> end() {
        return Map.of("enabled", false);
    }

    private static Map<String, Object> settings(int height, boolean hideCaveOres,
                                                List<String> hidden, List<String> replacement) {
        List<String> blocks = new ArrayList<>();
        if (hideCaveOres) {
            blocks.add("air"); // versteckt auch Erze, die in Höhlen offen liegen
        }
        blocks.addAll(hidden);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("enabled", true);
        values.put("engine-mode", 2);
        values.put("hidden-blocks", blocks);
        values.put("lava-obscures", false);
        values.put("max-block-height", height);
        values.put("replacement-blocks", replacement);
        values.put("update-radius", 2);
        values.put("use-permission", false);
        return values;
    }

    static boolean isEnabled(File file) {
        try {
            return load(file).getBoolean("anticheat|anti-xray|enabled", false);
        } catch (IOException | InvalidConfigurationException exception) {
            return true; // unlesbare Datei lieber nicht anfassen
        }
    }

    static void write(File file, Map<String, Object> values) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = file.isFile() ? load(file) : empty();
        File backup = new File(file.getPath() + ".novaguard-backup");
        if (file.isFile() && !backup.exists()) {
            Files.copy(file.toPath(), backup.toPath());
        }
        values.forEach((key, value) -> yaml.set("anticheat|anti-xray|" + key, value));
        yaml.save(file);
    }

    private static YamlConfiguration empty() {
        YamlConfiguration yaml = new YamlConfiguration();
        // Paper-Dateien haben Schlüssel mit Punkten, deshalb ein anderes Trennzeichen
        yaml.options().pathSeparator('|');
        return yaml;
    }

    private static YamlConfiguration load(File file) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = empty();
        yaml.load(file);
        return yaml;
    }
}
