package cn.qingbo.remote;

/** Local countdown. Each advance needs a new acknowledged request, never a catch-up burst. */
final class Rhythm {
    private long next, end;
    private int period;
    private boolean running;
    void arm(long now, int seconds, int minutes) {
        if (!Wire.interval(seconds) || minutes < 1 || minutes > 120) throw new IllegalArgumentException();
        running = true; period = seconds; end = now + minutes * 60000L; next = now + period * 1000L;
    }
    void clear() { running = false; next = end = 0; }
    void confirmed(long now) { if (running) next = now + period * 1000L; }
    boolean active() { return running; }
    boolean expired(long now) { return running && (now >= end || now - next > 3000); }
    boolean due(long now) { return running && !expired(now) && now >= next; }
    int period() { return period; }
    int left(long now) { return running ? (int) Math.max(0, (next - now + 999) / 1000L) : 0; }
    float progress(long now) { return running ? Math.min(1f, Math.max(0f, 1f - (next - now)/(period*1000f))) : 0; }
}
