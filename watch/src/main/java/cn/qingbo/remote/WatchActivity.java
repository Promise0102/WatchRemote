package cn.qingbo.remote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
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

public final class WatchActivity extends Activity implements WatchLink.Display, SensorEventListener {
    static final int DIAL=0,MENU=1,CONNECT=2,DEVICES=3,SPEED=4,MOTION=5,HELP=6,
            SCAN=7,COMPARE=8,REQUEST=9,REMOVE=10,LIKE=11,CROWN=12;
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
    private boolean foreground, readingSensor, twist, keep, lit, menuFromPanel;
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
    private SensorManager manager;
    private Sensor gyro;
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
        manager=getSystemService(SensorManager.class);
        if(manager!=null) gyro=manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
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
        if(focus) useWholeWatchScreen();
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
        foreground=true;
        if (page==DEVICES) showPage(DEVICES);
        link.resume();
        if(continuePending){continuePending=false;secondPhone();}
        else if(page==SCAN||page==COMPARE||page==REQUEST)showPage(CONNECT);
        redraw();
    }
    @Override protected void onPause() {
        foreground=false;stopScan();
        crown.reset();
        root.removeCallbacks(clearTrial);clearTrial.run();
        twist=false;keep=false;locked=false;dial.updateLabels();
        dial.closePanel();link.pause();syncHardware();super.onPause();
    }
    @Override protected void onDestroy() { link.pause();super.onDestroy(); }

    @Override public void redraw() {
        syncHardware();
        boolean joined = link.online() && !previousOnline;
        if (previousSlot!=link.slot() || previousMode!=link.mode || previousAuto!=link.auto() || previousInterval!=link.interval() || previousOnline!=link.online()) {
            if(previousSlot!=link.slot()||previousMode!=link.mode||previousOnline!=link.online()){
                dial.cancelAll();crown.reset();detector.reset();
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
        boolean checking=page==SCAN&&scan!=null&&scan.scanning()
                ||page==COMPARE&&(link.waiting()||link.problem.isEmpty()&&!link.choosing());
        boolean shouldLight=foreground && (checking||(page==DIAL && (link.auto() || keep || twist)));
        if(shouldLight!=lit) {
            lit=shouldLight;
            if(lit) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        boolean listen=foreground && page==DIAL && !dial.panel() && twist && !locked && !link.auto() && link.online()
                && link.status!=Wire.Status.LOCKED && link.status!=Wire.Status.ACCESS
                && link.status!=Wire.Status.OUTSIDE && link.status!=Wire.Status.OBSCURED && gyro!=null;
        if(listen!=readingSensor) {
            detector.reset();
            if(listen) readingSensor=manager.registerListener(this,gyro,SensorManager.SENSOR_DELAY_GAME);
            else {manager.unregisterListener(this);readingSensor=false;}
        }
    }
    @Override public void onSensorChanged(SensorEvent event) {
        if(!readingSensor || event.values.length<3) return;
        int axis=prefs.getBoolean("axisY",false)?1:0;
        float cross=(float)Math.hypot(event.values[1-axis],event.values[2]);
        int d=detector.update(event.timestamp,event.values[axis],cross);
        if (d!=0 && !link.working() && !locked && page==DIAL && !link.auto()) {
            step((d>0)^prefs.getBoolean("reverseTwist",false));
        }
    }
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy) {}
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
        showPage(page==CROWN?MOTION:page==HELP||page==MOTION?MENU:DIAL);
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
        root.removeCallbacks(clearTrial);trialProgress=null;trialResult=null;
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
        item(Symbol.TOUCH,prefs.getBoolean("like",false)?"双击点赞 · 开":"双击点赞 · 关",false,()->openChild(LIKE));
        item(Symbol.TIMER,"自动间隔  "+link.interval()+"s",false,() -> openChild(SPEED));
        item(Symbol.HAND,"转腕与表冠",twist,() -> openChild(MOTION));
        int shape=prefs.getInt("shape",0);
        item(Symbol.WATCH,"屏幕 · "+new String[]{"自动","圆屏","方屏"}[shape],false,() -> {
            int next=(shape+1)%3;
            prefs.edit().putInt("shape",next).apply();
            root.requestApplyInsets();showPage(DIAL);
            feedback(new String[]{"跟随系统","圆屏布局","方屏布局"}[next],false,true);
        });
        item(Symbol.LOCK,"防误触",false,() -> {locked=true;showPage(DIAL);haptic(false);});
        item(Symbol.SUN,keep?"关闭常亮":"本次常亮",keep,() -> {keep=!keep;showPage(DIAL);feedback(keep?"已开启常亮":"已关闭常亮",false,true);});
        item(Symbol.HAPTIC,prefs.getBoolean("haptic",true)?"振动已开":"振动已关",false,() -> toggle("haptic",true,MENU));
        item(Symbol.HELP,"操作指南",false,() -> openChild(HELP));
        note("左滑或右滑返回上一级");
    }
    private void toggle(String key,boolean def,int dest) {
        int scroll=panel==null?0:panel.getScrollY();
        prefs.edit().putBoolean(key,!prefs.getBoolean(key,def)).apply();
        showPage(dest);restoreScroll(scroll);haptic(false);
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
        item(Symbol.CROWN,"表冠灵敏度 · "+CrownInput.label(crown.level()),false,()->openChild(CROWN));
        item(Symbol.FLIP,prefs.getBoolean("reverseKnob",false)?"表冠反向":"表冠正向",false,() -> toggle("reverseKnob",false,MOTION));
        item(Symbol.MUSIC,prefs.getBoolean("knobVolume",false)?"视频调音量":"视频切换",false,() -> toggle("knobVolume",false,MOTION));
        note("仅支持能向应用发送旋转事件的表冠或表圈。");
        if(gyro!=null) {
            item(Symbol.HAND,twist?"关闭转腕":"本次开启转腕",twist,() -> {
                twist=!twist;showPage(DIAL);feedback(twist?"转腕已开启":"转腕已关闭",false,true);
            });
            note("手腕静止片刻，快速转约 30° 再回正。反向转动可回退。开启后表盘保持常亮，离开应用后关闭。");
            item(Symbol.FLIP,prefs.getBoolean("reverseTwist",false)?"转腕反向":"转腕正向",false,() -> toggle("reverseTwist",false,MOTION));
            item(Symbol.TUNE,prefs.getBoolean("axisY",false)?"转轴 · 纵向":"转轴 · 横向",false,() -> toggle("axisY",false,MOTION));
        } else note("未检测到陀螺仪，可以使用触屏或表冠。");
    }
    private void crownSettings() {
        title("表冠灵敏度");
        LinearLayout choices=u.row();
        choices.setBackground(u.round(light()?0xffffffff:0xff242529,24));
        u.pad(choices,3,3,3,3);
        for(int i=CrownInput.LOW;i<=CrownInput.HIGH;i++){
            final int level=i;
            boolean active=level==crown.level();
            TextView option=u.text(CrownInput.label(level),14,active?Ui.WHITE:ink(),BOLD);
            option.setSelected(active);
            option.setGravity(Gravity.CENTER);
            option.setMinimumHeight(u.dp(40));
            option.setBackground(u.press(active?Ui.BLUE:Color.TRANSPARENT,21));
            u.action(option,"灵敏度"+CrownInput.label(level),()->{
                prefs.edit().putInt(CrownInput.PREF,level).apply();
                crown.setLevel(level);
                showPage(CROWN);haptic(false);
            });
            u.add(choices,option,0,WRAP,1,0,0,0,0);
        }
        u.fill(content,choices);u.gap(content,9);
        trialCount=0;
        trialResult=u.text("试转表冠",14,blue(),BOLD);
        trialResult.setGravity(Gravity.CENTER);
        trialResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        u.fill(content,trialResult);
        trialProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        trialProgress.setMax(100);
        trialProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(blue()));
        trialProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(light()?0xffc7d6eb:0xff353944));
        u.add(content,trialProgress,MATCH,16,0,12,1,12,3);
        note("试转只计数，不控制手机。");
        note("太灵敏选低，太迟钝选高。自动保存，左右滑返回。");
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
        note("屏幕形状和深浅色都可调整。长按屏幕解除防误触。");
    }
}
