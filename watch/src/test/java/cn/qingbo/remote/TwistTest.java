package cn.qingbo.remote;

import org.junit.Test;
import static org.junit.Assert.*;

public class TwistTest {
    private final TwistDetector detector=new TwistDetector();private long t=1000;private int events,direction;
    @org.junit.Before public void chooseAxis(){detector.configure(TwistDetector.X,TwistDetector.NORMAL);}
    private void run(float v,float cross,int count) {
        for(int i=0;i<count;i++) {
            int turn=detector.update(t*1_000_000L,v,cross,0);t+=20;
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
    private int arc(int axis,int level,int degrees,int halfMs,int tickMs,float x,float y,float z){
        detector.configure(axis,level);
        for(int ms=0;ms<=400;ms+=tickMs)detector.update(ms*1_000_000L,0,0,0);
        double maxRate=Math.toRadians(degrees)*Math.PI*500/halfMs;
        int result=0;
        for(int ms=tickMs;ms<=2*halfMs;ms+=tickMs){
            float rate=(float)(maxRate*Math.sin(Math.PI*ms/halfMs));
            int d=detector.update((400L+ms)*1_000_000L,x*rate,y*rate,z*rate);
            if(d!=0){assertEquals("duplicate event",0,result);result=d;}
        }
        return result;
    }
    @Test public void normalThirtyDegreeTurnIncludesSlowAccelerationAndDeceleration(){
        for(int halfMs:new int[]{180,240,300,400,460})for(int tick:new int[]{10,20,40}){
            assertEquals("half="+halfMs+" tick="+tick,1,arc(0,1,30,halfMs,tick,1,0,0));
            assertEquals(-1,arc(0,1,30,halfMs,tick,0,-1,0));
        }
    }
    @Test public void inclinedAndThirdAxisTurnsHaveStableDirections(){
        assertEquals(1,arc(0,1,30,300,20,.70f,.70f,.14f));
        assertEquals(-1,arc(0,1,30,300,20,.25f,-.91f,.33f));
        assertEquals(1,arc(0,1,30,300,20,0,0,1));
        assertEquals(-1,arc(0,1,30,300,20,.3f,.3f,-.9f));
    }
    @Test public void manualAxisRejectsTheOtherAxes(){
        assertEquals(0,arc(1,1,30,320,20,0,1,0));
        assertEquals(-1,arc(2,1,30,320,20,0,-1,0));
        assertEquals(0,arc(3,1,30,320,20,1,0,0));
    }
    @Test public void sensitivityChangesMinimumAngleButNeverAcceptsTinyJitter(){
        assertEquals(0,arc(0,1,16,220,20,1,0,0));
        assertEquals(1,arc(0,2,16,220,20,1,0,0));
        assertEquals(0,arc(0,0,23,220,20,1,0,0));
        assertEquals(1,arc(0,0,32,220,20,1,0,0));
        assertEquals(0,arc(0,2,9,120,20,1,0,0));
    }
    @Test public void highLevelAllowsShortRollsWithoutRequiringTheFaceToTurnAway(){
        for(int degrees:new int[]{12,13,15})for(int half:new int[]{160,220,280})
            for(int tick:new int[]{10,20,40})for(int sign:new int[]{-1,1}){
                assertEquals("degrees="+degrees+" half="+half+" interval="+tick,sign,
                        arc(0,2,degrees,half,tick,.6f*sign,.8f*sign,0));
            }
        assertEquals(0,arc(0,1,15,220,20,1,0,0));
    }
    @Test public void smallRollStillNeedsAReturnAndAQuietStart(){
        detector.configure(TwistDetector.AUTO,TwistDetector.HIGH);
        run(0,0,20);run(1.8f,0,7);run(0,0,80);assertEquals(0,events);
        detector.reset();run(1.8f,0,7);run(-1.8f,0,7);assertEquals(0,events);
        run(0,0,30);run(1.8f,0,7);run(-1.8f,0,7);assertEquals(1,events);
        assertEquals(1,direction);
    }
    @Test public void gravityAndAccelerometerBackupsCanDriveTheSameDetector(){
        for(int type:new int[]{android.hardware.Sensor.TYPE_GRAVITY,android.hardware.Sensor.TYPE_ACCELEROMETER}){
            detector.configure(0,1);
            WristSample adapter=new WristSample();float[] rates=new float[3];
            int result=0;
            for(int ms=0;ms<1400;ms+=20){
                double phase=Math.max(0,Math.min(2*Math.PI,(ms-400)*Math.PI/300));
                double a=Math.toRadians(30)*(1-Math.cos(phase))/2;
                float[] input={0,(float)(9.81*Math.sin(a)),(float)(9.81*Math.cos(a))};
                long stamp=ms*1_000_000L;
                if(adapter.update(type,stamp,input,rates))result+=detector.update(stamp,rates[0],rates[1],rates[2]);
            }
            assertEquals(1,result);
        }
    }
    @Test public void autoRejectsContinuousSwingAndOneWayLift(){
        detector.configure(TwistDetector.AUTO,TwistDetector.NORMAL);
        // No pause between half-cycles. Walking should never arm the detector.
        for(int ms=0;ms<5000;ms+=20){
            float angular=(float)(2.6*Math.cos(ms*Math.PI/360));
            assertEquals(0,detector.update(ms*1_000_000L,angular,.35f*angular,.17f));
        }
        for(int ms=5000;ms<7000;ms+=20){
            float v=ms>=5500&&ms<5950?1.65f:0;
            assertEquals(0,detector.update(ms*1_000_000L,.2f,v,.1f));
        }
    }
    @Test public void changingDominantAxisDuringReturnDoesNotReverseASingleGesture(){
        detector.configure(TwistDetector.AUTO,TwistDetector.NORMAL);
        for(int i=0;i<20;i++)detector.update(i*20_000_000L,0,0,0);
        int total=0;
        for(int i=20;i<44;i++){
            float vx=i<27?2.1f:i<32?.35f:-1.4f;
            float vy=i<27?-1.7f:i<32?-2.5f:2.0f;
            total+=detector.update(i*20_000_000L,vx,vy,0);
        }
        assertEquals(1,total);
    }
}
