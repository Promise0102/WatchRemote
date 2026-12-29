package cn.qingbo.remote;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.File;
import java.io.FileOutputStream;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="zh-rCN-w412dp-h860dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhoneRenderTest {
    static View content(Activity a){return a.findViewById(android.R.id.content);}
    static Bitmap draw(View v,int width,int height,String name)throws Exception {
        v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        v.layout(0,0,width,height);
        Bitmap b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        File file=new File(System.getProperty("qingbo.preview"),name+".png");
        file.getParentFile().mkdirs();
        try(FileOutputStream stream=new FileOutputStream(file)){ assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,stream)); }
        assertTrue(file.length()>4000);
        return b;
    }
    static View find(View tree,String desc) {
        if(desc.contentEquals(tree.getContentDescription()==null?"":tree.getContentDescription()))return tree;
        if(tree instanceof ViewGroup){
            ViewGroup g=(ViewGroup) tree;
            for(int i=0;i<g.getChildCount();i++){ View f=find(g.getChildAt(i),desc);if(f!=null)return f; }
        }
        return null;
    }
    static void click(View root,String desc){View v=find(root,desc);assertNotNull(desc,v);assertTrue(v.performClick());}
    static void assertTextInBounds(View v) {
        if(v instanceof TextView) {
            TextView t=(TextView)v;
            assertTrue(t.getText().toString(), t.getWidth()>0 && t.getHeight()>0);
            assertNotNull(t.getLayout());
            assertTrue(t.getText().toString(),t.getLayout().getWidth()<=t.getWidth());
            assertEquals(t.getText().toString(),0,t.getLayout().getEllipsisCount(0));
        }
        if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)assertTextInBounds(g.getChildAt(i));
        }
    }
    @Test public void bothHorizontalSwipesLeaveOnlyTheSettingsList() {
        try(ActivityController<PhoneActivity> test=Robolectric.buildActivity(PhoneActivity.class).setup()) {
            PhoneActivity a=test.get();
            for(float x:new float[]{130,690}){
                a.navigate(PhoneActivity.PREFERENCES);
                View v=org.robolectric.util.ReflectionHelpers.getField(a,"scroll");
                assertTrue(v instanceof SwipeBackScrollView);
                v.measure(View.MeasureSpec.makeMeasureSpec(824,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1480,View.MeasureSpec.EXACTLY));
                v.layout(0,0,824,1480);
                for(int event:new int[]{0,2,1}){
                    android.view.MotionEvent e=android.view.MotionEvent.obtain(0,100,event,event==0?x:event==2?412:824-x,330,0);
                    v.dispatchTouchEvent(e);e.recycle();
                }
                assertEquals(PhoneActivity.HOME,a.page);
                assertNull(a.sheet);
            }
            a.navigate(PhoneActivity.GESTURES);
            View gestures=org.robolectric.util.ReflectionHelpers.getField(a,"scroll");
            assertFalse(gestures instanceof SwipeBackScrollView);
        }
    }
    @Test public void dashboardAndControls() throws Exception {
        try(ActivityController<PhoneActivity> test=Robolectric.buildActivity(PhoneActivity.class).setup()) {
            PhoneActivity a=test.get();View v=content(a);
            a.prefs.prefs.edit().clear().apply();a.render(false);
            draw(v,824,1720,"phone-home");assertFalse(a.prefs.enabled());
            click(v,"读小说");a.render(false);assertEquals(Wire.BOOK,a.prefs.mode());
            draw(v,824,1720,"phone-book");
            click(v,"手势");a.render(false);draw(v,824,1720,"phone-gestures");
            assertNotNull(find(v,"垂直位置"));
            click(v,"返回首页");click(v,"设置");a.render(false);draw(v,824,1720,"phone-settings");
            click(v,"跟随前台应用，已开启");assertFalse(a.prefs.follow());
            a.prefs.prefs.edit().putInt("theme",2).putInt("mode",0).apply();
            a.navigate(PhoneActivity.HOME);a.render(false);draw(v,824,1720,"phone-dark");
            assertNotNull(find(v,"管理手表连接"));assertNotNull(find(v,"手机 2 连接"));
        }
    }
    @Test public void setupAndTimePicker() throws Exception {
        try(ActivityController<PhoneActivity> test=Robolectric.buildActivity(PhoneActivity.class).setup()) {
            PhoneActivity a=test.get(); View v=content(a);
            a.prefs.prefs.edit().clear().apply();a.render(false);
            click(v,"管理手表连接");assertTrue(a.sheet.dialog.isShowing());
            draw(a.sheet.dialog.findViewById(android.R.id.content),824,1720,"phone-connect");
            a.clearSheet();a.dialogs.access();
            draw(a.sheet.dialog.findViewById(android.R.id.content),824,1720,"phone-access");
            a.clearSheet();a.dialogs.interval();
            View picker=a.sheet.dialog.findViewById(android.R.id.content);
            draw(picker,824,1720,"phone-interval");
            assertTextInBounds(picker);
            click(picker,"20 秒");click(picker,"增加一秒");click(picker,"保存间隔");
            assertEquals(21,a.prefs.interval(Wire.VIDEO));assertEquals(25,a.prefs.interval(Wire.BOOK));
            a.dialogs.method();click(a.sheet.body,"点击左右两侧，轻点屏幕边缘翻页");assertEquals(Motion.TAP,a.prefs.motion(Wire.BOOK).method);
            a.dialogs.guide(); assertTrue(a.sheet.dialog.isShowing());a.clearSheet();
            a.dialogs.privacy();assertTrue(a.sheet.dialog.isShowing());
        }
    }
    @Test public void secondPhoneSetupIsReachableFromHome() throws Exception {
        try(ActivityController<PhoneActivity> test=Robolectric.buildActivity(PhoneActivity.class).setup()){
            PhoneActivity a=test.get();
            click(content(a),"手机 2 连接");
            Intent intent=Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals(VisitActivity.class.getName(),intent.getComponent().getClassName());
            try(ActivityController<VisitActivity> config=Robolectric.buildActivity(VisitActivity.class,intent).setup()){
                VisitActivity guest=config.get();View v=content(guest);
                draw(v,824,1720,"phone-second");
                assertNotNull(find(v,"发出两分钟邀请"));assertNull(VisitHost.current);
            }
        }
    }
    @Test public void quickSettingsShortcutRestoresPreviouslySelectedSecondReceiver(){
        android.content.Context app=RuntimeEnvironment.getApplication();
        android.content.SharedPreferences f=app.getSharedPreferences("link2",0);
        f.edit().putString("box","unopened-test-placeholder").putInt("id",8822).apply();
        new Profile(app).prefs.edit().putBoolean("lastReceiverSecond",true).apply();
        Intent i=new Intent(app,PhoneActivity.class).setAction(ReceiveTile.OPEN);
        try(ActivityController<PhoneActivity> test=Robolectric.buildActivity(PhoneActivity.class,i).setup()){
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Intent next=Shadows.shadowOf(test.get()).getNextStartedActivity();
            assertNotNull(next);
            assertEquals(VisitActivity.class.getName(),next.getComponent().getClassName());
        }finally{f.edit().clear().apply();}
    }
    @Test public void practiceOnlyWhileResumed()throws Exception {
        for(int mode=0;mode<2;mode++) {
            Intent i=new Intent(RuntimeEnvironment.getApplication(),PracticeActivity.class).putExtra("mode",mode);
            try(ActivityController<PracticeActivity> controller=Robolectric.buildActivity(PracticeActivity.class,i).setup()) {
                PracticeActivity a=controller.get();View root=content(a);
                assertEquals(mode,PracticeActivity.activeMode);
                draw(root,824,1720,mode==Wire.VIDEO?"practice-video":"practice-book");
                click(root,mode==Wire.VIDEO?"预演下一条":"预演下一页");
                controller.pause();assertEquals(Wire.NONE,PracticeActivity.activeMode);
            }
        }
    }
    @Test public void renderAllOriginalPracticePages() throws Exception {
        for(int i=0;i<2;i++){
            PracticeSurface view=new PracticeSurface(RuntimeEnvironment.getApplication(),i);
            view.insets(50,32);
            for(int j=0;j<PracticeSurface.PAGES;j++){
                view.index=j;
                draw(view,824,1720,"scene-"+i+"-"+j);
                view.advance(true);
                view.setAlpha(1);
            }
        }
    }
    @Test @Config(qualifiers="zh-rCN-w320dp-h638dp-notnight-xhdpi")
    public void compactDisplay()throws Exception {
        try(ActivityController<PhoneActivity> test=Robolectric.buildActivity(PhoneActivity.class).setup()) {
            PhoneActivity a=test.get();a.prefs.prefs.edit().clear().apply();a.render(false);
            draw(content(a),640,1276,"compact");
            assertNotNull(find(content(a),"读小说"));
        }
    }
    @Test @Config(qualifiers="zh-rCN-w900dp-h540dp-land-notnight-hdpi")
    public void wideDisplay()throws Exception {
        try(ActivityController<PhoneActivity> test=Robolectric.buildActivity(PhoneActivity.class).setup()) {
            PhoneActivity a=test.get();a.prefs.prefs.edit().clear().apply();a.render(false);
            draw(content(a),1350,810,"wide");
            assertNotNull(find(content(a),"管理手表连接"));
        }
    }
    @Test @Config(qualifiers="zh-rCN-w360dp-h760dp-notnight-xhdpi")
    public void largerTextAndLongNamesStillExposePrimaryActions()throws Exception {
        float old=RuntimeEnvironment.getFontScale();
        RuntimeEnvironment.setFontScale(1.4f);
        try(ActivityController<PhoneActivity> test=Robolectric.buildActivity(PhoneActivity.class).setup()) {
            PhoneActivity a=test.get();a.prefs.prefs.edit().clear().apply();
            a.prefs.setTarget(0,"sample.video","名称比较长的短视频播放器测试版");
            a.render(false);
            draw(content(a),720,1520,"large-font");
            assertNotNull(find(content(a),"管理手表连接"));
            assertNotNull(find(content(a),"目标应用 名称比较长的短视频播放器测试版"));
        } finally { RuntimeEnvironment.setFontScale(old); }
    }
}
