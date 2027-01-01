package cn.qingbo.remote;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;

/** One foreground sensor at a time. Registration success alone doesn't mean data is flowing. */
final class WristInput implements SensorEventListener {
    interface Listener {
        void sourceChanged();
        void wristMotion(long nanos,float x,float y,float z);
    }
    private static final int[] TYPES={
            Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_GYROSCOPE_UNCALIBRATED, Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER
    };
    private static final long TIMEOUT=1800;
    private final SensorManager manager;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final List<Sensor> sensors=new ArrayList<>();
    private final Listener sink;
    private final WristSample sample=new WristSample();
    private final float[] speed=new float[3];
    private int first,index,tries;
    private Sensor active;
    private long lastValid;
    private boolean requested, receiving;
    private final Runnable check=new Runnable(){
        @Override public void run(){
            if(active==null||!requested)return;
            long remaining=TIMEOUT-(SystemClock.uptimeMillis()-lastValid);
            if(remaining>0){ui.postDelayed(this,remaining);return;}
            nextSource();
        }
    };

    WristInput(SensorManager manager,int preferred,Listener sink){
        this.manager=manager;
        this.sink=sink;
        if(manager==null)return;
        for(int type:TYPES){
            try{
                Sensor sensor=manager.getDefaultSensor(type);
                if(sensor==null)sensor=manager.getDefaultSensor(type,true);
                if(sensor==null)continue;
                if(type==preferred)first=sensors.size();
                sensors.add(sensor);
            }catch(RuntimeException ignored){}
        }
    }
    boolean supported(){return !sensors.isEmpty();}
    boolean hasAlternatives(){return sensors.size()>1;}
    boolean running(){return active!=null;}
    int type(){return active==null?0:active.getType();}
    String status(){
        if(!supported())return "无可用运动传感器";
        if(active==null)return requested?"传感器无响应":"等待试转";
        String name;
        switch(type()){
            case Sensor.TYPE_GYROSCOPE:name="陀螺仪";break;
            case Sensor.TYPE_GYROSCOPE_UNCALIBRATED:name="原始陀螺仪";break;
            case Sensor.TYPE_GAME_ROTATION_VECTOR:name="游戏旋转";break;
            case Sensor.TYPE_ROTATION_VECTOR:name="旋转向量";break;
            case Sensor.TYPE_GRAVITY:name="重力";break;
            default:name="加速度";
        }
        return name+(receiving?" · 有数据":" · 等待数据");
    }
    void enable(boolean enabled){
        if(requested==enabled)return;
        requested=enabled;
        if(enabled)restart();
        else {
            // Reuse a working fallback when leaving the trial page or opening the menu.
            if(receiving)first=index;
            stopCurrent();
        }
    }
    void changeSource(){
        if(!requested)return;
        if(active!=null)first=(index+1)%sensors.size();
        restart();
    }
    private void restart(){
        tries=0;
        nextSource();
    }
    private void stopCurrent(){
        ui.removeCallbacks(check);
        if(active!=null){
            try{manager.unregisterListener(this);}catch(RuntimeException ignored){}
        }
        active=null;receiving=false;sample.reset();
    }
    private void nextSource(){
        stopCurrent();
        while(tries<sensors.size()){
            index=(first+tries++)%sensors.size();
            Sensor next=sensors.get(index);
            try{
                if(!manager.registerListener(this,next,SensorManager.SENSOR_DELAY_GAME))continue;
            }catch(RuntimeException ignored){continue;}
            active=next;
            lastValid=SystemClock.uptimeMillis();
            ui.postDelayed(check,TIMEOUT);
            break;
        }
        sink.sourceChanged();
    }
    @Override public void onSensorChanged(SensorEvent event){
        if(!requested||active==null||event==null||event.sensor!=active)return;
        if(!sample.update(active.getType(),event.timestamp,event.values,speed)){
            if(receiving){receiving=false;sink.sourceChanged();}
            return;
        }
        lastValid=SystemClock.uptimeMillis();
        if(!receiving){
            receiving=true;
            sink.sourceChanged();
        }
        sink.wristMotion(event.timestamp,speed[0],speed[1],speed[2]);
    }
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){}
}
