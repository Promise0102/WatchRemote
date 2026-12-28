package cn.qingbo.remote;

import org.junit.Test;
import static org.junit.Assert.*;

public class TwistTest {
    private final TwistDetector detector=new TwistDetector();private long t=1000;private int events,direction;
    private void run(float v,float cross,int count) {
        for(int i=0;i<count;i++) {
            int turn=detector.update(t*1_000_000L,v,cross);t+=20;
            if(turn!=0){events++;direction=turn;}
        }
    }
    private void twist(float sign) {run(4*sign,.3f,7);run(-4*sign,.2f,7);}
    @Test public void deliberateOutAndBackWorksBothWays() {
        run(0,0,20);twist(1);assertEquals(1,events);assertEquals(1,direction);
        run(0,0,71);twist(-1);assertEquals(2,events);assertEquals(-1,direction);
    }
    @Test public void ignoresReboundUntilStillAgain() {
        run(0,0,20);twist(1);twist(-1);twist(1);assertEquals(1,events);
    }
    @Test public void noTriggerFromWalkingOrRaisingArm() {
        run(0,0,30);run(1.8f,1.6f,50);run(-1.8f,1.7f,50);assertEquals(0,events);
        run(0,0,30);run(3.6f,5.7f,8);run(-3.6f,5.2f,8);assertEquals(0,events);
    }
    @Test public void noTriggerFromOneDirectionOrTinyMotion() {
        run(0,0,30);run(4,0,11);run(0,0,80);assertEquals(0,events);
        run(3,0,4);run(-3,0,5);assertEquals(0,events);
    }
    @Test public void lostSensorDataDoesNotJoinTwoMotions() {
        run(0,0,20);run(4,0,8);t+=240;run(-4,0,8);assertEquals(0,events);
        detector.reset();run(0,0,20);run(4,0,8);run(Float.NaN,0,1);run(-4,0,8);assertEquals(0,events);
    }
}
