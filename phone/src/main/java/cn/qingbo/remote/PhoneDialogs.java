package cn.qingbo.remote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import java.util.List;
import static cn.qingbo.remote.Ui.*;

final class PhoneDialogs {
    private static final int BLUETOOTH=41, NOTIFICATIONS=42;
    private final PhoneActivity a;
    private final Profile p;
    private final TargetPicker picker;
    private PhoneUi.Sheet connectionSheet;
    private boolean chooseAfterPermission, resumeDevices;
    boolean starting;
    PhoneDialogs(PhoneActivity a) {this.a=a;p=a.prefs;picker=new TargetPicker(a);}
    void destroy() { picker.close(); }
    void initialRoute() {
        if(!p.prefs.contains("classic")&&!p.enabled()&&!google())p.prefs.edit().putBoolean("classic",true).apply();
    }
    void second() {
        a.clearSheet();
        a.startActivity(new Intent(a,VisitActivity.class));
    }
    void resumed() {
        if (resumeDevices && BluetoothTools.granted(a)) {resumeDevices=false;devices();}
        if (a.sheet!=null && a.sheet==connectionSheet) connection();
    }
    void refresh() {
        if (ClassicHost.current!=null || !a.engine.issue.isEmpty()) starting=false;
        if (a.sheet!=null && a.sheet==connectionSheet) connection();
    }
    private PhoneUi.Sheet sheet(String name) {return a.style.new Sheet(name);}
    private void save(String key,int value) {
        a.clearSheet();p.prefs.edit().putInt(key,value).apply();a.render(true);
    }
    void apps() { picker.show(); }
    void launchSelected(){ picker.launchSelected(); }
    void tile() {
        PhoneUi.Sheet d=sheet("添加快捷开关");
        d.info("把「轻拨」添加到系统快捷设置。接收时，点一下就能立即停止。关闭时，点按会回到连接设置，手动开启接收。");
        paragraph(d,"手动添加","下拉手机快捷设置，进入编辑，将「轻拨」拖入常用区域。不同手机的编辑入口可能在右上角或底部。");
        if(Build.VERSION.SDK_INT>=33) d.ok("请求添加到快捷设置",Symbol.PLUS,()->{
            d.close();
            try {
                android.app.StatusBarManager manager=a.getSystemService(android.app.StatusBarManager.class);
                if(manager==null) throw new IllegalStateException();
                manager.requestAddTileService(new android.content.ComponentName(a,ReceiveTile.class),"轻拨",
                        android.graphics.drawable.Icon.createWithResource(a,R.drawable.ic_stat),a.getMainExecutor(),result -> {
                            if(a.isDestroyed())return;
                            if(result==android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) a.toast("已添加轻拨开关");
                            else if(result==android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) a.toast("开关已在快捷设置中");
                            else a.toast("可以稍后从快捷设置手动添加");
                        });
            }catch(RuntimeException e){a.toast("请在系统快捷设置中手动添加");}
        });
        d.show();
    }
    private void paragraph(PhoneUi.Sheet d,String title,String text) {
        Ui u=a.u;
        u.fill(d.body,u.text(title,15.6f,a.style.ink,BOLD));u.gap(d.body,5);d.info(text);
    }
    void guide() {
        PhoneUi.Sheet d=sheet("使用指南");
        paragraph(d,"01   设置手机 1","在已配对的手机上点「连接手表」。OPPO Watch 4 Pro 选「全安卓手表」，选中已配对的手表并开启接收。在手表点右上角的三点图标，进入「手机连接」选择手机 1。");
        paragraph(d,"02   选择应用","开启「轻拨 · 腕上遥控」无障碍服务。在「刷视频 → 目标应用」勾选红果等视频应用，在「读小说 → 目标应用」勾选阅读等阅读器。每类都能多选，保存后打开所选应用即可。");
        paragraph(d,"03   蓝环操作","视频模式上滑或点下方换下一条，下滑或点上方回退。点左侧让手机右滑，点右侧让手机左滑，左右滑动仍与手机同向。轻点中心暂停或继续，双击点赞首次须主动开启。阅读时点左侧或右滑回上一页，点右侧、点中心、左滑或上滑翻下一页。长按中心打开控制面板。");
        paragraph(d,"04   加入手机 2","另一部手机也安装轻拨，点「手机 2 连接」发出邀请。手表点顶部手机编号，或在「手机连接」中添加手机 2。核对相同的六位数字，两边确认。以后轻点顶部手机编号，直接切换目标。");
        paragraph(d,"05   表冠与返回","手表「… → 转腕与表冠 → 表冠灵敏度」可选择低、中、高并试转，试转不会控制手机。在手表设置和手机设置列表里，向左或向右滑都能返回上一级。");
        paragraph(d,"06   转腕与亮屏","手表点「… → 转腕与表冠 → 转腕测试与调节」。如果大幅翻腕黑屏，选高档，轻转 12–15° 并回正。试好后返回开启转腕遥控。「屏幕常亮 → 全局常亮」可在手表切换应用时请求保持亮屏，系统落腕息屏仍可能生效。");
        paragraph(d,"自动切换","在手表点底部「自动」开始，再点停止。长按可改间隔。使用时手表保持常亮，手机需保持解锁、亮屏且应用全屏显示。");
        paragraph(d,"手表没有响应","先看连接页与无障碍状态，再打开「手势练习」。如果手势正常，回到阅读器检查翻页方向。部分设备需要允许轻拨在后台运行。");
        d.ok("开始练习",Symbol.LAUNCH,() -> {d.close();a.practice();});d.show();
    }
    void access() {
        PhoneUi.Sheet d=sheet(a.access()?"手势服务已开启":"启用无障碍手势");
        paragraph(d,"只在选定应用内操作","为把手表操作转换成屏幕点击和滑动，轻拨需要使用安卓无障碍服务。它会核对前台应用包名、窗口边界和锁屏状态。");
        paragraph(d,"由你决定何时接收","不读取页面文字、不截图、不上传阅读记录。你可在连接页停止接收，也可在系统设置中关闭服务。");
        paragraph(d,"在系统中找到轻拨","进入「已安装的应用」或「已下载的服务」，选择「轻拨 · 腕上遥控」。如系统提示限制，请在确认安装包来源可信后再决定是否授权。");
        d.ok("打开无障碍设置",Symbol.LAUNCH,() -> { d.close();system(Settings.ACTION_ACCESSIBILITY_SETTINGS);});
        d.show();
    }
    private void system(String action) {
        try {
            Intent i=new Intent(action);
            if(Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(action)) i.setData(Uri.fromParts("package",a.getPackageName(),null));
            a.startActivity(i);
        }catch(RuntimeException ex){a.toast("请从系统设置中打开");}
    }
    private boolean google() {
        try {return GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(a)==ConnectionResult.SUCCESS;}
        catch(RuntimeException e) {return false;}
    }
    void connection() {
        if(VisitHost.current!=null||VisitHost.starting){second();return;}
        PhoneUi s=a.style;Ui u=a.u;
        boolean classic=p.classic(),enabled=p.enabled(),online=a.engine.online();
        PhoneUi.Sheet d=sheet("手机 1 · 手表连接");connectionSheet=d;
        String status=online?"手表已连接":enabled?starting?"正在启动":"已开启接收，等待手表":"选择手表类型";
        TextView t=u.text(status,15,s.deep,BOLD);
        u.add(d.body,t,MATCH,WRAP,0,1,0,0,12);
        s.choice(d.body,Symbol.WATCH,"Wear OS","使用手表与手机现有的系统配对",!classic,() -> select(false));
        s.choice(d.body,Symbol.BT,"全安卓手表","OPPO Watch 4 Pro 等，使用系统蓝牙配对",classic,() -> select(true));
        if(classic) {
            s.row(d.body,Symbol.LINK,"允许的手表",p.address().isEmpty()?"去选择":p.peerName(),this::pick);
            d.info("先在系统蓝牙设置配对，再在两端互选设备。手机会显示常驻接收通知，点通知里的「停止接收」可断开。");
        } else {
            if(!google()) d.info("这台手机未检测到可用的 Google Play 服务。若使用全安卓手表，请选择蓝牙直连。");
            else d.info("两端均需支持 Wear OS 配对服务。手机开启接收后，在手表打开轻拨即可连接。");
        }
        if(!a.engine.issue.isEmpty()) d.info(a.engine.issue);
        if(enabled) {
            if(!a.access()) d.ok("开启无障碍手势",Symbol.TOUCH,this::access);
            else d.ok("进入手势练习",Symbol.LAUNCH,() -> {d.close();a.practice();});
            u.gap(d.body,9);u.fill(d.body,s.button("停止接收",Symbol.STOP,false,()->{stop();connection();}));
        } else d.ok(classic && p.address().isEmpty()?"选择已配对手表":"开启接收",classic?Symbol.BT:Symbol.LINK,this::begin);
        d.show();
    }
    private void select(boolean classic) {
        if(classic!=p.classic()) {
            stop();p.prefs.edit().putBoolean("classic",classic).apply();a.render(true);connection();
        } else if(classic) pick();
    }
    private void stop() {
        starting=false;
        p.prefs.edit().putBoolean("enabled",false).apply();
        a.stopService(new Intent(a,ClassicHost.class));a.engine.reset();a.render(true);
    }
    private void begin() {
        if(!p.classic()) {
            if(!google()) {a.toast("需要可用的 Google Play 服务");return;}
            p.prefs.edit().putBoolean("enabled",true).putBoolean("lastReceiverSecond",false).apply();a.engine.reset();a.render(true);connection();return;
        }
        if(!BluetoothTools.granted(a) || !BluetoothTools.ready(a) || p.address().isEmpty()) { pick();return; }
        boolean bonded=false;
        for(BluetoothDevice d:BluetoothTools.paired(a)) if(d.getAddress().equals(p.address())) bonded=true;
        if(!bonded) {a.toast("请重新选择已配对的手表");pick();return;}
        if(Build.VERSION.SDK_INT>=33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
                && !p.prefs.getBoolean("notificationAsked",false)) {
            p.prefs.edit().putBoolean("notificationAsked",true).apply();
            a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIFICATIONS);return;
        }
        classicStart();
    }
    private void classicStart() {
        if(!p.classic() || !BluetoothTools.ready(a)) {connection();return;}
        p.prefs.edit().putBoolean("enabled",true).putBoolean("lastReceiverSecond",false).apply();a.engine.reset();starting=true;
        try{a.startForegroundService(new Intent(a,ClassicHost.class));}
        catch(RuntimeException ex) {starting=false;stop();a.engine.issue="请打开蓝牙并允许附近设备权限";}
        a.render(true);connection();
    }
    private void pick() {
        if(Build.VERSION.SDK_INT>=31 && !BluetoothTools.granted(a)) {
            chooseAfterPermission=true;a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},BLUETOOTH);return;
        }
        devices();
    }
    void result(int rc) {
        if(rc==BLUETOOTH && chooseAfterPermission) {
            chooseAfterPermission=false;
            if(BluetoothTools.granted(a))devices();
            else {
                PhoneUi.Sheet d=sheet("需要附近设备权限");
                d.info("手机 1 用它读取已配对的手表。手机 2 用它发送邀请和接收已授权手表的连接。");
                d.ok("应用权限设置",Symbol.LAUNCH,() -> {resumeDevices=true;d.close();system(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);});
                d.show();
            }
        } else if(rc==NOTIFICATIONS) classicStart();
    }
    @SuppressLint("MissingPermission")
    private void devices() {
        PhoneUi.Sheet d=sheet("选择手表");
        List<BluetoothDevice> devices=BluetoothTools.paired(a);
        d.info(devices.isEmpty()?"没有可用的已配对设备。请确认蓝牙已开启，手表支持经典蓝牙并已完成系统配对。":"只允许选中的设备连接。请按名称和蓝牙地址末尾四位核对手表。");
        for(BluetoothDevice device:devices) {
            String name=BluetoothTools.name(device);
            a.style.choice(d.body,Symbol.WATCH,name,"蓝牙地址尾号  "+BluetoothTools.suffix(device),
                    device.getAddress().equals(p.address()),()->{
                        stop();p.prefs.edit().putString("peer",device.getAddress()).putString("peer.name",name)
                                .putBoolean("classic",true).apply();connection();
                    });
        }
        d.ok("打开系统蓝牙设置",Symbol.LAUNCH,()->{resumeDevices=true;d.close();system(Settings.ACTION_BLUETOOTH_SETTINGS);});
        a.u.gap(d.body,10);a.u.fill(d.body,a.style.button("返回连接设置",0,false,this::connection));d.show();
    }
    void method() {
        PhoneUi.Sheet d=sheet("翻页方式");
        String[] names={"上下滑动","左右滑动","点击左右两侧","点击上下两侧"};
        String[] notes={"适合竖向滚动、上下翻页","适合仿真翻页或左右滑动","轻点屏幕边缘翻页","适合分区点击翻页"};
        int[] types={1,0,2,3};
        for(int j:types) a.style.choice(d.body,j<2?(j==0?Symbol.GESTURE:Symbol.SWIPE):Symbol.TOUCH,
                names[j],notes[j],p.motion(Wire.BOOK).method==j,()->save(Profile.key(Wire.BOOK,"method"),j));
        d.show();
    }
    void resetMotion() {
        int mode=p.mode();PhoneUi.Sheet d=sheet("恢复"+Ui.mode(mode)+"手势");
        d.info("仅重置当前模式的方向、距离、位置和时长，保留已选应用与自动间隔。");
        d.ok("恢复默认值",Symbol.REFRESH,()->{
            android.content.SharedPreferences.Editor e=p.prefs.edit();
            for(String key:new String[]{"method","distance","duration","line","margin","reverse"})e.remove(Profile.key(mode,key));
            e.apply();d.close();a.render(true);
        });d.show();
    }
    void interval() {
        Ui u=a.u;int mode=p.mode();PhoneUi s=a.style;
        PhoneUi.Sheet d=sheet(mode==Wire.BOOK?"自动翻页间隔":"视频切换间隔");
        d.info("在表盘点「自动」后生效。手动切换、离开表盘或手机锁屏都会停止。");
        LinearLayout number=u.row();number.setGravity(Gravity.CENTER);
        int[] chosen={p.interval(mode)};
        TextView value=u.single(chosen[0]+" 秒",31,s.ink,BOLD);value.setGravity(Gravity.CENTER);
        SeekBar bar=new SeekBar(a);bar.setMax(Wire.MAX_SECONDS-Wire.MIN_SECONDS);
        bar.setProgress(chosen[0]-Wire.MIN_SECONDS);bar.setContentDescription("自动间隔秒数");
        bar.setProgressTintList(ColorStateList.valueOf(s.deep));bar.setThumbTintList(ColorStateList.valueOf(s.deep));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(s.dark?0xff697779:0xffb4c4c3));
        bar.setSplitTrack(false);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b,int n,boolean fromUser) {
                chosen[0]=n+Wire.MIN_SECONDS;value.setText(a.getString(R.string.duration_seconds,chosen[0]));
            }
            @Override public void onStartTrackingTouch(SeekBar b){}
            @Override public void onStopTrackingTouch(SeekBar b){}
        });
        Symbol minus=s.circle(Symbol.MINUS,"减少一秒",()->bar.incrementProgressBy(-1));
        Symbol plus=s.circle(Symbol.PLUS,"增加一秒",()->bar.incrementProgressBy(1));
        minus.setBackground(u.press(s.flat,25));plus.setBackground(u.press(s.flat,25));
        u.add(number,minus,48,48);u.add(number,value,0,WRAP,1,4,0,4,0);u.add(number,plus,48,48);
        u.add(d.body,number,MATCH,65);u.add(d.body,bar,MATCH,52);
        LinearLayout presets=u.row();
        for(int time:mode==Wire.BOOK?new int[]{15,25,40,60}:new int[]{5,8,12,20}) {
            TextView t=u.single(time+" 秒",13,s.ink,MEDIUM);t.setBackground(u.press(s.flat,15));t.setGravity(Gravity.CENTER);
            u.action(t,time+" 秒",()->bar.setProgress(time-Wire.MIN_SECONDS));u.add(presets,t,0,41,1,3,0,3,0);
        }
        u.fill(d.body,presets);u.gap(d.body,14);
        d.ok("保存间隔",Symbol.CHECK,()->{p.interval(mode,chosen[0]);d.close();a.render(true);});d.show();
    }
    void rest() {
        PhoneUi.Sheet d=sheet("自动停止");
        d.info("单次自动切换的最长时间。到时只停止切换，视频可能仍在播放。");
        for(int minutes:new int[]{5,10,20,30,45,60,90,120}) {
            a.style.choice(d.body,Symbol.CLOCK,minutes+" 分钟",null,p.rest()==minutes,()->save("rest",minutes));
        }
        d.show();
    }
    void theme() {
        PhoneUi.Sheet d=sheet("外观");
        String[] names={"跟随系统","浅色","深色"};int[] icons={Symbol.DIM,Symbol.SUN,Symbol.MOON};
        for(int j=0;j<3;j++) {
            int k=j;
            a.style.choice(d.body,icons[k],names[k],null,p.prefs.getInt("theme",0)==k,()->save("theme",k));
        }
        d.show();
    }
    void privacy() {
        PhoneUi.Sheet d=sheet("隐私与记录");
        paragraph(d,"本机保存","轻拨在本地保存连接偏好、手机 2 的授权凭据、目标应用、手势设置和切换次数。只统计系统回报完成的切换手势，练习页和播放键不计数。");
        paragraph(d,"连接范围","手机 1 使用已配对蓝牙或 Wear OS 系统通道，后者可能经 Google 服务转发。手机 2 使用低功耗蓝牙，在两端核对后加密传输操作和状态。邀请编号只用于发现设备。");
        paragraph(d,"可随时关闭","手机锁屏、离开所选应用或被其他窗口遮挡时暂停操作。选定应用内的弹窗可能与主界面共用同一窗口，请先关闭弹窗再开启自动。");
        d.ok("清零本机计数",Symbol.REFRESH,()->{
            PhoneUi.Sheet check=sheet("清零本机计数？");check.info("两种模式的切换记录都会清零，其他设置保留。");
            check.ok("确定清零",Symbol.CHECK,()->{
                p.prefs.edit().remove(Profile.key(0,"count")).remove(Profile.key(1,"count")).apply();check.close();a.render(true);
            });check.show();
        });d.show();
    }
}
