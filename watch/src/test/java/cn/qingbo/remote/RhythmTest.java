package cn.qingbo.remote;

import org.junit.Test;
import static org.junit.Assert.*;

public class RhythmTest {
    @Test public void noTimerBeforeExplicitStart() {
        Rhythm r = new Rhythm();
        assertFalse(r.active()); assertFalse(r.due(500000));
        assertEquals(0,r.left(0));
    }
    @Test public void nextIntervalStartsAfterConfirmation() {
        Rhythm r = new Rhythm();
        r.arm(120,12,20);
        assertEquals(12,r.left(120)); assertEquals(1,r.left(12119));
        assertFalse(r.due(12119)); assertTrue(r.due(12120));
        r.confirmed(13150); assertFalse(r.due(24120)); assertTrue(r.due(25150));
        r.clear(); assertFalse(r.due(26150));
    }
    @Test public void noCatchUpAfterSleepOrTimeout() {
        Rhythm r = new Rhythm();
        r.arm(0,3,1); assertTrue(r.expired(6500)); assertFalse(r.due(6500));
        r.arm(1000,60,1); assertFalse(r.due(61000)); assertTrue(r.expired(61000));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsZeroInterval() { new Rhythm().arm(0,0,20); }
    @Test public void roundedDisplayIsBounded() {
        Rhythm r = new Rhythm(); r.arm(1000,10,20);
        assertEquals(0,r.progress(1000),.001f); assertEquals(.5f,r.progress(6000),.001f);
        assertEquals(1,r.progress(12345),.001f);
    }
}
