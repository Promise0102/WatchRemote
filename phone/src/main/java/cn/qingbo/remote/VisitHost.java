package cn.qingbo.remote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.PowerManager;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.UUID;

/** One designated watch per second phone. No system bond or discoverable device name. */
@SuppressLint("MissingPermission")
public final class VisitHost extends Service {
    private static final String STOP="cn.qingbo.remote.END_VISIT";
    private static final String CHANNEL="qingbo.second";
    private static final int NOTE=7420;
    enum Phase { PREPARING, ADVERTISING, VERIFYING, COMPARE, WAITING, ACTIVE }
    static VisitHost current;
    static String lastReason="";
    static boolean starting;
    private static long attempt;
    static void invite(Context c) {
        if(current!=null||starting)return;
        Engine e=Engine.of(c);
        e.profile.prefs.edit().putBoolean("enabled",false).putBoolean("lastReceiverSecond",true).apply();
        c.stopService(new Intent(c,ClassicHost.class));
        e.reset();
        starting=true;lastReason="";
        try {
            c.startForegroundService(new Intent(c,VisitHost.class).putExtra("attempt",++attempt));
        }catch(RuntimeException failure){
            starting=false;lastReason="请保持轻拨在前台，检查蓝牙权限后重试";
        }
    }
    static void end(Context c) {
        starting=false;attempt++;
        if(current!=null)current.finish(current.fixed?"已停止接收，授权仍保留":"本次邀请已结束");
        else c.stopService(new Intent(c,VisitHost.class));
    }
    static boolean granted(Context c){
        return BluetoothTools.granted(c) && (Build.VERSION.SDK_INT<31 ||
                c.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)==PackageManager.PERMISSION_GRANTED);
    }

    final Handler ui=new Handler(Looper.getMainLooper());
    private String peer;
    boolean fixed;
    int invite;
    String code="";
    Phase phase=Phase.PREPARING;
    private Engine engine;
    private long until,lastPacket,phaseAt;
    private boolean stopped,registered;
    private BluetoothGattServer gatt;
    private BluetoothGattCharacteristic io;
    private BluetoothLeAdvertiser advertiser;
    private BluetoothDevice pending,device;
    private int negotiated=VisitFrames.MIN_MTU;
    private VisitPipe pipe;
    private final BroadcastReceiver screen=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction())){
                engine.disarm();
                if(!fixed)finish("请保持手机亮屏完成首次核对");
            }
            else if(!BluetoothTools.ready(c))finish("蓝牙已关闭");
        }
    };
    private void setPhase(Phase next){
        phase=next;phaseAt=Engine.now();engine.changed();
    }
    long seconds(){return Math.max(0L,(until-Engine.now()+999L)/1000L);}
    private boolean usable(){
        PowerManager p=getSystemService(PowerManager.class);
        KeyguardManager k=getSystemService(KeyguardManager.class);
        return fixed || p!=null&&p.isInteractive()&&k!=null&&!k.isKeyguardLocked()&&Engine.now()<until;
    }
    private final Runnable guard=new Runnable(){
        @Override public void run() {
            if(stopped)return;
            long now=Engine.now();
            if(!fixed && now>=until){finish("邀请已过期，可以重新发起");return;}
            if(!usable()||!granted(VisitHost.this)||!BluetoothTools.ready(VisitHost.this)){
                finish("请保持手机解锁和蓝牙开启");return;
            }
            if((phase==Phase.VERIFYING||phase==Phase.PREPARING) && now-phaseAt>VisitFrames.HANDSHAKE){
                if(phase==Phase.VERIFYING)relisten("验证连接超时");else finish("蓝牙服务启动超时");return;
            }
            if(phase==Phase.ACTIVE && now-lastPacket>VisitFrames.IDLE){relisten("手表已离线");return;}
            ui.postDelayed(this,1000);
        }
    };
    private Notification notification(boolean active){
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent panel=PendingIntent.getActivity(this,40,new Intent(this,VisitActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),flags);
        PendingIntent cancel=PendingIntent.getService(this,41,new Intent(this,VisitHost.class).setAction(STOP),flags);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(active?"轻拨 · 正在遥控手机 2":fixed?"轻拨 · 手机 2 等待连接":"轻拨 · 正在邀请手表")
                .setContentText(active?"仅接收已确认的手表，可随时停止":fixed?"在已授权的手表上选择手机 2":"请在手机和手表上核对数字")
                .setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(panel).addAction(new Notification.Action.Builder(null,"立即结束",cancel).build()).build();
    }
    @Override public int onStartCommand(Intent i,int flags,int startId){
        engine=Engine.of(this);
        if(i==null || STOP.equals(i.getAction()) || i.getLongExtra("attempt",-1)!=attempt){
            finish("手机 2 已停止接收");return START_NOT_STICKY;
        }
        if(current==this&&!stopped)return START_NOT_STICKY;
        current=this;starting=false;
        if(!granted(this)||!BluetoothTools.ready(this)){finish("请开启蓝牙和附近设备权限");return START_NOT_STICKY;}
        try{
            invite=LinkVault.number(this);fixed=invite!=0;
            if(!fixed)invite=new SecureRandom().nextInt(9000)+1000;
            NotificationManager nm=getSystemService(NotificationManager.class);
            if(nm==null) throw new IllegalStateException();
            NotificationChannel ch=new NotificationChannel(CHANNEL,"手机 2 接收",NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);nm.createNotificationChannel(ch);
            if(Build.VERSION.SDK_INT>=29)startForeground(NOTE,notification(false),ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else startForeground(NOTE,notification(false));
            until=fixed?Long.MAX_VALUE:Engine.now()+VisitFrames.INVITE;setPhase(Phase.PREPARING);
            IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(screen,filter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screen,filter);
            registered=true;
            BluetoothManager manager=getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter=BluetoothTools.adapter(this);
            if(manager==null||adapter==null||adapter.getBluetoothLeAdvertiser()==null){
                finish("此手机暂不支持低功耗蓝牙广播");return START_NOT_STICKY;
            }
            gatt=manager.openGattServer(this,callbacks);
            if(gatt==null){finish("手机无法开启蓝牙服务，请检查系统蓝牙");return START_NOT_STICKY;}
            BluetoothGattService svc=new BluetoothGattService(VisitFrames.SERVICE,BluetoothGattService.SERVICE_TYPE_PRIMARY);
            io=new BluetoothGattCharacteristic(VisitFrames.IO,BluetoothGattCharacteristic.PROPERTY_WRITE|
                    BluetoothGattCharacteristic.PROPERTY_INDICATE,BluetoothGattCharacteristic.PERMISSION_WRITE);
            io.addDescriptor(new BluetoothGattDescriptor(VisitFrames.CCC,
                    BluetoothGattDescriptor.PERMISSION_READ|BluetoothGattDescriptor.PERMISSION_WRITE));
            svc.addCharacteristic(io);
            if(!gatt.addService(svc)){finish("无法注册手机 2 接收，请关闭再打开蓝牙");return START_NOT_STICKY;}
            ui.postDelayed(guard,1000);
        }catch(RuntimeException err){finish("手机 2 接收启动失败，请检查蓝牙和后台运行权限");}
        return START_NOT_STICKY;
    }
    private final AdvertiseCallback advertised=new AdvertiseCallback(){
        @Override public void onStartSuccess(AdvertiseSettings settings){
            ui.post(()->{if(!stopped&&phase==Phase.PREPARING)setPhase(Phase.ADVERTISING);});
        }
        @Override public void onStartFailure(int error){
            ui.post(()->{if(!stopped)finish(error==ADVERTISE_FAILED_FEATURE_UNSUPPORTED?
                    "手机不支持低功耗蓝牙广播":"蓝牙广播启动失败，请关闭其他占用蓝牙的应用后重试");});
        }
    };
    private void publish(){
        if(stopped||phase!=Phase.PREPARING)return;
        try {
            advertiser=BluetoothTools.adapter(this).getBluetoothLeAdvertiser();
            if(advertiser==null){finish("当前手机无法发送蓝牙邀请");return;}
            AdvertiseData packet=new AdvertiseData.Builder().setIncludeDeviceName(false).setIncludeTxPowerLevel(false)
                    .addServiceUuid(new ParcelUuid(VisitFrames.advertisement(invite,fixed))).build();
            AdvertiseSettings settings=new AdvertiseSettings.Builder().setConnectable(true)
                    .setAdvertiseMode(fixed?AdvertiseSettings.ADVERTISE_MODE_BALANCED:AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).setTimeout(fixed?0:(int)VisitFrames.INVITE).build();
            advertiser.startAdvertising(settings,packet,advertised);
        }catch(RuntimeException err){finish("无法广播邀请，请重试");}
    }
    private void stopAdvertising(){
        if(advertiser!=null)try{advertiser.stopAdvertising(advertised);}catch(RuntimeException ignored){}
        advertiser=null;
    }
    private void respond(BluetoothDevice d,int id,boolean ok,byte[] data) {
        if(stopped||gatt==null)return;
        try{gatt.sendResponse(d,id,ok?BluetoothGatt.GATT_SUCCESS:BluetoothGatt.GATT_FAILURE,0,data);}
        catch(RuntimeException e){if(d.equals(device))finish("蓝牙不可用，手机 2 接收已结束");}
    }
    private final BluetoothGattServerCallback callbacks=new BluetoothGattServerCallback(){
        @Override public void onServiceAdded(int status,BluetoothGattService svc){
            ui.post(()->{if(!stopped&&VisitFrames.SERVICE.equals(svc.getUuid())){
                if(status==BluetoothGatt.GATT_SUCCESS)publish();else finish("无法注册本次邀请");
            }});
        }
        @Override public void onConnectionStateChange(BluetoothDevice d,int status,int state){
            ui.post(()->{
                if(stopped)return;
                if(state==BluetoothProfile.STATE_DISCONNECTED||status!=BluetoothGatt.GATT_SUCCESS){
                    if(d.equals(device))relisten("手表已断开");
                    if(d.equals(pending)){pending=null;negotiated=VisitFrames.MIN_MTU;}
                }
            });
        }
        @Override public void onMtuChanged(BluetoothDevice d,int mtu){
            ui.post(()->{
                if(stopped||device!=null&&!device.equals(d))return;
                pending=d;negotiated=Math.max(23,Math.min(mtu,517));
                if(pipe!=null)pipe.mtu=negotiated;
            });
        }
        @Override public void onDescriptorReadRequest(BluetoothDevice d,int id,int offset,BluetoothGattDescriptor desc){
            ui.post(()->respond(d,id,offset==0&&VisitFrames.CCC.equals(desc.getUuid()),
                    d.equals(device)?BluetoothGattDescriptor.ENABLE_INDICATION_VALUE:BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE));
        }
        @Override public void onDescriptorWriteRequest(BluetoothDevice d,int id,BluetoothGattDescriptor descriptor,
                  boolean prepared,boolean response,int offset,byte[] value) {
            boolean enable=VisitFrames.CCC.equals(descriptor.getUuid()) && !prepared&&offset==0&&
                    Arrays.equals(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE,value);
            ui.post(()->{
                if(stopped)return;
                boolean ok=enable&&device==null&&phase==Phase.ADVERTISING&&usable();
                if(response)respond(d,id,ok,null);
                if(ok&&!stopped) attach(d);
                else if(d.equals(device)&&!enable)relisten("手表已关闭本次连接");
            });
        }
        @Override public void onCharacteristicWriteRequest(BluetoothDevice d,int id,BluetoothGattCharacteristic ch,
                boolean prepared,boolean response,int offset,byte[] value){
            boolean valid=ch!=null && VisitFrames.IO.equals(ch.getUuid()) && !prepared && offset==0 && value!=null&&value.length>=3&&value.length<=VisitCipher.MAX+2;
            byte[] fragment=valid?value.clone():null;
            ui.post(()->{
                if(stopped)return;
                boolean accepted=d.equals(device)&&pipe!=null&&valid&&Engine.now()<until;
                if(response)respond(d,id,accepted,null);
                if(accepted&&!stopped)pipe.received(fragment);
            });
        }
        @Override public void onNotificationSent(BluetoothDevice d,int status){
            ui.post(()->{if(!stopped&&d.equals(device)&&pipe!=null)pipe.written(status==BluetoothGatt.GATT_SUCCESS);});
        }
    };
    private void attach(BluetoothDevice remote) {
        device=remote;stopAdvertising();setPhase(Phase.VERIFYING);
        String connectionId="visit:"+UUID.randomUUID();peer=connectionId;
        pipe=new VisitPipe(){
            @Override boolean transmit(byte[] part){return indicate(part);}
            @Override void showCode(String digits){code=digits;setPhase(Phase.COMPARE);}
            @Override void approved(){
                if(stopped || !connectionId.equals(peer))return;
                if((fixed?phase!=Phase.VERIFYING:phase!=Phase.WAITING)||!usable()){
                    relisten("请重新核对");return;
                }
                fixed=true;code="";lastPacket=Engine.now();until=Long.MAX_VALUE;
                engine.admit(connectionId,until);setPhase(Phase.ACTIVE);
                try{getSystemService(NotificationManager.class).notify(NOTE,notification(true));}catch(RuntimeException ignored){}
            }
            @Override void payload(byte[] raw){
                if(stopped || !connectionId.equals(peer) || phase!=Phase.ACTIVE)return;
                Wire.Frame frame=Wire.parse(raw);
                if(frame==null||frame.ack()){relisten("手表版本不匹配");return;}
                lastPacket=Engine.now();
                engine.receive(connectionId,raw,receipt->{if(!stopped&&phase==Phase.ACTIVE&&connectionId.equals(peer))send(receipt);});
            }
            @Override void failure(String why){if(connectionId.equals(peer))relisten(why);}
        };
        if(remote.equals(pending))pipe.mtu=negotiated;
        pipe.begin(false,invite,new LinkVault(this,invite,false));
    }
    @SuppressWarnings("deprecation")
    private boolean indicate(byte[] part){
        if(stopped||device==null||gatt==null)return false;
        if(Build.VERSION.SDK_INT>=33)return gatt.notifyCharacteristicChanged(device,io,true,part)==android.bluetooth.BluetoothStatusCodes.SUCCESS;
        io.setValue(part);return gatt.notifyCharacteristicChanged(device,io,true);
    }
    void allow(String displayed){
        if(stopped||phase!=Phase.COMPARE||code.length()!=6||!code.equals(displayed)||!usable())return;
        setPhase(Phase.WAITING);pipe.confirm();
    }
    private void relisten(String reason) {
        if(stopped)return;
        if(!fixed){finish(reason);return;}
        if(device==null)return;
        String old=peer;peer=null;code="";
        BluetoothDevice prev=device;device=null;pending=null;negotiated=VisitFrames.MIN_MTU;
        if(pipe!=null)pipe.close();pipe=null;
        engine.revoke(old);
        if(gatt!=null)try{gatt.cancelConnection(prev);}catch(RuntimeException ignored){}
        setPhase(Phase.PREPARING);
        try{getSystemService(NotificationManager.class).notify(NOTE,notification(false));}catch(RuntimeException ignored){}
        ui.removeCallbacks(guard);
        ui.postDelayed(guard,1000);
        ui.postDelayed(this::publish,850);
    }
    private void finish(String reason){
        if(stopped)return;
        lastReason=reason;dispose();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    private void dispose(){
        if(stopped)return;
        stopped=true;code="";starting=false;
        if(current==this)current=null;
        ui.removeCallbacksAndMessages(null);
        if(engine!=null){engine.revoke(peer);engine.changed();}
        stopAdvertising();
        if(pipe!=null)pipe.close();pipe=null;
        if(gatt!=null){
            if(device!=null)try{gatt.cancelConnection(device);}catch(RuntimeException ignored){}
            try{gatt.close();}catch(RuntimeException ignored){}
        }
        device=null;pending=null;gatt=null;
        if(registered){unregisterReceiver(screen);registered=false;}
    }
    @Override public void onDestroy(){dispose();super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
