package cn.qingbo.remote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.List;
import static cn.qingbo.remote.Ui.*;

public final class WatchActivity extends Activity implements WatchLink.Display, WristInput.Listener {
    static final int DIAL=0,MENU=1,CONNECT=2,DEVICES=3,SPEED=4,MOTION=5,HELP=6,
            SCAN=7,COMPARE=8,REQUEST=9,REMOVE=10,LIKE=11,CROWN=12,TWIST_TEST=13,DISPLAY=14,GLOBAL=15;
    private static final int LIGHT_NOTIFICATIONS=85;
    private final Runnable lightChange=this::refreshGlobal;
    private long resumeLinkBy;
    private final android.os.Handler lifecycle=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable closeIdleLink=()->{
        resumeLinkBy=0;
        if(!this.foreground)this.link.pause();
    };
    private static final int SCAN_REQUEST=82;
    private VisitScanner scan;
    private boolean continuePending;
    private int previousSlot=-1;
    private String lastCode="",lastProblem="";
    boolean light(){return prefs.getBoolean("light",false);}
    private int ink(){return light()?0xff131316:Ui.WHITE;}
    private int blue(){return light()?0xff1269ee:0xff69aaff;}
    private int pageColor(){return light()?0xfff1f2f5:0xff000000;}
    private static final int BT_REQUEST=36;
    private Ui u;
    private SharedPreferences prefs;
    private WatchLink link;
    private DialView dial;
    private FrameLayout root;
    private ScrollView panel;
    private LinearLayout content;
    private TextView connectionText;
    private int page;
    private boolean foreground,twist,keepThisTime,menuFromPanel;
    boolean locked;
    private final CrownInput crown=new CrownInput();
    private ProgressBar trialProgress;
    private TextView trialResult;
    private int trialCount;
    private final Runnable clearTrial=()->{
        if(trialProgress!=null)trialProgress.setProgress(0);
    };
    private static final class ParentPage {
        final int page,scroll;
        ParentPage(int page,int scroll){this.page=page;this.scroll=scroll;}
    }
    private final ArrayDeque<ParentPage> history=new ArrayDeque<>();
    private WristInput wrist;
    private TextView sensorStatus;
    private long lastMeter;
    private int twistAxis,twistLevel;
    private boolean reverseTwist;
    private static final String[] AXES={"自动","横向 X","纵向 Y","垂直 Z"};
    private final TwistDetector detector = new TwistDetector();
    private int previousMode=-1,previousInterval=-1;
    private boolean previousAuto,previousOnline;
    private int insetLeft,insetRight,insetTop,insetBottom;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.edge(getWindow(),getSharedPreferences("dial",0).getBoolean("light",false));
        useWholeWatchScreen();
        u=new Ui(this); link=new WatchLink(this,this,BuildConfig.CLASSIC);prefs=link.prefs;
        crown.setLevel(prefs.getInt(CrownInput.PREF,CrownInput.NORMAL));
        wrist=new WristInput(getSystemService(SensorManager.class),prefs.getInt("wristSensor",0),this);
        twist=prefs.getBoolean("twistEnabled",false)&&wrist.supported();
        reverseTwist=prefs.getBoolean("reverseTwist",false);
        twistAxis=prefs.getInt("twistAxis",TwistDetector.AUTO);
        if(twistAxis<0||twistAxis>=AXES.length)twistAxis=TwistDetector.AUTO;
        twistLevel=prefs.getInt("twistLevel",TwistDetector.NORMAL);
        if(twistLevel<0||twistLevel>TwistDetector.HIGH)twistLevel=TwistDetector.NORMAL;
        detector.configure(twistAxis,twistLevel);
        root=new FrameLayout(this);root.setBackgroundColor(pageColor());
        dial=new DialView(this,link);
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            if(BuildConfig.CLASSIC) {
                // A few standalone watch ROMs report the full phone navigation bar height
                // in immersive mode. Keep physical cutouts only, not hidden system bars.
                if(Build.VERSION.SDK_INT>=28 && insets.getDisplayCutout()!=null) {
                    android.view.DisplayCutout cut=insets.getDisplayCutout();
                    root.setPadding(cut.getSafeInsetLeft(),cut.getSafeInsetTop(),cut.getSafeInsetRight(),cut.getSafeInsetBottom());
                } else root.setPadding(0,0,0,0);
                return insets;
            }
            insetLeft=insets.getSystemWindowInsetLeft(); insetRight=insets.getSystemWindowInsetRight();
            insetTop=insets.getSystemWindowInsetTop(); insetBottom=insets.getSystemWindowInsetBottom();
            boolean round=roundScreen();
            // On round Wear OS displays system bars float over the rim. Reserve the flat "chin".
            root.setPadding(insetLeft,round?0:insetTop,insetRight,insetBottom);
            return insets;
        });
        setContentView(root);
        showPage(DIAL);
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if(focus){
            useWholeWatchScreen();
            if(root!=null)syncScreen();
        }
    }
    @SuppressWarnings("deprecation")
    private void useWholeWatchScreen() {
        // Standalone Android watch ROMs sometimes reserve both phone-sized system bars.
        // Leave actual Wear OS insets to the platform, and allow an edge swipe to reveal bars.
        if(!BuildConfig.CLASSIC)return;
        if(Build.VERSION.SDK_INT>=30) {
            android.view.WindowInsetsController controller=getWindow().getInsetsController();
            if(controller!=null) {
                controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(android.view.WindowInsets.Type.systemBars());
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    |View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    |View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    |View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }
    @Override protected void onResume() {
        super.onResume();
        lifecycle.removeCallbacks(closeIdleLink);
        if(resumeLinkBy!=0&&WatchLink.now()>=resumeLinkBy)link.pause();
        resumeLinkBy=0;
        foreground=true;
        GlobalLight.observe(lightChange);
        if(page==DISPLAY||page==MENU||page==GLOBAL){
            int y=panel.getScrollY();showPage(page);restoreScroll(y);
        }
        if (page==DEVICES) showPage(DEVICES);
        link.resume();
        if(continuePending){continuePending=false;secondPhone();}
        else if(page==SCAN||page==COMPARE||page==REQUEST)showPage(CONNECT);
        redraw();
    }
    @Override protected void onPause() {
        GlobalLight.detach(lightChange);
        PowerManager power=getSystemService(PowerManager.class);
        // Some watch systems briefly suspend the activity when the wrist points
        // away. Retain only an idle transport, never sensor input or queued actions.
        boolean shortBlackout=canTwist()&&!link.working()&&!isFinishing()&&power!=null&&!power.isInteractive();
        foreground=false;stopScan();
        crown.reset();
        root.removeCallbacks(clearTrial);clearTrial.run();
        keepThisTime=false;locked=false;dial.updateLabels();
        detector.reset();
        dial.closePanel();
        if(shortBlackout){
            resumeLinkBy=WatchLink.now()+2000;
            lifecycle.postDelayed(closeIdleLink,2000);
        }else link.pause();
        syncHardware();super.onPause();
    }
    @Override protected void onDestroy() {
        GlobalLight.detach(lightChange);
        lifecycle.removeCallbacks(closeIdleLink);
        wrist.enable(false);root.removeCallbacks(clearTrial);
        link.pause();super.onDestroy();
    }

    @Override public void redraw() {
        syncHardware();
        boolean joined = link.online() && !previousOnline;
        if (previousSlot!=link.slot() || previousMode!=link.mode || previousAuto!=link.auto() || previousInterval!=link.interval() || previousOnline!=link.online()) {
            if(previousSlot!=link.slot()||previousMode!=link.mode||previousOnline!=link.online()){
                dial.targetChanged();crown.reset();
                if(page!=TWIST_TEST)detector.reset();
            }
            previousSlot=link.slot();previousMode=link.mode;previousAuto=link.auto();previousInterval=link.interval();previousOnline=link.online();
            dial.updateLabels();
        }
        dial.invalidate();
        if (joined && foreground && (page==CONNECT||page==COMPARE)) {
            showPage(DIAL);
            feedback(link.status==Wire.Status.OK ? "手机已连接" : link.status.label,false,true);
            return;
        }
        if(!lastCode.equals(link.compareCode()) || !lastProblem.equals(link.problem)) {
            lastCode=link.compareCode();lastProblem=link.problem;
            if(foreground&&page==COMPARE){showPage(COMPARE);return;}
        }
        if (joined && foreground && page==DIAL && link.status!=Wire.Status.OK) {
            dial.tell(link.status.label,link.status!=Wire.Status.OUTSIDE);
        }
        if (connectionText!=null) {
            String text=link.online() && link.status!=Wire.Status.OK ? "已连接 · "+link.state() : link.state();
            if (!text.contentEquals(connectionText.getText())) connectionText.setText(text);
            connectionText.setTextColor(link.online()?blue():light()?0xff76532b:0xffffc293);
        }
    }
    private void syncHardware() {
        // The phone rechecks its actual foreground window for every command. A cached
        // OUTSIDE status may be several seconds old when the user returns to the app.
        boolean listen=foreground&&(page==TWIST_TEST||canTwist());
        wrist.enable(listen);
        if(!listen)detector.reset();
        syncScreen();
    }
    private boolean canTwist(){
        return page==DIAL&&!dial.panel()&&twist&&!locked&&!link.auto()&&!link.timerPending()&&link.online();
    }
    private void syncScreen(){
        boolean checking=page==SCAN&&scan!=null&&scan.scanning()
                ||page==COMPARE&&(link.waiting()||link.problem.isEmpty()&&!link.choosing());
        boolean shouldLight=foreground&&(GlobalLight.active()||prefs.getBoolean("keepScreenOn",false)||keepThisTime||
                checking||page==TWIST_TEST||(page==DIAL&&(link.auto()||wrist.running())));
        int flag=WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if(shouldLight!=((getWindow().getAttributes().flags&flag)!=0)){
            if(shouldLight)getWindow().addFlags(flag);
            else getWindow().clearFlags(flag);
        }
    }
    @Override public void sourceChanged(){
        detector.reset();lastMeter=0;
        if(sensorStatus!=null){
            sensorStatus.setText(wrist.status());
            trialProgress.setProgress(0);
        }
        if(foreground&&page==DIAL&&!wrist.running())feedback(wrist.status(),true,true);
        syncScreen();
    }
    @Override public void wristMotion(long nanos,float x,float y,float z){
        if(!foreground||!wrist.running())return;
        boolean testing=page==TWIST_TEST;
        if(!testing&&(!canTwist()||dial.touchPending())){
            detector.reset();return;
        }
        int d=detector.update(nanos,x,y,z);
        boolean next=(d>0)^reverseTwist;
        if(testing){
            if(d!=0){
                trialResult.setText(getString(next?R.string.crown_trial_next:R.string.crown_trial_previous,++trialCount));
                trialProgress.setProgress(100);lastMeter=nanos+300_000_000L;
                haptic(false);
            }else if(nanos-lastMeter>=70_000_000L){
                trialProgress.setProgress(Math.round(detector.progress()*100));lastMeter=nanos;
            }
            return;
        }
        if(d==0)return;
        if(link.working()){feedback("等待手机响应",false,false);return;}
        step(next);
    }
    @SuppressWarnings("deprecation")
    private void haptic(boolean bad) {
        if (!prefs.getBoolean("haptic",true)) return;
        try {
            Vibrator vib=getSystemService(Vibrator.class);
            if(vib!=null && vib.hasVibrator()) vib.vibrate(bad
                    ? VibrationEffect.createWaveform(new long[]{0,20,60,20},-1)
                    : VibrationEffect.createOneShot(19,VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (RuntimeException ignored) {}
    }
    @Override public void feedback(String msg,boolean error,boolean vibration) {
        if (!foreground) return;
        if(vibration) haptic(error);
        if(page==DIAL) dial.tell(msg,error);
    }
    boolean dialVisible(){return foreground&&page==DIAL;}
    void panelChanged(){crown.reset();haptic(false);syncHardware();}
    void doubleTap(){
        if(!dialVisible()||locked||link.mode!=Wire.VIDEO||!connectedOrGuide())return;
        if(!prefs.getBoolean("like",false)){showPage(LIKE);return;}
        link.command(Wire.Op.DOUBLE_TAP);
    }
    void panelVolume(boolean up){
        if(link.mode!=Wire.VIDEO){feedback("请切换到视频模式",true,true);return;}
        volume(up);
    }
    void phoneBack(){
        if(!locked&&connectedOrGuide())link.command(Wire.Op.BACK);
    }
    void pressed(int id) {
        if(locked) return;
        switch(id) {
            case PadLogic.PHONE:switchPhone();break;
            case PadLogic.LEFT: case PadLogic.RIGHT:
                if(!connectedOrGuide())return;
                if(link.mode==Wire.BOOK)step(id==PadLogic.LEFT);
                else link.command(id==PadLogic.LEFT?Wire.Op.SWIPE_LEFT:Wire.Op.SWIPE_RIGHT);
                break;
            case PadLogic.MODE:
                link.setMode(1-link.mode);haptic(false);break;
            case PadLogic.MORE:showPage(MENU);break;
            case PadLogic.AUTO:
                if(!link.online()) showPage(CONNECT);
                else link.toggleAuto();
                break;
            case PadLogic.PREV:step(false);break;
            case PadLogic.NEXT:step(true);break;
            case PadLogic.PRIMARY:
                if(!connectedOrGuide()) return;
                if(link.mode==Wire.BOOK) link.command(Wire.Op.NEXT);
                else link.command(Wire.Op.TOGGLE);
                break;
            default:break;
        }
    }
    private boolean connectedOrGuide() {
        if(link.online()) return true;
        showPage(CONNECT);return false;
    }
    void step(boolean next) {
        if(locked || !connectedOrGuide()) return;
        link.command(next?Wire.Op.NEXT:Wire.Op.PREVIOUS);
    }
    void volume(boolean up) {
        if(locked || link.mode!=Wire.VIDEO || !connectedOrGuide()) return;
        link.command(up?Wire.Op.LOUDER:Wire.Op.SOFTER);
    }
    private void rotate(float delta,long time,boolean key) {
        if(!foreground||locked){crown.reset();return;}
        if(page!=DIAL&&page!=CROWN){
            if(panel!=null)panel.scrollBy(0,crown.scrollPixels(delta,time,key,u.density));
            return;
        }
        int direction=crown.turn(delta,time,key);
        boolean next=(direction<0)^prefs.getBoolean("reverseKnob",false);
        if(page==CROWN){
            if(direction!=0){
                trialCount++;
                trialResult.setText(getString(next?R.string.crown_trial_next:R.string.crown_trial_previous,trialCount));
                haptic(false);
            }
            if(direction!=0||crown.progress()>0){
                trialProgress.setProgress(direction!=0?100:Math.round(100*crown.progress()));
                root.removeCallbacks(clearTrial);root.postDelayed(clearTrial,CrownInput.IDLE_MS);
            }
            return;
        }
        if(direction==0)return;
        if(dial.panel())panelVolume(next);
        else if(link.mode==Wire.VIDEO&&prefs.getBoolean("knobVolume",false))volume(next);
        else step(next);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if(e.getAction()==MotionEvent.ACTION_SCROLL && (e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)
                || e.isFromSource(InputDevice.SOURCE_MOUSE))) {
            float delta=e.getAxisValue(MotionEvent.AXIS_SCROLL);
            if(delta==0) delta=e.getAxisValue(MotionEvent.AXIS_VSCROLL);
            rotate(delta,e.getEventTime(),false);
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        // Standalone watches may expose the crown as D-pad, page or navigation keys.
        int direction;
        switch(e.getKeyCode()){
            case KeyEvent.KEYCODE_DPAD_UP:case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_PAGE_UP:case KeyEvent.KEYCODE_NAVIGATE_PREVIOUS:
                direction=1;break;
            case KeyEvent.KEYCODE_DPAD_DOWN:case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_PAGE_DOWN:case KeyEvent.KEYCODE_NAVIGATE_NEXT:
                direction=-1;break;
            default:return super.dispatchKeyEvent(e);
        }
        if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)rotate(direction,e.getEventTime(),true);
        return true;
    }
    @Override public boolean onKeyDown(int key,KeyEvent e) {
        if(page==DIAL && !locked && e.getRepeatCount()==0) {
            switch(key) {
                case KeyEvent.KEYCODE_STEM_1:case KeyEvent.KEYCODE_STEM_2:
                    dial.togglePanel();return true;
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:pressed(PadLogic.PRIMARY);return true;
                default:break;
            }
        }
        return super.onKeyDown(key,e);
    }
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if(page==DIAL&&dial.panel()){dial.togglePanel();return;}
        if(page==DIAL) {super.onBackPressed();return;}
        backPage();
    }
    private void openChild(int dest) {
        history.push(new ParentPage(page,panel.getScrollY()));
        showPage(dest);
    }
    private void backPage() {
        if(page==SCAN||page==COMPARE||page==REQUEST){stopScan();link.cancelChoice();showPage(CONNECT);return;}
        if(page==DEVICES||page==REMOVE){showPage(CONNECT);return;}
        if(!history.isEmpty()){
            ParentPage previous=history.pop();
            showPage(previous.page);
            restoreScroll(previous.scroll);
            return;
        }
        if(page==MENU&&menuFromPanel){
            showPage(DIAL);dial.togglePanel();return;
        }
        if(page==GLOBAL){showPage(DISPLAY);return;}
        showPage(page==CROWN||page==TWIST_TEST?MOTION:page==HELP||page==MOTION||page==DISPLAY?MENU:DIAL);
    }
    private void restoreScroll(int y) {
        ScrollView target=panel;
        if(target!=null&&y>0)target.post(()->{if(panel==target)target.scrollTo(0,y);});
    }
    boolean roundScreen() {
        int shape=prefs.getInt("shape",0);
        return shape==0?getResources().getConfiguration().isScreenRound():shape==1;
    }
    void showPage(int dest) {
        crown.reset();
        root.removeCallbacks(clearTrial);trialProgress=null;trialResult=null;sensorStatus=null;
        if(dest!=page){wrist.enable(false);detector.reset();}
        if(dest==DIAL){history.clear();menuFromPanel=false;}
        if(page==DIAL&&dest==MENU)menuFromPanel=dial.panel();
        if(dest!=SCAN)stopScan();
        if(dest!=DIAL){dial.closePanel();link.stopAuto(false);}
        root.setBackgroundColor(pageColor());
        if(dest==COMPARE)getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        page=dest;connectionText=null;root.removeAllViews();
        panel=null;
        if(page==DIAL) {
            root.addView(dial,new FrameLayout.LayoutParams(MATCH,MATCH));
            dial.updateLabels();redraw();return;
        }
        panel=new SwipeBackScrollView(this,this::backPage);
        panel.setOverScrollMode(View.OVER_SCROLL_NEVER);panel.setVerticalScrollBarEnabled(false);
        content=u.col();
        boolean round=roundScreen();
        int width=getResources().getConfiguration().screenWidthDp;
        int side=Math.max(9,Math.min(30,Math.round(width*(round?.12f:.075f))));
        u.pad(content,side,round?25:14,side,round?36:18);
        panel.addView(content,new ScrollView.LayoutParams(MATCH,WRAP));
        root.addView(panel,new FrameLayout.LayoutParams(MATCH,MATCH,Gravity.CENTER));
        switch(dest) {
            case MENU:menu();break;
            case CONNECT:connections();break;
            case DEVICES:devices();break;
            case SPEED:speed();break;
            case MOTION:motion();break;
            case CROWN:crownSettings();break;
            case TWIST_TEST:twistTest();break;
            case DISPLAY:displaySettings();break;
            case GLOBAL:globalSettings();break;
            case HELP:help();break;
            case REQUEST:permissionPage();break;
            case SCAN:invitations();break;
            case COMPARE:verification();break;
            case REMOVE:removePage();break;
            case LIKE:likePage();break;
            default:break;
        }
        if(dest!=COMPARE&&dest!=SCAN&&dest!=REQUEST&&dest!=REMOVE)item(Symbol.BACK,"返回蓝环",false,() -> showPage(DIAL));
        redraw();
    }
    private TextView title(String s) {
        TextView t=u.text(s,15.5f,ink(),BOLD);t.setGravity(Gravity.CENTER);u.fill(content,t);u.gap(content,6);return t;
    }
    private TextView note(String s) {
        TextView t=u.text(s,11.7f,light()?0xff646570:0xffb8b8c0,NORMAL);t.setGravity(Gravity.CENTER);
        t.setLineSpacing(u.dp(3),1f);u.pad(t,2,1,2,6);u.fill(content,t);return t;
    }
    private void item(int icon,String label,boolean highlight,Runnable action) {
        int color=highlight?0xffffffff:ink();
        LinearLayout row=u.row();row.setGravity(Gravity.CENTER_VERTICAL);
        u.pad(row,12,8,10,8);row.setMinimumHeight(u.dp(42));
        row.setBackground(u.press(highlight?Ui.BLUE:light()?0xffffffff:0xff242529,roundScreen()?23:16));
        u.add(row,new Symbol(this,icon,highlight?0xffffffff:blue()),17,17);
        TextView text=u.text(label,12.4f,color,MEDIUM);
        u.add(row,text,0,WRAP,1,8,0,0,0);
        ScrollView origin=panel;
        u.action(row,label,()->{if(foreground&&panel==origin)action.run();});
        u.fill(content,row);u.gap(content,5);
    }
    private void menu() {
        title("更多操作");
        item(Symbol.LINK,"手机连接",false,() -> openChild(CONNECT));
        item(light()?Symbol.MOON:Symbol.SUN,light()?"切换为深色":"切换为浅色",false,()->{
            prefs.edit().putBoolean("light",!light()).apply();
            Ui.edge(getWindow(),light());useWholeWatchScreen();showPage(DIAL);haptic(false);
        });
        item(Symbol.HAND,"转腕与表冠",twist,() -> openChild(MOTION));
        boolean always=prefs.getBoolean("keepScreenOn",false);
        item(Symbol.SUN,"屏幕常亮 · "+(GlobalLight.active()?"全局":always?"前台":keepThisTime?"本次":"自动"),
                GlobalLight.active()||always||keepThisTime,()->openChild(DISPLAY));
        item(Symbol.TOUCH,prefs.getBoolean("like",false)?"双击点赞 · 开":"双击点赞 · 关",false,()->openChild(LIKE));
        item(Symbol.TIMER,"自动间隔  "+link.interval()+"s",false,() -> openChild(SPEED));
        int shape=prefs.getInt("shape",0);
        item(Symbol.WATCH,"屏幕 · "+new String[]{"自动","圆屏","方屏"}[shape],false,() -> {
            int next=(shape+1)%3;
            prefs.edit().putInt("shape",next).apply();
            root.requestApplyInsets();showPage(DIAL);
            feedback(new String[]{"跟随系统","圆屏布局","方屏布局"}[next],false,true);
        });
        item(Symbol.LOCK,"防误触",false,() -> {locked=true;showPage(DIAL);haptic(false);});
        item(Symbol.HAPTIC,prefs.getBoolean("haptic",true)?"振动已开":"振动已关",false,() -> toggle("haptic",true,MENU));
        item(Symbol.HELP,"操作指南",false,() -> openChild(HELP));
        note("左滑或右滑返回上一级");
    }
    private void toggle(String key,boolean def,int dest) {
        int scroll=panel==null?0:panel.getScrollY();
        prefs.edit().putBoolean(key,!prefs.getBoolean(key,def)).apply();
        showPage(dest);restoreScroll(scroll);haptic(false);
    }
    private void displaySettings(){
        title("屏幕常亮");
        boolean global=GlobalLight.active();
        boolean always=!global&&prefs.getBoolean("keepScreenOn",false);
        boolean automatic=!global&&!always&&!keepThisTime;
        item(Symbol.SUN,global?"全局常亮 · 已开":"全局常亮",global,()->openChild(GLOBAL));
        item(automatic?Symbol.CHECK:Symbol.CLOCK,"自动",automatic,()->setDisplay(false,false));
        item(keepThisTime&&!global?Symbol.CHECK:Symbol.TIMER,"仅本次常亮",keepThisTime&&!global,()->setDisplay(false,true));
        item(always?Symbol.CHECK:Symbol.SUN,"前台常亮",always,()->setDisplay(true,false));
        item(Symbol.TUNE,"系统显示设置",false,this::openDisplaySettings);
        note("前台常亮会保存。离开轻拨后关闭，打开时恢复。");
        note("自动模式仅在转腕工作、试转、自动切换或连接核对时亮屏。长时间常亮更耗电。");
    }
    private void setDisplay(boolean always,boolean once){
        prefs.edit().putBoolean("keepScreenOn",always).apply();
        keepThisTime=once;
        if(GlobalLight.active()||GlobalLight.starting())GlobalLight.stop(this);
        else showPage(DISPLAY);
        haptic(false);
    }
    private void refreshGlobal(){
        if(!foreground)return;
        syncScreen();
        if(page==GLOBAL||page==DISPLAY||page==MENU){
            int y=panel.getScrollY();
            showPage(page);
            if(page!=GLOBAL)restoreScroll(y);
        }else if(page==DIAL&&!GlobalLight.error().isEmpty())feedback("全局常亮启动失败",true,true);
    }
    private void openDisplaySettings(){
        openSystem(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
    }
    private void globalSettings(){
        title("全局常亮");
        if(GlobalLight.starting())note("正在开启…");
        else if(GlobalLight.active()){
            int minutes=GlobalLight.minutes();
            note((GlobalLight.holding()?"已开启 · ":"待亮屏 · ")+(minutes==0?"直到关闭":minutes+" 分钟"));
            item(Symbol.STOP,"结束全局常亮",true,()->GlobalLight.stop(this));
            note("结束后恢复原亮屏模式。");
        }else if(!GlobalLight.error().isEmpty())note(GlobalLight.error());
        else note("跨应用请求亮屏，更耗电。");
        if(!GlobalLight.starting()){
            for(int minutes:new int[]{15,30,60,0}){
                String label=minutes==0?"直到手动关闭":minutes+" 分钟";
                item(GlobalLight.minutes()==minutes?Symbol.CHECK:Symbol.TIMER,label,false,()->
                        GlobalLight.start(this,minutes));
            }
        }
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                !=android.content.pm.PackageManager.PERMISSION_GRANTED){
            item(Symbol.HAND,"允许常亮通知",false,()->requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},LIGHT_NOTIFICATIONS));
            note("允许通知后可从通知栏结束常亮。");
        }
        note("系统落腕息屏仍可能生效。试试小幅转腕，或在系统里开启第三方应用常亮。");
        item(Symbol.TUNE,"系统显示设置",false,this::openDisplaySettings);
        note("不会强制唤醒黑屏或锁屏。屏幕恢复后，在剩余时间内继续常亮。");
    }
    private void connections() {
        title("手机连接");
        connectionText=note(link.state());
        item(link.second()?Symbol.PHONE:Symbol.CHECK,link.classic()&&prefs.getString("peer","").isEmpty()?"设置手机 1":"手机 1 · 已配对",!link.second(),this::goHome);
        boolean known=LinkVault.remembered(this);
        item(known?link.second()?Symbol.CHECK:Symbol.PHONE:Symbol.PLUS,
                known?"手机 2 · 已授权":"添加手机 2",link.second(),this::secondPhone);
        if(link.online())item(Symbol.BACK,"回到蓝环",false,()->showPage(DIAL));
        if(link.classic()){
            item(Symbol.BT,"选择手机 1",false,this::pick);
            note("手机 1 · "+prefs.getString("peerName","未选择"));
        } else note("手机 1 使用 Wear OS 系统配对");
        if(known){
            note("手机 2 · 编号 "+LinkVault.number(this));
            item(Symbol.CLOSE,"移除手机 2",false,()->showPage(REMOVE));
            if(!link.online()&&link.second())note("如只有一端已记住，请在已授权的一端移除记录，再重新添加。");
        }
        item(Symbol.REFRESH,"重新连接",false,() -> {
            if(link.second())secondPhone();
            else {link.reconnect();haptic(false);}
        });
        note("点顶部手机编号切换手机。切换时先停止自动操作，再连接所选设备。");
    }
    private void goHome(){
        stopScan();link.returnToMain();
        if(link.classic()&&prefs.getString("peer","").isEmpty()){pick();return;}
        showPage(DIAL);feedback("切到手机 1",false,true);
    }
    private void secondPhone() {
        if(link.second()&&link.online()){showPage(DIAL);return;}
        stopScan();link.chooseSecond();
        if(!VisitScanner.granted(this)){
            showPage(REQUEST);return;
        }
        continueSecond();
    }
    private void continueSecond(){
        int number=LinkVault.number(this);
        if(!BluetoothTools.ready(this)||!VisitScanner.hasLocation(this)){
            showPage(REQUEST);return;
        }
        if(number!=0){
            showPage(DIAL);link.join(null,number);feedback("切到手机 2",false,true);
        } else {
            showPage(SCAN);
            scan=new VisitScanner(this,()->{
                if(foreground && page==SCAN)showPage(SCAN);
            });
            scan.start();syncHardware();
        }
    }
    private void permissionPage(){
        title("添加手机 2");
        if(!VisitScanner.granted(this)){
            note(Build.VERSION.SDK_INT>=31?"需要附近设备权限，才能发现这部手机。":
                    "旧版安卓扫描低功耗蓝牙需定位权限。轻拨不读取地理位置。");
            item(Symbol.BT,"允许扫描",true,()->requestPermissions(VisitScanner.permissions(),SCAN_REQUEST));
            if(prefs.getBoolean("scanAsked",false))item(Symbol.TUNE,"应用权限",false,()->openSystem(
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.fromParts("package",getPackageName(),null))));
        }else if(!BluetoothTools.ready(this)){
            note("请打开手表蓝牙。");item(Symbol.BT,"蓝牙设置",true,()->openSystem(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        }else if(!VisitScanner.hasLocation(this)){
            note("此版本安卓需要打开系统定位，才能扫描蓝牙邀请。");
            item(Symbol.TUNE,"定位设置",true,()->openSystem(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        }
        item(Symbol.REFRESH,"继续连接",false,this::secondPhone);
        item(Symbol.BACK,"返回手机 1",false,this::goHome);
    }
    private void openSystem(Intent i){
        try{startActivity(i);}catch(RuntimeException e){
            try{startActivity(new Intent(Settings.ACTION_SETTINGS));}catch(RuntimeException ignored){note("请从手表系统设置中开启");}
        }
    }
    private void invitations(){
        title("添加手机 2");
        note(scan==null?"正在查找邀请…":scan.message);
        if(scan!=null)for(java.util.Map.Entry<BluetoothDevice,Integer> found:scan.results.entrySet()){
            int id=found.getValue();BluetoothDevice device=found.getKey();
            item(Symbol.LINK,"邀请 "+id,true,()->{
                stopScan();showPage(COMPARE);link.join(device,id);
            });
        }
        note("在另一台手机上打开轻拨，点「手机 2 连接」发出邀请。");
        if(scan!=null&&!scan.scanning()&&scan.results.isEmpty())note("若手机已记住旧手表，请先在手机停止接收并移除授权。");
        if(scan==null||!scan.scanning())item(Symbol.REFRESH,"重新查找",false,this::secondPhone);
        item(Symbol.BACK,"返回手机 1",false,this::goHome);
    }
    private void verification(){
        title("手机 2");
        if(link.waiting()){
            String digits=link.compareCode();
            TextView code=u.single(digits.substring(0,3)+" "+digits.substring(3),25,ink(),BOLD);
            code.setGravity(Gravity.CENTER);code.setLetterSpacing(.025f);
            u.add(content,code,MATCH,39);
            if(!link.confirmed())item(Symbol.CHECK,"一致，记住",true,()->{
                link.compare(digits);if(link.waiting())showPage(COMPARE);
            });
            else note("等待手机确认");
            note("两边数字必须相同");
        }else {
            connectionText=note(link.state());
            if(!link.problem.isEmpty()){
                item(Symbol.REFRESH,"重新连接",true,this::secondPhone);
                note("如只有一端已记住，请在已授权的一端移除后再添加。");
            }
        }
        item(Symbol.CLOSE,"取消",false,()->{link.cancelChoice();showPage(CONNECT);});
    }
    private void likePage(){
        title("双击点赞");
        boolean on=prefs.getBoolean("like",false);
        note("开启后，连续轻点蓝环中心两下，会向已选的抖音或抖音极速版发送双击。请在视频播放页使用。");
        item(on?Symbol.CLOSE:Symbol.CHECK,on?"关闭双击":"开启双击",true,()->{
            prefs.edit().putBoolean("like",!on).apply();showPage(DIAL);
            feedback(on?"已关闭双击":"下次双击生效",false,true);
        });
        note("当前操作不会发送点赞。练习页可先本地试用。");
    }
    private void removePage(){
        title("移除手机 2？");note("不会改动手机 1 的系统配对。以后再添加时，也要先在手机 2 上移除授权。");
        item(Symbol.CLOSE,"确定移除",true,()->{stopScan();link.removeSecond();showPage(CONNECT);});
        item(Symbol.BACK,"取消",false,()->showPage(CONNECT));
    }
    private void stopScan(){if(scan!=null){scan.stop();scan=null;}}
    private void switchPhone(){
        link.stopAuto(false);
        if(link.second())goHome();
        else secondPhone();
    }
    private void pick() {
        if(!BluetoothTools.granted(this) && Build.VERSION.SDK_INT>=31) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},BT_REQUEST);return;
        }
        showPage(DEVICES);
    }
    @Override public void onRequestPermissionsResult(int rc,String[] perms,int[] results) {
        super.onRequestPermissionsResult(rc,perms,results);
        if(rc==LIGHT_NOTIFICATIONS&&page==GLOBAL){if(foreground)refreshGlobal();return;}
        if(rc==BT_REQUEST) showPage(DEVICES);
        if(rc==SCAN_REQUEST){
            prefs.edit().putBoolean("scanAsked",true).apply();
            if(foreground)secondPhone();else continuePending=true;
        }
    }
    @SuppressLint("MissingPermission")
    private void devices() {
        title("已配对手机");
        List<BluetoothDevice> paired=BluetoothTools.paired(this);
        if(!BluetoothTools.granted(this)) {
            note("需要附近设备权限才能连接已配对手机。");
            item(Symbol.BT,"重新授权",false,this::pick);
        } else if(paired.isEmpty()) note("请先打开蓝牙，在系统里配对手机。");
        for(BluetoothDevice d:paired) {
            String name=BluetoothTools.name(d);
            item(Symbol.PHONE,name+" · "+BluetoothTools.suffix(d),d.getAddress().equals(prefs.getString("peer","")),() -> {
                prefs.edit().putString("peer",d.getAddress()).putString("peerName",name).putBoolean("classic",true).apply();
                link.returnToMain();showPage(CONNECT);
            });
        }
        item(Symbol.TUNE,"蓝牙设置",false,() -> {
            try {startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));}
            catch(RuntimeException ignored) {try {startActivity(new Intent(Settings.ACTION_SETTINGS));} catch(RuntimeException e) {note("请从系统打开蓝牙设置");}}
        });
        item(Symbol.BACK,"连接状态",false,() -> showPage(CONNECT));
    }
    private void speed() {
        title(Ui.mode(link.mode)+"间隔");
        if(!link.online()) {
            note("连接手机后即可修改。");
            item(Symbol.LINK,"连接手机",true,() -> openChild(CONNECT));return;
        }
        note("自动模式 "+link.rest+" 分钟后停止");
        int[] options=link.mode==Wire.VIDEO?new int[]{5,8,12,15,20,30,45,60}:new int[]{8,12,18,25,30,40,50,60,90,120};
        for(int n:options) item(n==link.interval()?Symbol.CHECK:Symbol.TIMER,n+" 秒",n==link.interval(),() -> {
            showPage(DIAL);link.command(Wire.Op.INTERVAL,n);
        });
        note("在手机上可按秒微调");
    }
    private void motion() {
        title("转腕与表冠");
        if(wrist.supported()){
            item(Symbol.HAND,twist?"转腕遥控 · 开":"转腕遥控 · 关",twist,()->{
                twist=!twist;
                prefs.edit().putBoolean("twistEnabled",twist).apply();
                showPage(DIAL);
                if(!twist)feedback("已关闭转腕",false,true);
                else if(!link.online())feedback("转腕已开，请连接手机",false,true);
                else if(wrist.running())feedback("转腕已开，转动后回正",false,true);
            });
        }
        item(Symbol.TUNE,"转腕测试与调节",false,()->openChild(TWIST_TEST));
        if(wrist.supported()){
            item(Symbol.FLIP,reverseTwist?"转腕方向 · 反向":"转腕方向 · 正向",false,()->{
                reverseTwist=!reverseTwist;
                prefs.edit().putBoolean("reverseTwist",reverseTwist).apply();
                showPage(MOTION);haptic(false);
            });
        }
        item(Symbol.CROWN,"表冠灵敏度 · "+CrownInput.label(crown.level()),false,()->openChild(CROWN));
        item(Symbol.FLIP,prefs.getBoolean("reverseKnob",false)?"表冠反向":"表冠正向",false,() -> toggle("reverseKnob",false,MOTION));
        item(Symbol.MUSIC,prefs.getBoolean("knobVolume",false)?"视频调音量":"视频切换",false,() -> toggle("knobVolume",false,MOTION));
        note("仅支持能向应用发送旋转事件的表冠或表圈。");
        note("转腕开关会记住。连接手机、回到蓝环后生效。防误触、控制面板和自动切换期间暂停。");
    }
    private void twistTest(){
        title("转腕测试");
        if(!wrist.supported()){
            note("系统未提供可用的运动传感器。请检查手表是否处于省电模式，或使用触屏和表冠。");
            item(Symbol.BACK,"返回转腕设置",false,this::backPage);
            return;
        }
        trialCount=0;lastMeter=0;
        trialResult=u.text("转动后回正",16,blue(),BOLD);
        trialResult.setGravity(Gravity.CENTER);
        trialResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.fill(content,trialResult);
        trialProgress=meter();
        sensorStatus=note(wrist.status());
        note(twistLevel==TwistDetector.HIGH?"轻转 12–15° 再回正。\n这里只计数。":
                "转约 25–30° 再回正。\n这里只计数。");
        levels(twistLevel,"转腕灵敏度",level->{
            twistLevel=level;
            prefs.edit().putInt("twistLevel",level).apply();
            resetTrial();
        });
        note("转腕黑屏可选高档轻转");
        item(Symbol.TUNE,"转轴 · "+AXES[twistAxis],false,()->{
            twistAxis=(twistAxis+1)%AXES.length;
            prefs.edit().putInt("twistAxis",twistAxis).apply();
            resetTrial();
        });
        item(Symbol.REFRESH,wrist.hasAlternatives()?"切换传感器":"重试传感器",false,()->{
            wrist.changeSource();
            prefs.edit().putInt("wristSensor",wrist.type()).apply();
            resetTrial();
        });
        note("无需连接手机。读数不动时可换传感器，方向相反请到上一级调整。");
        item(Symbol.BACK,"返回转腕设置",false,this::backPage);
    }
    private void resetTrial(){
        detector.configure(twistAxis,twistLevel);
        showPage(TWIST_TEST);haptic(false);
    }
    private void crownSettings() {
        title("表冠灵敏度");
        levels(crown.level(),"灵敏度",level->{
            prefs.edit().putInt(CrownInput.PREF,level).apply();
            crown.setLevel(level);
            showPage(CROWN);haptic(false);
        });
        trialCount=0;
        trialResult=u.text("试转表冠",14,blue(),BOLD);
        trialResult.setGravity(Gravity.CENTER);
        trialResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.fill(content,trialResult);
        trialProgress=meter();
        note("试转只计数，不控制手机。");
        note("太灵敏选低，太迟钝选高。自动保存，左右滑返回。");
    }
    private void levels(int selected,String label,java.util.function.IntConsumer choose){
        LinearLayout choices=u.row();
        choices.setBackground(u.round(light()?0xffffffff:0xff242529,24));
        u.pad(choices,3,3,3,3);
        for(int i=CrownInput.LOW;i<=CrownInput.HIGH;i++){
            final int level=i;
            boolean active=level==selected;
            TextView option=u.text(CrownInput.label(level),14,active?Ui.WHITE:ink(),BOLD);
            option.setSelected(active);
            option.setGravity(Gravity.CENTER);
            option.setMinimumHeight(u.dp(40));
            option.setBackground(u.press(active?Ui.BLUE:Color.TRANSPARENT,21));
            u.action(option,label+CrownInput.label(level),()->choose.accept(level));
            u.add(choices,option,0,WRAP,1,0,0,0,0);
        }
        u.fill(content,choices);u.gap(content,9);
    }
    private ProgressBar meter(){
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(blue()));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(light()?0xffc7d6eb:0xff353944));
        return u.add(content,bar,MATCH,16,0,12,1,12,3);
    }
    private void help() {
        title("蓝环触控");
        note("上下滑动，或点光环上方、下方换视频。轻点中心暂停或继续。");
        note("视频模式点左侧让手机右滑，点右侧让手机左滑。直接左右滑动时，手机仍同向滑动。");
        note("小说模式点左侧回上一页，点右侧翻下一页。左滑翻下一页，右滑回上一页。");
        note("双击中心可点赞，首次需主动开启。");
        note("长按打开控制面板。上下键调音量，中间返回手机上一级，右侧进设置。左右滑或点左侧小蓝环收起面板。");
        note("顶部手机编号切换两部手机，点中间图标切换视频和小说。小说模式左滑或上滑翻下一页。");
        note("底部计时开关可开始或停止，长按改间隔。自动切换时手表保持亮屏，切出蓝环即停止。");
        note("点三点图标进入设置。左滑或右滑返回上一级。在「转腕与表冠」可调灵敏度并试转。");
        note("转腕黑屏时，到「转腕测试与调节」选高档，轻转 12–15° 再回正。");
        note("「屏幕常亮 → 全局常亮」切出应用仍请求亮屏。若落腕仍然黑屏，可检查系统显示设置。");
        note("屏幕形状和深浅色都可调整。长按屏幕解除防误触。");
    }
}
