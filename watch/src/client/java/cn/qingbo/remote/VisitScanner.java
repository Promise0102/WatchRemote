package cn.qingbo.remote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** User-initiated BLE scan. Only QingBo invitation UUIDs are displayed, never stored. */
@SuppressLint("MissingPermission")
final class VisitScanner {
    interface Listener { void changed(); }
    private final Context context;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final int selected;
    private BluetoothLeScanner radio;
    final Map<BluetoothDevice,Integer> results=new LinkedHashMap<>();
    private boolean closed;
    String message="正在查找邀请…";
    static String[] permissions(){
        return Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}:
                new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION};
    }
    static boolean granted(Context context){
        for(String s:permissions())if(context.checkSelfPermission(s)!=PackageManager.PERMISSION_GRANTED)return false;
        return true;
    }
    static boolean hasLocation(Context context){
        if(Build.VERSION.SDK_INT>=31)return true;
        try {
            LocationManager manager=context.getSystemService(LocationManager.class);
            if(manager==null)return true;
            if(Build.VERSION.SDK_INT>=28)return manager.isLocationEnabled();
            return manager.isProviderEnabled(LocationManager.GPS_PROVIDER)||manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        }catch(RuntimeException ignored){return true;}
    }
    VisitScanner(Context context, Listener listener) {this(context,0,listener);}
    VisitScanner(Context context,int selected,Listener listener) {
        this.context=context.getApplicationContext();this.listener=listener;this.selected=selected;
    }
    void start(){
        if(!granted(context)){end("需要蓝牙扫描权限");return;}
        if(!BluetoothTools.ready(context)){end("请打开手表蓝牙");return;}
        if(!hasLocation(context)){end("请先开启系统定位开关");return;}
        try {
            radio=BluetoothTools.adapter(context).getBluetoothLeScanner();
            if(radio==null){end("手表不支持蓝牙扫描");return;}
            ScanFilter onlyApp=selected!=0?new ScanFilter.Builder()
                    .setServiceUuid(new ParcelUuid(VisitFrames.advertisement(selected,true))).build():
                    new ScanFilter.Builder().setServiceUuid(new ParcelUuid(VisitFrames.BASE),new ParcelUuid(VisitFrames.MASK)).build();
            ScanSettings settings=new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).setReportDelay(0).build();
            radio.startScan(Collections.singletonList(onlyApp),settings,callback);
            ui.postDelayed(()->{if(!closed)end(results.isEmpty()?"附近没有找到邀请":"请选择手机上的编号");},16000L);
        }catch(RuntimeException unavailable){end("蓝牙扫描失败，请重试");}
    }
    private final ScanCallback callback=new ScanCallback(){
        @Override public void onScanResult(int kind,ScanResult result){ui.post(()->found(result));}
        @Override public void onBatchScanResults(List<ScanResult> batch){ui.post(()->{for(ScanResult r:batch)found(r);});}
        @Override public void onScanFailed(int error){
            ui.post(()->{if(!closed)end(error==6?"扫描频繁，稍后再试":"请检查蓝牙和权限");});
        }
    };
    private void found(ScanResult r) {
        if(closed||r==null||r.getDevice()==null)return;
        ScanRecord record=r.getScanRecord();if(record==null||record.getServiceUuids()==null)return;
        for(ParcelUuid service:record.getServiceUuids()){
            int id=selected!=0?(service.getUuid().equals(VisitFrames.advertisement(selected,true))?selected:-1)
                    :VisitFrames.number(service.getUuid());
            if(id<0)continue;
            if(results.size()>=8&&!results.containsKey(r.getDevice()))return;
            Integer last=results.put(r.getDevice(),id);
            if(last==null || last!=id){message="选择手机上的邀请编号";listener.changed();}
            return;
        }
    }
    private void end(String why){message=why;stop();listener.changed();}
    boolean scanning(){return !closed;}
    void stop(){
        closed=true;ui.removeCallbacksAndMessages(null);
        if(radio!=null)try{radio.stopScan(callback);}catch(RuntimeException ignored){}
        radio=null;
    }
}
