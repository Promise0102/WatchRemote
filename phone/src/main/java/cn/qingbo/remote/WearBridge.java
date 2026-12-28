package cn.qingbo.remote;

import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Wearable;
import com.google.android.gms.wearable.WearableListenerService;

public final class WearBridge extends WearableListenerService {
    @Override public void onMessageReceived(MessageEvent event) {
        if (!Wire.TO_PHONE.equals(event.getPath())) return;
        String id = event.getSourceNodeId();
        Engine.of(this).receive("wear:" + id, event.getData(), bytes -> {
            try { Wearable.getMessageClient(getApplicationContext()).sendMessage(id, Wire.TO_WATCH, bytes); }
            catch (RuntimeException ignored) { /* Disconnected. Never queue a control. */ }
        });
    }
}
