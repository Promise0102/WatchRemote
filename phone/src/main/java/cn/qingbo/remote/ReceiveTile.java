package cn.qingbo.remote;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** One-touch stop from Quick Settings. Starting always returns to the explicit receiver controls. */
public final class ReceiveTile extends TileService {
    static final String OPEN="cn.qingbo.remote.OPEN_CONNECTION";
    @Override public void onStartListening(){super.onStartListening();paint();}
    private void paint() {
        Tile tile=getQsTile();if(tile==null)return;
        Profile p=Engine.of(this).profile;
        boolean on=VisitHost.current!=null || (p.enabled() && (!p.classic() || ClassicHost.current!=null));
        tile.setState(on?Tile.STATE_ACTIVE:Tile.STATE_INACTIVE);
        tile.setLabel("轻拨");
        if(Build.VERSION.SDK_INT>=29)tile.setSubtitle(on?"点按停止接收":"连接手表");
        tile.setContentDescription(on?"轻拨，接收中，点按即停":"轻拨，打开连接设置");
        tile.updateTile();
    }
    @Override public void onClick() {
        super.onClick();
        Engine engine=Engine.of(this);
        if(VisitHost.current!=null){ VisitHost.end(this);paint();return; }
        if(engine.profile.enabled() && (!engine.profile.classic() || ClassicHost.current!=null)) {
            engine.profile.prefs.edit().putBoolean("enabled",false).apply();
            stopService(new Intent(this,ClassicHost.class));engine.reset();paint();
        } else if(isLocked()) unlockAndRun(this::open);
        else open();
    }
    private void open() {
        Intent i=new Intent(this,PhoneActivity.class).setAction(OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if(Build.VERSION.SDK_INT>=34)startActivityAndCollapse(PendingIntent.getActivity(this,81,i,
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        else openBeforeAndroid14(i);
    }
    // API 26–33 have no PendingIntent overload. This branch is never reachable on Android 14+.
    @SuppressWarnings("deprecation")
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private void openBeforeAndroid14(Intent intent) {
        if(Build.VERSION.SDK_INT<34)startActivityAndCollapse(intent);
    }
}
