package cn.qingbo.remote;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import static cn.qingbo.remote.Ui.*;

public final class PhoneActivity extends Activity {
    static final int HOME=0, GESTURES=1, PREFERENCES=2;
    int page=HOME;
    Profile prefs;
    Engine engine;
    PhoneUi style;
    Ui u;
    PhoneUi.Sheet sheet;
    PhoneDialogs dialogs;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private FrameLayout host;
    private LinearLayout shell;
    private ScrollView scroll;
    private int topInset,bottomInset,leftInset,rightInset;
    private boolean visible;
    private int restoreScroll;
    private LinearLayout body;
    private MotionPreview preview;
    private boolean lastAccess;
    private String state="";
    private final Runnable monitor=new Runnable() {
        @Override public void run(){
            if(!visible) return;
            refreshState();ui.postDelayed(this,1300);
        }
    };
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        engine=Engine.of(this);prefs=engine.profile;dialogs=new PhoneDialogs(this);dialogs.initialRoute();
        if(saved!=null) {page=saved.getInt("page",HOME);restoreScroll=saved.getInt("scroll",0);}
        host=new FrameLayout(this);
        host.setOnApplyWindowInsetsListener((v,ins) -> {
            topInset=ins.getSystemWindowInsetTop();bottomInset=ins.getSystemWindowInsetBottom();
            leftInset=ins.getSystemWindowInsetLeft();rightInset=ins.getSystemWindowInsetRight();
            applyInsets();
            return ins;
        });
        setContentView(host);
        render(false);
        if(saved==null) handleShortcut(getIntent());
    }
    @Override protected void onNewIntent(Intent intent) {super.onNewIntent(intent);setIntent(intent);handleShortcut(intent);}
    private void handleShortcut(Intent intent) {
        if(intent!=null && ReceiveTile.OPEN.equals(intent.getAction())) {
            intent.setAction(Intent.ACTION_MAIN);
            ui.post(() -> {
                if(isFinishing()||isDestroyed())return;
                if(prefs.prefs.getBoolean("lastReceiverSecond",LinkVault.remembered(this))&&LinkVault.remembered(this))dialogs.second();
                else dialogs.connection();
            });
        }
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);out.putInt("page",page);out.putInt("scroll",scroll==null?0:scroll.getScrollY());
    }
    @Override protected void onResume() {
        super.onResume();
        engine.listener=this::scheduleState;
        visible=true;
        if(prefs.classic() && prefs.enabled() && ClassicHost.current==null && !dialogs.starting) {
            prefs.prefs.edit().putBoolean("enabled",false).apply();
        }
        if(scroll!=null && restoreScroll>0) {int y=restoreScroll;restoreScroll=0;scroll.post(() -> scroll.scrollTo(0,y));}
        if(lastAccess != access()||page==PREFERENCES) render(true);
        refreshState();ui.removeCallbacks(monitor);ui.postDelayed(monitor,1300);
        dialogs.resumed();
    }
    @Override protected void onPause() {
        visible=false;engine.listener=null;ui.removeCallbacks(monitor);super.onPause();
    }
    @Override protected void onDestroy(){
        clearSheet();dialogs.destroy();ui.removeCallbacksAndMessages(null);super.onDestroy();
    }
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if(page!=HOME) navigate(HOME);
        else super.onBackPressed();
    }
    @Override public void onRequestPermissionsResult(int rc,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(rc,permissions,results);dialogs.result(rc);
    }
    void clearSheet(){ if(sheet!=null) {sheet.close();sheet=null;} }
    void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_SHORT).show(); }
    boolean access(){return GestureService.instance!=null;}
    private void scheduleState(){ui.post(() -> {if(visible)refreshState();});}
    private String fingerprint() {
        return prefs.enabled()+"/"+prefs.classic()+"/"+engine.online()+"/"+access()+"/"+prefs.mode()+"/"
                +prefs.interval(prefs.mode())+"/"+engine.issue+"/"+(ClassicHost.current!=null)+"/"+(VisitHost.current!=null)+"/"+LinkVault.number(this)+"/"+prefs.peerName()+"/"+prefs.address();
    }
    private void refreshState() {
        String now=fingerprint();if(now.equals(state)) return;
        render(true);
        dialogs.refresh();
        state=now;
    }
    private void applyInsets() {
        if(shell==null) return;
        shell.setPadding(leftInset,topInset,rightInset,bottomInset);
    }
    void navigate(int dest) {
        if(page==dest) {scroll.smoothScrollTo(0,0);return;}
        page=dest;render(false);
        if(android.animation.ValueAnimator.areAnimatorsEnabled()){
            scroll.setAlpha(.52f);scroll.setTranslationY(u.dp(7));
            scroll.animate().alpha(1).translationY(0).setDuration(185).start();
        }
    }
    void switchMode(int mode) {
        prefs.prefs.edit().putInt("mode",mode).apply();render(true);
    }
    void render(boolean retain) {
        int y=retain && scroll!=null ? scroll.getScrollY():0;
        style=new PhoneUi(this,prefs);u=style.u;lastAccess=access();
        Ui.edge(getWindow(),!style.dark);
        host.removeAllViews();host.setBackgroundColor(style.bg);preview=null;
        shell=u.col();
        host.addView(shell,new FrameLayout.LayoutParams(MATCH,MATCH));
        scroll=page==PREFERENCES?new SwipeBackScrollView(this,()->navigate(HOME)):new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        u.add(shell,scroll,MATCH,0,1,0,0,0,0);
        body=u.col();int side=Math.max(style.gutter,(style.width-(wide()?990:520))/2);
        u.pad(body,side,9,side,23);scroll.addView(body,new ScrollView.LayoutParams(MATCH,WRAP));
        topBar();
        if(page==HOME) home();else if(page==GESTURES) gestures();else settings();
        applyInsets();state=fingerprint();
        if(y>0){ScrollView sc=scroll;sc.post(()->sc.scrollTo(0,y));}
    }
    private boolean wide(){return style.width>=760 && page!=PREFERENCES;}
    private void topBar() {
        if(page!=HOME){
            LinearLayout actions=u.row();
            Symbol back=style.circle(Symbol.BACK,"返回首页",()->navigate(HOME));
            back.setBackground(u.press(Color.TRANSPARENT,28));
            u.add(actions,back,44,44);u.spring(actions);
            if(page==GESTURES) u.add(actions,style.labelAction("恢复默认",style.deep,dialogs::resetMotion),WRAP,44);
            else {
                Symbol help=style.circle(Symbol.HELP,"使用指南",dialogs::guide);
                help.setBackground(u.press(Color.TRANSPARENT,28));u.add(actions,help,44,44);
            }
            u.fill(body,actions);
        }
        LinearLayout bar=u.row();
        String label=page==HOME?"轻拨":page==GESTURES?"手势校准":"设置";
        TextView t=u.single(label,page==HOME?33:30,style.headline,BOLD);
        t.setLetterSpacing(-.02f);
        u.add(bar,t,0,WRAP,1,6,0,5,0);
        if(page==HOME){
            Symbol gear=style.circle(Symbol.GEAR,"设置",()->navigate(PREFERENCES));
            gear.setBackground(u.press(Color.TRANSPARENT,26));
            u.add(bar,gear,48,48);
        }
        u.add(body,bar,MATCH,page==HOME?(style.height>750?76:64):59);u.gap(body,12);
    }
    private void home() {
        LinearLayout lhs=body,rhs=body;
        if(wide()) {
            LinearLayout split=u.row();split.setGravity(Gravity.TOP);u.fill(body,split);
            lhs=u.col();rhs=u.col();
            u.add(split,lhs,0,WRAP,1.02f,0,0,10,0);u.add(split,rhs,0,WRAP,1,10,0,0,0);
        }
        devices(lhs);u.gap(lhs,15);
        LinearLayout access=style.card(lhs);
        style.switcher(access,Symbol.TOUCH,"无障碍手势",access(),dialogs::access);
        if(!wide())u.gap(rhs,13);
        LinearLayout caption=u.row();
        u.add(caption,u.single("遥控模式",14,style.sub,MEDIUM),0,WRAP,1,6,0,0,0);
        u.add(caption,style.labelAction("手势练习",style.deep,this::practice),WRAP,42);
        u.fill(rhs,caption);u.gap(rhs,4);
        style.segment(rhs,style.mode,this::switchMode);u.gap(rhs,15);
        LinearLayout box=style.card(rhs);
        style.row(box,Symbol.CONTROL,"目标应用",prefs.selectedLabel(style.mode),dialogs::apps);
        style.divider(box,53);
        LinearLayout motion=style.row(box,style.mode==Wire.BOOK?Symbol.SWIPE:Symbol.GESTURE,
                style.mode==Wire.BOOK?"翻页手势":"切换手势",prefs.method(style.mode),()->navigate(GESTURES));
        motion.setContentDescription("手势");
        style.divider(box,53);
        style.row(box,Symbol.TIMER,"自动间隔",prefs.interval(style.mode)+" 秒",dialogs::interval);
        u.gap(rhs,style.height>780?28:18);
        int selected=prefs.targets(style.mode).size();
        if(selected>1){
            u.fill(rhs,style.button(style.mode==Wire.BOOK?"打开阅读应用":"打开视频应用",0,true,dialogs::launchSelected));
            return;
        }
        Intent launch=selected==0?null:getPackageManager().getLaunchIntentForPackage(prefs.target(style.mode));
        if(launch!=null) {
            u.fill(rhs,style.button("打开"+prefs.label(style.mode),0,true,()->{
                try{startActivity(launch);}catch(RuntimeException ex){toast("暂时无法打开，请检查所选应用");}
            }));
        }else{
            u.fill(rhs,style.button(style.mode==Wire.BOOK?"选择阅读应用":"选择视频应用",0,true,dialogs::apps));
            TextView hint=u.text(selected==0?"可多选应用，切换时自动识别前台":"未检测到"+prefs.label(style.mode)+"，请选择已安装的应用",12.6f,style.sub,NORMAL);
            hint.setGravity(Gravity.CENTER);u.add(rhs,hint,MATCH,WRAP,0,7,10,7,0);
        }
    }
    private void devices(LinearLayout parent) {
        LinearLayout box=style.card(parent),primary=u.row();
        boolean secondary=VisitHost.current!=null||VisitHost.starting;
        boolean saved=LinkVault.remembered(this);
        boolean online=engine.online();
        String name=secondary?"手机 2 · 蓝牙接收":prefs.classic()&&!prefs.address().isEmpty()?prefs.peerName():
                prefs.enabled()?"Wear OS 手表":"连接手表";
        String status=online?"已连接":secondary?(saved?"等待手表切入":"首次核对中"):
                prefs.enabled()?"等待手表连接":!engine.issue.isEmpty()?engine.issue:
                prefs.classic()&&!prefs.address().isEmpty()?"接收已关闭":"设置手机 1 的配对手表";
        u.pad(primary,17,18,15,18);
        primary.setMinimumHeight(u.dp(91));
        primary.setBackground(u.press(Color.TRANSPARENT,18));
        Symbol mark=new Symbol(this,Symbol.WATCH,style.deep,.58f);
        mark.setBackground(u.round(style.tint,38));u.add(primary,mark,53,53);
        LinearLayout text=u.col();u.fill(text,u.single(name,18.7f,style.headline,BOLD));
        LinearLayout indicator=u.row();
        if(online||prefs.enabled()||secondary){
            View dot=new View(this);dot.setBackground(u.round(online?style.deep:style.soft,4));
            u.add(indicator,dot,7,7);u.gap(indicator,6);
        }
        u.add(indicator,u.single(status,13.6f,online?style.deep:style.sub,MEDIUM),0,WRAP,1,0,0,0,0);
        u.gap(text,6);u.fill(text,indicator);
        u.add(primary,text,0,WRAP,1,13,0,6,0);
        u.add(primary,new Symbol(this,Symbol.RIGHT,style.soft),19,19);
        u.action(primary,"管理手表连接",dialogs::connection);
        u.fill(box,primary);style.divider(box,19);
        LinearLayout extra=style.row(box,Symbol.LINK,"手机 2 连接",secondary?"接收中":saved?"已授权":"无需系统配对",dialogs::second);
        ((Symbol)extra.getChildAt(0)).color=style.deep;
        extra.setContentDescription("手机 2 连接");
    }
    void practice() {
        startActivity(new Intent(this,PracticeActivity.class).putExtra("mode",style.mode));
    }
    private void gestures() {
        LinearLayout lhs=body,rhs=body;
        if(wide()) {
            LinearLayout split=u.row();split.setGravity(Gravity.TOP);u.fill(body,split);lhs=u.col();rhs=u.col();
            u.add(split,lhs,0,WRAP,1,0,0,10,0);u.add(split,rhs,0,WRAP,1,10,0,0,0);
        }
        int mode=style.mode;
        style.segment(lhs,mode,this::switchMode);u.gap(lhs,13);
        preview=new MotionPreview(this,prefs,mode);
        u.add(lhs,preview,MATCH,191);
        LinearLayout control=u.row();
        TextView hint=u.single("模拟下一"+(mode==Wire.BOOK?"页":"条"),13,style.sub,MEDIUM);
        u.add(control,hint,0,WRAP,1,6,0,0,0);
        u.add(control,style.labelAction("切换方向",style.deep,()-> {
            preview.reverse();hint.setText(getString(R.string.preview_action,preview.previous()?"上一":"下一",mode==Wire.BOOK?"页":"条"));
        }),WRAP,42);u.add(lhs,control,MATCH,44);
        LinearLayout group=style.card(rhs);
        Motion m=prefs.motion(mode);
        if(mode==Wire.BOOK) {
            style.row(group,Symbol.SWIPE,"翻页方式",prefs.method(mode).split(" · ")[0],dialogs::method);
            style.divider(group,53);
        }
        style.switcher(group,Symbol.FLIP,"反转方向",m.reversed,() -> {
            prefs.prefs.edit().putBoolean(Profile.key(mode,"reverse"),!m.reversed).apply();render(true);
        });
        style.divider(group,18);
        LinearLayout tune=u.col();u.pad(tune,19,17,19,4);u.fill(group,tune);
        if(m.method==Motion.TAP || m.method==Motion.VERTICAL_TAP) {
            style.slider(tune,"距屏幕边缘",10,30,1,m.margin,"% ",x->setMotion("margin",x));
        } else {
            style.slider(tune,"滑动距离",25,78,1,m.distance,"% ",x->setMotion("distance",x));
            style.slider(tune,"滑动时长",100,550,10,m.millis," ms",x->setMotion("duration",x));
        }
        style.slider(tune,m.method==Motion.VERTICAL||m.method==Motion.VERTICAL_TAP?"水平位置":"垂直位置",
                25,75,1,m.line,"% ",x->setMotion("line",x));
        u.gap(rhs,14);
        u.fill(rhs,style.button("进入手势练习",Symbol.LAUNCH,true,this::practice));
        u.gap(rhs,11);
        style.paragraph(rhs,"调整会自动保存。位置以屏幕左上角为起点，距离按当前窗口尺寸换算。");
    }
    private void setMotion(String field,int value) {
        prefs.prefs.edit().putInt(Profile.key(style.mode,field),value).apply();
        preview.update();
    }
    private void settings() {
        LinearLayout group=style.card(body);
        style.row(group,Symbol.WATCH,"手表连接",engine.online()?"已连接":prefs.enabled()||VisitHost.current!=null?"接收中":"未开启",dialogs::connection);
        style.divider(group,53);
        style.row(group,Symbol.LINK,"手机 2 连接",LinkVault.remembered(this)?"已授权":"未添加",dialogs::second);
        style.divider(group,53);
        style.row(group,Symbol.TOUCH,"无障碍手势",access()?"已开启":"未开启",dialogs::access);
        style.divider(group,53);
        style.switcher(group,Symbol.FLIP,"跟随前台应用",prefs.follow(),() -> {
            prefs.prefs.edit().putBoolean("follow",!prefs.follow()).apply();render(true);
        });
        style.smallHeading(body,"使用偏好");
        group=style.card(body);
        style.row(group,Symbol.CLOCK,"自动停止",prefs.rest()+" 分钟",dialogs::rest);
        style.divider(group,53);
        style.row(group,Symbol.DIM,"外观",new String[]{"跟随系统","浅色","深色"}[prefs.prefs.getInt("theme",0)],dialogs::theme);
        style.divider(group,53);
        style.row(group,Symbol.CONTROL,"快捷开关","下拉即停",dialogs::tile);
        style.smallHeading(body,"本机记录");
        group=style.card(body);
        LinearLayout metrics=u.row();u.pad(metrics,5,18,5,16);
        for(int i=0;i<2;i++) {
            LinearLayout stats=u.col();stats.setGravity(Gravity.CENTER);
            u.add(stats,u.single(prefs.countLabel(i),25,style.ink,BOLD),WRAP,WRAP);u.gap(stats,5);
            u.add(stats,u.single(i==Wire.VIDEO?"视频切换":"小说翻页",13,style.sub,MEDIUM),WRAP,WRAP);
            u.add(metrics,stats,0,WRAP,1,0,0,0,0);
            if(i==0) {View separator=new View(this);separator.setBackgroundColor(style.line);u.add(metrics,separator,1,32);}
        }
        u.fill(group,metrics);style.divider(group,17);
        style.row(group,Symbol.SHIELD,"隐私与记录","",dialogs::privacy);
        u.gap(body,15);
        TextView version=u.single("轻拨   "+BuildConfig.VERSION_NAME,12.6f,style.soft,MEDIUM);version.setGravity(Gravity.CENTER);
        u.fill(body,version);
    }
}
