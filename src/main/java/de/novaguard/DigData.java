package de.novaguard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Merkt sich, wie ein Spieler gegraben hat, und bewertet das (0 bis 100). */
public final class DigData {

    public record Point(int x, int y, int z) {
    }

    /** Eine gefundene Erzader. hidden = lag nicht offen in einer Höhle. */
    private record Find(long time, boolean hidden, int stone, boolean aimed) {
    }

    public record Result(int score, int veins, int hidden, int averageStone, int aimed, int descent) {

        public String level() {
            return score >= 70 ? "SEHR auffällig" : score >= 40 ? "etwas auffällig" : "unauffällig";
        }
    }

    private final List<Point> path = new ArrayList<>();
    private final Set<Point> mined = new LinkedHashSet<>();
    private final Set<Point> knownOres = new LinkedHashSet<>();
    private final Deque<Find> finds = new ArrayDeque<>();
    private String world = "";
    private Point last;
    private long lastDig;
    private int stone;
    private int topY;
    private int descent;

    /** Für jeden abgebauten Block, auch für Erze. */
    public void dug(String worldName, Point point, boolean isStone, long now) {
        if (!worldName.equals(world)) {
            world = worldName;
            mined.clear();
            knownOres.clear();
            last = null;
        }
        // Lange Pause oder ganz woanders: ein neuer Grabweg beginnt
        if (last == null || now - lastDig > 180_000 || distance(last, point) > 40) {
            path.clear();
            stone = 0;
            topY = point.y();
        }
        last = point;
        lastDig = now;
        topY = Math.max(topY, point.y());
        mined.add(point);
        limit(mined, 4000);
        if (isStone) {
            stone++;
            path.add(point);
            if (path.size() > 64) {
                path.remove(0);
            }
        }
    }

    public boolean wasMined(Point point) {
        return mined.contains(point);
    }

    public boolean isKnownOre(Point point) {
        return knownOres.contains(point);
    }

    /** Beim ersten Block einer neuen Erzader. */
    public void found(Collection<Point> vein, Point first, boolean openInCave, long now) {
        knownOres.addAll(vein);
        limit(knownOres, 2000);
        finds.addLast(new Find(now, !openInCave, stone, !openInCave && aimed(path, first)));
        while (finds.size() > 10) {
            finds.removeFirst();
        }
        descent = Math.max(0, topY - first.y());
        stone = 0;
        path.clear();
        path.add(first);
    }

    /** @return null, solange es zu wenige versteckte Adern für eine Bewertung gibt */
    public Result result(long windowMillis, int minVeins, long now) {
        finds.removeIf(find -> now - find.time() > windowMillis);
        int veins = finds.size();
        int hidden = 0;
        int aimed = 0;
        int stones = 0;
        for (Find find : finds) {
            if (find.hidden()) {
                hidden++;
                stones += find.stone();
                if (find.aimed()) {
                    aimed++;
                }
            }
        }
        if (hidden < Math.max(1, minVeins)) {
            return null;
        }
        double average = (double) stones / hidden;
        // 80 oder mehr Steine pro Ader ist normal, 20 oder weniger extrem
        double scarcity = Math.max(0, Math.min(1, (80 - average) / 60));
        double score = scarcity * 50 + 35.0 * aimed / hidden + 15.0 * hidden / veins;
        return new Result((int) Math.round(score), veins, hidden, (int) Math.round(average), aimed, descent);
    }

    public void clear() {
        path.clear();
        mined.clear();
        knownOres.clear();
        finds.clear();
        last = null;
        stone = 0;
        descent = 0;
    }

    /** Ist der Spieler zum Erz abgebogen oder senkrecht darauf zu gegraben? */
    static boolean aimed(List<Point> path, Point ore) {
        int size = path.size();
        if (size >= 10) {
            Point start = path.get(size - 10);
            if (start.y() - ore.y() >= 5 && flat(start, ore) <= 2.5) {
                return true;
            }
        }
        for (int back : new int[]{8, 12, 20}) {
            if (size < back * 2) {
                break;
            }
            Point a = path.get(size - back * 2);
            Point b = path.get(size - back);
            double x1 = b.x() - a.x();
            double z1 = b.z() - a.z();
            double x2 = ore.x() - b.x();
            double z2 = ore.z() - b.z();
            double first = Math.hypot(x1, z1);
            double second = Math.hypot(x2, z2);
            if (first < 2 || second < 3) {
                continue;
            }
            double cos = (x1 * x2 + z1 * z2) / (first * second);
            if (cos < Math.cos(Math.toRadians(35))) {
                return true;
            }
        }
        return false;
    }

    private static double flat(Point a, Point b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    private static double distance(Point a, Point b) {
        return Math.sqrt(Math.pow(a.x() - b.x(), 2) + Math.pow(a.y() - b.y(), 2) + Math.pow(a.z() - b.z(), 2));
    }

    private static void limit(Set<Point> set, int max) {
        var iterator = set.iterator();
        while (set.size() > max && iterator.hasNext()) {
            iterator.next();
            iterator.remove();
        }
    }
}
