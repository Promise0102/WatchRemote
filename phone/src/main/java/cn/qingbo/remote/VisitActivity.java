package cn.qingbo.remote;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import static cn.qingbo.remote.Ui.*;

/** The second handset owns approval. Its four-digit public selector is not a pairing secret. */
public final class VisitActivity extends Activity {
    private static final int REQUEST_NOTE=112;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Ui u;
    private Profile profile;
    private boolean dark,active;
    private int pageBg,panel,ink,sub,blue,tint;
    private LinearLayout body;
    private TextView counter;
    private String fingerprint="";
    private static final int BIND=1;
    private final Runnable monitor=new Runnable(){
        @Override public void run(){if(active){renderIfChanged();ui.postDelayed(this,400);}}
    };

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);profile=Engine.of(this).profile;u=new Ui(this);
        int theme=profile.prefs.getInt("theme",0);
        dark=theme==2 || (theme==0&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)
                ==Configuration.UI_MODE_NIGHT_YES);
        pageBg=dark?0xff000000:0xfff5f5f7;
        panel=dark?0xff1c1c1e:0xffffffff;
        ink=dark?0xfff6f6fa:0xff101014;
        sub=dark?0xffababaf:0xff67676e;
        blue=dark?0xff6ba6ff:0xff1468eb;
        tint=dark?0xff152842:0xffe8f0ff;
        Ui.edge(getWindow(),!dark);
        ScrollView sc=new ScrollView(this);sc.setVerticalScrollBarEnabled(false);
        sc.setBackgroundColor(pageBg);sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        body=u.col();sc.addView(body,new ScrollView.LayoutParams(MATCH,WRAP));
        sc.setOnApplyWindowInsetsListener((view,insets)->{
            int side=Math.max(u.dp(18),(getResources().getDisplayMetrics().widthPixels-u.dp(505))/2);
            sc.setPadding(side+insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop()+u.dp(9),
                    side+insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom()+u.dp(24));
            return insets;
        });
        setContentView(sc);
    }
    @Override protected void onResume(){super.onResume();active=true;fingerprint="";ui.removeCallbacks(monitor);monitor.run();}
    @Override protected void onPause(){active=false;ui.removeCallbacks(monitor);super.onPause();}
    @Override protected void onStop(){
        VisitHost host=VisitHost.current;
        if(!isChangingConfigurations()&&((host!=null&&!host.fixed)||VisitHost.starting))VisitHost.end(this);
        super.onStop();
    }
    private void renderIfChanged(){
        VisitHost host=VisitHost.current;
        boolean fixed=LinkVault.remembered(this);
        String key=(host==null?"idle":host.phase+"."+host.invite+"."+host.code)+VisitHost.starting+fixed+
                (GestureService.instance!=null)+VisitHost.lastReason+VisitHost.granted(this);
        if(!key.equals(fingerprint)){
            fingerprint=key;
            render(host,fixed);
        }
        if(counter!=null&&host!=null){
            long t=host.seconds();
            counter.setText(String.format(java.util.Locale.CHINA,"邀请剩余  %d:%02d",t/60,t%60));
        }
    }
    private void action(String text,int color,int background,Runnable task){
        TextView a=u.text(text,16,color,BOLD);a.setGravity(Gravity.CENTER);
        a.setMinimumHeight(u.dp(54));u.pad(a,13,10,13,10);
        a.setBackground(u.press(background,18));u.action(a,text,task);
        u.add(body,a,MATCH,WRAP,0,0,11,0,0);
    }
    private void primary(String label,Runnable action){action(label,Color.WHITE,0xff1b70fa,action);}
    private void note(LinearLayout into,String text){
        TextView t=u.text(text,14,sub,NORMAL);t.setLineSpacing(u.dp(5),1);
        u.pad(t,2,4,2,5);u.fill(into,t);
    }
    private void center(LinearLayout into,String value,float size,int color,boolean heavy){
        TextView t=u.text(value,size,color,heavy?BOLD:NORMAL);
        t.setGravity(Gravity.CENTER);u.pad(t,0,2,0,2);u.fill(into,t);
    }
    private void render(VisitHost host,boolean fixed){
        counter=null;body.removeAllViews();
        VisitHost.Phase phase=host==null?null:host.phase;
        boolean connected=phase==VisitHost.Phase.ACTIVE;
        boolean comparing=phase==VisitHost.Phase.COMPARE || phase==VisitHost.Phase.WAITING;
        int keepFlags=WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SECURE;
        if(host!=null&&!host.fixed)getWindow().addFlags(keepFlags);
        else getWindow().clearFlags(keepFlags);
        Symbol back=new Symbol(this,Symbol.BACK,ink,.59f);back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        back.setBackground(u.press(Color.TRANSPARENT,25));u.action(back,"返回",this::finish);u.add(body,back,46,46);
        u.add(body,u.text("手机 2",32,ink,BOLD),MATCH,WRAP,0,5,6,0,21);
        LinearLayout card=u.col();card.setGravity(Gravity.CENTER_HORIZONTAL);card.setBackground(u.round(panel,23));
        u.pad(card,20,25,20,24);u.fill(body,card);
        Symbol mark=new Symbol(this,connected?Symbol.CHECK:comparing?Symbol.SHIELD:Symbol.LINK,blue,.54f);
        mark.setBackground(u.round(tint,40));u.add(card,mark,67,67);u.gap(card,15);
        String heading,detail,number="";
        boolean access=GestureService.instance!=null;
        if(host==null){
            heading=VisitHost.starting?"正在开启接收":fixed?"已记住这块手表":"用手表控制这部手机";
            detail=fixed?"开启接收后，在手表上切到手机 2 即可重连，不用再次核对。":
                    "保持手表与手机 1 的系统配对，只在轻拨里添加这部手机。首次连接时请把两台设备放在一起。";
        }else if(comparing){
            heading=phase==VisitHost.Phase.COMPARE?"核对两端数字":"等待手表确认";
            number=host.code.substring(0,3)+" "+host.code.substring(3);
            detail="请核对手表上的六位数字。仅在数字完全相同且是你的手表时确认。两端同意后将记住对方。";
        }else if(connected){
            heading="手表已连接";
            detail=access?"打开视频或阅读应用即可使用。切到手机 1 时，这部手机会转为等待。":"请开启无障碍手势，再打开要控制的应用。";
        }else if(phase==VisitHost.Phase.VERIFYING){
            heading="正在验证手表";detail=fixed?"正在确认是否为这块已授权的手表。":"请稍候，核对码将同时显示在两台设备上。";
        }else if(host.fixed){
            heading="等待手表切入";
            detail="保持接收开启，在手表上选择「手机 2」。只有已确认的手表能控制这部手机。";
        }else if(phase==VisitHost.Phase.ADVERTISING){
            heading="邀请编号";number=String.valueOf(host.invite);
            detail="点手表顶部的手机编号，或从右上角的三点菜单进入「手机连接 → 添加手机 2」，选择上方编号。";
        }else{heading="正在开启蓝牙邀请";detail="请保持此页面打开。";}
        center(card,heading,19.5f,ink,true);u.gap(card,6);
        if(!number.isEmpty()) {
            TextView digits=u.single(number,43,blue,BOLD);
            digits.setGravity(Gravity.CENTER);digits.setLetterSpacing(.045f);
            digits.setAutoSizeTextTypeUniformWithConfiguration(25,43,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            u.add(card,digits,MATCH,68);u.gap(card,4);
        }
        note(card,detail);
        if(host!=null&&!host.fixed){
            counter=u.single("",13,sub,MEDIUM);counter.setGravity(Gravity.CENTER);u.add(card,counter,MATCH,WRAP,0,0,10,0,0);
        }
        if(host==null&&!VisitHost.lastReason.isEmpty()){u.gap(body,10);note(body,VisitHost.lastReason);}
        if(host==null&&!VisitHost.starting){
            if(!access)action("开启无障碍手势",blue,panel,this::accessSettings);
            primary(fixed?"开启手机 2 接收":"发出两分钟邀请",this::start);
            if(!VisitHost.granted(this)&&profile.prefs.getBoolean("visit.permission.asked",false))
                action("查看附近设备权限",blue,panel,()->system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
            if(VisitHost.granted(this)&&!BluetoothTools.ready(this))
                action("打开蓝牙设置",blue,panel,()->system(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
            if(fixed) action("移除这块手表",0xffe24945,panel,this::forget);
            u.gap(body,14);note(body,"开启后，本机只接收手机 2 通道。可随时在通知或快捷开关中停止，停止不会删除授权。");
            if(fixed||!VisitHost.lastReason.isEmpty())note(body,"若只有一端已记住，请在已授权的一端移除旧记录，再发出邀请。");
        }else if(host!=null){
            if(phase==VisitHost.Phase.COMPARE){
                String displayed=host.code;primary("数字一致，确认并记住",()->{host.allow(displayed);renderIfChanged();});
            }else if(host.fixed){
                if(!access)primary("开启无障碍手势",this::accessSettings);
                else if(connected)primary("进入手势练习",()->startActivity(new Intent(this,PracticeActivity.class).putExtra("mode",profile.mode())));
                else primary("返回首页",this::finish);
            }
            action(host.fixed?"停止接收":"取消邀请",0xffe24945,panel,()->{VisitHost.end(this);renderIfChanged();});
            if(host.fixed){u.gap(body,12);note(body,"无需保持此页打开。手机锁屏时不执行手势。停止接收后，可在这里移除手表。");}
        }
    }
    private void accessSettings(){
        new AlertDialog.Builder(this).setTitle("开启轻拨手势")
            .setMessage("轻拨需要核对前台应用与窗口边界，才能在已选应用和练习页执行点击或滑动。轻拨不读取正文、不截图。")
            .setNegativeButton("取消",null).setPositiveButton("打开设置",(d,w)->system(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).show();
    }
    private void system(Intent i){try{startActivity(i);}catch(RuntimeException err){Toast.makeText(this,"请从系统设置中打开",Toast.LENGTH_SHORT).show();}}
    private void start(){
        if(!VisitHost.granted(this)&&Build.VERSION.SDK_INT>=31){
            profile.prefs.edit().putBoolean("visit.permission.asked",true).apply();
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_ADVERTISE},BIND);
        }else startWithPermissions();
    }
    private void startWithPermissions(){
        if(!VisitHost.granted(this)){VisitHost.lastReason="需要附近设备权限才能接收手表连接";renderIfChanged();return;}
        if(!BluetoothTools.ready(this)){system(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));return;}
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED &&
                !profile.prefs.getBoolean("notificationAsked",false)){
            profile.prefs.edit().putBoolean("notificationAsked",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},REQUEST_NOTE);return;
        }
        VisitHost.invite(this);renderIfChanged();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] result){
        super.onRequestPermissionsResult(code,permissions,result);
        if(code==BIND||code==REQUEST_NOTE)startWithPermissions();
    }
    private void forget(){
        new AlertDialog.Builder(this).setTitle("移除已授权手表？")
                .setMessage("移除后手表无法再直接连接这部手机。重新添加时，请先在手表中移除手机 2。")
                .setNegativeButton("取消",null).setPositiveButton("移除",(d,w)->{
                    VisitHost.end(this);LinkVault.forget(this);VisitHost.lastReason="已移除手表";renderIfChanged();
                }).show();
    }
}
