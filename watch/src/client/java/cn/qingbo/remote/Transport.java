package cn.qingbo.remote;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;
import java.io.DataInputStream;
import java.io.OutputStream;
import java.util.Collection;
import java.util.concurrent.ArrayBlockingQueue;

abstract class Transport {
    interface Listener {
        void connected(Transport source);
        void bytes(Transport source, byte[] data);
        void failed(Transport source, String message);
    }
    final Context context;
    final Listener listener;
    final Handler ui = new Handler(Looper.getMainLooper());
    volatile boolean closed;
    Transport(Context c, Listener l) { context = c.getApplicationContext(); listener = l; }
    abstract void open();
    abstract void send(byte[] data);
    abstract void close();
    void fail(String msg) { ui.post(() -> { if (!closed) listener.failed(this, msg); }); }

    static final class Wear extends Transport implements MessageClient.OnMessageReceivedListener {
        private MessageClient messages;
        private String target;
        Wear(Context c, Listener l) { super(c,l); }
        @Override void open() {
            try {
                if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
                    fail("未检测到 Wear OS 服务");
                    return;
                }
                messages = Wearable.getMessageClient(context);
                messages.addListener(this)
                        .addOnSuccessListener(ignored -> { if (!closed) discover(); else unsubscribe(); })
                        .addOnFailureListener(error -> fail("手表服务不可用"));
            } catch (RuntimeException e) { fail("手表服务不可用"); }
        }
        private void discover() {
            try {
                Wearable.getCapabilityClient(context).getCapability(Wire.CAPABILITY,
                        com.google.android.gms.wearable.CapabilityClient.FILTER_REACHABLE)
                        .addOnSuccessListener(info -> {
                            if (closed) return;
                            if (info.getNodes().isEmpty()) fallback(); else choose(info.getNodes());
                        }).addOnFailureListener(error -> fallback());
            } catch (RuntimeException e) { fallback(); }
        }
        private void fallback() {
            if (closed) return;
            try {
                Wearable.getNodeClient(context).getConnectedNodes().addOnSuccessListener(this::choose)
                        .addOnFailureListener(error -> fail("未找到配对手机"));
            } catch (RuntimeException e) { fail("未找到配对手机"); }
        }
        private void choose(Collection<Node> nodes) {
            if (closed) return;
            Node chosen = null;
            for (Node node : nodes) {
                if (chosen == null || (node.isNearby() && !chosen.isNearby())) chosen = node;
            }
            if (chosen == null) { fail("未找到配对手机"); return; }
            target = chosen.getId();
            listener.connected(this);
        }
        @Override public void onMessageReceived(MessageEvent event) {
            if (closed || !Wire.TO_WATCH.equals(event.getPath()) || !event.getSourceNodeId().equals(target)) return;
            byte[] bytes = event.getData();
            ui.post(() -> { if (!closed) listener.bytes(this, bytes); });
        }
        @Override void send(byte[] data) {
            try {
                messages.sendMessage(target, Wire.TO_PHONE, data)
                        .addOnFailureListener(error -> fail("手机连接中断"));
            } catch (RuntimeException e) { fail("手机连接中断"); }
        }
        private void unsubscribe() {
            try { if (messages != null) messages.removeListener(this); } catch (RuntimeException ignored) {}
        }
        @Override void close() { closed = true; unsubscribe(); }
    }

    @SuppressLint("MissingPermission")
    static final class Classic extends Transport {
        private final String address;
        private final ArrayBlockingQueue<byte[]> outbound = new ArrayBlockingQueue<>(2);
        private volatile BluetoothSocket socket;
        private Thread worker;
        Classic(Context c, Listener l, String address) { super(c,l); this.address = address; }
        @Override void open() {
            if (!BluetoothTools.granted(context)) { fail("未授权附近设备"); return; }
            if (!BluetoothTools.ready(context)) { fail("请打开蓝牙"); return; }
            if (!BluetoothAdapter.checkBluetoothAddress(address)) { fail("请选择手机"); return; }
            worker = new Thread(this::exchange, "QingBo-Link");
            worker.start();
        }
        private void exchange() {
            try {
                BluetoothDevice device = BluetoothTools.adapter(context).getRemoteDevice(address);
                if (device.getBondState() != BluetoothDevice.BOND_BONDED) { fail("请重新配对手机"); return; }
                BluetoothSocket active = device.createRfcommSocketToServiceRecord(Wire.SERVICE);
                socket = active;
                if (closed) return;
                active.connect();
                DataInputStream input = new DataInputStream(active.getInputStream());
                OutputStream output = active.getOutputStream();
                ui.post(() -> { if (!closed) listener.connected(this); });
                while (!closed) {
                    byte[] request = outbound.take();
                    output.write(request);
                    output.flush();
                    byte[] ack = new byte[Wire.LENGTH];
                    input.readFully(ack);
                    ui.post(() -> { if (!closed) listener.bytes(this, ack); });
                }
            } catch (Exception e) {
                if (!closed) fail("请检查手机接收");
            } finally { BluetoothTools.close(socket); }
        }
        @Override void send(byte[] data) {
            if (!outbound.offer(data)) fail("蓝牙通道繁忙");
        }
        @Override void close() {
            closed = true;
            if (worker != null) worker.interrupt();
            BluetoothTools.close(socket);
            outbound.clear();
        }
    }
}
