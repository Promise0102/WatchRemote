package cn.qingbo.remote;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static cn.qingbo.remote.Ui.*;

/** Only visible launcher apps can be added. A saved, missing package can still be removed. */
final class TargetPicker {
    private final PhoneActivity a;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean destroyed;
    static final class Entry {
        final String label,pkg;
        final boolean installed;
        Entry(String label,String pkg){this(label,pkg,true);}
        Entry(String label,String pkg,boolean installed){this.label=label;this.pkg=pkg;this.installed=installed;}
    }
    TargetPicker(PhoneActivity a){this.a=a;}
    void close(){destroyed=true;worker.shutdownNow();}

    @SuppressWarnings("deprecation")
    List<Entry> load(int mode){
        List<Entry> out=new ArrayList<>();
        PackageManager pm=a.getPackageManager();
        Set<String> blocked=new HashSet<>(a.prefs.targets(1-mode));
        blocked.add(a.getPackageName());blocked.add(a.getPackageName()+".classic");
        blocked.add("com.android.settings");blocked.add("com.android.systemui");
        Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for(ResolveInfo i:pm.queryIntentActivities(home,0))if(i.activityInfo!=null)blocked.add(i.activityInfo.packageName);
        Intent main=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(ResolveInfo i:pm.queryIntentActivities(main,0)){
            if(destroyed)break;
            if(i.activityInfo==null||!i.activityInfo.exported||!i.activityInfo.enabled)continue;
            String id=i.activityInfo.packageName;
            if(id==null||blocked.contains(id))continue;
            ApplicationInfo app=i.activityInfo.applicationInfo;
            if(app==null||!app.enabled||app.uid<10000)continue;
            if((app.flags&ApplicationInfo.FLAG_SYSTEM)!=0&&(id.startsWith("com.android.")||id.startsWith("com.google.android.permission")
                    ||id.contains("launcher")||id.contains("securitycenter")||id.contains("packageinstaller")))continue;
            try{
                String name=i.loadLabel(pm).toString().replaceAll("\\p{Cntrl}"," ").trim();
                if(!name.isEmpty()){out.add(new Entry(name,id));blocked.add(id);}
            }catch(RuntimeException ignored){}
        }
        return out;
    }
    static void sort(List<Entry> entries,int mode,Set<String> selected){
        Collator alphabet=Collator.getInstance(Locale.CHINA);
        Collections.sort(entries,(x,y)->{
            int ax=selected.contains(x.pkg)?-1:AppCatalog.rank(x.pkg,x.label,mode);
            int ay=selected.contains(y.pkg)?-1:AppCatalog.rank(y.pkg,y.label,mode);
            if(ax!=ay)return Integer.compare(ax,ay);
            int order=alphabet.compare(x.label,y.label);
            return order!=0?order:x.pkg.compareTo(y.pkg);
        });
    }
    void show(){
        int mode=a.prefs.mode();
        Editor editor=new Editor(mode);
        editor.sheet.show();
        worker.execute(()->{
            List<Entry> apps;
            try{apps=load(mode);}catch(RuntimeException ex){apps=null;}
            final List<Entry> entries=apps;
            if(destroyed)return;
            a.runOnUiThread(()->{
                if(destroyed||a.sheet!=editor.sheet)return;
                if(entries==null){editor.progress.setText(R.string.targets_load_error);return;}
                editor.bind(entries);
            });
        });
    }
    final class Editor {
        final int mode;
        final PhoneUi style=a.style;
        final Ui u=a.u;
        final PhoneUi.Sheet sheet;
        final EditText search;
        final LinearLayout list,save;
        final TextView progress;
        final Map<String,String> pending=new LinkedHashMap<>();
        final List<Entry> entries=new ArrayList<>();
        int limit=24,matchCount;
        Editor(int mode){
            this.mode=mode;
            sheet=style.new Sheet(mode==Wire.VIDEO?"选择视频应用":"选择阅读应用");
            TextView info=style.paragraph(sheet.body,mode==Wire.VIDEO?"可同时勾选红果、抖音等应用。轻拨只控制当前全屏显示的已选应用。":
                    "可多选。搜索「阅读」或 Legado，按包名勾选你使用的版本。");
            u.pad(info,0,0,0,15);
            search=new EditText(a);
            search.setSingleLine(true);search.setTextSize(15);search.setHint("搜索应用名、别名或包名");
            search.setHintTextColor(style.soft);search.setTextColor(style.ink);
            search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            search.setImeOptions(EditorInfo.IME_ACTION_DONE);
            search.setBackground(u.round(style.flat,18));u.pad(search,16,0,16,0);
            u.add(sheet.body,search,MATCH,50);
            progress=u.text("正在读取可启动的应用…",13,style.sub,NORMAL);
            u.add(sheet.body,progress,MATCH,WRAP,0,3,13,3,6);
            list=u.col();u.fill(sheet.body,list);
            save=style.button("保存选择",0,true,this::confirm);
            save.setEnabled(false);save.setAlpha(.5f);sheet.pinAction(save);
            sheet.compactOnKeyboard(info,save);
        }
        void bind(List<Entry> found){
            entries.addAll(found);
            Set<String> chosen=a.prefs.targets(mode);
            for(Entry e:entries)if(chosen.contains(e.pkg))pending.put(e.pkg,e.label);
            // Don't silently grant a default app that was never installed on this phone.
            if(a.prefs.prefs.contains(Profile.key(mode,"app"))){
                for(String pkg:chosen)if(!pending.containsKey(pkg)){
                    String name=a.prefs.targetName(mode,pkg);
                    pending.put(pkg,name);entries.add(new Entry(name,pkg,false));
                }
            }
            sort(entries,mode,chosen);
            save.setEnabled(true);save.setAlpha(1);
            search.addTextChangedListener(new TextWatcher(){
                @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
                @Override public void afterTextChanged(Editable text){limit=24;render();}
            });
            render();
        }
        private void count(int total){
            String label=a.getString(R.string.save_targets,pending.size());
            ((TextView)save.getChildAt(0)).setText(label);save.setContentDescription(label);
            progress.setText(total==0?a.getString(R.string.targets_no_matches):
                    a.getString(R.string.target_results,pending.size(),total));
        }
        private void render(){
            list.removeAllViews();
            String q=search.getText().toString().trim();
            Set<String> saved=a.prefs.targets(mode);
            int total=0,lastGroup=-1;
            for(Entry entry:entries){
                if(!AppCatalog.matches(entry.pkg,entry.label,q))continue;
                total++;
                if(total>limit)continue;
                int group=saved.contains(entry.pkg)?0:AppCatalog.rank(entry.pkg,entry.label,mode)<3?1:2;
                if(q.isEmpty()&&lastGroup!=group){
                    style.smallHeading(list,group==0?"上次选择":group==1?mode==Wire.VIDEO?"常用视频与短剧":"常用阅读与小说":"其他已安装应用");
                    lastGroup=group;
                }
                row(entry);
            }
            if(total>limit)u.fill(list,style.button("显示更多应用",0,false,()->{limit+=24;render();}));
            matchCount=total;count(matchCount);
        }
        private void row(Entry entry){
            LinearLayout row=u.row();u.pad(row,15,12,14,12);
            LinearLayout texts=u.col();
            TextView name=u.text(entry.label,15.6f,style.ink,BOLD);
            u.fill(texts,name);u.gap(texts,3);
            u.fill(texts,u.text((entry.installed?"":"未检测到 · ")+entry.pkg,12.3f,style.sub,NORMAL));
            u.add(row,texts,0,WRAP,1,0,0,10,0);
            Symbol check=new Symbol(a,Symbol.CHECK,Color.WHITE,.7f);
            u.add(row,check,23,23);
            Runnable update=()->{
                boolean selected=pending.containsKey(entry.pkg);
                row.setSelected(selected);
                row.setContentDescription(entry.label+"，"+(selected?"已选":"未选")+"，"+entry.pkg);
                name.setTextColor(selected?style.deep:style.ink);
                row.setBackground(u.press(selected?style.tint:style.flat,17));
                check.color=selected?Color.WHITE:Color.TRANSPARENT;
                GradientDrawable icon=u.round(selected?style.accent:Color.TRANSPARENT,16);
                if(!selected)icon.setStroke(u.dp(1.5f),style.soft);
                check.setBackground(icon);check.invalidate();
            };
            u.action(row,entry.label,()->{
                if(pending.containsKey(entry.pkg))pending.remove(entry.pkg);
                else pending.put(entry.pkg,entry.label);
                update.run();
                count(matchCount);
                if(search.hasFocus()){
                    InputMethodManager keyboard=a.getSystemService(InputMethodManager.class);
                    if(keyboard!=null)keyboard.hideSoftInputFromWindow(search.getWindowToken(),0);
                    search.clearFocus();
                }
            });
            update.run();u.add(list,row,MATCH,WRAP,0,0,0,0,8);
        }
        private void confirm(){
            PhoneUi.Sheet confirm=style.new Sheet(pending.isEmpty()?"清空选择？":"确认遥控范围");
            if(pending.isEmpty())confirm.info("保存后此模式不再控制任何外部应用，随时可以重新选择。");
            else{
                confirm.info("只在以下应用全屏显示时"+(mode==Wire.VIDEO?"切换视频、点按画面或调节音量。":"点击或滑动翻页。")+"切换应用会停止自动操作，请先关闭应用内弹窗。");
                for(Map.Entry<String,String> item:pending.entrySet()){
                    u.fill(confirm.body,u.text(item.getValue(),15,style.ink,BOLD));
                    u.fill(confirm.body,u.text(item.getKey(),12.5f,style.sub,NORMAL));u.gap(confirm.body,12);
                }
            }
            confirm.ok(pending.isEmpty()?"确认清空":"确认保存",Symbol.CHECK,()->{
                if(!a.prefs.setTargets(mode,pending)){a.toast("应用已在另一模式中选择，请重新检查");return;}
                a.engine.disarm();confirm.close();a.render(true);
            });
            u.gap(confirm.body,8);
            u.fill(confirm.body,style.button("继续选择",Symbol.BACK,false,sheet::show));
            confirm.show();
        }
    }

    void launchSelected(){
        int mode=a.prefs.mode();
        PhoneUi.Sheet sheet=a.style.new Sheet(mode==Wire.BOOK?"打开阅读应用":"打开视频应用");
        List<Entry> chosen=new ArrayList<>();
        for(String id:a.prefs.targets(mode))chosen.add(new Entry(a.prefs.targetName(mode,id),id));
        sort(chosen,mode,a.prefs.targets(mode));
        for(Entry entry:chosen){
            Intent launch=a.getPackageManager().getLaunchIntentForPackage(entry.pkg);
            a.style.choice(sheet.body,Ui.symbol(mode),entry.label,launch==null?"未检测到 · "+entry.pkg:entry.pkg,false,()->{
                if(launch==null){a.toast("请检查应用是否已安装");return;}
                try{a.startActivity(launch);sheet.close();}catch(RuntimeException ex){a.toast("暂时无法打开该应用");}
            });
        }
        sheet.ok("管理目标应用",Symbol.TUNE,this::show);
        sheet.show();
    }
}
