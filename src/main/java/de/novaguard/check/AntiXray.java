package de.novaguard.check;

import de.novaguard.NovaGuard;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.io.IOException;

/** Schaltet das in Paper eingebaute Anti-Xray ein. Wirkt erst nach einem Neustart. */
public final class AntiXray implements Listener {

    private final NovaGuard plugin;
    private boolean restartNeeded;

    public AntiXray(NovaGuard plugin) {
        this.plugin = plugin;
    }

    /** Beim Start: nur einrichten, wenn Anti-Xray noch aus ist. */
    public void autoSetup() {
        File defaults = defaultsFile();
        if (plugin.getConfig().getBoolean("anti-xray.auto-setup", true)
                && defaults.isFile() && !AntiXrayFiles.isEnabled(defaults)) {
            setup();
        }
    }

    /** @return true, wenn alle Dateien geschrieben wurden */
    public boolean setup() {
        boolean caves = plugin.getConfig().getBoolean("anti-xray.hide-cave-ores", true);
        try {
            File defaults = defaultsFile();
            if (!defaults.isFile()) {
                plugin.getLogger().warning("Nicht gefunden: " + defaults.getPath() + " (läuft der Server mit Paper?)");
                return false;
            }
            AntiXrayFiles.write(defaults, AntiXrayFiles.overworld(caves));
            for (World world : Bukkit.getWorlds()) {
                File file = new File(world.getWorldFolder(), "paper-world.yml");
                if (world.getEnvironment() == World.Environment.NETHER) {
                    AntiXrayFiles.write(file, AntiXrayFiles.nether(caves));
                } else if (world.getEnvironment() == World.Environment.THE_END) {
                    AntiXrayFiles.write(file, AntiXrayFiles.end());
                }
            }
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException exception) {
            plugin.getLogger().severe("Anti-Xray konnte nicht eingerichtet werden: " + exception.getMessage());
            return false;
        }
        restartNeeded = true;
        plugin.getLogger().warning("Anti-Xray wurde eingerichtet. Bitte den Server einmal NEU STARTEN.");
        return true;
    }

    private static File defaultsFile() {
        return new File("config", "paper-world-defaults.yml");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (restartNeeded && event.getPlayer().hasPermission("novaguard.admin")) {
            event.getPlayer().sendMessage(Component.text(
                    "[NovaGuard] Anti-Xray wirkt erst nach einem Server-Neustart.", NamedTextColor.YELLOW));
        }
    }
}
