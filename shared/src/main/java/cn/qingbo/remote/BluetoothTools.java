package cn.qingbo.remote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@SuppressLint("MissingPermission")
final class BluetoothTools {
    static boolean granted(Context c) {
        return Build.VERSION.SDK_INT < 31 || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }
    static BluetoothAdapter adapter(Context c) {
        BluetoothManager m = c.getSystemService(BluetoothManager.class);
        return m == null ? null : m.getAdapter();
    }
    static boolean ready(Context c) {
        try {
            BluetoothAdapter a = adapter(c);
            return granted(c) && a != null && a.isEnabled();
        } catch (RuntimeException e) { return false; }
    }
    static List<BluetoothDevice> paired(Context c) {
        ArrayList<BluetoothDevice> devices = new ArrayList<>();
        try {
            if (ready(c)) {
                for (BluetoothDevice device : adapter(c).getBondedDevices()) {
                    if (device.getType() != BluetoothDevice.DEVICE_TYPE_LE) devices.add(device);
                }
                devices.sort((a,b) -> name(a).compareToIgnoreCase(name(b)));
            }
        } catch (RuntimeException ignored) { devices.clear(); }
        return devices;
    }
    static String name(BluetoothDevice device) {
        try {
            String n = device.getName();
            return n == null || n.trim().isEmpty() ? "蓝牙设备" : n.replaceAll("\\p{Cntrl}", " ").trim();
        } catch (RuntimeException e) { return "蓝牙设备"; }
    }
    static String suffix(BluetoothDevice d) {
        String address = d.getAddress();
        return address.substring(Math.max(0, address.length() - 5));
    }
    static void close(Closeable c) {
        if (c != null) try { c.close(); } catch (IOException | RuntimeException ignored) {}
    }
}
