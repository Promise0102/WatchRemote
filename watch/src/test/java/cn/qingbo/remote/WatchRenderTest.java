package cn.qingbo.remote;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import java.io.File;
import java.io.FileOutputStream;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="zh-rCN-w200dp-h200dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WatchRenderTest {
    static void save(Bitmap b,String name) throws Exception {
        File file=new File(System.getProperty("qingbo.preview"),name+".png");
        file.getParentFile().mkdirs();
        try(FileOutputStream stream=new FileOutputStream(file)) { assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,stream)); }
    }
    @Test public void roundAndRectangularSurfaces() throws Exception {
        String[] names={"rect-dark-video","rect-dark-book","rect-light-video","rect-light-book","rect-panel","rect-light-panel",
                "rect-auto","rect-offline","watch-video","watch-book","watch-panel","watch-connect","square-video","square-book","square-tall","watch-auto"};
        for(int i=0;i<names.length;i++){
            int w=i<8?378:600,h=i<8?496:i==14?735:600;
            int logical=Math.round(200f*h/w);
            HaloPainter painter=new HaloPainter();
            painter.round=names[i].startsWith("watch-");
            painter.light=names[i].contains("light")||i==13;
            painter.mode=names[i].contains("book")||i==14?Wire.BOOK:Wire.VIDEO;
            painter.slot=painter.mode+1;
            painter.quick=names[i].endsWith("panel");
            painter.online=i!=7&&i!=11;
            painter.sec=painter.mode==0?12:25;painter.auto=i==6||i==15;painter.progress=.53f;
            Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(b);canvas.scale(w/200f,h/(float)logical);
            painter.draw(canvas,logical);
            if(painter.round)assertEquals(0,b.getPixel(0,0));
            if(!painter.quick){
                int blue=b.getPixel(w/2+(int)(w*.20f),h/2);
                assertTrue(Color.blue(blue)>120);assertTrue(Color.blue(blue)>Color.red(blue));
            }
            save(b,names[i]);
        }
    }
    @Test @Config(qualifiers="zh-rCN-w189dp-h248dp-notround-xhdpi")
    public void rectangularWatchHitZonesAndThemes() throws Exception{
        try(ActivityController<WatchActivity> ac=Robolectric.buildActivity(WatchActivity.class).setup()){
            WatchActivity a=ac.get();assertFalse(a.roundScreen());
            ViewGroup host=(ViewGroup)((ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
            for(int page:new int[]{0,1,2,4,5,6,9,10,11,WatchActivity.CROWN,WatchActivity.TWIST_TEST,WatchActivity.DISPLAY}){
                a.showPage(page);
                host.measure(View.MeasureSpec.makeMeasureSpec(378,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(496,View.MeasureSpec.EXACTLY));
                host.layout(0,0,378,496);
                Bitmap b=Bitmap.createBitmap(378,496,Bitmap.Config.ARGB_8888);host.draw(new Canvas(b));save(b,"watch-page-"+page);
                if(page!=0)continue;
                DialView f=(DialView)host.getChildAt(0);assertEquals(9,f.getChildCount());
                for(int i=0;i<f.getChildCount();i++) {
                    android.graphics.Rect rect=new android.graphics.Rect();f.getChildAt(i).getHitRect(rect);
                    assertTrue(rect.left>=0&&rect.top>=0&&rect.right<=378&&rect.bottom<=496);
                    assertTrue(rect.width()>=65&&rect.height()>=60);
                    for(int j=i+1;j<f.getChildCount();j++){
                        android.graphics.Rect other=new android.graphics.Rect();f.getChildAt(j).getHitRect(other);
                        assertFalse(android.graphics.Rect.intersects(rect,other));
                    }
                }
                f.getChildAt(0).performClick();assertEquals("下一页",f.getChildAt(2).getContentDescription());
            }
        }
    }
    @Test public void roundMenuHasLargeControls() throws Exception {
        try(ActivityController<WatchActivity> ac=Robolectric.buildActivity(WatchActivity.class).setup()) {
            WatchActivity a=ac.get();assertTrue(a.roundScreen());
            ViewGroup host=(ViewGroup)((ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
            host.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY));
            host.layout(0,0,400,400);
            DialView f=(DialView)host.getChildAt(0);
            for(int n=0;n<9;n++)assertNotNull(f.getChildAt(n).getContentDescription());
            f.togglePanel();assertTrue(f.panel());a.onBackPressed();assertFalse(f.panel());
        }
    }
    @Test @Config(qualifiers="zh-rCN-w189dp-h248dp-notround-xhdpi")
    public void wristAndDisplayControlsRenderOnRectangularWatch()throws Exception{
        android.hardware.Sensor sensor=org.robolectric.shadows.ShadowSensor.newInstance(android.hardware.Sensor.TYPE_GYROSCOPE);
        org.robolectric.shadows.ShadowSensorManager sensors=org.robolectric.Shadows.shadowOf(
                org.robolectric.RuntimeEnvironment.getApplication().getSystemService(android.hardware.SensorManager.class));
        sensors.addSensor(sensor);
        try(ActivityController<WatchActivity> ac=Robolectric.buildActivity(WatchActivity.class).setup()){
            WatchActivity a=ac.get();
            ViewGroup host=(ViewGroup)((ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0);
            org.robolectric.util.ReflectionHelpers.setField(a,"twistLevel",TwistDetector.HIGH);
            TwistDetector detector=org.robolectric.util.ReflectionHelpers.getField(a,"detector");
            detector.configure(TwistDetector.AUTO,TwistDetector.HIGH);
            for(int page:new int[]{WatchActivity.MOTION,WatchActivity.TWIST_TEST,WatchActivity.DISPLAY,WatchActivity.GLOBAL}){
                String name=page==WatchActivity.MOTION?"wrist-menu":page==WatchActivity.TWIST_TEST?"wrist-trial":
                        page==WatchActivity.GLOBAL?"global-awake":"screen-awake";
                if(page==WatchActivity.DISPLAY)a.getSharedPreferences("dial",0).edit().putBoolean("keepScreenOn",true).apply();
                a.showPage(page);
                if(page==WatchActivity.TWIST_TEST){
                    for(int i=0;i<30;i++){
                        android.hardware.SensorEvent e=org.robolectric.shadows.ShadowSensorManager.createSensorEvent(3,sensor.getType());
                        e.sensor=sensor;e.timestamp=(1000L+i*20L)*1_000_000;
                        e.values[0]=i<16?0:i<23?1.6f:-1.6f;
                        sensors.sendSensorEventToListeners(e,sensor);
                    }
                }
                host.measure(View.MeasureSpec.makeMeasureSpec(378,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(496,View.MeasureSpec.EXACTLY));
                host.layout(0,0,378,496);
                Bitmap b=Bitmap.createBitmap(378,496,Bitmap.Config.ARGB_8888);
                host.draw(new Canvas(b));save(b,name);
                assertTrue(host.getChildAt(0) instanceof SwipeBackScrollView);
            }
        }finally{sensors.removeSensor(sensor);}
    }
}
