package de.novaguard;

import de.novaguard.check.OreCheck;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/** /novaguard (kurz /ng) */
final class NovaCommand implements TabExecutor {

    private final NovaGuard plugin;

    NovaCommand(NovaGuard plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("alerts")) {
            if (!sender.hasPermission("novaguard.alerts")) {
                return deny(sender);
            }
            if (sender instanceof Player player) {
                boolean on = plugin.alerts().toggle(player);
                say(sender, "Meldungen sind jetzt " + (on ? "AN" : "AUS"), NamedTextColor.YELLOW);
            }
            return true;
        }

        if (!sender.hasPermission("novaguard.admin")) {
            return deny(sender);
        }

        switch (sub) {
            case "reload" -> {
                plugin.reload();
                say(sender, "Config neu geladen.", NamedTextColor.GREEN);
            }
            case "antixray" -> {
                boolean done = plugin.antiXray().setup();
                say(sender, done ? "Anti-Xray eingerichtet. Bitte den Server neu starten."
                        : "Das hat nicht geklappt, schau in die Konsole.",
                        done ? NamedTextColor.GREEN : NamedTextColor.RED);
            }
            case "info", "tp", "reset" -> {
                Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                if (target == null) {
                    say(sender, "Spieler nicht gefunden: /ng " + sub + " <Spieler>", NamedTextColor.RED);
                    return true;
                }
                PlayerData data = plugin.data(target);
                if (sub.equals("tp")) {
                    if (sender instanceof Player staff) {
                        staff.teleport(target.getLocation());
                        say(sender, "Zu " + target.getName() + " teleportiert.", NamedTextColor.GREEN);
                    }
                } else if (sub.equals("reset")) {
                    data.violations.clear();
                    data.ores.clear();
                    data.dig.clear();
                    data.oreReported.clear();
                    data.lastAlert.clear();
                    say(sender, target.getName() + " wurde zurückgesetzt.", NamedTextColor.GREEN);
                } else {
                    say(sender, "--- " + target.getName() + " (Ping " + target.getPing() + " ms) ---",
                            NamedTextColor.AQUA);
                    say(sender, "Verstöße: " + (data.violations.isEmpty() ? "keine" : data.violations),
                            NamedTextColor.GRAY);
                    var ores = plugin.oreCheck().counts(data);
                    say(sender, "Erze (letzte Minuten): " + (ores.isEmpty() ? "keine" : ores),
                            NamedTextColor.GRAY);
                    var path = plugin.oreCheck().analyse(data);
                    say(sender, path == null ? "Grabweg: noch zu wenig Daten" : OreCheck.describe(path),
                            path != null && path.score() >= 70 ? NamedTextColor.RED : NamedTextColor.GRAY);
                }
            }
            default -> {
                say(sender, "/ng alerts - Meldungen an/aus", NamedTextColor.AQUA);
                say(sender, "/ng info <Spieler> - Verstöße und Erze ansehen", NamedTextColor.AQUA);
                say(sender, "/ng tp <Spieler> - hin teleportieren", NamedTextColor.AQUA);
                say(sender, "/ng reset <Spieler> - Werte löschen", NamedTextColor.AQUA);
                say(sender, "/ng reload - Config neu laden", NamedTextColor.AQUA);
                say(sender, "/ng antixray - Anti-Xray neu einrichten", NamedTextColor.AQUA);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("alerts", "info", "tp", "reset", "reload", "antixray", "help").stream()
                    .filter(option -> option.startsWith(args[0].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        return null; // Spielernamen
    }

    private boolean deny(CommandSender sender) {
        say(sender, "Dafür hast du keine Rechte.", NamedTextColor.RED);
        return true;
    }

    private void say(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }
}
