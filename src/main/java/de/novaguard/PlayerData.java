package de.novaguard;

import org.bukkit.Location;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Alles, was sich das Plugin pro Spieler merkt (bis zum Server-Neustart). */
public final class PlayerData {

    // Meldungen
    public final Map<String, Double> violations = new LinkedHashMap<>();
    public final Map<String, Long> lastAlert = new HashMap<>();

    // Bewegung
    public Location lastSafe;
    public double groundY;
    public int airTicks;
    public int hoverTicks;
    public int noFallTicks;
    public int jesusTicks;
    public long exemptUntil;
    public long iceUntil;
    public Location setbackTarget;
    public double distance;
    public long windowStart;
    public long lastMoveMillis;
    public int speedBuffer;
    public long timerBalance;
    public long timerLast;

    // Kampf
    public final Deque<Long> clicks = new ArrayDeque<>();
    public final Map<UUID, Long> recentTargets = new HashMap<>();

    // Blöcke
    public long digStart;
    public float digSpeed;
    public String digBlock;
    public final Deque<Long> breaks = new ArrayDeque<>();
    public final Deque<Long> places = new ArrayDeque<>();
    public final Deque<Long> scaffold = new ArrayDeque<>();

    // Grabweg
    public final DigData dig = new DigData();

    // Erze: Gruppe -> Zeitpunkte
    public final Map<String, Deque<Long>> ores = new LinkedHashMap<>();
    public final Map<String, Integer> oreReported = new HashMap<>();

    public void exempt(long millis) {
        exemptUntil = Math.max(exemptUntil, System.currentTimeMillis() + millis);
    }

    /** Fügt einen Zeitpunkt hinzu und gibt zurück, wie viele im Zeitfenster liegen. */
    public static int count(Deque<Long> times, long windowMillis) {
        long now = System.currentTimeMillis();
        times.addLast(now);
        prune(times, now - windowMillis);
        return times.size();
    }

    public static void prune(Deque<Long> times, long olderThan) {
        while (!times.isEmpty() && times.peekFirst() < olderThan) {
            times.removeFirst();
        }
    }

    void decay() {
        violations.replaceAll((check, value) -> value - 1);
        violations.values().removeIf(value -> value <= 0);
    }
}
