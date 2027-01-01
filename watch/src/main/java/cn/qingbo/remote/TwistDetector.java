package cn.qingbo.remote;

/** Integrate a short rotation and its return in the device frame, never just the peak speed. */
final class TwistDetector {
    static final int AUTO=0, X=1, Y=2, Z=3;
    static final int LOW=0, NORMAL=1, HIGH=2;
    private static final float[] MIN_ANGLE={.46f,.31f,.175f}; // radians
    private static final long MS=1_000_000L;
    private int axis=AUTO, sensitivity=NORMAL;
    private long last, quietSince, start, cooldownUntil;
    private float x,y,z,peak;
    private int direction;
    private boolean moving;

    TwistDetector(){reset();}
    void configure(int selectedAxis,int level){
        axis=selectedAxis>=AUTO&&selectedAxis<=Z?selectedAxis:AUTO;
        sensitivity=level>=LOW&&level<=HIGH?level:NORMAL;
        reset();
    }
    void reset(){
        last=quietSince=-1;
        cooldownUntil=0;
        clearMotion();
    }
    private void clearMotion(){
        moving=false;
        x=y=z=peak=0;
        direction=0;
    }
    private void finish(long now,long delayMs){
        clearMotion();
        quietSince=-1;
        cooldownUntil=now+delayMs*MS;
    }
    float progress(){return Math.min(1f,peak/MIN_ANGLE[sensitivity]);}
    private static float largest(float a,float b,float c){
        float d=Math.abs(a)>=Math.abs(b)?a:b;
        return Math.abs(d)>=Math.abs(c)?d:c;
    }

    /** Positive means next. A new gesture requires a short rest, including after a sensor gap. */
    int update(long time,float vx,float vy,float vz){
        if(time<0||!Float.isFinite(vx)||!Float.isFinite(vy)||!Float.isFinite(vz)){
            reset();return 0;
        }
        long dt=time-last;
        float norm2=vx*vx+vy*vy+vz*vz;
        float quietRate=sensitivity==HIGH?.40f:.55f;
        boolean quiet=norm2<quietRate*quietRate;
        if(last<0||dt<=0||dt>180*MS){
            clearMotion();quietSince=quiet?time:-1;last=time;
            return 0;
        }
        last=time;
        if(norm2>14f*14f){finish(time,250);return 0;}
        if(!moving){
            if(quiet){
                if(quietSince<0)quietSince=time;
                return 0;
            }
            if(quietSince<0||time-quietSince<150*MS||time<cooldownUntil){
                quietSince=-1;return 0;
            }
            start=time;moving=true;
        }
        if(time-start>1050*MS){finish(time,180);return 0;}
        if(axis!=AUTO){
            float primary=axis==X?vx:axis==Y?vy:vz;
            if(norm2-primary*primary>5.5f*5.5f){finish(time,250);return 0;}
            vx=primary;vy=vz=0;
        }
        float seconds=dt*1e-9f;
        x+=vx*seconds;y+=vy*seconds;z+=vz*seconds;
        float angle=(float)Math.sqrt(x*x+y*y+z*z);
        if(angle>1.7f){finish(time,250);return 0;}
        if(angle>peak){
            peak=angle;
            // Lock the sign once the excursion is large enough, so a slightly
            // oblique return cannot flip it between two nearly equal axes.
            if(direction==0&&peak>=MIN_ANGLE[sensitivity])direction=largest(x,y,z)>0?1:-1;
        }
        // Count a return only after a real outward excursion. The displacement
        // magnitude also covers oblique turns where no single axis dominates.
        if(peak>=MIN_ANGLE[sensitivity]&&angle<=peak*.48f&&time-start>=95*MS){
            int result=direction;
            finish(time,800);
            return result;
        }
        // A minor jolt must not prevent the next deliberate movement.
        if(quiet&&angle<.13f){
            clearMotion();quietSince=time;
        }
        return 0;
    }
}
