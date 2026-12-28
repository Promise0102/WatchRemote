package cn.qingbo.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.ThreadLocalRandom;

final class WatchLink implements Transport.Listener {
    interface Factory { Transport build(Context c,Transport.Listener l); }
    private final boolean useBluetooth;
    private final Factory factory;
    interface Display {
        void redraw();
        void feedback(String text, boolean error, boolean vibration);
    }
    final SharedPreferences prefs;
    final Rhythm rhythm = new Rhythm();
    private final Context context;
    private final Display display;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Transport route;
    private Wire.Frame pending;
    private long sequence = ThreadLocalRandom.current().nextLong(1, 1L << 55);
    private long ticket, offset, sent, lastReply, attempt, retryAt,disarmAt;
    private int failures, activeMode = Wire.NONE;
    private boolean running, cancelledArm;
    private boolean second,selecting,localConfirmed;
    private String comparison="";
    private long compareUntil;
    private int joining;
    private android.bluetooth.BluetoothDevice selected;
    private final int[] seconds = {12, 25};
    int mode, rest = 20;
    String problem = "";
    Wire.Status status = Wire.Status.OFF;

    WatchLink(Context c, Display d, boolean classic) {this(c,d,classic,null);}
    WatchLink(Context c, Display d, boolean classic, Factory factory) {
        this.factory=factory;
        this.useBluetooth=classic;
        context = c.getApplicationContext();
        display = d;
        prefs = c.getSharedPreferences("dial", Context.MODE_PRIVATE);
        // Preserve the explicitly selected slot across process recreation, even while offline.
        second = prefs.getBoolean("second",false);
        mode = prefs.getInt("mode", Wire.VIDEO) == Wire.BOOK ? Wire.BOOK : Wire.VIDEO;
        seconds[0] = prefs.getInt("video", 12); seconds[1] = prefs.getInt("book", 25);
    }
    boolean classic() { return useBluetooth; }
    boolean second(){return second;}
    int slot(){return second?2:1;}
    boolean choosing(){return selecting;}
    boolean waiting(){return !comparison.isEmpty();}
    boolean confirmed(){return localConfirmed;}
    String compareCode(){return comparison;}
    int invitation(){return joining;}
    void compare(String code){
        if(comparison.isEmpty()||!comparison.equals(code)||localConfirmed||now()>compareUntil
                ||!(route instanceof VisitClient))return;
        localConfirmed=true;
        ((VisitClient)route).confirm();display.redraw();
    }
    void chooseSecond(){
        prefs.edit().putBoolean("second",true).apply();
        selecting=true;
        shut();selected=null;joining=0;
        second=true;problem="请选择手机 2";
        display.redraw();
    }
    void join(android.bluetooth.BluetoothDevice target,int id){
        if(id<1000||id>9999)return;
        prefs.edit().putBoolean("second",true).apply();
        selecting=false;second=true;
        joining=id;selected=target;
        reconnect();
    }
    void returnToMain(){
        second=false;selecting=false;selected=null;joining=0;
        prefs.edit().putBoolean("second",false).apply();reconnect();
    }
    void removeSecond(){
        shut();LinkVault.forget(context);returnToMain();
    }
    void cancelChoice(){
        shut();selecting=false;selected=null;joining=0;retryAt=Long.MAX_VALUE;
        problem="未连接手机 2";display.redraw();
    }
    boolean online() { return ticket != 0 && route != null; }
    boolean working() { return pending != null && pending.op != Wire.Op.PING && pending.op != Wire.Op.HELLO; }
    boolean auto() { return rhythm.active(); }
    boolean timerPending(){return pending!=null&&(pending.op==Wire.Op.ARM||pending.op==Wire.Op.STEP);}
    boolean interruptTimer(){
        if(!auto()&&!timerPending())return false;
        cancelledArm=true;rhythm.clear();disarmAt=now()+1000;display.redraw();return true;
    }
    int interval() { return seconds[mode]; }
    int left() { return rhythm.left(now()); }
    float progress() { return rhythm.progress(now()); }
    String state() {
        if (online()) return status == Wire.Status.OK && activeMode != Wire.NONE && activeMode != mode
                ? Wire.Status.WRONG.label : status.label;
        return problem.isEmpty() ? "正在连接" : problem;
    }
    static long now() { return SystemClock.elapsedRealtime(); }

