package cn.qingbo.remote;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

/**
 * User-initiated display hold. Never wakes a dark screen, launches the activity
 * on its own, or keeps the watch's Bluetooth or motion controls running.
 */
public final class GlobalLight extends Service {
    private static final String START="cn.qingbo.remote.START_LIGHT";
    static final String STOP="cn.qingbo.remote.STOP_LIGHT";
    private static final String CHANNEL="watch_light",MINUTES="minutes";
    private static final int ID=7405;
    private static final long MINUTE=60_000L;
    private static GlobalLight current;
    private static String problem="";
    private static boolean starting;
    private static Runnable observer;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private PowerManager power;
    private PowerManager.WakeLock light;
    private int duration;
    private long deadline;
    private boolean registered;
    private final Runnable expire=()->finish("");
    private final Runnable renew=this::resumeHold;
    private final BroadcastReceiver stateChanges=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent intent){
            if(current!=GlobalLight.this)return;
            if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())){
                release();
                changed();
            }else resumeHold();
        }
    };

    static Intent intent(Context context,int minutes){
        return new Intent(context,GlobalLight.class).setAction(START).putExtra(MINUTES,minutes);
    }
    static boolean active(){return current!=null;}
    static boolean holding(){return current!=null&&current.light!=null&&current.light.isHeld();}
    static boolean starting(){return starting;}
    static int minutes(){return current==null?-1:current.duration;}
    static String error(){return problem;}
    static void observe(Runnable change){observer=change;}
    static void detach(Runnable change){if(observer==change)observer=null;}
    private static void changed(){if(observer!=null)observer.run();}

    static void start(Context context,int minutes){
        if(starting)return;
        starting=true;problem="";
        try{
            if(context.startForegroundService(intent(context,minutes))==null){
                starting=false;problem="无法启动常亮服务";
            }
        }catch(RuntimeException ex){
            starting=false;
            problem="系统未允许启动常亮服务";
        }
        changed();
    }
    static void stop(Context context){
        starting=false;problem="";
        if(current!=null)current.finish("");
        else {
            context.stopService(new Intent(context,GlobalLight.class));
            changed();
        }
    }

    @Override public IBinder onBind(Intent intent){return null;}
    @Override @SuppressWarnings("deprecation")
    public int onStartCommand(Intent request,int flags,int startId){
        starting=false;
        if(request==null||STOP.equals(request.getAction())){
            finish("");return START_NOT_STICKY;
        }
        int minutes=request.getIntExtra(MINUTES,-1);
        if(!START.equals(request.getAction())||(minutes!=0&&minutes!=15&&minutes!=30&&minutes!=60)){
            finish("请选择有效时长");return START_NOT_STICKY;
        }
        try{
            power=getSystemService(PowerManager.class);
            // A window flag only holds our own Activity. Check support before
            // requesting this legacy screen-level lock across other apps.
            if(power==null||!power.isWakeLockLevelSupported(PowerManager.SCREEN_BRIGHT_WAKE_LOCK)){
                finish("系统不支持全局常亮，请用前台常亮");
                return START_NOT_STICKY;
            }
            duration=minutes;
            deadline=duration==0?0:SystemClock.elapsedRealtime()+duration*MINUTE;
            Notification note=notification();
            if(Build.VERSION.SDK_INT>=34)startForeground(ID,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(ID,note);
            if(!registered){
                IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
                filter.addAction(Intent.ACTION_SCREEN_ON);
                filter.addAction(Intent.ACTION_USER_PRESENT);
                if(Build.VERSION.SDK_INT>=33)registerReceiver(stateChanges,filter,Context.RECEIVER_NOT_EXPORTED);
                else registerReceiver(stateChanges,filter);
                registered=true;
            }
            release();
            ui.removeCallbacks(expire);
            if(duration!=0)ui.postDelayed(expire,Math.max(0,deadline-SystemClock.elapsedRealtime()));
            current=this;problem="";
            resumeHold();
        }catch(RuntimeException ex){
            finish("无法开启全局常亮，请检查系统限制");
        }
        return START_NOT_STICKY;
    }

    private Notification notification(){
        NotificationManager manager=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"手表全局常亮",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);manager.createNotificationChannel(channel);
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,ID,new Intent(this,WatchActivity.class),flags);
        PendingIntent stop=PendingIntent.getService(this,ID,new Intent(this,GlobalLight.class).setAction(STOP),flags);
        Notification.Builder b=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(R.drawable.ic_awake).setContentTitle("轻拨 · 全局常亮")
                .setContentText(duration==0?"持续至手动关闭":"本次开启 "+duration+" 分钟")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null,"结束常亮",stop).build());
        if(duration!=0)b.setWhen(System.currentTimeMillis()+duration*MINUTE)
                .setUsesChronometer(true).setChronometerCountDown(true);
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    @SuppressWarnings("deprecation")
    private void resumeHold(){
        if(current!=this)return;
        long remaining=deadline==0?0:deadline-SystemClock.elapsedRealtime();
        if(deadline!=0&&remaining<=0){finish("");return;}
        try{
            KeyguardManager lock=getSystemService(KeyguardManager.class);
            if(!power.isInteractive()||lock!=null&&lock.isDeviceLocked()){
                release();changed();return;
            }
            release();
            light=power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK,"qingbo:globalDisplay");
            light.setReferenceCounted(false);
            // Bound even persistent requests. Renew only while the watch is interactive.
            light.acquire(duration==0?31*MINUTE:remaining);
            if(!light.isHeld()){finish("系统拒绝了全局常亮");return;}
            if(duration==0)ui.postDelayed(renew,30*MINUTE);
        }catch(RuntimeException ex){
            finish("系统拒绝了全局常亮");return;
        }
        changed();
    }
    private void release(){
        ui.removeCallbacks(renew);
        PowerManager.WakeLock held=light;
        light=null;
        if(held!=null&&held.isHeld()){
            try{held.release();}catch(RuntimeException ignored){}
        }
    }
    private void clear(){
        if(current==this)current=null;
        ui.removeCallbacks(expire);release();
        if(registered){unregisterReceiver(stateChanges);registered=false;}
        stopForeground(STOP_FOREGROUND_REMOVE);
    }
    private void finish(String error){
        problem=error;
        clear();stopSelf();changed();
    }
    @Override public void onDestroy(){
        boolean running=current==this;
        clear();
        if(running)changed();
        super.onDestroy();
    }
}
