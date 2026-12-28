package cn.qingbo.remote;

import java.security.SecureRandom;

/** Confined to the handset main thread. All times use the handset elapsed time base. */
final class Session {
    static final long IDLE_MS = 24_000, MAX_AGE_MS = 2_500, HEARTBEAT_MS = 6_000;
    private final SecureRandom random = new SecureRandom();
    private String owner;
    private long ticket, seq, seen, armUntil, earliestStep;
    private int armedMode = Wire.NONE;

    boolean accept(String source, Wire.Frame message, long now) {
        if (source == null || message == null || message.ack()) return false;
        if (message.op == Wire.Op.HELLO) {
            reset();
            do { ticket = random.nextLong(); } while (ticket == 0);
            owner = source;
        } else {
            if (!valid(source, now) || message.ticket != ticket || message.sequence <= seq
                    || message.clock < now - MAX_AGE_MS || message.clock > now + 1000) return false;
            if (now - seen > HEARTBEAT_MS || now >= armUntil) disarm();
        }
        seq = message.sequence;
        seen = now;
        return true;
    }
    boolean valid(String peer, long now) {
        return ticket != 0 && owner.equals(peer) && now >= seen && now - seen <= IDLE_MS;
    }
    boolean connected(long now) { return ticket != 0 && now >= seen && now - seen <= 12_000; }
    long ticket() { return ticket; }
    void reset() { owner = null; ticket = seq = seen = 0; disarm(); }
    void disarm() { armedMode = Wire.NONE; armUntil = earliestStep = 0; }
    void arm(int mode, int minutes, int interval, long now) {
        armedMode = mode; armUntil = now + minutes * 60_000L; recordStep(now, interval);
    }
    void recordStep(long now, int interval) {
        earliestStep = now + Math.max(2500L, interval * 1000L - 550L);
    }
    boolean canStep(int mode, long now) { return mode == armedMode && armed(now) && now >= earliestStep; }
    boolean armed(long now) { return armedMode != Wire.NONE && now < armUntil && now - seen <= HEARTBEAT_MS; }
    int armedMode() { return armedMode; }
}