    void resume() {
        if (running) return;
        running = true;
        reconnect();
        ui.postDelayed(pulse, 200);
    }
    void pause() {
        running = false;
        ui.removeCallbacks(pulse);
        shut();selected=null;joining=0;selecting=false;
    }
    void reconnect() {
        shut();
        problem = "";
        failures = 0;
        if (running) connect();
    }
    private void shut() {
        rhythm.clear(); ticket = 0; pending = null; activeMode = Wire.NONE; cancelledArm = false;disarmAt=0;
        comparison="";compareUntil=0;localConfirmed=false;
        if (route != null) route.close();
        route = null;
    }
    private void connect() {
        attempt = now();
        if(selecting)return;
        if(second){
            int id=selected!=null?joining:LinkVault.number(context);
            if(id==0){problem="请选择手机 2";retryAt=Long.MAX_VALUE;display.redraw();return;}
            joining=id;
            route=new VisitClient(context,this,selected,id,(client,code)->{
                if(client!=route||!running||!second)return;
                comparison=code;compareUntil=now()+VisitFrames.INVITE;display.redraw();
            });
        } else route = factory != null ? factory.build(context,this) : classic() ? new Transport.Classic(context, this, prefs.getString("peer", ""))
                : new Transport.Wear(context, this);
        route.open();
        display.redraw();
    }
    void setMode(int value) {
        if (value == mode || value < 0 || value > 1) return;
        stopAuto(false);
        mode = value;
        prefs.edit().putInt("mode", mode).apply();
        display.redraw();
    }
    @Override public void failed(Transport source, String message) {
        if (source != route || !running) return;
        boolean lost = online();
        shut();
        problem = message;
        failures++;
        retryAt = now() + Math.min(15000, failures * 2500L);
        if(second){
            selected=null;
            retryAt=LinkVault.remembered(context)?now()+Math.min(18000,6000L*failures):Long.MAX_VALUE;
        }
        if (lost) display.feedback("连接已中断", true, true);
        display.redraw();
    }
    @Override public void connected(Transport source) {
        if (source != route || !running)return;
        if(second){
            selected=null;comparison="";localConfirmed=false;
            prefs.edit().putBoolean("second",true).apply();
        }
        send(Wire.Op.HELLO, 0);
    }
    private void send(Wire.Op op, int value) {
        if(op!=Wire.Op.PING&&op!=Wire.Op.LOUDER&&op!=Wire.Op.SOFTER)disarmAt=0;
        sent = now();
        pending = Wire.request(op, mode, ticket, ++sequence, ticket == 0 ? 0 : Math.max(0, sent + offset), value);
        route.send(pending.bytes());
        if (op != Wire.Op.PING) display.redraw();
    }
    void command(Wire.Op op) { command(op,0); }
    void command(Wire.Op op, int value) {
        if (!online()) { display.feedback(state(), true, true); return; }
        if (working()) {
            if(op.isMotion() || op==Wire.Op.BACK)interruptTimer();
            display.feedback("等待手机响应", false, false);return;
        }
        if (op == Wire.Op.INTERVAL && !Wire.interval(value)) return;
        if (op == Wire.Op.ARM || op == Wire.Op.INTERVAL || op.isMotion() || op==Wire.Op.BACK) {
            rhythm.clear();
            cancelledArm = false;
        }
        send(op, value);
    }
    void toggleAuto() {
        if (auto() || (pending != null && pending.op == Wire.Op.ARM)) stopAuto(true);
        else command(Wire.Op.ARM);
    }
    void stopAuto(boolean feedback) {
        boolean was = auto() || (pending != null && pending.op == Wire.Op.ARM);
        if (!was) return;
        cancelledArm = true;
        rhythm.clear();
        if (online() && !working()) send(Wire.Op.STOP, 0);
        if (feedback) display.feedback("已停止自动", false, true);
        display.redraw();
    }
    @Override public void bytes(Transport source, byte[] data) {
        if (route != source || !running || pending == null) return;
        Wire.Frame f = Wire.parse(data);
        if (f == null || !f.ack() || f.sequence != pending.sequence || f.op != pending.op) return;
        Wire.Frame req = pending;
        pending = null;
        long time = now();
        if (f.status == Wire.Status.OFF || f.status == Wire.Status.EXPIRED || f.ticket == 0) {
            failed(source, f.status == Wire.Status.OFF ? "手机未开接收" : "会话已过期");
            return;
        }
        if (f.op != Wire.Op.HELLO && f.ticket != ticket) { failed(source, "需要重新连接"); return; }
        lastReply = time; ticket = f.ticket; failures = 0; problem = "";
        if (f.op == Wire.Op.PING || f.op == Wire.Op.HELLO) offset = f.clock - time;
        boolean changed = seconds[0] != f.videoSeconds || seconds[1] != f.bookSeconds;
        seconds[0] = f.videoSeconds; seconds[1] = f.bookSeconds; rest = f.restMinutes;
        if (changed) prefs.edit().putInt("video", seconds[0]).putInt("book", seconds[1]).apply();
        status = f.status;
        if (auto() && (!f.armed() || f.status != Wire.Status.OK || f.mode != mode || interval() != rhythm.period())) {
            rhythm.clear();
            display.feedback("自动已停止", true, true);
        }
        if (f.follow() && f.mode != Wire.NONE && (f.mode != activeMode || f.status == Wire.Status.WRONG)) {
            mode = f.mode;
            prefs.edit().putInt("mode", mode).apply();
        }
        activeMode = f.mode;
        if (f.op == Wire.Op.HELLO || f.op == Wire.Op.PING) {
            display.redraw();
            return;
        }
        if (f.status != Wire.Status.OK) {
            display.feedback(f.status.label, true, true);
        } else {
            switch (f.op) {
                case ARM:
                    if (f.armed() && !cancelledArm && req.mode == mode) {
                        rhythm.arm(time, interval(), rest);
                        display.feedback("每 " + interval() + " 秒", false, true);
                    } else if (online()) send(Wire.Op.STOP, 0);
                    break;
                case STEP:
                    if (auto()) rhythm.confirmed(time);
                    break;
                case INTERVAL: display.feedback("间隔 " + f.value + " 秒", false, true); break;
                case NEXT: display.feedback(req.mode == Wire.BOOK ? "下一页" : "下一条", false, true); break;
                case PREVIOUS: display.feedback(req.mode == Wire.BOOK ? "上一页" : "上一条", false, true); break;
                case TOGGLE: display.feedback("播放 / 暂停", false, true); break;
                case SWIPE_LEFT: display.feedback("向左滑",false,true);break;
                case SWIPE_RIGHT: display.feedback("向右滑",false,true);break;
                case DOUBLE_TAP: display.feedback("已双击",false,true);break;
                case BACK: display.feedback("已返回",false,true);break;
                case LOUDER: case SOFTER: display.feedback("音量 " + f.value + "%", false, true); break;
                default: break;
            }
        }
        display.redraw();
    }
    private final Runnable pulse = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long time = now();
            if(selecting){
                // A new selection suspends the previous route. Never retry the other phone.
            } else if(waiting()) {
                if(time>compareUntil)failed(route,"邀请已过期");
            } else if (route == null) {
                if (time >= retryAt) connect();
            } else if (pending != null && time - sent > (pending.op == Wire.Op.HELLO ? 5500 : 3200)) {
                failed(route, "手机未响应");
            } else if (ticket == 0 && time - attempt > (second ? 44000 : 13000)) {
                failed(route, "连接超时");
            } else if (online()) {
                if (auto() && rhythm.expired(time)) stopAuto(true);
                if (pending == null) {
                    if(disarmAt!=0 && time>=disarmAt)send(Wire.Op.STOP,0);
                    else if (auto() && rhythm.due(time)) send(Wire.Op.STEP, 0);
                    else if (time - lastReply >= (auto() ? 1700 : 5000)) send(Wire.Op.PING, 0);
                }
                if (auto()) display.redraw();
            }
            ui.postDelayed(this, auto() ? 100 : 350);
        }
    };
}
