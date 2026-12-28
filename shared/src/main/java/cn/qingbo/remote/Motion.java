package cn.qingbo.remote;

/** Dimensionless single-stroke gestures. The Android adapter maps these into a verified foreground window. */
final class Motion {
    static final int VERTICAL = 0, HORIZONTAL = 1, TAP = 2, VERTICAL_TAP = 3;
    final int method, distance, millis, line, margin;
    final boolean reversed;
    Motion(int method, int distance, int millis, int line, int margin, boolean reversed) {
        this.method = bound(method, 0, 3); this.distance = bound(distance, 25, 78);
        this.millis = bound(millis, 100, 550); this.line = bound(line, 25, 75);
        this.margin = bound(margin, 10, 30); this.reversed = reversed;
    }
    static int bound(int n, int min, int max) { return Math.min(max, Math.max(min, n)); }
    static final class Stroke {
        final float x1, y1, x2, y2;
        final int millis;
        Stroke(float x1, float y1, float x2, float y2, int millis) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2; this.millis = millis;
        }
        boolean tap() { return x1 == x2 && y1 == y2; }
    }
    Stroke stroke(Wire.Op op) {
        if (op == Wire.Op.TOGGLE || op==Wire.Op.DOUBLE_TAP) return new Stroke(.48f, .46f, .48f, .46f, 55);
        if (op == Wire.Op.SWIPE_LEFT) return new Stroke(.78f,.47f,.22f,.47f,225);
        if (op == Wire.Op.SWIPE_RIGHT) return new Stroke(.22f,.47f,.78f,.47f,225);
        if (op != Wire.Op.NEXT && op != Wire.Op.STEP && op != Wire.Op.PREVIOUS) {
            throw new IllegalArgumentException("No gesture for " + op);
        }
        boolean next = (op != Wire.Op.PREVIOUS) ^ reversed;
        float p = line * .01f;
        if (method == TAP || method == VERTICAL_TAP) {
            float edge = next ? 1f - margin * .01f : margin * .01f;
            return method == TAP ? new Stroke(edge, p, edge, p, 55) : new Stroke(p, edge, p, edge, 55);
        }
        float delta = distance * .005f * (next ? 1f : -1f);
        float from = .5f + delta, to = .5f - delta;
        return method == VERTICAL ? new Stroke(p, from, p, to, millis) : new Stroke(from, p, to, p, millis);
    }
}
