package cn.qingbo.remote;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.PathMeasure;
import android.graphics.Rect;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAccessibilityService;
import org.robolectric.shadows.ShadowAccessibilityWindowInfo;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/**
 * Client timer -> serialized frames -> handset session -> foreground/lock check ->
 * Android GestureDescription -> explicit framework callback -> serialized ack -> watch feedback.
 * Only the physical link, Android foreground window and OS gesture delivery are substituted.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="zh-rCN-w412dp-h860dp-xhdpi",shadows=LinkIntegrationTest.WindowDriver.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LinkIntegrationTest {
    private Context app;
    private GestureService service;
    private WindowDriver windows;
    private Engine engine;
    private WatchLink link;
    private Loop route;
    private String last;
    private int reactions;
    private ShadowLooper ui;

    @Implements(AccessibilityService.class)
    public static class WindowDriver extends ShadowAccessibilityService {
        String pkg=Profile.VIDEO_PACKAGE;
        Rect bounds;
        boolean covered,small,external,unfocused;
        @Implementation protected AccessibilityNodeInfo getRootInActiveWindow() {
            if (pkg==null) return null;
            AccessibilityNodeInfo node=AccessibilityNodeInfo.obtain();
            node.setPackageName(pkg);
            AccessibilityWindowInfo win=window(false);
            Shadows.shadowOf(node).setAccessibilityWindowInfo(win);
            return node;
        }
        private AccessibilityWindowInfo window(boolean overlay) {
            AccessibilityWindowInfo w=AccessibilityWindowInfo.obtain();
            ShadowAccessibilityWindowInfo info=Shadows.shadowOf(w);
            info.setType(overlay?AccessibilityWindowInfo.TYPE_SYSTEM:AccessibilityWindowInfo.TYPE_APPLICATION);
            info.setId(overlay?82:81);info.setLayer(overlay?4:2);info.setActive(!overlay);
            info.setFocused(!unfocused&&!overlay);
            Rect area=new Rect(bounds);
            if(small)area.right=area.width()/2;
            if(overlay) area.top=area.height()/2;
            info.setBoundsInScreen(area);
            ReflectionHelpers.callInstanceMethod(w,"setDisplayId",ReflectionHelpers.ClassParameter.from(int.class,external?2:Display.DEFAULT_DISPLAY));
            return w;
        }
        @Implementation @Override protected List<AccessibilityWindowInfo> getWindows() {
            ArrayList<AccessibilityWindowInfo> ws=new ArrayList<>();ws.add(window(false));
            if(covered)ws.add(window(true));
            return ws;
        }
    }
    private final class Loop extends Transport {
        byte[] lastRequest;
        boolean drop;
        final String source;
        Loop(Context c,Listener l,String peer){super(c,l);this.source=peer;}
        @Override void open(){listener.connected(this);}
        @Override void send(byte[] data) {
            lastRequest=data.clone();
            if(drop)return;
            engine.receive(source,lastRequest,ack->{if(!closed)listener.bytes(this,ack.clone());});
        }
        @Override void close(){closed=true;}
    }
    @Before public void setup() {
        app=RuntimeEnvironment.getApplication();ui=Shadows.shadowOf(Looper.getMainLooper());
        engine=Engine.of(app);engine.reset();engine.profile.prefs.edit().clear().putBoolean("enabled",true).apply();
        app.getSharedPreferences("dial",0).edit().clear().apply();
        service=Robolectric.buildService(GestureService.class).create().get();
        service.onServiceConnected();windows=Shadow.extract(service);
        android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();
        service.getSystemService(android.hardware.display.DisplayManager.class)
                .getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics);
        windows.bounds=new Rect(0,0,metrics.widthPixels,metrics.heightPixels);
        windows.setCanDispatchGestures(true);
        Shadows.shadowOf(service.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        Shadows.shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(true);
        ui.idleFor(Duration.ofMillis(800));
    }
    private void start(String peer) {
        link=new WatchLink(app,new WatchLink.Display() {
            @Override public void redraw(){}
            @Override public void feedback(String text,boolean error,boolean vibe){last=text;reactions++;}
        },peer.startsWith("bt:"),(c,l)->{route=new Loop(c,l,peer);return route;});
        link.resume();ui.idle();
    }
    private void start() {start("wear:one");assertTrue(link.state(),link.online());}
    private List<ShadowAccessibilityService.GestureDispatch> dispatched(){return windows.getGesturesDispatched();}
    private void complete(int index,boolean success) {
        ShadowAccessibilityService.GestureDispatch gd=dispatched().get(index);
        ui.idleFor(Duration.ofMillis(gd.description().getStroke(0).getDuration()));
        if(success)gd.callback().onCompleted(gd.description());else gd.callback().onCancelled(gd.description());
        ui.idle();ui.idleFor(Duration.ofMillis(120));
    }
    private float[] endpoints(int index) {
        GestureDescription gd=dispatched().get(index).description();
        assertEquals(1,gd.getStrokeCount());
        PathMeasure measure=new PathMeasure(gd.getStroke(0).getPath(),false);
        float[] a=new float[2],b=new float[2];
        measure.getPosTan(0,a,null);measure.getPosTan(measure.getLength(),b,null);return new float[]{a[0],a[1],b[0],b[1]};
    }
    private void command(Wire.Op op){link.command(op);ui.idle();}
    private void pass(int millis){ui.idleFor(Duration.ofMillis(millis));}
    @After public void destroy() {
        if(link!=null)link.pause();
        if(service!=null)service.onDestroy();
        PracticeActivity.activeMode=Wire.NONE;engine.reset();
    }
    @Test public void verticalNextAckOnlyAfterAndroidCallback() {
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        AccessibilityWindowInfo main=service.getWindows().get(0);
        Rect check=new Rect();main.getBoundsInScreen(check);
        assertEquals(root.getWindowId(),main.getId());
        assertTrue(main.isActive());assertTrue(main.isFocused());
        assertEquals(AccessibilityWindowInfo.TYPE_APPLICATION,main.getType());
        assertEquals(Display.DEFAULT_DISPLAY,main.getDisplayId());
        assertTrue(windows.bounds.width()>0);assertEquals(windows.bounds,check);
        start();assertEquals(Wire.Status.OK,link.status);
        command(Wire.Op.NEXT);
        assertEquals(1,dispatched().size());assertTrue(link.working());assertEquals(0,reactions);
        float[] p=endpoints(0);
        assertEquals(p[0],p[2],.1f);assertTrue(p[1]>p[3]);assertEquals(.55f,(p[1]-p[3])/windows.bounds.height(),.01f);
        complete(0,true);assertFalse(link.working());assertEquals("下一条",last);
        assertEquals("1",engine.profile.countLabel(0));
        command(Wire.Op.PREVIOUS);float[] rev=endpoints(1);assertTrue(rev[1]<rev[3]);complete(1,false);
        assertEquals(Wire.Status.REFUSED.label,last);assertEquals("1",engine.profile.countLabel(0));
    }
    @Test public void changingForegroundFollowsReaderAndSwitchesAxes() {
        start();windows.pkg=Profile.BOOK_PACKAGE;pass(5510);
        assertEquals(Wire.BOOK,link.mode);
        command(Wire.Op.NEXT);assertEquals(1,dispatched().size());
        float[] path=endpoints(0);assertTrue(path[0]>path[2]);assertEquals(path[1],path[3],.01f);complete(0,true);
        assertEquals("下一页",last);
        command(Wire.Op.TOGGLE);assertEquals(Wire.Status.BAD.label,last);
        assertEquals(1,dispatched().size());
        engine.profile.save(1,new Motion(Motion.TAP,60,220,44,18,false));
        command(Wire.Op.NEXT);assertEquals(55,dispatched().get(1).description().getStroke(0).getDuration());complete(1,true);
    }
    private void allowHongguoAndLegado(){
        engine.profile.setTargets(Wire.VIDEO,java.util.Map.of(Profile.VIDEO_PACKAGE,"抖音",AppCatalog.HONGGUO,"红果短剧"));
        engine.profile.setTargets(Wire.BOOK,java.util.Map.of(Profile.BOOK_PACKAGE,"番茄小说","io.legado.app.release","阅读"));
    }
    @Test public void hongguoSwitchesVerticallyAndLegadoTurnsHorizontally(){
        allowHongguoAndLegado();
        windows.pkg=AppCatalog.HONGGUO;start();assertEquals(Wire.VIDEO,link.mode);
        command(Wire.Op.NEXT);float[] video=endpoints(0);
        assertEquals(video[0],video[2],.01f);assertTrue(video[1]>video[3]);complete(0,true);
        windows.pkg="io.legado.app.release";pass(5500);
        assertEquals(Wire.BOOK,link.mode);
        command(Wire.Op.NEXT);float[] book=endpoints(1);
        assertEquals(book[1],book[3],.01f);assertTrue(book[0]>book[2]);complete(1,true);
        windows.pkg=AppCatalog.HONGGUO;pass(5500);assertEquals(Wire.VIDEO,link.mode);
        assertEquals("1",engine.profile.countLabel(Wire.BOOK));assertEquals("1",engine.profile.countLabel(Wire.VIDEO));
    }
    @Test public void selectedDouyinDoesNotGrantDoubleTapToHongguo(){
        allowHongguoAndLegado();windows.pkg=AppCatalog.HONGGUO;start();
        command(Wire.Op.DOUBLE_TAP);
        assertEquals(Wire.Status.ONLY_DOUYIN,link.status);assertTrue(dispatched().isEmpty());
        windows.pkg=Profile.VIDEO_PACKAGE;command(Wire.Op.DOUBLE_TAP);
        assertEquals(1,dispatched().size());assertEquals(2,dispatched().get(0).description().getStrokeCount());
        complete(0,true);
    }
    @Test public void activePackageMattersWhenDouyinLiteIsNotPrimary(){
        engine.profile.setTarget(Wire.VIDEO,AppCatalog.HONGGUO,"红果");
        engine.profile.setTargets(Wire.VIDEO,java.util.Map.of(AppCatalog.HONGGUO,"红果",AppCatalog.DOUYIN_LITE,"抖音极速版"));
        assertEquals(AppCatalog.HONGGUO,engine.profile.target(Wire.VIDEO));
        windows.pkg=AppCatalog.DOUYIN_LITE;start();command(Wire.Op.DOUBLE_TAP);
        assertEquals(1,dispatched().size());complete(0,true);
    }
    @Test public void automaticVideoDoesNotCarryOverToAnotherAllowedVideo(){
        allowHongguoAndLegado();engine.profile.interval(Wire.VIDEO,3);
        start();link.toggleAuto();ui.idle();assertTrue(link.auto());
        windows.pkg=AppCatalog.HONGGUO;
        // The guard in process() must also work without an accessibility event.
        pass(4200);assertFalse(link.auto());assertTrue(dispatched().isEmpty());
        command(Wire.Op.NEXT);assertEquals(1,dispatched().size());complete(0,true);
    }
    @Test public void windowChangeDisarmsEvenWhenPreviousReaderComesBack(){
        allowHongguoAndLegado();engine.profile.interval(Wire.BOOK,3);
        windows.pkg="io.legado.app.release";start();link.toggleAuto();ui.idle();
        assertTrue(link.auto());assertTrue(engine.armedFor(windows.pkg));
        AccessibilityEvent event=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(windows.pkg);service.onAccessibilityEvent(event);
        assertEquals(Wire.BOOK,engine.armedMode());
        event.setPackageName(Profile.BOOK_PACKAGE);service.onAccessibilityEvent(event);
        assertEquals(Wire.NONE,engine.armedMode());pass(4200);
        assertFalse(link.auto());assertTrue(dispatched().isEmpty());
    }
    @Test public void suggestionsAndOtherLegadoVariantsNeverGrantActionsByThemselves(){
        windows.pkg=AppCatalog.HONGGUO;start();
        command(Wire.Op.NEXT);assertEquals(Wire.Status.OUTSIDE,link.status);
        allowHongguoAndLegado();
        for(String pkg:new String[]{"io.legado.app.releaseS","io.legado.app.release.demo","com.phoenix.read.extra"}){
            windows.pkg=pkg;command(Wire.Op.NEXT);assertEquals(Wire.Status.OUTSIDE,link.status);
        }
        assertTrue(dispatched().isEmpty());
    }
    @Test public void noControlInWrongWindowOrOtherApp() {
        start();
        windows.pkg="com.android.settings";command(Wire.Op.NEXT);assertEquals(Wire.Status.OUTSIDE,link.status);
        windows.pkg=null;command(Wire.Op.PREVIOUS);assertEquals(Wire.Status.OUTSIDE,link.status);
        windows.pkg=Profile.VIDEO_PACKAGE;
        windows.small=true;command(Wire.Op.TOGGLE);assertEquals(Wire.Status.OBSCURED,link.status);windows.small=false;
        windows.unfocused=true;command(Wire.Op.NEXT);assertEquals(Wire.Status.OBSCURED,link.status);windows.unfocused=false;
        windows.external=true;command(Wire.Op.NEXT);assertEquals(Wire.Status.OBSCURED,link.status);windows.external=false;
        windows.covered=true;command(Wire.Op.NEXT);assertEquals(Wire.Status.OBSCURED,link.status);
        assertTrue(dispatched().isEmpty());
    }
    @Test public void keyguardAndDarkScreenStopInput() {
        start();Shadows.shadowOf(service.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        command(Wire.Op.NEXT);assertEquals(Wire.Status.LOCKED,link.status);
        Shadows.shadowOf(service.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        Shadows.shadowOf(service.getSystemService(PowerManager.class)).setIsInteractive(false);
        command(Wire.Op.ARM);assertFalse(link.auto());assertEquals(Wire.Status.LOCKED,link.status);
        assertTrue(dispatched().isEmpty());
    }
    @Test public void accessAndMasterSwitchAreIndependent() {
        service.onDestroy();service=null;start();
        assertEquals(Wire.Status.ACCESS,link.status);command(Wire.Op.NEXT);
        assertEquals(Wire.Status.ACCESS.label,last);assertTrue(dispatched().isEmpty());
        engine.profile.prefs.edit().putBoolean("enabled",false).apply();
        command(Wire.Op.NEXT);assertFalse(link.online());assertFalse(engine.online());
    }
    @Test public void classicRejectsWrongBondAndChannel() {
        engine.profile.prefs.edit().putBoolean("classic",true).putString("peer","paired").apply();
        start("bt:other");assertFalse(link.online());link.pause();
        start("wear:one");assertFalse(link.online());link.pause();
        start("bt:paired");assertTrue(link.online());
        command(Wire.Op.TOGGLE);assertEquals(1,dispatched().size());complete(0,true);
        assertEquals("0",engine.profile.countLabel(0));
    }
    @Test public void automaticStepNeedsHeartbeatAndStopsOnAppExit() {
        engine.profile.interval(0,3);start();
        link.toggleAuto();ui.idle();assertTrue(link.auto());pass(2900);assertTrue(dispatched().isEmpty());
        pass(450);assertEquals(1,dispatched().size());complete(0,true);
        windows.pkg="com.android.launcher";
        AccessibilityEvent e=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        e.setPackageName(windows.pkg);service.onAccessibilityEvent(e);
        windows.pkg=Profile.VIDEO_PACKAGE;
        pass(4500);assertFalse(link.auto());assertEquals(1,dispatched().size());
    }
    @Test public void pausedWatchCannotQueueAutomaticActions() {
        engine.profile.interval(0,3);start();link.toggleAuto();ui.idle();assertTrue(link.auto());pass(1500);
        link.pause();pass(13000);assertFalse(engine.online());assertTrue(dispatched().isEmpty());
        link.resume();ui.idle();assertFalse(link.auto());assertTrue(link.online());
    }
    @Test public void timeoutDropsCommandsInsteadOfReplayingOnReconnect() {
        start();route.drop=true;command(Wire.Op.NEXT);assertTrue(link.working());
        pass(3800);assertFalse(link.online());pass(3600);assertTrue(link.online());
        assertTrue(dispatched().isEmpty());assertFalse(link.working());
    }
    @Test public void duplicateFrameDoesNotCauseSecondSwipe() {
        start();command(Wire.Op.NEXT);byte[] sent=route.lastRequest.clone();complete(0,true);
        AtomicReference<Wire.Frame> reply=new AtomicReference<>();
        engine.receive("wear:one",sent,ack->reply.set(Wire.parse(ack)));ui.idle();
        assertEquals(Wire.Status.EXPIRED,reply.get().status);
        assertEquals(1,dispatched().size());
    }
    @Test public void intervalChangesAreAcknowledgedAndKeptSeparate() {
        start();link.command(Wire.Op.INTERVAL,18);ui.idle();assertEquals(18,link.interval());
        assertEquals(18,engine.profile.interval(0));assertEquals(25,engine.profile.interval(1));
        link.command(Wire.Op.INTERVAL,999);ui.idle();assertEquals(18,link.interval());assertFalse(link.working());
    }
    @Test public void frameworkTimeoutAndLateCallbackCannotBlockOrConfirmAnotherRequest() {
        start();command(Wire.Op.NEXT);assertTrue(link.working());pass(2000);
        assertFalse(link.working());assertEquals(Wire.Status.REFUSED,link.status);
        command(Wire.Op.NEXT);assertEquals(2,dispatched().size());
        ShadowAccessibilityService.GestureDispatch stale=dispatched().get(0);
        stale.callback().onCompleted(stale.description());ui.idle();
        assertTrue(link.working());assertEquals("0",engine.profile.countLabel(0));
        complete(1,true);assertEquals("1",engine.profile.countLabel(0));
    }
    @Test public void fastRepeatedPlayCannotBecomeAVideoDoubleTap() {
        start();command(Wire.Op.TOGGLE);complete(0,true);command(Wire.Op.TOGGLE);
        assertEquals(1,dispatched().size());assertEquals(Wire.Status.BUSY,link.status);
        pass(720);command(Wire.Op.TOGGLE);assertEquals(2,dispatched().size());complete(1,true);
    }
    @Test public void earlyStepWithoutArmingIsBlocked() {
        start();command(Wire.Op.STEP);assertEquals(Wire.Status.HALTED,link.status);
        assertTrue(dispatched().isEmpty());
    }
    @Test public void changingModeWhileStartingAutoCancelsTheArmResponse() {
        start();link.toggleAuto();link.setMode(Wire.BOOK);ui.idle();pass(5100);
        assertFalse(link.auto());assertEquals(Wire.NONE,engine.armedMode());assertTrue(dispatched().isEmpty());
    }
    @Test public void cancellingASystemGestureStopsAutoImmediately() {
        engine.profile.interval(0,3);start();link.toggleAuto();ui.idle();pass(3250);
        assertEquals(1,dispatched().size());complete(0,false);assertFalse(link.auto());
        pass(5600);assertEquals(1,dispatched().size());
    }
    @Test public void selectedModeDoesNotFollowWhenDisabled() {
        engine.profile.prefs.edit().putBoolean("follow",false).apply();
        windows.pkg=Profile.BOOK_PACKAGE;start();assertEquals(Wire.VIDEO,link.mode);
        command(Wire.Op.NEXT);assertEquals(Wire.Status.WRONG,link.status);assertTrue(dispatched().isEmpty());
        link.setMode(Wire.BOOK);command(Wire.Op.NEXT);assertEquals(1,dispatched().size());complete(0,true);
    }
    @Test public void onlyResumedPracticeActivityAllowedInOwnPackage() {
        start();windows.pkg=app.getPackageName();command(Wire.Op.NEXT);assertEquals(Wire.Status.OUTSIDE,link.status);
        PracticeActivity.activeMode=Wire.VIDEO;command(Wire.Op.NEXT);assertEquals(1,dispatched().size());complete(0,true);
        assertEquals("0",engine.profile.countLabel(0));PracticeActivity.activeMode=Wire.NONE;
        command(Wire.Op.NEXT);assertEquals(1,dispatched().size());
    }
    @Test public void phoneTwoRequiresLocalAdmissionAndRevokesImmediately(){
        engine.profile.prefs.edit().putBoolean("enabled",false).apply();
        start("visit:one");assertFalse(link.online());link.pause();
        engine.admit("visit:one",Engine.now()+120000L);
        start("visit:two");assertFalse(link.online());link.pause();
        start("wear:one");assertFalse(link.online());link.pause();
        start("visit:one");assertTrue(link.online());command(Wire.Op.NEXT);
        assertEquals(1,dispatched().size());complete(0,true);
        engine.revoke("visit:one");command(Wire.Op.NEXT);
        assertFalse(link.online());assertEquals(1,dispatched().size());
    }
    @Test public void swipeLeftAndRightNeverBecomeVolumeCommands(){
        start();command(Wire.Op.SWIPE_LEFT);float[] l=endpoints(0);
        assertTrue(l[0]>l[2]);assertEquals(l[1],l[3],.01f);complete(0,true);
        command(Wire.Op.SWIPE_RIGHT);float[] r=endpoints(1);
        assertTrue(r[0]<r[2]);assertEquals(r[1],r[3],.01f);complete(1,true);
        assertEquals("0",engine.profile.countLabel(Wire.VIDEO));
    }
    @Test public void doubleTapIsOneDeliberateCommandWithTwoSeparatedStrokes(){
        start();command(Wire.Op.DOUBLE_TAP);
        assertEquals(1,dispatched().size());
        GestureDescription gd=dispatched().get(0).description();
        assertEquals(2,gd.getStrokeCount());assertEquals(0,gd.getStroke(0).getStartTime());
        assertEquals(145,gd.getStroke(1).getStartTime());assertEquals(55,gd.getStroke(1).getDuration());
        complete(0,true);assertEquals("已双击",last);
        command(Wire.Op.DOUBLE_TAP);assertEquals(Wire.Status.BUSY,link.status);
        assertEquals(1,dispatched().size());
    }
    @Test public void doubleTapCannotRunOnArbitraryVideoOrBookTargets(){
        engine.profile.setTarget(0,"sample.unrelated","其他视频");
        windows.pkg="sample.unrelated";start();
        command(Wire.Op.DOUBLE_TAP);assertEquals(Wire.Status.ONLY_DOUYIN,link.status);
        windows.pkg=Profile.BOOK_PACKAGE;pass(5600);assertEquals(1,link.mode);
        command(Wire.Op.DOUBLE_TAP);assertEquals(Wire.Status.BAD,link.status);
        command(Wire.Op.SWIPE_LEFT);assertEquals(Wire.Status.BAD,link.status);
        assertTrue(dispatched().isEmpty());
    }
    @Test public void backRechecksForegroundEveryTimeAndCannotEscapeToLauncher(){
        start();command(Wire.Op.BACK);
        assertEquals(1,windows.getGlobalActionsPerformed().size());
        assertEquals(Integer.valueOf(AccessibilityService.GLOBAL_ACTION_BACK),windows.getGlobalActionsPerformed().get(0));
        windows.pkg="com.android.launcher";pass(350);command(Wire.Op.BACK);
        assertEquals(Wire.Status.OUTSIDE,link.status);assertEquals(1,windows.getGlobalActionsPerformed().size());
    }
    @Test public void aLockedOrCoveredWindowNeverAcceptsHaloShortcuts(){
        start();
        for(Wire.Op op:new Wire.Op[]{Wire.Op.SWIPE_LEFT,Wire.Op.SWIPE_RIGHT,Wire.Op.DOUBLE_TAP,Wire.Op.BACK}){
            windows.covered=true;command(op);assertEquals(Wire.Status.OBSCURED,link.status);
            windows.covered=false;Shadows.shadowOf(service.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
            command(op);assertEquals(Wire.Status.LOCKED,link.status);
            Shadows.shadowOf(service.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        }
        assertTrue(windows.getGlobalActionsPerformed().isEmpty());assertTrue(dispatched().isEmpty());
    }
    @Test public void switchingPhonesStopsAutoAndIgnoresOldAcknowledgement(){
        engine.profile.interval(0,3);start();link.toggleAuto();ui.idle();assertTrue(link.auto());
        Loop original=route;
        link.chooseSecond();ui.idle();assertTrue(original.closed);assertTrue(link.second());
        assertFalse(link.online());assertFalse(link.auto());
        pass(6040);assertTrue(dispatched().isEmpty());assertSame(original,route);
        link.cancelChoice();pass(9500);assertFalse(link.online());assertTrue(link.second());
        link.returnToMain();ui.idle();assertTrue(link.online());assertFalse(link.second());assertFalse(link.auto());
        assertNotSame(original,route);link.failed(original,"stale");assertTrue(link.online());
    }
    @Test public void oldSecondConnectionCannotExecuteQueuedGestureAfterRevocation(){
        engine.profile.prefs.edit().putBoolean("enabled",false).apply();engine.admit("visit:x",Engine.now()+80000);
        start("visit:x");assertTrue(link.online());link.command(Wire.Op.NEXT);
        engine.revoke("visit:x");engine.admit("visit:y",Engine.now()+80000);ui.idle();
        assertTrue(dispatched().isEmpty());assertFalse(link.online());
    }
}
