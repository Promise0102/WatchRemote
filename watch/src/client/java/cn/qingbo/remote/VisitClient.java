package cn.qingbo.remote;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;

/** GATT client for a single selected temporary invitation. Never calls createBond or changes system pairing. */
@SuppressLint("MissingPermission")
final class VisitClient extends Transport {
    interface Check {void display(VisitClient client,String code);}
    private BluetoothDevice recipient;
    private VisitScanner scan;
    final int number;
    private final Check check;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic io;
    private boolean subscribing,exchanging;
    private final VisitPipe pipe=new VisitPipe(){
        @Override boolean transmit(byte[] part){return write(part);}
        @Override void showCode(String code){
            if(!closed){ui.removeCallbacks(timeout);check.display(VisitClient.this,code);}
        }
        @Override void approved(){
            if(!closed){
                ui.removeCallbacks(timeout);
                try{gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED);}catch(RuntimeException ignored){}
                listener.connected(VisitClient.this);
            }
        }
        @Override void payload(byte[] bytes){if(!closed)listener.bytes(VisitClient.this,bytes);}
        @Override void failure(String reason){fail(reason);}
    };
    private final Runnable timeout=()->fail("连接超时，请重新邀请");
    VisitClient(Context c,Listener receiver,BluetoothDevice d,int number,Check target){
        super(c,receiver);this.recipient=d;this.number=number;check=target;
    }
    @Override void open(){
        if(!BluetoothTools.ready(context)){fail("请开启蓝牙");return;}
        if(recipient==null) {
            scan=new VisitScanner(context,number,()->{
                if(closed||scan==null)return;
                for(java.util.Map.Entry<BluetoothDevice,Integer> candidate:scan.results.entrySet()) {
                    if(candidate.getValue()==number) {
                        recipient=candidate.getKey();scan.stop();scan=null;connect();return;
                    }
                }
                if(!scan.scanning())fail(scan.results.isEmpty()?"手机 2 未开启接收":"未找到手机 2");
            });
            if(!VisitScanner.granted(context)){fail("需要扫描权限");return;}
            if(!VisitScanner.hasLocation(context)){fail("请开启系统定位");return;}
            scan.start();
        }else connect();
    }
    private void connect(){
        try{
            gatt=recipient.connectGatt(context,false,callbacks,BluetoothDevice.TRANSPORT_LE);
            if(gatt==null)fail("手表无法建立蓝牙连接");
            else ui.postDelayed(timeout,VisitFrames.HANDSHAKE);
        }catch(RuntimeException err){fail("请检查手表蓝牙权限");}
    }
    private boolean live(BluetoothGatt source){return !closed && gatt==source;}
    private final BluetoothGattCallback callbacks=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt source,int status,int state){
            ui.post(()->{
                if(!live(source))return;
                if(status!=BluetoothGatt.GATT_SUCCESS || state==BluetoothProfile.STATE_DISCONNECTED){
                    fail("手机 2 已断开");return;
                }
                if(state!=BluetoothProfile.STATE_CONNECTED)return;
                try{
                    source.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                    if(!source.discoverServices())fail("未找到轻拨服务");
                }catch(RuntimeException e){fail("请检查蓝牙权限");}
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt source,int status){
            ui.post(()->{
                if(!live(source)||subscribing)return;
                BluetoothGattService service=source.getService(VisitFrames.SERVICE);
                io=service==null?null:service.getCharacteristic(VisitFrames.IO);
                if(status!=BluetoothGatt.GATT_SUCCESS||io==null){fail("邀请已失效，请重试");return;}
                try{
                    if(source.requestMtu(185)){ui.postDelayed(VisitClient.this::subscribe,1800);return;}
                }catch(RuntimeException ignored){}
                subscribe();
            });
        }
        @Override public void onMtuChanged(BluetoothGatt source,int mtu,int status){
            ui.post(()->{
                if(!live(source))return;
                if(status==BluetoothGatt.GATT_SUCCESS)pipe.mtu=Math.max(23,Math.min(517,mtu));
                if(io!=null)subscribe();
            });
        }
        @Override public void onDescriptorWrite(BluetoothGatt source,BluetoothGattDescriptor desc,int status){
            ui.post(()->{
                if(!live(source)||!VisitFrames.CCC.equals(desc.getUuid())||exchanging)return;
                if(status!=BluetoothGatt.GATT_SUCCESS){fail("手机没有接受连接");return;}
                exchanging=true;pipe.begin(true,number,new LinkVault(context,number,true));
            });
        }
        @Override public void onCharacteristicWrite(BluetoothGatt source,BluetoothGattCharacteristic c,int status){
            ui.post(()->{if(live(source)&&VisitFrames.IO.equals(c.getUuid()))pipe.written(status==BluetoothGatt.GATT_SUCCESS);});
        }
        @SuppressWarnings("deprecation")
        @Override public void onCharacteristicChanged(BluetoothGatt source,BluetoothGattCharacteristic c){
            inbound(source,c,c.getValue());
        }
        @Override public void onCharacteristicChanged(BluetoothGatt source,BluetoothGattCharacteristic c,byte[] value){
            inbound(source,c,value);
        }
    };
    private void inbound(BluetoothGatt source,BluetoothGattCharacteristic c,byte[] value) {
        if(!VisitFrames.IO.equals(c.getUuid())||value==null||value.length>VisitCipher.MAX+2)return;
        byte[] copy=value.clone();
        ui.post(()->{if(live(source)&&exchanging)pipe.received(copy);});
    }
    @SuppressWarnings("deprecation")
    private void subscribe(){
        if(subscribing||closed||gatt==null||io==null)return;
        subscribing=true;
        try{
            BluetoothGattDescriptor desc=io.getDescriptor(VisitFrames.CCC);
            if(desc==null||!gatt.setCharacteristicNotification(io,true)){fail("邀请服务不可用");return;}
            boolean ok;
            if(Build.VERSION.SDK_INT>=33)ok=gatt.writeDescriptor(desc,BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)==android.bluetooth.BluetoothStatusCodes.SUCCESS;
            else{desc.setValue(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE);ok=gatt.writeDescriptor(desc);}
            if(!ok)fail("无法订阅手机回执");
        }catch(RuntimeException err){fail("请检查蓝牙权限");}
    }
    @SuppressWarnings("deprecation")
    private boolean write(byte[] value) {
        if(closed||gatt==null||io==null)return false;
        if(Build.VERSION.SDK_INT>=33)return gatt.writeCharacteristic(io,value,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)==android.bluetooth.BluetoothStatusCodes.SUCCESS;
        io.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);io.setValue(value);return gatt.writeCharacteristic(io);
    }
    void confirm(){if(!closed)pipe.confirm();}
    @Override void send(byte[] bytes){if(!closed)pipe.send(bytes);}
    @Override void close(){
        if(closed)return;
        closed=true;ui.removeCallbacksAndMessages(null);pipe.close();
        if(scan!=null){scan.stop();scan=null;}
        BluetoothGatt live=gatt;gatt=null;
        if(live!=null){
            try{live.disconnect();}catch(RuntimeException ignored){}
            try{live.close();}catch(RuntimeException ignored){}
        }
    }
}
