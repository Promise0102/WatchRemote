package cn.qingbo.remote;

import static android.hardware.Sensor.*;
import static org.junit.Assert.*;
import org.junit.Test;

public class WristSampleTest {
    private final WristSample sample=new WristSample();
    private final float[] out=new float[3];
    private boolean push(int type,long ms,float... values){
        return sample.update(type,ms*1_000_000L,values,out);
    }
    private void velocity(float x,float y,float z){
        assertArrayEquals(new float[]{x,y,z},out,.0001f);
    }
    private static float[] qx(double radians){
        return new float[]{(float)Math.sin(radians/2),0,0,(float)Math.cos(radians/2)};
    }
    private static float[] down(double radians){
        return new float[]{0,(float)(9.81*Math.sin(radians)),(float)(9.81*Math.cos(radians))};
    }
    @Test public void gyroUsesDeviceCoordinatesAndSubtractsDrift(){
        assertTrue(push(TYPE_GYROSCOPE,0,1,-2,3));velocity(1,-2,3);
        assertTrue(push(TYPE_GYROSCOPE_UNCALIBRATED,20,1.1f,-2.2f,3.3f,.1f,-.2f,.3f));
        velocity(1,-2,3);
        assertFalse(push(TYPE_GYROSCOPE_UNCALIBRATED,40,1,2,3));
        assertFalse(push(TYPE_GYROSCOPE_UNCALIBRATED,60,1,2,3,0,Float.NaN,0));
    }
    @Test public void quaternionReturnsBodyAxisEvenWhenFacingAnotherCompassDirection(){
        // Rotate the watch around its local X after a 90-degree world Z turn.
        float c=(float)Math.cos(.03),s=(float)Math.sin(.03);
        assertFalse(push(TYPE_ROTATION_VECTOR,5,0,0,1,1));
        assertTrue(push(TYPE_ROTATION_VECTOR,25,s,s,c,c,Float.NaN));velocity(3,0,0);
        assertTrue(push(TYPE_ROTATION_VECTOR,65,0,0,1,1));velocity(-1.5f,0,0);
    }
    @Test public void threeComponentAndSignFlippedQuaternionsUseTheShortArc(){
        assertFalse(push(TYPE_GAME_ROTATION_VECTOR,0,0,0,0));
        assertTrue(push(TYPE_GAME_ROTATION_VECTOR,20,0,(float)Math.sin(-.02),0));velocity(0,-2,0);
        sample.reset();
        assertFalse(push(TYPE_GAME_ROTATION_VECTOR,0,qx(Math.PI-.02)));
        float[] opposite=qx(Math.PI+.02);
        for(int i=0;i<4;i++)opposite[i]=-opposite[i];
        assertTrue(push(TYPE_GAME_ROTATION_VECTOR,20,opposite));velocity(2,0,0);
        assertTrue(push(TYPE_GAME_ROTATION_VECTOR,40,qx(Math.PI+.02)));velocity(0,0,0);
    }
    @Test public void tiltAndGyroAgreeOnPositiveAndNegativeTurns(){
        assertFalse(push(TYPE_GRAVITY,0,down(0)));
        assertTrue(push(TYPE_GRAVITY,20,down(.04)));velocity(2,0,0);
        assertTrue(push(TYPE_GRAVITY,40,down(0)));velocity(-2,0,0);
        assertTrue(push(TYPE_GRAVITY,60,(float)-Math.sin(.06),0,(float)Math.cos(.06)));
        velocity(0,3,0);
    }
    @Test public void accelerationFiltersNoiseRejectsImpulsesAndRebases(){
        assertFalse(push(TYPE_ACCELEROMETER,0,down(0)));
        assertTrue(push(TYPE_ACCELEROMETER,20,down(.02)));
        assertTrue(out[0]>0&&out[0]<.6f);
        assertFalse(push(TYPE_ACCELEROMETER,40,0,6,15));
        assertFalse(push(TYPE_ACCELEROMETER,60,down(.4)));
        assertTrue(push(TYPE_ACCELEROMETER,80,down(.4)));velocity(0,0,0);
        assertFalse(push(TYPE_ACCELEROMETER,100,0,0,0));
        assertFalse(push(TYPE_ACCELEROMETER,120,down(0)));
        assertFalse(push(TYPE_ACCELEROMETER,140,9.81f,0,0));
    }
    @Test public void sampledAccelerometerPreservesDeliberateOutAndBackAngle(){
        assertFalse(push(TYPE_ACCELEROMETER,0,down(0)));
        double position=0,peak=0;
        for(int i=1;i<=40;i++){
            double angle=.05*Math.max(0,Math.min(i,24-i));
            assertTrue(push(TYPE_ACCELEROMETER,i*20L,down(angle)));
            position+=out[0]*.02;peak=Math.max(peak,position);
        }
        assertTrue(peak>.5&&peak<=.6);assertEquals(0,position,.005);
    }
    @Test public void discontinuitiesAndSourceChangesCannotBridgeTwoDifferentPoses(){
        assertFalse(push(TYPE_GAME_ROTATION_VECTOR,0,qx(0)));
        assertFalse(push(TYPE_GAME_ROTATION_VECTOR,181,qx(.9)));
        assertTrue(push(TYPE_GAME_ROTATION_VECTOR,201,qx(.9)));velocity(0,0,0);
        assertFalse(push(TYPE_GAME_ROTATION_VECTOR,190,qx(-1)));
        assertFalse(push(TYPE_GAME_ROTATION_VECTOR,220,qx(.2)));
        assertFalse(push(TYPE_GRAVITY,240,down(.8)));
        assertFalse(push(TYPE_ACCELEROMETER,260,down(-.6)));
        assertFalse(push(TYPE_ROTATION_VECTOR,280,qx(-.6)));
        sample.reset();assertFalse(push(TYPE_ROTATION_VECTOR,300,qx(.9)));
    }
    @Test public void malformedDataNeverSuppliesVelocity(){
        assertFalse(push(TYPE_ROTATION_VECTOR,1,0,0,0,0));
        assertFalse(push(TYPE_ROTATION_VECTOR,2,0,0,0,Float.POSITIVE_INFINITY));
        assertFalse(push(TYPE_GRAVITY,3,0,Float.NaN,1));
        assertFalse(push(TYPE_GYROSCOPE,4,0,0,Float.NaN));
        assertFalse(push(TYPE_GYROSCOPE,5,0,0));
        assertFalse(push(TYPE_GYROSCOPE,-1,0,0,0));
        assertFalse(push(TYPE_LIGHT,6,0,0,0));
        assertFalse(sample.update(TYPE_GRAVITY,1,null,out));
        assertFalse(sample.update(TYPE_GRAVITY,2,down(0),new float[2]));
        assertTrue(push(TYPE_GYROSCOPE,50,1,2,3));
        assertFalse(push(TYPE_GYROSCOPE,50,4,5,6));
    }
}
