package de.novaguard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Zählt Verstöße und informiert das Team. */
public final class AlertManager {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final NovaGuard plugin;
    private final Set<UUID> muted = new HashSet<>();

    AlertManager(NovaGuard plugin) {
        this.plugin = plugin;
    }

    /**
     * Meldet einen Verstoß.
     *
     * @return true, wenn die Aktion verhindert werden soll
     */
    public boolean flag(Player player, String check, String detail) {
        PlayerData data = plugin.data(player);
        var config = plugin.getConfig();
        String path = "checks." + check + ".";
        double vl = data.violations.merge(check, 1.0, Double::sum);

        if (vl >= config.getDouble(path + "alert-vl", 3)) {
            long now = System.currentTimeMillis();
            long cooldown = config.getLong("alert-cooldown-seconds", 15) * 1000L;
            if (now - data.lastAlert.getOrDefault(check, 0L) >= cooldown) {
                data.lastAlert.put(check, now);
                send(player, check, detail, (int) vl);
            }
        }

        double punishAt = config.getDouble(path + "punish-vl", 0);
        String punish = config.getString(path + "punish", "");
        if (punishAt > 0 && vl >= punishAt && punish != null && !punish.isBlank()) {
            data.violations.remove(check);
            String command = punish.replace("{player}", player.getName());
            // Einen Tick später, damit kein Kick mitten in einem Event passiert
            Bukkit.getScheduler().runTask(plugin,
                    () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
        }

        return config.getBoolean(path + "cancel", false) && vl >= config.getDouble(path + "cancel-vl", 1);
    }

    private void send(Player suspect, String check, String detail, int vl) {
        String raw = plugin.getConfig().getString("checks." + check + ".message",
                "{player}: " + check + " ({detail})");
        String text = plugin.getConfig().getString("prefix", "")
                + raw.replace("{player}", suspect.getName()).replace("{detail}", detail);

        Component message = LegacyComponentSerializer.legacyAmpersand().deserialize(text)
                .append(Component.text(" [Hin]", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.runCommand("/novaguard tp " + suspect.getName()))
                        .hoverEvent(HoverEvent.showText(Component.text(
                                "Zu " + suspect.getName() + " teleportieren (VL " + vl + ")"))));

        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("novaguard.alerts") && !muted.contains(staff.getUniqueId())) {
                staff.sendMessage(message);
            }
        }

        String plain = suspect.getName() + " | " + check + " | VL " + vl + " | " + detail;
        plugin.getLogger().info(plain);
        if (plugin.getConfig().getBoolean("log-to-file", true)) {
            String line = LocalDateTime.now().format(TIME) + " | " + plain + System.lineSeparator();
            Path file = plugin.getDataFolder().toPath().resolve("alerts.log");
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(file, line));
        }
    }

    private synchronized void write(Path file, String line) {
        try {
            Files.writeString(file, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            plugin.getLogger().warning("alerts.log konnte nicht geschrieben werden: " + exception.getMessage());
        }
    }

    /** @return true, wenn Meldungen jetzt an sind */
    boolean toggle(Player staff) {
        if (muted.remove(staff.getUniqueId())) {
            return true;
        }
        muted.add(staff.getUniqueId());
        return false;
    }
}
