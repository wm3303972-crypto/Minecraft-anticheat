package de.novaguard;

import de.novaguard.check.AntiEsp;
import de.novaguard.check.AntiXray;
import de.novaguard.check.BlockCheck;
import de.novaguard.check.CombatCheck;
import de.novaguard.check.MovementCheck;
import de.novaguard.check.OreCheck;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class NovaGuard extends JavaPlugin {

    private final Map<UUID, PlayerData> players = new HashMap<>();
    private AlertManager alerts;
    private OreCheck oreCheck;
    private AntiEsp antiEsp;
    private AntiXray antiXray;
    private int decayCounter;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        alerts = new AlertManager(this);
        oreCheck = new OreCheck(this);
        oreCheck.load();

        var manager = getServer().getPluginManager();
        manager.registerEvents(new MovementCheck(this), this);
        manager.registerEvents(new CombatCheck(this), this);
        manager.registerEvents(new BlockCheck(this), this);
        manager.registerEvents(oreCheck, this);

        antiEsp = new AntiEsp(this);
        manager.registerEvents(antiEsp, this);
        getServer().getScheduler().runTaskTimer(this, antiEsp, 40L, 1L);

        antiXray = new AntiXray(this);
        manager.registerEvents(antiXray, this);
        antiXray.autoSetup();

        NovaCommand command = new NovaCommand(this);
        PluginCommand pluginCommand = getCommand("novaguard");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }

        // Verstoßpunkte verfallen mit der Zeit
        getServer().getScheduler().runTaskTimer(this, () -> {
            if (++decayCounter < Math.max(1, getConfig().getInt("violation-decay-seconds", 20))) {
                return;
            }
            decayCounter = 0;
            players.values().forEach(PlayerData::decay);
        }, 20L, 20L);
    }

    @Override
    public void onDisable() {
        if (antiEsp != null) {
            antiEsp.showAll();
        }
    }

    public AntiXray antiXray() {
        return antiXray;
    }

    public PlayerData data(Player player) {
        return players.computeIfAbsent(player.getUniqueId(), id -> new PlayerData());
    }

    public AlertManager alerts() {
        return alerts;
    }

    public OreCheck oreCheck() {
        return oreCheck;
    }

    public boolean isEnabled(String check) {
        return getConfig().getBoolean("checks." + check + ".enabled", true);
    }

    public boolean isBypassing(Player player) {
        return player.hasPermission("novaguard.bypass");
    }

    public void reload() {
        reloadConfig();
        oreCheck.load();
    }
}
