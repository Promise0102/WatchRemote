package cn.qingbo.remote;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.UUID;

/** A fixed size record. Never transfer text, coordinates or application identifiers. */
public final class Wire {
    private Wire() {}
    public static final String TO_PHONE = "/qingbo/v1/control";
    public static final String TO_WATCH = "/qingbo/v1/result";
    public static final String CAPABILITY = "qingbo_handset_v1";
    public static final UUID SERVICE = UUID.fromString("7dbf8a74-69fa-4b7c-9598-f96112aac901");
    public static final int LENGTH = 48;
    private static final int MAGIC = 0x51420101;
    public static final int VIDEO = 0, BOOK = 1, NONE = 2;
    public static final int MIN_SECONDS = 3, MAX_SECONDS = 120;
    public static final int ACK = 1, ARMED = 2, FOLLOW = 4;
    public enum Op {
        HELLO, PING, NEXT, PREVIOUS, TOGGLE, LOUDER, SOFTER, ARM, STEP, STOP, INTERVAL,
        SWIPE_LEFT, SWIPE_RIGHT, DOUBLE_TAP, BACK;
        public boolean isMotion() { return this == NEXT || this == PREVIOUS || this == TOGGLE || this == STEP
                || this == SWIPE_LEFT || this == SWIPE_RIGHT || this == DOUBLE_TAP; }
        public boolean isControl() { return isMotion() || this == LOUDER || this == SOFTER || this == ARM || this == BACK; }
    }
    public enum Status {
        OK("已连接"), OFF("手机未开接收"), ACCESS("请开启无障碍"), LOCKED("请解锁手机"),
        OUTSIDE("请打开目标应用"), WRONG("请切换模式"), BUSY("操作太快了"), REFUSED("手势未完成"),
        EXPIRED("请重新连接"), HALTED("已停止自动"), OBSCURED("请全屏显示应用"), BAD("不支持此操作"),
        ONLY_DOUYIN("双击仅限抖音");
        public final String label;
        Status(String label) { this.label = label; }
    }
    public static final class Frame {
        public final Op op;
        public final Status status;
        public final int mode, flags, value, videoSeconds, bookSeconds, restMinutes;
        public final long ticket, sequence, clock;
        private Frame(Op op, Status status, int mode, int flags, long ticket, long sequence, long clock,
                      int value, int videoSeconds, int bookSeconds, int restMinutes) {
            this.op = op; this.status = status; this.mode = mode; this.flags = flags;
            this.ticket = ticket; this.sequence = sequence; this.clock = clock;
            this.value = value; this.videoSeconds = videoSeconds; this.bookSeconds = bookSeconds;
            this.restMinutes = restMinutes;
        }
        public boolean ack() { return (flags & ACK) != 0; }
        public boolean armed() { return (flags & ARMED) != 0; }
        public boolean follow() { return (flags & FOLLOW) != 0; }
        public byte[] bytes() {
            return ByteBuffer.allocate(LENGTH).order(ByteOrder.BIG_ENDIAN).putInt(MAGIC)
                    .put((byte) op.ordinal()).put((byte) status.ordinal()).put((byte) mode).put((byte) flags)
                    .putLong(ticket).putLong(sequence).putLong(clock).putInt(value)
                    .putInt(videoSeconds).putInt(bookSeconds).putInt(restMinutes).array();
        }
    }
    public static Frame request(Op op, int mode, long ticket, long sequence, long phoneTime, int value) {
        return new Frame(op, Status.OK, mode, 0, ticket, sequence, phoneTime, value, 0, 0, 0);
    }
    public static Frame reply(Frame req, Status status, int activeMode, boolean armed, boolean follow, long ticket,
                              long now, int value, int video, int book, int rest) {
        return new Frame(req.op, status, activeMode, ACK | (armed ? ARMED : 0) | (follow ? FOLLOW : 0),
                ticket, req.sequence, now, value, video, book, rest);
    }
    public static Frame parse(byte[] data) {
        if (data == null || data.length != LENGTH) return null;
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
        if (b.getInt() != MAGIC) return null;
        int op = b.get() & 255, status = b.get() & 255, mode = b.get() & 255, flags = b.get() & 255;
        if (op >= Op.values().length || status >= Status.values().length || mode > NONE || flags > 7) return null;
        long ticket = b.getLong(), sequence = b.getLong(), clock = b.getLong();
        int value = b.getInt(), video = b.getInt(), book = b.getInt(), rest = b.getInt();
        if (sequence <= 0 || clock < 0) return null;
        if ((flags & ACK) == 0) {
            if (flags != 0 || mode == NONE || status != 0 || video != 0 || book != 0 || rest != 0) return null;
            if (op == Op.INTERVAL.ordinal() ? !interval(value) : value != 0) return null;
            if ((op == Op.HELLO.ordinal()) != (ticket == 0)) return null;
        } else if (!interval(video) || !interval(book) || rest < 1 || rest > 120) return null;
        return new Frame(Op.values()[op], Status.values()[status], mode, flags, ticket, sequence, clock,
                value, video, book, rest);
    }
    public static boolean interval(int seconds) { return seconds >= MIN_SECONDS && seconds <= MAX_SECONDS; }
}
