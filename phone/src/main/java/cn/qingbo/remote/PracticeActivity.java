package cn.qingbo.remote;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import static cn.qingbo.remote.Ui.*;

/** The only in-app surface eligible for a remote gesture. Eligibility ends synchronously on pause. */
public final class PracticeActivity extends Activity {
    static int activeMode=Wire.NONE;
    private int mode;
    private Ui u;
    private Profile profile;
    private PracticeSurface surface;
    private TextView progress;
    private float x,y;
    private boolean multi;
    private boolean foreground;
    private long pendingTap=-1;
    private final Runnable singleTap=this::finishTap;
    private void finishTap(){pendingTap=-1;if(foreground && !surface.profile)surface.performClick();}
    private void clearTap(){pendingTap=-1;surface.removeCallbacks(singleTap);}
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed(){
        if(surface.profile){surface.showProfile(false);return;}
        super.onBackPressed();
    }
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        u=new Ui(this);profile=new Profile(this);
        mode=getIntent().getIntExtra("mode",Wire.VIDEO)==Wire.BOOK?Wire.BOOK:Wire.VIDEO;
        boolean book=mode==Wire.BOOK;
        Ui.edge(getWindow(),book);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root=new FrameLayout(this);
        surface=new PracticeSurface(this,mode);surface.setContentDescription("手势练习画面");
        if(saved!=null) {surface.index=saved.getInt("index");surface.paused=saved.getBoolean("pause");}
        surface.setOnClickListener(v->{if(book) advance(true);else surface.toggle();});
        surface.setOnTouchListener(this::touch);
        root.addView(surface,new FrameLayout.LayoutParams(MATCH,MATCH));
        int ink=book?0xff463729:WHITE,glass=book?0x150f1417:0x47080e13;
        LinearLayout header=u.row();
        Symbol close=new Symbol(this,Symbol.CLOSE,ink,.48f);close.setBackground(u.press(glass,28));
        close.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        u.action(close,"退出练习",this::finish);u.add(header,close,43,43);
        u.gap(header,12);u.add(header,u.single("手势练习",16,ink,BOLD),0,WRAP,1,0,0,4,0);
        progress=u.single("",14.5f,ink,MEDIUM);u.add(header,progress,WRAP,WRAP);
        root.addView(header,new FrameLayout.LayoutParams(MATCH,WRAP,Gravity.TOP));
        LinearLayout footer=u.row();footer.setGravity(Gravity.CENTER);
        LinearLayout test=u.row();test.setGravity(Gravity.CENTER);
        test.setBackground(u.press(book?0xff463729:0xe6ffffff,28));u.pad(test,17,13,17,13);
        String label=GestureService.instance==null?"预演下一":"测试下一";
        label+=book?"页":"条";int fg=book?0xfffff7eb:0xff101820;
        u.add(test,new Symbol(this,Symbol.TOUCH,fg),19,19);u.gap(test,7);
        u.add(test,u.single(label,14.2f,fg,BOLD),WRAP,WRAP);u.action(test,label,this::tryStroke);
        u.add(footer,test,WRAP,49);
        root.addView(footer,new FrameLayout.LayoutParams(MATCH,WRAP,Gravity.BOTTOM));
        root.setOnApplyWindowInsetsListener((v,ins)->{
            int side=Math.max(ins.getSystemWindowInsetLeft(),ins.getSystemWindowInsetRight());
            header.setPadding(u.dp(21)+side,ins.getSystemWindowInsetTop()+u.dp(12),u.dp(24)+side,u.dp(4));
            footer.setPadding(0,0,0,ins.getSystemWindowInsetBottom()+u.dp(21));
            surface.insets(ins.getSystemWindowInsetTop(),ins.getSystemWindowInsetBottom());
            return ins;
        });
        setContentView(root);update();
    }
    @Override protected void onResume(){super.onResume();foreground=true;activeMode=mode;surface.resumeDrawing();}
    @Override protected void onPause() {
        foreground=false;clearTap();activeMode=Wire.NONE;Engine.of(this).disarm();surface.stopDrawing();super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        b.putInt("index",surface.index);b.putBoolean("pause",surface.paused);super.onSaveInstanceState(b);
    }
    private void update() {progress.setText(getString(R.string.page_indicator,surface.index+1,PracticeSurface.PAGES));surface.invalidate();}
    private void advance(boolean next) {clearTap();surface.advance(next);update();}
    private boolean touch(View v,MotionEvent e) {
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();multi=false;return true;
            case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_CANCEL:multi=true;return true;
            case MotionEvent.ACTION_UP:
                if(multi)return true;
                Motion m=profile.motion(mode);
                float dx=e.getX()-x,dy=e.getY()-y;
                if(Math.hypot(dx,dy)<u.dp(14)) {
                    if(mode==Wire.VIDEO){
                        if(surface.profile){surface.showProfile(false);return true;}
                        long t=e.getEventTime();
                        if(pendingTap>=0 && t>=pendingTap && t-pendingTap<=300){
                            clearTap();surface.simulateLike();
                        }else{
                            clearTap();pendingTap=t;surface.postDelayed(singleTap,300);
                        }
                        return true;
                    }
                    float position=m.method==Motion.VERTICAL_TAP ? y/v.getHeight():x/v.getWidth();
                    if(position>.62f || position<.38f) advance((position>.5f)^m.reversed);
                    else Toast.makeText(this,"可在校准页修改翻页方式",Toast.LENGTH_SHORT).show();
                } else {
                    boolean vertical=Math.abs(dy)>Math.abs(dx);
                    if(mode==Wire.VIDEO && !vertical){
                        clearTap();surface.showProfile(dx<0);return true;
                    }
                    advance(((vertical?dy:dx)<0)^m.reversed);
                }
                return true;
            default:return true;
        }
    }
    private void tryStroke() {
        if(surface.profile){surface.showProfile(false);return;}
        GestureService service=GestureService.instance;
        if(service==null) {
            advance(true);
            Toast.makeText(this,"本地预演 · 开启无障碍后可测试系统手势",Toast.LENGTH_SHORT).show();
            return;
        }
        GestureService.Target target=service.inspect(profile);
        if(!foreground || !target.practice || target.mode!=mode) {
            Toast.makeText(this,"请全屏显示练习页后重试",Toast.LENGTH_SHORT).show();return;
        }
        service.perform(target,profile.motion(mode).stroke(Wire.Op.NEXT),s->{
            if(s!=Wire.Status.OK && foreground) Toast.makeText(this,s.label,Toast.LENGTH_SHORT).show();
        });
    }
}
