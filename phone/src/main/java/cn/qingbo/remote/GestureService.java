package cn.qingbo.remote;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;
import java.util.function.Consumer;

/** Reads just the package on the active root. No text, view traversal, screenshots or persistence. */
public final class GestureService extends AccessibilityService {
    static GestureService instance;
    private boolean registered;
    private long lastEnd;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private Attempt active;

    /** A late framework callback must never complete or clear a newer gesture. */
    private final class Attempt extends GestureResultCallback implements Runnable {
        final Consumer<Wire.Status> done;
        Attempt(Consumer<Wire.Status> done) { this.done=done; }
        @Override public void onCompleted(GestureDescription g) { finish(Wire.Status.OK); }
        @Override public void onCancelled(GestureDescription g) { finish(Wire.Status.REFUSED); }
        @Override public void run() { finish(Wire.Status.REFUSED); }
        void finish(Wire.Status status) {
            if (active != this) return;
            active=null;
            ui.removeCallbacks(this);
            lastEnd=SystemClock.elapsedRealtime();
            done.accept(status);
        }
    }
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { Engine.of(c).disarm(); }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        if (!registered) {
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screen, f);
            registered = true;
        }
        Engine.of(this).changed();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        Engine e = Engine.of(this);
        if (event == null || e.armedMode() == Wire.NONE) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkg = event.getPackageName();
            if (pkg == null || (!pkg.toString().equals(e.profile.target(e.armedMode()))
                    && !(pkg.toString().equals(getPackageName()) && PracticeActivity.activeMode == e.armedMode()))) {
                e.disarm();
                return;
            }
        }
        if (inspect(e.profile).mode != e.armedMode()) e.disarm();
    }
    @Override public void onInterrupt() { Engine.of(this).disarm(); }
    @Override public boolean onUnbind(Intent i) { detach(); return super.onUnbind(i); }
    @Override public void onDestroy() { detach(); super.onDestroy(); }
    private void detach() {
        if(active!=null) active.finish(Wire.Status.REFUSED);
        if (instance == this) {
            instance = null;
            Engine.of(this).disarm();
            Engine.of(this).changed();
        }
        if (registered) { unregisterReceiver(screen); registered = false; }
    }
    static final class Target {
        final Wire.Status status;
        final int mode;
        final Rect area;
        final boolean practice;
        Target(Wire.Status status) { this(status, Wire.NONE, new Rect(), false); }
        Target(Wire.Status status, int mode, Rect area, boolean practice) {
            this.status = status; this.mode = mode; this.area = area; this.practice = practice;
        }
    }
    @SuppressWarnings("deprecation")
    Target inspect(Profile profile) {
        PowerManager power = getSystemService(PowerManager.class);
        KeyguardManager lock = getSystemService(KeyguardManager.class);
        if (power == null || lock == null || !power.isInteractive() || lock.isKeyguardLocked()) {
            return new Target(Wire.Status.LOCKED);
        }
        AccessibilityNodeInfo root = null;
        List<AccessibilityWindowInfo> windows = null;
        try {
            root = getRootInActiveWindow();
            if (root == null || root.getPackageName() == null) return new Target(Wire.Status.OUTSIDE);
            String pkg = root.getPackageName().toString();
            boolean own = pkg.equals(getPackageName());
            int mode = own ? PracticeActivity.activeMode : profile.active(pkg);
            if (mode == Wire.NONE) return new Target(Wire.Status.OUTSIDE);
            Rect screenBounds = displayBounds();
            if (screenBounds.isEmpty()) return new Target(Wire.Status.OBSCURED);
            windows = getWindows();
            Rect frame = new Rect();
            AccessibilityWindowInfo focus = null;
            for (AccessibilityWindowInfo w : windows) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION && w.isActive()
                        && w.isFocused() && w.getId() == root.getWindowId()) { focus = w; break; }
            }
            if (focus == null || (Build.VERSION.SDK_INT >= 30 && focus.getDisplayId() != Display.DEFAULT_DISPLAY)) {
                return new Target(Wire.Status.OBSCURED);
            }
            focus.getBoundsInScreen(frame);
            if (!frame.intersect(screenBounds) || frame.width() < screenBounds.width() * .82f
                    || frame.height() < screenBounds.height() * .76f) return new Target(Wire.Status.OBSCURED);
            Rect inner = new Rect(frame);
            inner.inset((int)(frame.width() * .08f), (int)(frame.height() * .09f));
            Rect cover = new Rect();
            for (AccessibilityWindowInfo w : windows) {
                if (w.getLayer() <= focus.getLayer()) continue;
                w.getBoundsInScreen(cover);
                if (Rect.intersects(inner, cover)) return new Target(Wire.Status.OBSCURED);
            }
            // Keep practice strokes clear of the close button and local test control.
            if (own) frame.inset(0,Math.round(frame.height()*.16f));
            return new Target(Wire.Status.OK, mode, frame, own);
        } catch (RuntimeException ignored) {
            return new Target(Wire.Status.OBSCURED);
        } finally {
            if (root != null) root.recycle();
            if (windows != null) for (AccessibilityWindowInfo w : windows) w.recycle();
        }
    }

    @SuppressWarnings("deprecation")
    private Rect displayBounds() {
        // A service context can return empty maximum metrics before a display is attached.
        // Fall back to the size of the physical default display, never to the app window itself.
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                WindowManager manager = getSystemService(WindowManager.class);
                if (manager != null) {
                    Rect bounds = manager.getMaximumWindowMetrics().getBounds();
                    if (!bounds.isEmpty()) return new Rect(bounds);
                }
            } catch (RuntimeException ignored) {}
        }
        android.hardware.display.DisplayManager manager = getSystemService(android.hardware.display.DisplayManager.class);
        Display display = manager == null ? null : manager.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return new Rect();
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        return new Rect(0,0,metrics.widthPixels,metrics.heightPixels);
    }

    void perform(Target target, Motion.Stroke stroke, Consumer<Wire.Status> done) {
        perform(target,stroke,false,done);
    }
    void perform(Target target, Motion.Stroke stroke, boolean twice,Consumer<Wire.Status> done) {
        if (active!=null || (lastEnd!=0 && SystemClock.elapsedRealtime() - lastEnd < 90)) {
            done.accept(Wire.Status.BUSY);
            return;
        }
        Rect r = target.area;
        Path path = new Path();
        path.moveTo(r.left + r.width()*stroke.x1, r.top + r.height()*stroke.y1);
        if (!stroke.tap()) path.lineTo(r.left + r.width()*stroke.x2, r.top + r.height()*stroke.y2);
        GestureDescription.Builder builder=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path,0,stroke.millis));
        if(twice)builder.addStroke(new GestureDescription.StrokeDescription(path,145,stroke.millis));
        GestureDescription gesture=builder.build();
        Attempt attempt=new Attempt(done); active=attempt;
        ui.postDelayed(attempt,stroke.millis+1500+(twice?145:0));
        try {
            if (dispatchGesture(gesture,attempt,ui)) return;
        } catch (RuntimeException ignored) {}
        attempt.finish(Wire.Status.REFUSED);
    }
    Wire.Status goBack(){
        if(active!=null || (lastEnd!=0 && SystemClock.elapsedRealtime()-lastEnd<200))return Wire.Status.BUSY;
        try {
            boolean sent=performGlobalAction(GLOBAL_ACTION_BACK);
            lastEnd=SystemClock.elapsedRealtime();
            return sent?Wire.Status.OK:Wire.Status.REFUSED;
        }catch(RuntimeException ex){return Wire.Status.REFUSED;}
    }
}
