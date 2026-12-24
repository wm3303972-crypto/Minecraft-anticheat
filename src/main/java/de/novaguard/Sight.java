package de.novaguard;

/** Läuft Block für Block eine Sichtlinie ab. */
public final class Sight {

    public interface Wall {
        boolean at(int x, int y, int z);
    }

    private Sight() {
    }

    /** @return true, wenn zwischen Start und Ziel kein undurchsichtiger Block liegt */
    public static boolean clear(double x0, double y0, double z0, double x1, double y1, double z1, Wall wall) {
        int x = (int) Math.floor(x0);
        int y = (int) Math.floor(y0);
        int z = (int) Math.floor(z0);
        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        int stepX = (int) Math.signum(dx);
        int stepY = (int) Math.signum(dy);
        int stepZ = (int) Math.signum(dz);
        // Anteil der Strecke (0..1) bis zur nächsten Blockgrenze
        double nextX = stepX == 0 ? Double.MAX_VALUE : (stepX > 0 ? x + 1 - x0 : x0 - x) / Math.abs(dx);
        double nextY = stepY == 0 ? Double.MAX_VALUE : (stepY > 0 ? y + 1 - y0 : y0 - y) / Math.abs(dy);
        double nextZ = stepZ == 0 ? Double.MAX_VALUE : (stepZ > 0 ? z + 1 - z0 : z0 - z) / Math.abs(dz);

        while (Math.min(nextX, Math.min(nextY, nextZ)) <= 1.0) {
            if (nextX <= nextY && nextX <= nextZ) {
                x += stepX;
                nextX += 1 / Math.abs(dx);
            } else if (nextY <= nextZ) {
                y += stepY;
                nextY += 1 / Math.abs(dy);
            } else {
                z += stepZ;
                nextZ += 1 / Math.abs(dz);
            }
            if (wall.at(x, y, z)) {
                return false;
            }
        }
        return true;
    }
}
