package cn.qingbo.remote;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** User-started server for standalone Android watches, restricted to one previously bonded device. */
@SuppressLint("MissingPermission")
public final class ClassicHost extends Service {
    private static final String CHANNEL = "qingbo.connected";
    private static final String STOP = "cn.qingbo.remote.STOP";
    static volatile ClassicHost current;
    private volatile BluetoothSocket connection;
    private volatile BluetoothServerSocket server;
    private volatile boolean closed;
    private Engine engine;
    private String allow;
    private Thread worker;
    private final Runnable idle = () -> BluetoothTools.close(connection);

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        engine = Engine.of(this);
        if (i == null || STOP.equals(i.getAction()) || !engine.profile.classic() || !engine.profile.enabled()) {
            if (STOP.equals(i == null ? null : i.getAction()) && engine.profile.classic()) {
                engine.profile.prefs.edit().putBoolean("enabled", false).apply();
            }
            halt();
            return START_NOT_STICKY;
        }
        String selected = engine.profile.address();
        if (!BluetoothTools.ready(this) || selected.isEmpty()) {
            fail("请检查蓝牙权限和配对状态");
            return START_NOT_STICKY;
        }
        if (worker != null && !closed && selected.equals(allow)) return START_NOT_STICKY;
        allow = selected;
        try {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager == null) throw new IllegalStateException();
            NotificationChannel channel = new NotificationChannel(CHANNEL, "蓝牙遥控", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
            int immutable = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent home = PendingIntent.getActivity(this, 0, new Intent(this, PhoneActivity.class), immutable);
            PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ClassicHost.class).setAction(STOP), immutable);
            Notification notification = new Notification.Builder(this, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat).setContentTitle("轻拨 · 蓝牙接收中")
                    .setContentText("仅允许 " + engine.profile.peerName() + " 遥控已选应用")
                    .setContentIntent(home).setOngoing(true).setOnlyAlertOnce(true)
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .addAction(new Notification.Action.Builder(null, "停止接收", stop).build()).build();
            if (Build.VERSION.SDK_INT >= 29) startForeground(7401, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else startForeground(7401, notification);
            current = this;
            engine.changed();
            worker = new Thread(this::listen, "QingBo-Accept");
            worker.start();
        } catch (RuntimeException ex) { fail("蓝牙服务启动失败，请重新授权"); }
        return START_NOT_STICKY;
    }
    private void listen() {
        try (BluetoothServerSocket socket = BluetoothTools.adapter(this)
                .listenUsingRfcommWithServiceRecord("QingBo", Wire.SERVICE)) {
            server = socket;
            while (!closed) {
                BluetoothSocket next = socket.accept();
                if (closed) { BluetoothTools.close(next); break; }
                BluetoothDevice device = next.getRemoteDevice();
                if (device.getBondState() != BluetoothDevice.BOND_BONDED || !allow.equals(device.getAddress())) {
                    BluetoothTools.close(next);
                    continue;
                }
                connection = next;
                String peer = "bt:" + allow;
                try (BluetoothSocket link = next) {
                    DataInputStream in = new DataInputStream(link.getInputStream());
                    OutputStream out = link.getOutputStream();
                    while (!closed) {
                        engine.main.removeCallbacks(idle);
                        engine.main.postDelayed(idle, 26000);
                        byte[] data = new byte[Wire.LENGTH];
                        in.readFully(data);
                        Wire.Frame parsed = Wire.parse(data);
                        if (parsed == null || parsed.ack()) break;
                        CompletableFuture<byte[]> response = new CompletableFuture<>();
                        engine.receive(peer, data, response::complete);
                        out.write(response.get(4, TimeUnit.SECONDS));
                        out.flush();
                    }
                } catch (Exception ignored) {
                    // Returning to accept() is the entire retry policy. Failed gestures are not replayed.
                } finally {
                    engine.main.removeCallbacks(idle);
                    connection = null;
                    engine.disconnected(peer);
                }
            }
        } catch (IOException | RuntimeException ex) {
            if (!closed) engine.main.post(() -> { if (!closed) fail("蓝牙已断开，请打开蓝牙后重新接收"); });
        }
    }
    private void fail(String reason) {
        engine.profile.prefs.edit().putBoolean("enabled", false).apply();
        halt();
        engine.issue = reason;
        engine.changed();
    }
    private void halt() {
        shutdown();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    private void shutdown() {
        if (closed) return;
        closed = true;
        if (current == this) current = null;
        if (engine != null) {
            engine.main.removeCallbacks(idle);
            if (engine.profile.classic()) engine.reset();
        }
        BluetoothTools.close(server);
        BluetoothTools.close(connection);
        if (worker != null) worker.interrupt();
    }
    @Override public void onDestroy() { shutdown(); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
