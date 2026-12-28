package cn.qingbo.remote;

/** Two opposite angular impulses around the chosen wrist axis, with a return and a refractory period. */
final class TwistDetector {
    private long last, start, cooldown, still;
    private int dir;
    private float angle, peak;
    void reset() { last = start = cooldown = still = 0; clear(); }
    private void clear() { dir = 0; angle = peak = 0; }
    int update(long nanos, float speed, float cross) {
        long ms = nanos / 1_000_000L, dt = ms - last;
        last = ms;
        if (dt <= 0 || dt > 100 || !Float.isFinite(speed) || !Float.isFinite(cross)) {
            clear(); still = ms; return 0;
        }
        if (ms < cooldown) return 0;
        if (dir == 0) {
            if (Math.abs(speed) < 1.0f && cross < 1.5f) { if (still == 0) still = ms; return 0; }
            if (Math.abs(speed) < 2.4f || Math.abs(speed) < cross * 1.4f) {
                if (cross > 2.7f) still = 0;
                return 0;
            }
            if (still == 0 || ms - still < 250) { still = 0; return 0; }
            start = ms; dir = speed > 0 ? 1 : -1;
        }
        angle += dir * speed * dt * .001f;
        peak = Math.max(peak,angle);
        if (ms - start > 680 || cross > 5.5f || peak > 1.7f || angle < -.26f) {
            clear(); still = 0; cooldown = ms + 300; return 0;
        }
        if (peak >= .43f && angle < peak * .35f && dir * speed < -1.1f && ms - start >= 125) {
            int event = dir;
            clear(); still = 0; cooldown = ms + 900; return event;
        }
        return 0;
    }
}
