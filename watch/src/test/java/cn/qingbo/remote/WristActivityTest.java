package cn.qingbo.remote;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorManager;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSensor;
import org.robolectric.shadows.ShadowSensorManager;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="zh-rCN-w189dp-h248dp-notround-xhdpi")
public class WristActivityTest {
    private WatchActivity a;
    private ActivityController<WatchActivity> controller;
    private ShadowSensorManager sensors;
    private Sensor gyro,gravity;
    private WatchLink link;
    private WristInput wrist;
    private long elapsed;
    private final List<Wire.Op> sent=new ArrayList<>();

    @Before public void setup(){
        sensors=Shadows.shadowOf(RuntimeEnvironment.getApplication().getSystemService(SensorManager.class));
        gyro=ShadowSensor.newInstance(Sensor.TYPE_GYROSCOPE);
        gravity=ShadowSensor.newInstance(Sensor.TYPE_GRAVITY);
        sensors.addSensor(gyro);sensors.addSensor(gravity);
        controller=Robolectric.buildActivity(WatchActivity.class).setup();
        refresh();
    }
    private void refresh(){
        a=controller.get();
        link=ReflectionHelpers.getField(a,"link");
        wrist=ReflectionHelpers.getField(a,"wrist");
    }
    @After public void close(){
        sensors.forceListenersToFail=false;
        controller.close();sensors.removeSensor(gyro);sensors.removeSensor(gravity);
    }
    private void connect(){
        Transport radio=new Transport(a,link){
            @Override void open(){}
            @Override void close(){closed=true;}
            @Override void send(byte[] data){
                Wire.Frame f=Wire.parse(data);assertNotNull(f);sent.add(f.op);
                listener.bytes(this,Wire.reply(f,Wire.Status.OK,f.mode,false,true,227,WatchLink.now(),0,12,25,20).bytes());
            }
        };
        ReflectionHelpers.setField(link,"route",radio);
        ReflectionHelpers.setField(link,"ticket",227L);
        ReflectionHelpers.setField(link,"lastReply",WatchLink.now());
        link.status=Wire.Status.OK;a.redraw();
    }
    private View find(View view,String label){
        if(label.equals(view.getContentDescription()))return view;
        if(view instanceof TextView&&label.contentEquals(((TextView)view).getText()))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View child=find(group.getChildAt(i),label);
                if(child!=null)return child;
            }
        }
        return null;
    }
    private View visible(String label){
        View item=find(a.findViewById(android.R.id.content),label);assertNotNull(label,item);return item;
    }
    private void click(String label){assertTrue(visible(label).performClick());}
    private void enable(){
        a.showPage(WatchActivity.MENU);click("转腕与表冠");click("转腕遥控 · 关");
    }
    private void pass(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    private void sample(Sensor source,float x,float y,float z){
        SensorEvent e=ShadowSensorManager.createSensorEvent(3,source.getType());
        e.sensor=source;e.timestamp=(elapsed+=20)*1_000_000L;
        e.values[0]=x;e.values[1]=y;e.values[2]=z;
        sensors.sendSensorEventToListeners(e,source);
    }
    private void turn(Sensor source,int sign){
        for(int ms=-400;ms<=680;ms+=20){
            double phase=Math.max(0,Math.min(2*Math.PI,Math.PI*ms/300));
            if(source==gyro){
                float d=(float)(Math.toRadians(30)*Math.PI/.6*Math.sin(phase)*sign);
                sample(source,.6f*d,.8f*d,0);
            }else{
                double angle=sign*Math.toRadians(30)*(1-Math.cos(phase))/2;
                sample(source,0,(float)(9.81*Math.sin(angle)),(float)(9.81*Math.cos(angle)));
            }
        }
    }
    @Test public void offlineTrialCountsInBothDirectionsAndNeverSends(){
        a.showPage(WatchActivity.MOTION);click("转腕测试与调节");
        assertTrue(sensors.hasListener(wrist,gyro));turn(gyro,1);
        visible("陀螺仪 · 有数据");visible("下一步 · 1 次");
        connect();elapsed+=1100;turn(gyro,-1);visible("上一步 · 2 次");
        assertTrue(sent.isEmpty());
        a.onBackPressed();assertFalse(sensors.hasListener(wrist));visible("转腕遥控 · 关");
    }
    @Test public void enabledTwistIssuesOneCommandPerCompletedMotionDespiteOldPhoneStatus(){
        connect();link.status=Wire.Status.OUTSIDE;enable();assertTrue(sensors.hasListener(wrist,gyro));
        turn(gyro,1);assertEquals(List.of(Wire.Op.NEXT),sent);
        elapsed+=1100;turn(gyro,-1);
        assertEquals(List.of(Wire.Op.NEXT,Wire.Op.PREVIOUS),sent);
    }
    @Test public void reconnectDoesNotReplayOfflineRotationAndPreferenceSurvivesPause(){
        enable();assertFalse(sensors.hasListener(wrist));turn(gyro,1);assertTrue(sent.isEmpty());
        connect();assertTrue(sensors.hasListener(wrist,gyro));assertTrue(sent.isEmpty());
        controller.pause();assertFalse(sensors.hasListener(wrist));
        controller.resume();connect();assertTrue(sensors.hasListener(wrist,gyro));
        controller.recreate();refresh();connect();assertTrue(sensors.hasListener(wrist,gyro));
        turn(gyro,1);assertEquals(List.of(Wire.Op.NEXT),sent);
        a.showPage(WatchActivity.MOTION);click("转腕遥控 · 开");assertFalse(sensors.hasListener(wrist));
        assertFalse(a.getSharedPreferences("dial",0).getBoolean("twistEnabled",true));
    }
    @Test public void lockedPanelAndAutomaticModesSuspendRealMotion(){
        connect();enable();a.locked=true;a.redraw();assertFalse(sensors.hasListener(wrist));
        turn(gyro,1);a.locked=false;a.redraw();
        DialView dial=ReflectionHelpers.getField(a,"dial");
        dial.togglePanel();assertFalse(sensors.hasListener(wrist));turn(gyro,-1);dial.togglePanel();
        link.rhythm.arm(WatchLink.now(),12,20);a.redraw();assertFalse(sensors.hasListener(wrist));turn(gyro,1);
        link.rhythm.clear();a.redraw();assertTrue(sensors.hasListener(wrist,gyro));assertTrue(sent.isEmpty());
        turn(gyro,1);assertEquals(List.of(Wire.Op.NEXT),sent);
    }
    @Test public void missingGyroCallbacksAutomaticallySelectGravityAndStopAfterLeavingTrial(){
        a.showPage(WatchActivity.TWIST_TEST);assertTrue(sensors.hasListener(wrist,gyro));
        pass(1900);assertFalse(sensors.hasListener(wrist,gyro));assertTrue(sensors.hasListener(wrist,gravity));
        turn(gravity,1);visible("下一步 · 1 次");visible("重力 · 有数据");
        a.showPage(WatchActivity.DIAL);pass(2200);assertFalse(sensors.hasListener(wrist));
    }
    @Test public void failureIsVisibleAndCanRetryWithoutRestart(){
        sensors.forceListenersToFail=true;
        a.showPage(WatchActivity.TWIST_TEST);visible("传感器无响应");assertFalse(wrist.running());
        sensors.forceListenersToFail=false;click("切换传感器");
        turn(gyro,-1);visible("上一步 · 1 次");assertTrue(sent.isEmpty());
    }
    @Test public void badSampleCannotCompleteHalfOfAnEarlierTurn(){
        connect();enable();
        for(int i=0;i<18;i++)sample(gyro,0,0,0);
        for(int i=0;i<8;i++)sample(gyro,3,0,0);
        sample(gyro,Float.NaN,0,0);
        for(int i=0;i<8;i++)sample(gyro,-3,0,0);
        assertTrue(sent.isEmpty());
        turn(gyro,1);assertEquals(List.of(Wire.Op.NEXT),sent);
    }
    @Test public void automaticFallbackIsImmediatelyReusedOnDial(){
        connect();enable();pass(1850);
        assertTrue(sensors.hasListener(wrist,gravity));
        turn(gravity,1);assertEquals(List.of(Wire.Op.NEXT),sent);
        a.showPage(WatchActivity.MENU);assertFalse(sensors.hasListener(wrist));
        a.onBackPressed();assertTrue(sensors.hasListener(wrist,gravity));
        turn(gravity,-1);assertEquals(List.of(Wire.Op.NEXT,Wire.Op.PREVIOUS),sent);
    }
    @Test public void noMotionHardwareHasAnExplicitExplanationAndNoListener(){
        sensors.removeSensor(gyro);sensors.removeSensor(gravity);
        controller.recreate();refresh();a.showPage(WatchActivity.TWIST_TEST);
        visible("系统未提供可用的运动传感器。请检查手表是否处于省电模式，或使用触屏和表冠。");
        assertFalse(sensors.hasListener(wrist));click("返回转腕设置");visible("转腕与表冠");
    }
    @Test public void droppingAllSensorStreamsNeverLeavesTheDialPermanentlyLit(){
        connect();enable();assertTrue(wrist.running());
        pass(3750);assertFalse(wrist.running());
        assertEquals(0,a.getWindow().getAttributes().flags&android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        assertTrue(sent.isEmpty());
    }
    @Test public void quickWristBlackoutRetainsOnlyIdleLinkAndForgetsPartialTurn(){
        connect();enable();
        for(int n=0;n<20;n++)sample(gyro,0,0,0);
        for(int n=0;n<8;n++)sample(gyro,3,0,0);
        android.os.PowerManager power=a.getSystemService(android.os.PowerManager.class);
        Shadows.shadowOf(power).setIsInteractive(false);controller.pause();
        assertFalse(sensors.hasListener(wrist));pass(600);assertTrue(link.online());
        Shadows.shadowOf(power).setIsInteractive(true);controller.resume();
        assertTrue(link.online());assertTrue(sensors.hasListener(wrist,gyro));
        for(int n=0;n<8;n++)sample(gyro,-3,0,0);
        assertTrue(sent.isEmpty());turn(gyro,1);assertEquals(List.of(Wire.Op.NEXT),sent);
    }
    @Test public void extendedBlackoutClosesTransportAndDoesNotControlAnything(){
        connect();enable();
        android.os.PowerManager power=a.getSystemService(android.os.PowerManager.class);
        Shadows.shadowOf(power).setIsInteractive(false);controller.pause();pass(2100);
        assertFalse(link.online());assertFalse(sensors.hasListener(wrist));assertTrue(sent.isEmpty());
        Shadows.shadowOf(power).setIsInteractive(true);
    }
    @Test public void selectedSensorAxisAndSensitivityStayInEffectOnTheMainDial(){
        a.showPage(WatchActivity.MOTION);click("转腕方向 · 正向");
        click("转腕测试与调节");click("转腕灵敏度高");click("转轴 · 自动");click("切换传感器");
        assertEquals(Sensor.TYPE_GRAVITY,wrist.type());
        assertTrue(visible("转腕灵敏度高").isSelected());visible("转轴 · 横向 X");
        turn(gravity,1);visible("上一步 · 1 次");a.onBackPressed();
        connect();click("转腕遥控 · 关");assertEquals(Sensor.TYPE_GRAVITY,wrist.type());
        turn(gravity,1);assertEquals(List.of(Wire.Op.PREVIOUS),sent);
    }
}
