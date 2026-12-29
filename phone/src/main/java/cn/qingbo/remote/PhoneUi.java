package cn.qingbo.remote;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.function.IntConsumer;
import static cn.qingbo.remote.Ui.*;

final class PhoneUi {
    final PhoneActivity a;
    final Ui u;
    final Profile prefs;
    final boolean dark;
    final int bg,card,ink,sub,soft,line,headline,mode,accent,deep,tint,flat;
    final int width,height,gutter;
    PhoneUi(PhoneActivity activity,Profile p) {
        a=activity;prefs=p;u=new Ui(a);
        Configuration conf=a.getResources().getConfiguration();
        int theme=p.prefs.getInt("theme",0);
        dark=theme==2 || (theme==0 && (conf.uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        bg=dark?0xff000000:0xfff5f5f7;
        card=dark?0xff1c1c1e:0xffffffff;
        flat=dark?0xff29292e:0xffe7e7ed;
        headline=dark?0xfffafafa:0xff101012;
        ink=dark?0xfff6f6f8:0xff17171b;
        sub=dark?0xffadadb5:0xff6d6d76;
        soft=dark?0xff99999f:0xff85858d;
        line=dark?0xff333338:0xffeaeaf0;
        mode=p.mode();accent=Ui.BLUE;deep=dark?0xff65a5ff:Ui.deep(mode);
        tint=dark?0xff17273e:Ui.tint(mode);
        width=conf.screenWidthDp;height=conf.screenHeightDp;
        gutter=width<360?13:17;
    }
    LinearLayout card(LinearLayout parent) {
        LinearLayout box=u.col();box.setBackground(u.round(card,22));box.setClipToOutline(true);
        u.fill(parent,box);return box;
    }
    void divider(LinearLayout parent,float left) {
        View hair=new View(a);hair.setBackgroundColor(line);
        u.add(parent,hair,MATCH,1f/u.density,0,left,0,17,0);
    }
    TextView paragraph(LinearLayout parent,String s) {
        TextView t=u.text(s,13.6f,sub,NORMAL);t.setLineSpacing(u.dp(5),1);u.fill(parent,t);return t;
    }
    void smallHeading(LinearLayout parent,String label) {
        TextView t=u.text(label,13,sub,MEDIUM);
        u.add(parent,t,MATCH,WRAP,0,5,17,0,9);
    }
    Symbol circle(int icon,String desc,Runnable action) {
        Symbol btn=new Symbol(a,icon,ink,.52f);
        btn.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        btn.setBackground(u.press(card,32));u.action(btn,desc,action);return btn;
    }
    TextView labelAction(String text,int color,Runnable action) {
        TextView v=u.single(text,13.5f,color,MEDIUM);
        u.pad(v,10,8,10,8);v.setBackground(u.press(Color.TRANSPARENT,18));
        u.action(v,text,action);return v;
    }
    LinearLayout heading(LinearLayout parent,String title,String actionName,Runnable action) {
        LinearLayout head=u.row();TextView h=u.single(title,18.7f,headline,BOLD);
        u.add(head,h,0,WRAP,1,1,0,0,0);
        if(action!=null) {
            LinearLayout entry=u.row();u.pad(entry,9,6,1,6);
            u.add(entry,u.single(actionName,13.2f,sub,MEDIUM),WRAP,WRAP);
            u.gap(entry,3);u.add(entry,new Symbol(a,Symbol.LAUNCH,sub),16,16);
            u.action(entry,actionName,action);entry.setBackground(u.press(Color.TRANSPARENT,16));
            u.add(head,entry,WRAP,40);
        }
        head.setMinimumHeight(u.dp(38));u.fill(parent,head);return head;
    }
    LinearLayout button(String title,int icon,boolean primary,Runnable action) {
        int color=primary?0xffffffff:ink;
        LinearLayout b=u.row();
        b.setGravity(Gravity.CENTER);u.pad(b,15,12,15,12);
        b.setMinimumHeight(u.dp(56));
        b.setBackground(u.press(primary?accent:flat,19));
        TextView t=u.single(title,16.6f,color,BOLD);
        u.add(b,t,WRAP,WRAP);
        if(icon>0){u.gap(b,7);u.add(b,new Symbol(a,icon,color),19,19);}
        u.action(b,title,action);return b;
    }
    LinearLayout row(LinearLayout parent,int icon,String text,String value,Runnable action) {
        LinearLayout r=u.row();r.setMinimumHeight(u.dp(65));u.pad(r,18,12,15,12);
        if(icon>0){u.add(r,new Symbol(a,icon,ink),22,22);u.gap(r,13);}
        TextView label=u.single(text,16.2f,ink,MEDIUM);
        u.add(r,label,0,WRAP,1,0,0,5,0);
        if(value!=null && !value.isEmpty()) {
            TextView t=u.single(value,14.6f,sub,NORMAL);
            t.setMaxWidth(u.dp(Math.max(85,Math.min(169,width*.31f))));
            u.add(r,t,WRAP,WRAP);
        }
        if(action!=null) {
            u.gap(r,6);u.add(r,new Symbol(a,Symbol.RIGHT,soft),17,17);
            r.setBackground(u.press(0x01888888,15));u.action(r,text+" "+(value==null?"":value),action);
        }
        u.fill(parent,r);return r;
    }
    void switcher(LinearLayout parent,int icon,String text,boolean on,Runnable task) {
        LinearLayout row=u.row();row.setMinimumHeight(u.dp(69));u.pad(row,18,10,17,10);
        u.add(row,new Symbol(a,icon,ink),22,22);
        u.add(row,u.text(text,16,ink,MEDIUM),0,WRAP,1,13,0,8,0);
        FrameLayout toggle=new FrameLayout(a);toggle.setBackground(u.round(on?accent:dark?0xff44494d:0xffd3d9db,15));
        View knob=new View(a);knob.setBackground(u.round(0xffffffff,13));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(u.dp(21),u.dp(21),Gravity.CENTER_VERTICAL | (on?Gravity.END:Gravity.START));
        lp.leftMargin=lp.rightMargin=u.dp(3);toggle.addView(knob,lp);
        u.add(row,toggle,46,27);u.action(row,text+(on?"，已开启":"，已关闭"),task);
        row.setBackground(u.press(Color.TRANSPARENT,16));u.fill(parent,row);
    }
    void choice(LinearLayout parent,int icon,String title,String note,boolean selected,Runnable action) {
        LinearLayout item=u.row();u.pad(item,15,14,13,14);item.setMinimumHeight(u.dp(56));
        item.setBackground(u.press(selected?tint:flat,18));
        if(icon!=0) {u.add(item,new Symbol(a,icon,selected?deep:ink),23,23);u.gap(item,12);}
        LinearLayout texts=u.col();
        u.fill(texts,u.text(title,15.4f,selected?deep:ink,BOLD));
        if(note!=null && !note.isEmpty()) {
            u.gap(texts,5);
            TextView desc=u.text(note,12.8f,sub,NORMAL);desc.setLineSpacing(u.dp(2),1);u.fill(texts,desc);
        }
        u.add(item,texts,0,WRAP,1,0,0,5,0);
        u.add(item,new Symbol(a,selected?Symbol.CHECK:Symbol.RIGHT,selected?deep:soft),19,19);
        u.action(item,title+(selected?"，已选":"")+(note==null?"":"，"+note),action);
        u.add(parent,item,MATCH,WRAP,0,0,0,0,9);
    }
    SeekBar slider(LinearLayout box,String caption,int min,int max,int step,int value,String unit,IntConsumer update) {
        LinearLayout row=u.row();
        u.add(row,u.single(caption,14.6f,ink,MEDIUM),0,WRAP,1,0,0,0,0);
        TextView amount=u.single(value+unit,14,deep,BOLD);
        u.add(row,amount,WRAP,WRAP);u.fill(box,row);
        SeekBar bar=new SeekBar(a);
        bar.setMax((max-min)/step);bar.setProgress((value-min)/step);
        bar.setSplitTrack(false);bar.setContentDescription(caption);
        bar.setThumbTintList(ColorStateList.valueOf(deep));
        bar.setProgressTintList(ColorStateList.valueOf(deep));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(dark?0xff464652:0xffdcdce5));
        u.pad(bar,10,0,10,0);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar b,int n,boolean user) {
                int x=min+n*step;amount.setText(a.getString(R.string.slider_value,x,unit));if(user) update.accept(x);
            }
            @Override public void onStartTrackingTouch(SeekBar b) {}
            @Override public void onStopTrackingTouch(SeekBar b) {}
        });
        u.add(box,bar,MATCH,43);return bar;
    }
    void segment(LinearLayout parent,int selected,IntConsumer changed) {
        LinearLayout group=u.row();
        group.setBackground(u.round(flat,20));u.pad(group,4,4,4,4);
        for(int n=0;n<2;n++) {
            int i=n;
            boolean active=n==selected;
            int primary=active?deep:ink;
            LinearLayout option=u.row();option.setGravity(Gravity.CENTER);
            option.setBackground(u.press(active?(dark?0xff414147:0xffffffff):flat,17));
            if(active)option.setElevation(u.dp(1));
            String label=i==Wire.VIDEO?"刷视频":"读小说";
            u.add(option,u.single(label,16,primary,BOLD),WRAP,WRAP);
            option.setSelected(active);u.action(option,label,() -> {if (!active) changed.accept(i);});
            u.add(group,option,0,46,1,0,0,0,0);
        }
        u.fill(parent,group);
    }
    final class Sheet {
        final Dialog dialog;
        final LinearLayout body,canvas;
        final ScrollView scroll;
        final FrameLayout outer;
        private boolean pinned;
        Sheet(String title) {
            dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            Window w=dialog.getWindow();
            if(w==null) throw new IllegalStateException();
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(.46f);w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setGravity(Gravity.BOTTOM);w.setWindowAnimations(android.R.style.Animation_Dialog);
            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            canvas=u.col();
            GradientDrawable bg=u.round(card,28);
            float rad=u.dp(29);bg.setCornerRadii(new float[]{rad,rad,rad,rad,0,0,0,0});
            canvas.setBackground(bg);
            u.pad(canvas,21,10,21,0);
            View pill=new View(a);pill.setBackground(u.round(dark?0xff485157:0xffdce1e3,5));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(u.dp(36),u.dp(4));
            p.gravity=Gravity.CENTER_HORIZONTAL;canvas.addView(pill,p);
            LinearLayout head=u.row();
            u.add(head,u.single(title,21,headline,BOLD),0,WRAP,1,1,0,6,0);
            Symbol close=circle(Symbol.CLOSE,"关闭",this::close);
            close.setBackground(u.press(flat,30));u.add(head,close,37,37);
            u.add(canvas,head,MATCH,63);
            scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            body=u.col();u.pad(body,0,3,0,26);
            scroll.addView(body,new ScrollView.LayoutParams(MATCH,WRAP));
            u.add(canvas,scroll,MATCH,WRAP,1,0,0,0,0);
            outer=new FrameLayout(a);
            outer.setOnClickListener(v -> close());
            canvas.setClickable(true);
            FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(MATCH,WRAP,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
            if(width>570) params.width=u.dp(540);
            outer.addView(canvas,params);
            outer.setOnApplyWindowInsetsListener((v,insets) -> {
                int bottom=insets.getSystemWindowInsetBottom(), top=insets.getSystemWindowInsetTop();
                v.setPadding(insets.getSystemWindowInsetLeft(),Math.max(u.dp(34),top+u.dp(12)),insets.getSystemWindowInsetRight(),0);
                u.pad(body,0,3,0,pinned?5:24+bottom/u.density);
                if(pinned)u.pad(canvas,21,10,21,10+bottom/u.density);
                return insets;
            });
            dialog.setContentView(outer);
            dialog.setCanceledOnTouchOutside(true);
            if(Build.VERSION.SDK_INT>=30)w.setDecorFitsSystemWindows(false);
            w.setStatusBarColor(Color.TRANSPARENT);w.setNavigationBarColor(Color.TRANSPARENT);
            if(!dark) w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        void pinAction(View action){
            pinned=true;
            u.pad(canvas,21,10,21,10);
            u.add(canvas,action,MATCH,WRAP,0,0,7,0,0);
        }
        void compactOnKeyboard(View... extras){
            // Pre-30 dialogs shrink on IME show. Edge-to-edge windows can keep the
            // same size and expose the occupied area only through window insets.
            Rect visible=new Rect();
            outer.getViewTreeObserver().addOnGlobalLayoutListener(()->{
                outer.getWindowVisibleDisplayFrame(visible);
                int available=visible.height();
                boolean typing=available>0&&available<u.dp(height-90);
                if(Build.VERSION.SDK_INT>=30&&outer.getRootWindowInsets()!=null){
                    android.view.WindowInsets insets=outer.getRootWindowInsets();
                    if(insets.isVisible(android.view.WindowInsets.Type.ime())){
                        typing=true;
                        available=Math.min(available,outer.getHeight()-insets.getInsets(android.view.WindowInsets.Type.ime()).bottom);
                    }
                }
                int state=typing&&available<u.dp(480)?View.GONE:View.VISIBLE;
                for(View extra:extras)if(extra.getVisibility()!=state)extra.setVisibility(state);
            });
        }
        void show() {
            if(a.isFinishing() || a.isDestroyed()) return;
            a.clearSheet();
            a.sheet=this;
            dialog.setOnDismissListener(d -> { if (a.sheet==this) a.sheet=null; });
            dialog.show();
            Window w=dialog.getWindow();if(w!=null)w.setLayout(MATCH,MATCH);
        }
        void close() { if(dialog.isShowing())dialog.dismiss(); }
        void info(String s) { paragraph(body,s);u.gap(body,15); }
        void ok(String title,int icon,Runnable task) { u.gap(body,8);u.fill(body,button(title,icon,true,task)); }
    }
}
