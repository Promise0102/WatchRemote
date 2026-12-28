package cn.qingbo.remote;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static final int WHITE=0xfffcfcff, INK=0xff101014, BLUE=0xff1b70fa, SKY=0xff5c9fff;
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final Typeface NORMAL = Typeface.create("sans-serif",Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium",Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif",Typeface.BOLD);
    static final Typeface NUM = Typeface.create("sans-serif",Typeface.NORMAL);
    final Context c;
    final float density;
    Ui(Context c) { this.c = c; density = c.getResources().getDisplayMetrics().density; }
    int dp(float d) { return Math.round(density * d); }
    static int alpha(int color,int a) { return (color&0x00ffffff) | ((a&255)<<24); }
    static int accent(int mode) { return SKY; }
    static int deep(int mode) { return 0xff1166e9; }
    static int tint(int mode) { return 0xffe8f0ff; }
    static String mode(int mode) { return mode == Wire.BOOK ? "小说" : "视频"; }
    static int symbol(int mode) { return mode == Wire.BOOK ? Symbol.BOOK : Symbol.VIDEO; }
    GradientDrawable round(int color, float radius) {
        GradientDrawable b = new GradientDrawable(); b.setCornerRadius(dp(radius)); b.setColor(color); return b;
    }
    RippleDrawable press(int color, float radius) {
        int ripple = Color.red(color) + Color.blue(color) + Color.green(color) > 410 ?
                0x14090d1e : 0x29ffffff;
        return new RippleDrawable(ColorStateList.valueOf(ripple),round(color,radius),round(0xffffffff,radius));
    }
    void pad(View view, float l, float t, float r, float b) { view.setPadding(dp(l),dp(t),dp(r),dp(b)); }
    LinearLayout row() {
        LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    LinearLayout col() {
        LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    TextView text(CharSequence s,float size,int color,Typeface face) {
        TextView t = new TextView(c); t.setText(s); t.setTextColor(color);
        t.setTypeface(face); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size); t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL); t.setLineSpacing(dp(2),1);
        return t;
    }
    TextView single(CharSequence s, float size, int color, Typeface face) {
        TextView v=text(s,size,color,face); v.setMaxLines(1);v.setHorizontallyScrolling(false);
        v.setEllipsize(TextUtils.TruncateAt.END);return v;
    }
    int dim(float d) { return d < 0 ? (int)d : dp(d); }
    <T extends View> T add(LinearLayout parent, T v, float w, float h, float weight, float l, float t, float r, float b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dim(w),dim(h),weight);
        lp.setMargins(dp(l),dp(t),dp(r),dp(b)); parent.addView(v,lp); return v;
    }
    <T extends View> T add(LinearLayout parent, T v,float w,float h) { return add(parent,v,w,h,0,0,0,0,0); }
    <T extends View> T fill(LinearLayout parent, T v) { return add(parent,v,MATCH,WRAP); }
    void gap(LinearLayout parent, float size) {
        boolean row=parent.getOrientation()==LinearLayout.HORIZONTAL;
        add(parent,new View(c),row?size:1,row?1:size);
    }
    void spring(LinearLayout parent) { add(parent,new View(c),0,0,1,0,0,0,0); }
    void action(View view,String label,Runnable task) {
        view.setFocusable(true); view.setClickable(true); view.setContentDescription(label);
        view.setOnClickListener(v -> task.run());
        view.setDefaultFocusHighlightEnabled(true);
    }
    @SuppressWarnings("deprecation")
    static void edge(Window w, boolean light) {
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (light) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        w.getDecorView().setSystemUiVisibility(flags);
        w.setStatusBarColor(Color.TRANSPARENT); w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT>=29) { w.setNavigationBarContrastEnforced(false); w.setStatusBarContrastEnforced(false); }
    }
}
