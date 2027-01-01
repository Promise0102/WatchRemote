package cn.qingbo.remote;

import android.view.View;
import android.view.ViewGroup;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.PowerManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="zh-rCN-w189dp-h248dp-notround-xhdpi")
public class DisplayPolicyTest {
    private ActivityController<WatchActivity> controller;
    private WatchActivity watch;

    @Before public void start(){
        controller=Robolectric.buildActivity(WatchActivity.class).setup();
        watch=controller.get();
    }
    @After public void close(){controller.close();}

    private boolean keepsScreenOn(){
        return (watch.getWindow().getAttributes().flags&FLAG_KEEP_SCREEN_ON)!=0;
    }
    private boolean saved(){
        return watch.getSharedPreferences("dial",0).getBoolean("keepScreenOn",false);
    }
    private static View find(View v,String label){
        if(label.equals(v.getContentDescription()))return v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                View match=find(group.getChildAt(i),label);
                if(match!=null)return match;
            }
        }
        return null;
    }
    private void click(String label){
        View item=find(watch.findViewById(android.R.id.content),label);
        assertNotNull(label,item);
        assertTrue(label,item.performClick());
    }

    @Test public void automaticIsDefaultAndCanReplaceBothManualChoices(){
        assertFalse(keepsScreenOn());
        watch.showPage(WatchActivity.MENU);
        click("屏幕常亮 · 自动");
        assertFalse(keepsScreenOn());
        click("仅本次常亮");
        assertTrue(keepsScreenOn());assertFalse(saved());
        click("自动");
        assertFalse(keepsScreenOn());
        click("前台常亮");
        assertTrue(keepsScreenOn());assertTrue(saved());
        click("自动");
        assertFalse(keepsScreenOn());assertFalse(saved());
        controller.recreate();watch=controller.get();
        assertFalse(keepsScreenOn());
    }

    @Test public void foregroundModeReleasesWindowImmediatelyAndRestoresAfterResumeAndRecreation(){
        watch.showPage(WatchActivity.DISPLAY);click("前台常亮");
        assertTrue(keepsScreenOn());
        controller.pause();
        assertFalse(keepsScreenOn());assertTrue(saved());
        controller.resume();
        assertTrue(keepsScreenOn());
        controller.recreate();watch=controller.get();
        assertTrue(saved());assertTrue(keepsScreenOn());
    }

    @Test public void oneSessionChoiceReplacesPersistentChoiceAndEndsOnPause(){
        watch.showPage(WatchActivity.DISPLAY);click("前台常亮");click("仅本次常亮");
        assertFalse(saved());assertTrue(keepsScreenOn());
        watch.showPage(WatchActivity.DIAL);assertTrue(keepsScreenOn());
        watch.showPage(WatchActivity.MENU);assertTrue(keepsScreenOn());
        controller.pause();assertFalse(keepsScreenOn());
        controller.resume();assertFalse(keepsScreenOn());
        watch.showPage(WatchActivity.DIAL);assertFalse(keepsScreenOn());
    }

    @Test @Config(qualifiers="zh-rCN-w180dp-h180dp-round-xhdpi")
    public void persistentModeCoversPanelMenuAndTouchLock(){
        watch.showPage(WatchActivity.DISPLAY);click("前台常亮");
        watch.showPage(WatchActivity.DIAL);
        assertTrue(keepsScreenOn());
        ViewGroup content=watch.findViewById(android.R.id.content);
        DialView dial=(DialView)((ViewGroup)content.getChildAt(0)).getChildAt(0);
        dial.togglePanel();assertTrue(dial.panel());assertTrue(keepsScreenOn());
        watch.showPage(WatchActivity.MENU);assertTrue(keepsScreenOn());
        click("防误触");assertTrue(watch.locked);assertTrue(keepsScreenOn());
        assertTrue(dial.performLongClick());
        assertFalse(watch.locked);assertTrue(keepsScreenOn());
    }

    @Test public void twistTrialHoldsOnlyItsOwnTemporaryRequest(){
        watch.showPage(WatchActivity.TWIST_TEST);
        assertTrue(keepsScreenOn());assertFalse(saved());
        controller.pause();assertFalse(keepsScreenOn());
        controller.resume();assertTrue(keepsScreenOn());
        watch.showPage(WatchActivity.DIAL);assertFalse(keepsScreenOn());
        watch.showPage(WatchActivity.DISPLAY);click("前台常亮");
        watch.showPage(WatchActivity.TWIST_TEST);watch.showPage(WatchActivity.MENU);
        assertTrue(keepsScreenOn());assertTrue(saved());
    }

    @Test public void regainingFocusRepairsLostWindowFlagOnlyWhenRequested(){
        watch.showPage(WatchActivity.DISPLAY);click("前台常亮");
        watch.getWindow().clearFlags(FLAG_KEEP_SCREEN_ON);assertFalse(keepsScreenOn());
        watch.onWindowFocusChanged(true);assertTrue(keepsScreenOn());
        click("自动");watch.onWindowFocusChanged(true);assertFalse(keepsScreenOn());
    }
    @Test @SuppressWarnings("deprecation")
    public void globalModeCanBeStartedFromSettingsAndStoppedAfterLeavingTheApp(){
        PowerManager pm=watch.getSystemService(PowerManager.class);
        Shadows.shadowOf(pm).setIsInteractive(true);
        Shadows.shadowOf(pm).setIsWakeLockLevelSupported(PowerManager.SCREEN_BRIGHT_WAKE_LOCK,true);
        Shadows.shadowOf(watch.getSystemService(KeyguardManager.class)).setIsDeviceLocked(false);
        org.robolectric.android.controller.ServiceController<GlobalLight> sc=Robolectric.buildService(GlobalLight.class).create();
        try{
            watch.showPage(WatchActivity.MENU);click("屏幕常亮 · 自动");click("全局常亮");click("30 分钟");
            Intent start=Shadows.shadowOf(watch.getApplication()).getNextStartedService();
            assertNotNull(start);assertEquals(GlobalLight.class.getName(),start.getComponent().getClassName());
            sc.get().onStartCommand(start,0,1);
            assertTrue(GlobalLight.holding());assertTrue(keepsScreenOn());
            controller.pause();assertFalse(keepsScreenOn());assertTrue(GlobalLight.holding());
            controller.resume();assertTrue(keepsScreenOn());click("结束全局常亮");
            assertFalse(GlobalLight.active());assertFalse(keepsScreenOn());
            sc.get().onStartCommand(GlobalLight.intent(watch,0),0,2);
            assertTrue(GlobalLight.active());watch.onBackPressed();click("前台常亮");
            assertFalse(GlobalLight.active());assertTrue(keepsScreenOn());assertTrue(saved());
        }finally{sc.destroy();}
    }
    @Test public void systemDisplayShortcutCanBeOpenedWithoutEnablingGlobalHold(){
        watch.showPage(WatchActivity.DISPLAY);click("系统显示设置");
        assertEquals(android.provider.Settings.ACTION_DISPLAY_SETTINGS,Shadows.shadowOf(watch).getNextStartedActivity().getAction());
        assertFalse(GlobalLight.active());
    }
}
