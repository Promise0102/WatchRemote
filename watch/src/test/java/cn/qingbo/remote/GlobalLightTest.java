package cn.qingbo.remote;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.os.Looper;
import android.os.PowerManager;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPowerManager;
import static org.junit.Assert.*;

@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class GlobalLightTest {
    private ServiceController<GlobalLight> controller;
    private GlobalLight service;
    private ShadowPowerManager power;
    private int startId;

    @Before public void create(){
        controller=Robolectric.buildService(GlobalLight.class).create();
        service=controller.get();
        power=Shadows.shadowOf(service.getSystemService(PowerManager.class));
        power.setIsInteractive(true);
        power.setIsWakeLockLevelSupported(PowerManager.SCREEN_BRIGHT_WAKE_LOCK,true);
        Shadows.shadowOf(service.getSystemService(KeyguardManager.class)).setIsDeviceLocked(false);
    }
    @After public void destroy(){
        if(controller!=null)controller.destroy();
        ShadowPowerManager.clearWakeLocks();
    }
    private void start(int minutes){
        int policy=service.onStartCommand(GlobalLight.intent(service,minutes),0,++startId);
        assertEquals(Service.START_NOT_STICKY,policy);
        assertTrue(GlobalLight.active());
        assertTrue(GlobalLight.holding());
        assertEquals(minutes,GlobalLight.minutes());
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld());
    }
    private void screen(boolean on){
        power.setIsInteractive(on);
        service.sendBroadcast(new Intent(on?Intent.ACTION_SCREEN_ON:Intent.ACTION_SCREEN_OFF));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private static void pass(long ms){
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }
    private static void stopped(){
        assertFalse(GlobalLight.active());
        assertFalse(GlobalLight.holding());
    }
    @Test public void notificationStopsTheServiceAndReleasesTheActualLock(){
        start(30);
        PowerManager.WakeLock lock=ShadowPowerManager.getLatestWakeLock();
        Notification notification=Shadows.shadowOf(service).getLastForegroundNotification();
        assertNotNull(notification);
        assertNotNull(notification.actions);
        Intent stop=null;
        for(Notification.Action action:notification.actions){
            Intent intent=Shadows.shadowOf(action.actionIntent).getSavedIntent();
            if(GlobalLight.STOP.equals(intent.getAction()))stop=intent;
        }
        assertNotNull("Missing notification stop action",stop);
        assertNotNull(stop.getComponent());
        assertEquals(GlobalLight.class.getName(),stop.getComponent().getClassName());
        service.onStartCommand(stop,0,++startId);
        stopped();assertFalse(lock.isHeld());
        screen(false);screen(true);stopped();
    }
    @Test public void timedSessionExpiresOnItsOriginalDeadlineAfterScreenCycles(){
        start(15);
        pass(5*60_000);screen(false);pass(2*60_000);screen(true);
        pass(8*60_000-1);assertTrue(GlobalLight.holding());
        pass(1);stopped();
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld());
    }
    @Test public void changingDurationCancelsThePreviousDeadlineAndDoesNotLeakLocks(){
        start(15);PowerManager.WakeLock first=ShadowPowerManager.getLatestWakeLock();
        pass(10*60_000);start(60);
        pass(6*60_000);assertTrue(GlobalLight.active());assertTrue(GlobalLight.holding());
        pass(54*60_000);stopped();
        assertFalse(first.isHeld());assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld());
    }
    @Test public void noTimerModeSurvivesAnHourButDoesNotForceWakeTheWatch(){
        start(0);
        pass(61*60_000);assertTrue(GlobalLight.holding());
        PowerManager.WakeLock lock=ShadowPowerManager.getLatestWakeLock();
        screen(false);assertTrue(GlobalLight.active());assertFalse(GlobalLight.holding());
        assertFalse(lock.isHeld());
        pass(20_000);assertFalse(service.getSystemService(PowerManager.class).isInteractive());
        screen(true);assertTrue(GlobalLight.active());assertTrue(GlobalLight.holding());
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld());
    }
    @Test public void expiredSessionCannotComeBackOnNextScreenOn(){
        start(15);screen(false);
        pass(16*60_000);screen(true);stopped();
    }
    @Test public void destructionReleasesLockAndUnregistersReceiver(){
        start(30);PowerManager.WakeLock lock=ShadowPowerManager.getLatestWakeLock();
        controller.destroy();controller=null;stopped();assertFalse(lock.isHeld());
        screen(false);screen(true);stopped();
    }
    @Test public void missingOrInvalidRequestsMustNotBecomeIndefiniteSessions(){
        service.onStartCommand(null,0,++startId);stopped();
        service.onStartCommand(new Intent(service,GlobalLight.class),0,++startId);stopped();
        service.onStartCommand(GlobalLight.intent(service,-1),0,++startId);stopped();
        service.onStartCommand(GlobalLight.intent(service,999),0,++startId);stopped();
    }
    @Test public void unsupportedWakeLockReportsFailureWithoutStartingASession(){
        power.setIsWakeLockLevelSupported(PowerManager.SCREEN_BRIGHT_WAKE_LOCK,false);
        service.onStartCommand(GlobalLight.intent(service,30),0,++startId);stopped();
        assertNotNull(GlobalLight.error());assertFalse(GlobalLight.error().isEmpty());
    }
    @Test public void stoppingWhileScreenIsOffPreventsReacquisition(){
        start(0);screen(false);
        GlobalLight.stop(service);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        stopped();screen(true);stopped();
    }
    @Test public void waitsForUserPresentOnLockedScreen(){
        start(30);screen(false);
        KeyguardManager keyguard=service.getSystemService(KeyguardManager.class);
        Shadows.shadowOf(keyguard).setIsDeviceLocked(true);
        screen(true);assertTrue(GlobalLight.active());assertFalse(GlobalLight.holding());
        Shadows.shadowOf(keyguard).setIsDeviceLocked(false);
        service.sendBroadcast(new Intent(Intent.ACTION_USER_PRESENT));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(GlobalLight.holding());
    }
}
