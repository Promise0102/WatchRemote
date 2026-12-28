package cn.qingbo.remote;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import java.time.Duration;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="zh-rCN-w180dp-h180dp-round-xhdpi")
public class InputTest {
    private WatchActivity owner;
    private ActivityController<WatchActivity> activity;
    private ViewGroup root;
    private DialView dial;
    private final java.util.ArrayList<Wire.Op> sent=new java.util.ArrayList<>();
    private void connected(){
        WatchLink link=org.robolectric.util.ReflectionHelpers.getField(owner,"link");
        Transport radio=new Transport(owner,link){
            @Override void open(){}
            @Override void close(){closed=true;}
            @Override void send(byte[] data){
                Wire.Frame f=Wire.parse(data);assertNotNull(f);sent.add(f.op);
                listener.bytes(this,Wire.reply(f,Wire.Status.OK,f.mode,false,true,192,WatchLink.now(),0,12,25,20).bytes());
            }
        };
        org.robolectric.util.ReflectionHelpers.setField(link,"route",radio);
        org.robolectric.util.ReflectionHelpers.setField(link,"ticket",192L);
        org.robolectric.util.ReflectionHelpers.setField(link,"lastReply",WatchLink.now());
        link.status=Wire.Status.OK;owner.redraw();
    }
    private void touch(float x,float y){
        motion(MotionEvent.ACTION_DOWN,x,y);motion(MotionEvent.ACTION_UP,x,y);
    }
    private void pass(long t){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(t));}
    @Before public void setup(){
        activity=Robolectric.buildActivity(WatchActivity.class).setup();owner=activity.get();
        root=(ViewGroup)((ViewGroup)owner.findViewById(android.R.id.content)).getChildAt(0);
        dial=(DialView)root.getChildAt(0);layout(360,360);
    }
    private void layout(int w,int h) {
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);
    }
    private void motion(int what,float x,float y) {
        long now=SystemClock.uptimeMillis();MotionEvent m=MotionEvent.obtain(now,now,what,x,y,0);dial.dispatchTouchEvent(m);m.recycle();
    }
    @After public void close(){activity.close();}
    @Test public void realTapTogglesModeAndSavesIt() {
        motion(MotionEvent.ACTION_DOWN,180,27);motion(MotionEvent.ACTION_UP,180,27);
        // Android posts PerformClick after ACTION_UP rather than executing it on the input stack.
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,owner.getSharedPreferences("dial",Context.MODE_PRIVATE).getInt("mode",-1));
        assertEquals("下一页",dial.getChildAt(2).getContentDescription());
    }
    @Test public void swipeCancelsOriginalTouchableButton() {
        motion(MotionEvent.ACTION_DOWN,180,72);motion(MotionEvent.ACTION_MOVE,180,135);motion(MotionEvent.ACTION_UP,174,248);
        assertFalse(owner.getSharedPreferences("dial",0).contains("mode"));
        assertNotSame(dial,root.getChildAt(0));
    }
    @Test public void lockRejectsClicksAndShortHolds() {
        owner.locked=true;dial.updateLabels();
        motion(MotionEvent.ACTION_DOWN,180,27);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(420));
        motion(MotionEvent.ACTION_UP,180,27);
        assertTrue(owner.locked);assertFalse(owner.getSharedPreferences("dial",0).contains("mode"));
        motion(MotionEvent.ACTION_DOWN,180,178);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(870));
        assertFalse(owner.locked);motion(MotionEvent.ACTION_UP,180,178);
        assertSame(dial,root.getChildAt(0));
    }
    @Test public void faceIsCenteredOnRectangularDisplay() {
        layout(360,480);float y=dial.getChildAt(2).getY();
        assertTrue(y>150 && y<190);
        for(int i=0;i<9;i++){
            View v=dial.getChildAt(i);
            assertTrue(v.getLeft()>=0 && v.getTop()>=60 && v.getRight()<=360 && v.getBottom()<=420);
        }
    }
    @Test public void holdOpensMoreWithoutPerformingTheShortAction() {
        assertTrue(dial.getChildAt(2).performLongClick());assertTrue(dial.panel());assertSame(dial,root.getChildAt(0));
        owner.onBackPressed();assertSame(dial,root.getChildAt(0));
        assertFalse(owner.getSharedPreferences("dial",0).contains("mode"));
    }
    @Test public void gesturesHaveStableDirectionsAndRejectAmbiguity(){
        assertEquals(PadLogic.NEXT, PadLogic.swipe(3,-52,142));
        assertEquals(PadLogic.PREV, PadLogic.swipe(3,48,255));
        assertEquals(PadLogic.LEFT, PadLogic.swipe(-43,0,152));
        assertEquals(PadLogic.RIGHT, PadLogic.swipe(51,4,300));
        assertEquals(PadLogic.NONE, PadLogic.swipe(39,38,258));
        assertEquals(PadLogic.NONE, PadLogic.swipe(5,-12,130));
        assertEquals(PadLogic.NONE, PadLogic.swipe(120,1,1400));
        assertEquals(PadLogic.NONE, PadLogic.swipe(Float.NaN,1,180));
    }
    @Test public void centerDoubleTapMustBeQuickAndClose(){
        assertTrue(PadLogic.secondTap(100,271,99,91,102,96));
        assertFalse(PadLogic.secondTap(100,471,99,91,102,96));
        assertFalse(PadLogic.secondTap(100,271,85,90,125,94));
        assertFalse(PadLogic.secondTap(-1,180,85,90,85,90));
    }
    @Test public void allFourDirectionalTapSectorsMatchOriginalInteraction(){
        for(int h:new int[]{200,228,262}){
            int[][] z=PadLogic.zones(h,h==200,false);
            assertEquals(PadLogic.NEXT,PadLogic.tap(z,100,h/2+56,false));
            assertEquals(PadLogic.PREV,PadLogic.tap(z,100,h/2-55,false));
            assertEquals(PadLogic.LEFT,PadLogic.tap(z,25,h/2,false));
            assertEquals(PadLogic.RIGHT,PadLogic.tap(z,172,h/2,false));
            assertEquals(PadLogic.PRIMARY,PadLogic.tap(z,100,h/2,false));
        }
    }
    @Test public void holdingTouchDoesNotDispatchItsRelease(){
        motion(MotionEvent.ACTION_DOWN,180,165);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));
        motion(MotionEvent.ACTION_UP,180,165);
        assertTrue(dial.panel());assertSame(dial,root.getChildAt(0));
        owner.onBackPressed();assertFalse(dial.panel());
    }
    @Test public void selectedTransportIsFixedByInstallVariant() {
        WatchLink client=new WatchLink(owner,new WatchLink.Display() {
            @Override public void redraw(){}
            @Override public void feedback(String text,boolean e,boolean v){}
        },BuildConfig.CLASSIC);
        assertEquals(BuildConfig.FLAVOR.equals("classic"),client.classic());
    }
    @Test public void classicImmersiveLayoutIgnoresPhantomStatusBars(){
        android.view.WindowInsets fake=new android.view.WindowInsets.Builder()
                .setSystemWindowInsets(android.graphics.Insets.of(0,48,0,96)).build();
        root.dispatchApplyWindowInsets(fake);
        if(BuildConfig.CLASSIC) {
            assertEquals(0,root.getPaddingTop());
            assertEquals(0,root.getPaddingBottom());
        } else assertEquals(96,root.getPaddingBottom());
    }
    @Test public void singleCenterTapOnlyTogglesPlaybackOnce(){
        connected();touch(180,180);assertTrue(sent.isEmpty());pass(310);
        assertEquals(java.util.List.of(Wire.Op.TOGGLE),sent);
    }
    @Test public void dualTapOptInCannotAccidentallyLike(){
        connected();touch(180,180);pass(95);touch(188,187);pass(400);
        assertTrue(sent.isEmpty());assertNotSame(dial,root.getChildAt(0));
    }
    @Test public void explicitDoubleTapNeverSendsTwoSingleTaps(){
        connected();owner.getSharedPreferences("dial",0).edit().putBoolean("like",true).apply();
        touch(180,180);pass(110);touch(179,184);pass(380);
        assertEquals(java.util.List.of(Wire.Op.DOUBLE_TAP),sent);
    }
    @Test public void secondFingerDownCancelsTheDelayedSingleEvenIfReleaseIsLater(){
        connected();owner.getSharedPreferences("dial",0).edit().putBoolean("like",true).apply();
        touch(180,180);pass(220);motion(MotionEvent.ACTION_DOWN,185,184);
        pass(90);assertTrue(sent.isEmpty());motion(MotionEvent.ACTION_UP,185,184);pass(340);
        assertEquals(java.util.List.of(Wire.Op.DOUBLE_TAP),sent);
    }
    @Test public void touchRightBeforeDeadlinePreventsSteppingUnderTheFinger(){
        connected();WatchLink link=org.robolectric.util.ReflectionHelpers.getField(owner,"link");
        link.rhythm.arm(WatchLink.now(),3,5);pass(2850);sent.clear();
        touch(180,180);pass(400);
        assertFalse(link.auto());assertEquals(java.util.List.of(Wire.Op.TOGGLE),sent);
    }
    @Test public void verticalDotsAlwaysLandInTheirOwnActionZone(){
        for(int h=200;h<=280;h++)for(boolean round:new boolean[]{false,true}){
            float r=PadLogic.verticalPoint(h,round);
            int[][] z=PadLogic.zones(h,round,false);
            for(int n=-4;n<=4;n++){
                assertEquals(PadLogic.NEXT,PadLogic.tap(z,100,h*.5f+r+n,false));
                assertEquals(PadLogic.PREV,PadLogic.tap(z,100,h*.5f-r+n,false));
            }
        }
    }
    @Test public void secondSlotStaysSelectedWithoutCredentialsAfterRestart(){
        WatchLink link=org.robolectric.util.ReflectionHelpers.getField(owner,"link");
        link.chooseSecond();activity.recreate();
        WatchLink again=org.robolectric.util.ReflectionHelpers.getField(activity.get(),"link");
        assertTrue(again.second());assertFalse(again.online());
    }
    @Test public void physicalSwipesAndTapsHaveExactlyOneCommandEach(){
        connected();touch(180,289);touch(180,80);
        motion(MotionEvent.ACTION_DOWN,280,182);motion(MotionEvent.ACTION_MOVE,201,184);motion(MotionEvent.ACTION_UP,62,174);
        motion(MotionEvent.ACTION_DOWN,99,173);motion(MotionEvent.ACTION_UP,293,177);
        motion(MotionEvent.ACTION_DOWN,130,250);motion(MotionEvent.ACTION_UP,129,100);
        motion(MotionEvent.ACTION_DOWN,190,57);motion(MotionEvent.ACTION_UP,195,295);
        assertEquals(java.util.List.of(Wire.Op.NEXT,Wire.Op.PREVIOUS,Wire.Op.SWIPE_LEFT,Wire.Op.SWIPE_RIGHT,Wire.Op.NEXT,Wire.Op.PREVIOUS),sent);
    }
    @Test public void releaseAndSwitchCancelDelayedClicks(){
        connected();touch(180,180);owner.showPage(WatchActivity.MENU);pass(380);assertTrue(sent.isEmpty());
        owner.showPage(WatchActivity.DIAL);layout(360,360);
        touch(180,180);motion(MotionEvent.ACTION_CANCEL,180,180);pass(380);assertTrue(sent.isEmpty());
    }
    @Test public void panelUsesSeparateVolumeBackAndSettingsActions(){
        connected();dial.togglePanel();layout(360,360);
        touch(180,60);touch(180,302);touch(180,180);
        assertEquals(java.util.List.of(Wire.Op.LOUDER,Wire.Op.SOFTER,Wire.Op.BACK),sent);
        touch(55,180);assertFalse(dial.panel());
    }
    @Test public void changingPhoneDoesNotLeakPendingPause(){
        connected();touch(180,180);touch(114,24);pass(365);
        assertTrue(sent.isEmpty());assertNotSame(dial,root.getChildAt(0));
    }
}
