package cn.qingbo.remote;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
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
    @Test public void tapHitTestingKeepsThePhysicalSideOfTheFinger(){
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
    @Test @Config(qualifiers="zh-rCN-w189dp-h248dp-notround-xhdpi")
    public void moreOnTallWatchOwnsTheWholeCornerAndNeverSendsPrevious(){
        connected();layout(378,496);
        // The old "previous" strip started at y=76, directly under the three dots.
        for(int[] p:new int[][]{{327,38},{310,48},{312,76},{318,90},{295,102},{352,84},{258,79}}){
            touch(p[0],p[1]);
            assertTrue("tap "+p[0]+","+p[1]+" sent "+sent,sent.isEmpty());
            visible("更多操作");owner.onBackPressed();layout(378,496);
        }
        touch(189,92);
        assertEquals(java.util.List.of(Wire.Op.PREVIOUS),sent);
    }
    @Test @Config(qualifiers="zh-rCN-w189dp-h248dp-notround-xhdpi")
    public void menuPressToleratesFingerDriftAndAConnectionChange(){
        connected();layout(378,496);motion(MotionEvent.ACTION_DOWN,321,68);
        motion(MotionEvent.ACTION_MOVE,313,87);motion(MotionEvent.ACTION_UP,307,93);
        visible("更多操作");owner.onBackPressed();layout(378,496);
        motion(MotionEvent.ACTION_DOWN,324,52);
        WatchLink link=org.robolectric.util.ReflectionHelpers.getField(owner,"link");
        org.robolectric.util.ReflectionHelpers.setField(link,"ticket",0L);owner.redraw();
        motion(MotionEvent.ACTION_UP,320,51);
        visible("更多操作");assertTrue(sent.isEmpty());
    }
    @Test public void roundMenuAllowsInwardTapAndLongPressWithoutSelectingPrevious(){
        connected();touch(243,67);assertTrue(sent.isEmpty());visible("更多操作");
        owner.onBackPressed();layout(360,360);
        motion(MotionEvent.ACTION_DOWN,245,30);pass(600);motion(MotionEvent.ACTION_UP,245,30);
        visible("更多操作");assertFalse(dial.panel());assertTrue(sent.isEmpty());
    }
    @Test public void settingsStillOpensWhileAnAutomaticStepIsPending(){
        connected();
        WatchLink link=org.robolectric.util.ReflectionHelpers.getField(owner,"link");
        org.robolectric.util.ReflectionHelpers.setField(link,"pending",
                Wire.request(Wire.Op.STEP,link.mode,192,2,WatchLink.now(),0));
        touch(245,37);visible("更多操作");assertTrue(sent.isEmpty());
    }
    @Test @Config(qualifiers="zh-rCN-w189dp-h248dp-notround-xhdpi")
    public void draggingOffTheMenuCancelsLocallyAndKeepsNormalRingSwipes(){
        connected();layout(378,496);
        motion(MotionEvent.ACTION_DOWN,310,49);motion(MotionEvent.ACTION_MOVE,310,116);
        motion(MotionEvent.ACTION_UP,302,176);assertSame(dial,root.getChildAt(0));assertTrue(sent.isEmpty());
        motion(MotionEvent.ACTION_DOWN,310,49);motion(MotionEvent.ACTION_CANCEL,310,51);
        motion(MotionEvent.ACTION_UP,310,51);assertSame(dial,root.getChildAt(0));assertTrue(sent.isEmpty());
        motion(MotionEvent.ACTION_DOWN,189,116);motion(MotionEvent.ACTION_UP,185,312);
        assertEquals(java.util.List.of(Wire.Op.PREVIOUS),sent);
    }
    @Test public void settingsAndPreviousTargetsNeverOverlapOrStealCenterInputs(){
        for(int h=200;h<=280;h++)for(boolean round:new boolean[]{true,false}){
            int[][] zones=PadLogic.zones(h,round,false);
            int[] menu=zones[PadLogic.MORE],previous=zones[PadLogic.PREV];
            assertTrue(previous[2]<=menu[0]);
            for(int x=menu[0];x<menu[2];x+=3)for(int y=menu[1];y<menu[3];y+=3)
                assertEquals(PadLogic.MORE,PadLogic.tap(zones,x,y,false));
            assertEquals(PadLogic.MODE,PadLogic.tap(zones,100,22,false));
            assertEquals(PadLogic.PREV,PadLogic.tap(zones,100,h/2f-PadLogic.verticalPoint(h,round),false));
            assertEquals(PadLogic.RIGHT,PadLogic.tap(zones,170,h/2f,false));
        }
    }
    private void tapSidesThenSwipeBothWays(float left,float right,float y){
        touch(left,y);touch(right,y);
        // Start each swipe on a side button. Only the drag direction should be sent.
        motion(MotionEvent.ACTION_DOWN,right,y);motion(MotionEvent.ACTION_MOVE,(left+right)/2,y);
        motion(MotionEvent.ACTION_UP,left,y);
        motion(MotionEvent.ACTION_DOWN,left,y);motion(MotionEvent.ACTION_UP,right,y);
    }
    @Test public void videoSideTapsReverseButSwipesKeepTheirDirection(){
        connected();
        tapSidesThenSwipeBothWays(58,302,180);
        assertEquals(java.util.List.of(Wire.Op.SWIPE_RIGHT,Wire.Op.SWIPE_LEFT,
                Wire.Op.SWIPE_LEFT,Wire.Op.SWIPE_RIGHT),sent);
    }
    @Test @Config(qualifiers="zh-rCN-w189dp-h248dp-notround-xhdpi")
    public void rectangularBookButtonsGoBackOnLeftAndForwardOnRightWithoutChangingSwipes(){
        connected();layout(378,496);
        touch(189,36);
        assertEquals(Wire.BOOK,owner.getSharedPreferences("dial",0).getInt("mode",-1));
        tapSidesThenSwipeBothWays(58,320,248);
        assertEquals(java.util.List.of(Wire.Op.PREVIOUS,Wire.Op.NEXT,Wire.Op.NEXT,Wire.Op.PREVIOUS),sent);
    }
    @Test public void accessibleSideButtonsFollowModeAndKeepPanelActions(){
        connected();
        View left=dial.getChildAt(PadLogic.LEFT),right=dial.getChildAt(PadLogic.RIGHT);
        assertEquals("向右滑",left.getContentDescription());assertEquals("向左滑",right.getContentDescription());
        assertTrue(left.performClick());assertTrue(right.performClick());
        touch(180,27);
        assertEquals("上一页",left.getContentDescription());assertEquals("下一页",right.getContentDescription());
        assertTrue(left.performClick());assertTrue(right.performClick());
        dial.togglePanel();layout(360,360);
        assertEquals("返回蓝环",left.getContentDescription());assertEquals("更多设置",right.getContentDescription());
        assertTrue(left.performClick());assertFalse(dial.panel());assertSame(dial,root.getChildAt(0));
        assertEquals("上一页",left.getContentDescription());assertEquals("下一页",right.getContentDescription());
        dial.togglePanel();layout(360,360);
        assertTrue(right.performClick());visible("更多操作");
        assertEquals(java.util.List.of(Wire.Op.SWIPE_RIGHT,Wire.Op.SWIPE_LEFT,Wire.Op.PREVIOUS,Wire.Op.NEXT),sent);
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
    private void wheel(float delta,int source,int axis,long time){
        MotionEvent.PointerProperties prop=new MotionEvent.PointerProperties();
        prop.id=0;
        MotionEvent.PointerCoords coord=new MotionEvent.PointerCoords();
        coord.setAxisValue(axis,delta);
        MotionEvent event=MotionEvent.obtain(time,time,MotionEvent.ACTION_SCROLL,1,
                new MotionEvent.PointerProperties[]{prop},new MotionEvent.PointerCoords[]{coord},
                0,0,1,1,1,0,source,0);
        try{assertTrue(owner.dispatchGenericMotionEvent(event));}finally{event.recycle();}
    }
    private void turn(float delta,long time){
        wheel(delta,InputDevice.SOURCE_ROTARY_ENCODER,MotionEvent.AXIS_SCROLL,time);
    }
    private void key(int code,long time){
        assertTrue(owner.dispatchKeyEvent(new KeyEvent(time,time,KeyEvent.ACTION_DOWN,code,0)));
        assertTrue(owner.dispatchKeyEvent(new KeyEvent(time,time+1,KeyEvent.ACTION_UP,code,0)));
    }
    private static View find(View tree,String label) {
        if(label.equals(tree.getContentDescription()))return tree;
        if(tree instanceof TextView&&label.contentEquals(((TextView)tree).getText()))return tree;
        if(tree instanceof ViewGroup){
            ViewGroup g=(ViewGroup)tree;
            for(int i=0;i<g.getChildCount();i++){
                View v=find(g.getChildAt(i),label);
                if(v!=null)return v;
            }
        }
        return null;
    }
    private View visible(String label){
        View v=find(root,label);assertNotNull(label,v);return v;
    }
    private void click(String label){
        assertTrue(visible(label).performClick());layout(360,360);
    }
    private void listTouch(int what,float x,float y){
        long now=SystemClock.uptimeMillis();
        MotionEvent m=MotionEvent.obtain(now,now,what,x,y,0);
        try{root.getChildAt(0).dispatchTouchEvent(m);}finally{m.recycle();}
    }
    private void swipeList(boolean left){
        listTouch(MotionEvent.ACTION_DOWN,left?280:80,130);
        listTouch(MotionEvent.ACTION_MOVE,178,132);
        listTouch(MotionEvent.ACTION_UP,left?80:280,135);
        layout(360,360);
    }
    @Test public void controllerDebouncesBothSourcesAndRejectsKeyRepeats(){
        connected();
        turn(-1,1000);key(KeyEvent.KEYCODE_NAVIGATE_NEXT,1010);
        assertTrue(sent.isEmpty());
        turn(-1,1080);
        for(int i=1100;i<2600;i+=60)turn(-1,i);
        assertEquals(java.util.List.of(Wire.Op.NEXT),sent);
        key(KeyEvent.KEYCODE_DPAD_UP,3000);
        owner.dispatchKeyEvent(new KeyEvent(3000,3070,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP,1));
        assertEquals(1,sent.size());
        key(KeyEvent.KEYCODE_PAGE_UP,3150);
        assertEquals(java.util.List.of(Wire.Op.NEXT,Wire.Op.PREVIOUS),sent);
    }
    @Test public void rotationRespectsReverseVolumeAndActivePanel(){
        connected();
        owner.getSharedPreferences("dial",0).edit().putBoolean("reverseKnob",true).apply();
        wheel(-1,InputDevice.SOURCE_MOUSE,MotionEvent.AXIS_VSCROLL,100);
        wheel(-1,InputDevice.SOURCE_MOUSE,MotionEvent.AXIS_VSCROLL,160);
        owner.getSharedPreferences("dial",0).edit().putBoolean("knobVolume",true).apply();
        turn(1,1000);turn(1,1080);
        dial.togglePanel();turn(-1,1950);turn(-1,2020);
        assertEquals(java.util.List.of(Wire.Op.PREVIOUS,Wire.Op.LOUDER,Wire.Op.SOFTER),sent);
    }
    @Test public void partialTurnIsForgottenAfterLockPanelAndPageChanges(){
        connected();turn(-1,100);owner.locked=true;turn(-1,120);owner.locked=false;
        turn(-1,150);dial.togglePanel();turn(-1,170);dial.togglePanel();
        turn(-1,190);owner.showPage(WatchActivity.MENU);turn(-1,240);
        assertTrue(root.getChildAt(0) instanceof ScrollView);
        owner.onBackPressed();turn(-1,300);assertTrue(sent.isEmpty());
        turn(-1,360);assertEquals(java.util.List.of(Wire.Op.NEXT),sent);
    }
    @Test public void previewNeverControlsPhoneAndSelectedSensitivityPersists(){
        connected();owner.showPage(WatchActivity.MENU);layout(360,360);
        click("转腕与表冠");click("表冠灵敏度 · 中");
        click("灵敏度低");assertTrue(visible("灵敏度低").isSelected());
        turn(-1,1000);turn(-1,1100);visible("试转表冠");
        turn(-1,1200);visible("下一步 · 1 次");assertTrue(sent.isEmpty());
        swipeList(true);visible("表冠灵敏度 · 低");
        swipeList(false);visible("更多操作");
        swipeList(false);assertSame(dial,root.getChildAt(0));assertTrue(sent.isEmpty());
        turn(-1,1500);turn(-1,1600);assertTrue(sent.isEmpty());turn(-1,1700);
        assertEquals(java.util.List.of(Wire.Op.NEXT),sent);
        activity.recreate();
        CrownInput again=org.robolectric.util.ReflectionHelpers.getField(activity.get(),"crown");
        assertEquals(CrownInput.LOW,again.level());
    }
    @Test public void backRestoresParentScrollAndHonorsDirectEntry(){
        owner.showPage(WatchActivity.MENU);layout(360,360);
        root.getChildAt(0).scrollTo(0,180);int before=root.getChildAt(0).getScrollY();
        assertTrue(before>0);
        click("自动间隔  12s");click("连接手机");swipeList(true);
        visible("视频间隔");owner.onBackPressed();layout(360,360);pass(20);
        visible("更多操作");assertEquals(before,root.getChildAt(0).getScrollY());
        swipeList(false);assertSame(dial,root.getChildAt(0));
        owner.showPage(WatchActivity.SPEED);layout(360,360);
        swipeList(true);assertSame(dial,root.getChildAt(0));
    }
    @Test public void aSwipeOverAButtonCannotAlsoPressIt(){
        connected();owner.showPage(WatchActivity.MENU);layout(360,360);
        View theme=visible("切换为浅色");
        int y=theme.getTop()+theme.getHeight()/2;
        listTouch(MotionEvent.ACTION_DOWN,90,y);
        listTouch(MotionEvent.ACTION_UP,265,y+1);
        pass(90);assertSame(dial,root.getChildAt(0));assertFalse(owner.light());
        assertTrue(sent.isEmpty());
    }
    @Test public void verticalScrollShortDragCancelAndDiagonalDoNotGoBack(){
        owner.showPage(WatchActivity.MENU);layout(360,360);
        View panel=root.getChildAt(0);
        listTouch(MotionEvent.ACTION_DOWN,80,118);listTouch(MotionEvent.ACTION_MOVE,115,118);
        listTouch(MotionEvent.ACTION_UP,126,120);assertSame(panel,root.getChildAt(0));
        listTouch(MotionEvent.ACTION_DOWN,80,118);listTouch(MotionEvent.ACTION_MOVE,235,120);
        listTouch(MotionEvent.ACTION_CANCEL,270,120);assertSame(panel,root.getChildAt(0));
        listTouch(MotionEvent.ACTION_DOWN,65,200);listTouch(MotionEvent.ACTION_MOVE,165,105);
        listTouch(MotionEvent.ACTION_UP,258,50);assertSame(panel,root.getChildAt(0));
        listTouch(MotionEvent.ACTION_DOWN,185,300);listTouch(MotionEvent.ACTION_MOVE,184,230);
        listTouch(MotionEvent.ACTION_MOVE,180,92);listTouch(MotionEvent.ACTION_UP,150,80);
        assertSame(panel,root.getChildAt(0));assertTrue(panel.getScrollY()>0);
    }
    @Test public void settingsSwipesDoNotApprovePairingOrLikeOrRemove(){
        connected();owner.showPage(WatchActivity.MENU);layout(360,360);
        click("双击点赞 · 关");swipeList(false);
        visible("更多操作");assertFalse(owner.getSharedPreferences("dial",0).getBoolean("like",false));
        click("手机连接");owner.showPage(WatchActivity.REMOVE);layout(360,360);
        swipeList(true);visible("手机连接");swipeList(false);visible("更多操作");
        assertTrue(sent.isEmpty());
        WatchLink link=org.robolectric.util.ReflectionHelpers.getField(owner,"link");
        link.chooseSecond();owner.showPage(WatchActivity.COMPARE);layout(360,360);
        swipeList(true);visible("手机连接");assertFalse(link.choosing());assertFalse(link.confirmed());
    }
    @Test public void gearMenuReturnsToPanelAndBothPanelSwipesAreLocal(){
        connected();
        for(boolean left:new boolean[]{true,false}){
            dial.togglePanel();layout(360,360);
            touch(300,180);layout(360,360);visible("更多操作");
            swipeList(left);assertSame(dial,root.getChildAt(0));assertTrue(dial.panel());
            motion(MotionEvent.ACTION_DOWN,180,180);
            motion(MotionEvent.ACTION_MOVE,left?105:250,181);
            motion(MotionEvent.ACTION_UP,left?40:320,184);
            assertFalse(dial.panel());assertTrue(sent.isEmpty());
        }
    }
    @Test public void multiTouchAndAReversedShortMovementNeverNavigate(){
        owner.showPage(WatchActivity.MENU);layout(360,360);
        View list=root.getChildAt(0);
        listTouch(MotionEvent.ACTION_DOWN,90,140);
        listTouch(MotionEvent.ACTION_MOVE,218,137);
        listTouch(MotionEvent.ACTION_POINTER_DOWN,225,140);
        listTouch(MotionEvent.ACTION_UP,278,140);
        assertSame(list,root.getChildAt(0));
        listTouch(MotionEvent.ACTION_DOWN,263,115);
        listTouch(MotionEvent.ACTION_MOVE,77,118);
        listTouch(MotionEvent.ACTION_UP,245,115);
        assertSame(list,root.getChildAt(0));assertFalse(owner.light());
    }
}
