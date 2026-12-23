package com.sourceandroid;

/** Time-based angular velocity integration. All calibration is in device axes (rad/s). */
final class GyroMotion {
    private static final double COUNTS_PER_RADIAN = 20.0 * 180.0 / Math.PI;
    private final float gainX, gainY, biasX, biasY, zone;
    private long last;
    private int previousRotation = -1;
    private double smoothX, smoothY, tailX, tailY;
    int dx, dy;

    GyroMotion(float gainX, float gainY, float biasX, float biasY, float zone) {
        this.gainX = gainX;
        this.gainY = gainY;
        this.biasX = biasX;
        this.biasY = biasY;
        this.zone = zone;
    }

    void reset() {
        last = 0;
        previousRotation = -1;
        dx = dy = 0;
        smoothX = smoothY = tailX = tailY = 0;
    }

    private double damp(double speed) {
        return Math.copySign(Math.max(0, Math.abs(speed) - zone), speed);
    }

    void sample(long time, float x, float y, int rotation, boolean enabled) {
        dx = dy = 0;
        if (!enabled || time <= 0 || !Float.isFinite(x) || !Float.isFinite(y)
                || rotation < 0 || rotation > 3) {
            reset();
            return;
        }
        long dt = time - last;
        if (previousRotation != rotation || dt <= 0 || dt > 50000000L) {
            reset();
            previousRotation = rotation;
            last = time;
            return;
        }
        last = time;
        x -= biasX;
        y -= biasY;
        // Android axes do not rotate with the display. Remap to right and up.
        double right = rotation == 0 ? x : rotation == 1 ? -y : rotation == 2 ? -x : y;
        double up = rotation == 0 ? y : rotation == 1 ? x : rotation == 2 ? -y : -x;
        double a = 1 - Math.exp(-dt / 8500000.0);
        smoothX += a * (damp(-up) - smoothX);
        smoothY += a * (damp(-right) - smoothY);
        double scale = dt * 1.0e-9 * COUNTS_PER_RADIAN;
        tailX += clamp(smoothX * gainX * scale);
        tailY += clamp(smoothY * gainY * scale);
        dx = (int) Math.rint(tailX);
        dy = (int) Math.rint(tailY);
        tailX -= dx;
        tailY -= dy;
    }

    private static double clamp(double v) { return Math.max(-240, Math.min(240, v)); }

    static final class Hold {
        private int ids;
        void down(int id, boolean hit) {
            if (id < 0 || id > 31) return;
            up(id);
            if (hit) ids |= 1 << id;
        }
        void up(int id) { if (id >= 0 && id <= 31) ids &= ~(1 << id); }
        void clear() { ids = 0; }
        boolean active() { return ids != 0; }
    }

    static final class Calibration {
        private long start, last;
        int count;
        double x, y;
        void add(long time, float vx, float vy, float vz) {
            if (time <= last || time-last > 150000000L) count = 0;
            last = time;
            if (!(vx*vx+vy*vy+vz*vz < 0.0025f)
                    || (count > 5 && (Math.abs(vx-x)>0.018 || Math.abs(vy-y)>0.018))) {
                count = 0;
                return;
            }
            if (count == 0) start = time;
            count++;
            x += (vx-x)/count;
            y += (vy-y)/count;
        }
        boolean ready() { return count >= 40 && last-start >= 1500000000L; }
    }
}
