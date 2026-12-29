package cn.qingbo.remote;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.function.Consumer;

final class Engine {
    static Engine of(Context app) {
        return ((HandsetApplication)app.getApplicationContext()).controls();
    }
    final Profile profile;
    final Handler main = new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final Session session = new Session();
    // An invitation never replaces the saved Bluetooth address or the paired Wear OS route.
    private String visitor;
    private long expires;
    void admit(String id,long deadline) {
        if(id==null||!id.startsWith("visit:")||deadline<=now()) throw new IllegalArgumentException();
        visitor=id;expires=deadline;reset();
    }
    void revoke(String id) {
        if(id!=null && id.equals(visitor)){visitor=null;expires=0;reset();}
    }
    boolean visiting(){return visitor!=null && now()<expires;}
    private boolean allowed(String source) {
        if(source==null)return false;
        if(visitor!=null)return visiting() && visitor.equals(source);
        if(!profile.enabled())return false;
        if(profile.classic())return !profile.address().isEmpty() && source.equals("bt:"+profile.address());
        return source.startsWith("wear:") && source.length()>5;
    }
    private long lastVolume,lastPlayTap;
    private String armedPackage="";
    Runnable listener;
    String issue = "";
    Engine(HandsetApplication c) { audio=c.getSystemService(AudioManager.class); profile = new Profile(c); }
    static long now() { return SystemClock.elapsedRealtime(); }
    void changed() { if (listener != null) listener.run(); }
    boolean online() { return (visiting() || (visitor==null && profile.enabled())) && session.connected(now()); }
    void disarm() { session.disarm();armedPackage=""; }
    boolean armedFor(String pkg){return !armedPackage.isEmpty()&&armedPackage.equals(pkg);}
    int armedMode() { return session.armed(now()) ? session.armedMode() : Wire.NONE; }
    void reset() { session.reset();armedPackage="";issue = ""; changed(); }
    void disconnected(String peer) {
        main.post(() -> { if (session.valid(peer, now())) reset(); });
    }

    void receive(String peer, byte[] data, Consumer<byte[]> send) {
        Wire.Frame request = Wire.parse(data);
        if (request == null || request.ack()) return;
        long received = now();
        main.post(() -> {
            if (now() - received > Session.MAX_AGE_MS) return;
            process(peer, request, send);
        });
    }
    private void process(String peer, Wire.Frame req, Consumer<byte[]> send) {
        if (!allowed(peer)) {
            reply(req, Wire.Status.OFF, Wire.NONE, 0, 0, send);
            return;
        }
        long time = now();
        boolean wasOnline = online();
        if (!session.accept(peer, req, time)) {
            reply(req, Wire.Status.EXPIRED, Wire.NONE, 0, 0, send);
            return;
        }
        if (!wasOnline || req.op == Wire.Op.HELLO) changed();
        long ticket = session.ticket();
        GestureService service = GestureService.instance;
        GestureService.Target target = service == null ? new GestureService.Target(Wire.Status.ACCESS) : service.inspect(profile);
        int active = target.mode;
        // Timer ownership includes the exact foreground app, even within the same mode.
        if (active != session.armedMode() || !armedFor(target.pkg)) disarm();
        if (req.op == Wire.Op.STOP) {
            disarm();
            reply(req, Wire.Status.OK, active, ticket, 0, send);
        } else if (req.op == Wire.Op.HELLO || req.op == Wire.Op.PING) {
            reply(req, target.status, active, ticket, 0, send);
        } else if (req.op == Wire.Op.INTERVAL) {
            disarm();
            profile.interval(req.mode, req.value);
            changed();
            reply(req, Wire.Status.OK, active, ticket, req.value, send);
        } else if (target.status != Wire.Status.OK || req.mode != active) {
            disarm();
            reply(req, target.status == Wire.Status.OK ? Wire.Status.WRONG : target.status, active, ticket, 0, send);
        } else if (req.op == Wire.Op.ARM) {
            session.arm(active, profile.rest(), profile.interval(active), time);
            armedPackage=target.pkg;
            reply(req, Wire.Status.OK, active, ticket, 0, send);
        } else if (req.op == Wire.Op.STEP && !session.canStep(active, time)) {
            disarm();
            reply(req, Wire.Status.HALTED, active, ticket, 0, send);
        } else if (req.op==Wire.Op.BACK) {
            disarm();
            reply(req,service.goBack(),active,ticket,0,send);
        } else if (req.op.isMotion()) {
            if ((req.op == Wire.Op.TOGGLE||req.op==Wire.Op.DOUBLE_TAP||req.op==Wire.Op.SWIPE_LEFT
                    ||req.op==Wire.Op.SWIPE_RIGHT) && active != Wire.VIDEO) {
                reply(req, Wire.Status.BAD, active, ticket, 0, send);
                return;
            }
            if(req.op==Wire.Op.DOUBLE_TAP && !target.practice && !Profile.VIDEO_PACKAGE.equals(target.pkg)
                    && !AppCatalog.DOUYIN_LITE.equals(target.pkg)){
                reply(req,Wire.Status.ONLY_DOUYIN,active,ticket,0,send);return;
            }
            // A second tap in quick succession can be interpreted as a like in a video feed.
            if (req.op == Wire.Op.TOGGLE || req.op==Wire.Op.DOUBLE_TAP) {
                if (lastPlayTap != 0 && time-lastPlayTap < 650) {
                    reply(req, Wire.Status.BUSY, active, ticket, 0, send);
                    return;
                }
                lastPlayTap=time;
            }
            if (req.op == Wire.Op.STEP) session.recordStep(time, profile.interval(active));
            else disarm();
            service.perform(target, profile.motion(active).stroke(req.op),req.op==Wire.Op.DOUBLE_TAP,result -> {
                if (ticket != session.ticket()) return;
                if (result != Wire.Status.OK) disarm();
                else if (!target.practice && (req.op==Wire.Op.NEXT||req.op==Wire.Op.PREVIOUS||req.op==Wire.Op.STEP)) profile.count(active);
                reply(req, result, active, ticket, 0, send);
            });
        } else if (req.op == Wire.Op.LOUDER || req.op == Wire.Op.SOFTER) {
            if (active != Wire.VIDEO) { reply(req, Wire.Status.BAD, active, ticket, 0, send); return; }
            if (time - lastVolume < 180) { reply(req, Wire.Status.BUSY, active, ticket, 0, send); return; }
            lastVolume = time;
            try {
                if (audio == null || audio.isVolumeFixed()) throw new IllegalStateException();
                int dir = req.op == Wire.Op.LOUDER ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0);
                int percent = Math.round(100f * audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                        / Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)));
                reply(req, Wire.Status.OK, active, ticket, percent, send);
            } catch (RuntimeException ignored) { reply(req, Wire.Status.REFUSED, active, ticket, 0, send); }
        } else reply(req, Wire.Status.BAD, active, ticket, 0, send);
    }
    private void reply(Wire.Frame request, Wire.Status status, int mode, long ticket, int value, Consumer<byte[]> send) {
        long time = now();
        send.accept(Wire.reply(request, status, mode, ticket != 0 && session.armed(time), profile.follow(),
                ticket, time, value, profile.interval(Wire.VIDEO), profile.interval(Wire.BOOK), profile.rest()).bytes());
    }
}
