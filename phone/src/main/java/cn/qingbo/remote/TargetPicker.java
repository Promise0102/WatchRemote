package cn.qingbo.remote;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static cn.qingbo.remote.Ui.*;

/** Queries only launcher apps. The catalogue is in memory and is discarded with the activity. */
final class TargetPicker {
    private final PhoneActivity a;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean destroyed;
    private static final class Entry {
        final String label,pkg;
        Entry(String label,String pkg) {this.label=label;this.pkg=pkg;}
    }
    TargetPicker(PhoneActivity a) {this.a=a;}
    void close() { destroyed=true;worker.shutdownNow(); }
    @SuppressWarnings("deprecation")
    private List<Entry> load(int mode) {
        List<Entry> out=new ArrayList<>();
        PackageManager pm=a.getPackageManager();HashSet<String> blocked=new HashSet<>();
        blocked.add(a.getPackageName());blocked.add(a.getPackageName()+".classic");
        blocked.add(a.prefs.target(1-mode));blocked.add("com.android.settings");blocked.add("com.android.systemui");
        Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for(ResolveInfo i:pm.queryIntentActivities(home,0)) if(i.activityInfo!=null) blocked.add(i.activityInfo.packageName);
        Intent main=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(ResolveInfo i:pm.queryIntentActivities(main,0)) {
            if(destroyed)break;
            if(i.activityInfo==null || !i.activityInfo.exported || !i.activityInfo.enabled)continue;
            String id=i.activityInfo.packageName;
            if(blocked.contains(id))continue;
            ApplicationInfo app=i.activityInfo.applicationInfo;
            if(app==null || !app.enabled || app.uid<10000)continue;
            if((app.flags&ApplicationInfo.FLAG_SYSTEM)!=0 && (id.startsWith("com.android.")||id.startsWith("com.google.android.permission")
                    || id.contains("launcher") || id.contains("securitycenter") || id.contains("packageinstaller"))) continue;
            try {
                String name=i.loadLabel(pm).toString().replaceAll("\\p{Cntrl}"," ").trim();
                if(!name.isEmpty()) {out.add(new Entry(name,id));blocked.add(id);}
            }catch(RuntimeException ignored) {}
        }
        Collator alphabet=Collator.getInstance(Locale.CHINA);String selected=a.prefs.target(mode);
        Collections.sort(out,(x,y)->{
            int ax=priority(x,mode,selected),ay=priority(y,mode,selected);
            return ax==ay ? alphabet.compare(x.label,y.label):Integer.compare(ax,ay);
        });
        return out;
    }
    private static int priority(Entry e,int mode,String pkg) {
        if(e.pkg.equals(pkg))return 0;
        if(e.label.matches(mode==Wire.BOOK?".*(书|阅读|小说|读|漫画|掌阅|起点|番茄|Kindle).*":".*(抖音|视频|快手|哔哩|小红书|TikTok|YouTube).*"))return 1;
        return 2;
    }
    void show() {
        int mode=a.prefs.mode();PhoneUi style=a.style;Ui u=a.u;
        PhoneUi.Sheet sheet=style.new Sheet(mode==Wire.VIDEO?"选择视频应用":"选择阅读应用");
        sheet.info("只选择用于看视频或阅读的应用。轻拨只在选定应用全屏显示时执行对应模式的手势。");
        EditText search=new EditText(a);
        search.setSingleLine(true);search.setTextSize(15);search.setHint("搜索应用名或包名");
        search.setHintTextColor(style.soft);search.setTextColor(style.ink);
        search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setBackground(u.round(style.flat,18));u.pad(search,16,0,16,0);
        u.add(sheet.body,search,MATCH,50);
        TextView progress=u.text("正在读取可启动的应用…",13,style.sub,NORMAL);
        u.add(sheet.body,progress,MATCH,WRAP,0,3,13,3,13);
        LinearLayout list=u.col();u.fill(sheet.body,list);sheet.show();
        worker.execute(()-> {
            List<Entry> entries=new ArrayList<>();
            try {entries.addAll(load(mode));}catch(RuntimeException ignored){}
            if (destroyed)return;
            a.runOnUiThread(()->{
                if(destroyed || a.sheet!=sheet)return;
                TextWatcher filter=new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                    @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
                    @Override public void afterTextChanged(Editable text) {
                        String query=text.toString().trim().toLowerCase(Locale.ROOT);
                        list.removeAllViews();int matches=0;
                        for(Entry e:entries) {
                            if(!query.isEmpty() && !e.label.toLowerCase(Locale.ROOT).contains(query)
                                    && !e.pkg.toLowerCase(Locale.ROOT).contains(query))continue;
                            if(++matches>36) continue;
                            style.choice(list,Ui.symbol(mode),e.label,e.pkg,e.pkg.equals(a.prefs.target(mode)),()->confirm(e,mode));
                        }
                        progress.setText(matches==0?"未找到可选应用，请检查是否已安装或尝试其他名称":
                                matches>36?"显示前 36 个结果，输入名称可以缩小范围":"找到 "+matches+" 个可选应用");
                    }
                };
                search.addTextChangedListener(filter);filter.afterTextChanged(search.getText());
            });
        });
    }
    private void confirm(Entry entry,int mode) {
        PhoneUi.Sheet d=a.style.new Sheet("使用"+entry.label+"？");
        d.info(entry.pkg);
        d.info("接收开启时，手表可在这个应用内"+(mode==Wire.VIDEO?"切换视频、点按画面和调整媒体音量。":"点击或滑动翻页。")+"应用内的弹窗也可能响应手势，请先关闭弹窗。");
        d.ok("设为"+(mode==Wire.VIDEO?"视频":"阅读")+"应用",Symbol.CHECK,()->{
            a.prefs.setTarget(mode,entry.pkg,entry.label);a.engine.disarm();d.close();a.render(true);
        });
        a.u.gap(d.body,9);a.u.fill(d.body,a.style.button("重新选择",Symbol.BACK,false,this::show));d.show();
    }
}
