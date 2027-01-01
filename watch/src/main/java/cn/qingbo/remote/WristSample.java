package cn.qingbo.remote;

import static android.hardware.Sensor.*;

/** Converts one sensor stream to angular velocity in device axes, in radians per second. */
final class WristSample {
    private static final long MAX_GAP_NS=180_000_000L;
    private int source;
    private long last=-1;
    private double px,py,pz,pw;

    void reset(){
        source=0;last=-1;
        px=py=pz=pw=0;
    }
    private boolean invalid(){reset();return false;}

    /** A false result supplies no velocity. The first orientation sample establishes a baseline. */
    boolean update(int sensorType,long timestampNanos,float[] values,float[] out){
        if(timestampNanos<0||values==null||values.length<3||out==null||out.length<3)return invalid();
        if(source!=sensorType)reset();
        if(timestampNanos<=last)return invalid();
        long gap=last<0?0:timestampNanos-last;
        if(gap>MAX_GAP_NS)gap=0;
        source=sensorType;last=timestampNanos;
        double x=values[0],y=values[1],z=values[2];
        if(!Double.isFinite(x+y+z))return invalid();
        switch(sensorType){
            case TYPE_GYROSCOPE_UNCALIBRATED:
                if(values.length<6)return invalid();
                x-=values[3];y-=values[4];z-=values[5];
                return emit(x,y,z,out);
            case TYPE_GYROSCOPE:
                return emit(x,y,z,out);
            case TYPE_GAME_ROTATION_VECTOR:
            case TYPE_ROTATION_VECTOR:
                // Some drivers supply only the vector part of the unit quaternion.
                double w=values.length>=4?values[3]:Math.sqrt(Math.max(0,1-x*x-y*y-z*z));
                return orientation(x,y,z,w,gap*1e-9,out);
            case TYPE_GRAVITY:
            case TYPE_ACCELEROMETER:
                return tilt(x,y,z,gap*1e-9,out);
            default:return invalid();
        }
    }

    private boolean orientation(double x,double y,double z,double w,double dt,float[] out){
        double norm=Math.sqrt(x*x+y*y+z*z+w*w);
        if(!Double.isFinite(norm)||norm<1e-6)return invalid();
        x/=norm;y/=norm;z/=norm;w/=norm;
        // conjugate(previous) * current gives the relative rotation in watch coordinates.
        double a=pw*x-px*w-py*z+pz*y;
        double b=pw*y-py*w-pz*x+px*z;
        double c=pw*z-pz*w-px*y+py*x;
        double d=pw*w+px*x+py*y+pz*z;
        px=x;py=y;pz=z;pw=w;
        if(dt==0)return false;
        // q and -q represent the same orientation. Take the shorter arc across sign flips.
        double sine=Math.sqrt(a*a+b*b+c*c);
        double rate=sine<1e-9?2/dt:2*Math.atan2(sine,Math.abs(d))/(sine*dt);
        if(d<0)rate=-rate;
        return emit(a*rate,b*rate,c*rate,out);
    }

    private boolean tilt(double x,double y,double z,double dt,float[] out){
        double norm=Math.sqrt(x*x+y*y+z*z);
        boolean raw=source==TYPE_ACCELEROMETER;
        // An accelerometer also measures linear motion. Reject strong impulses / free fall.
        if(norm<1e-6||(raw&&(norm<7.4||norm>12.2)))return invalid();
        x/=norm;y/=norm;z/=norm;
        if(dt==0){px=x;py=y;pz=z;return false;}
        if(x*px+y*py+z*pz<.5)return invalid();
        if(raw){
            double alpha=dt/(.035+dt);
            x=px+alpha*(x-px);y=py+alpha*(y-py);z=pz+alpha*(z-pz);
            norm=Math.sqrt(x*x+y*y+z*z);
            x/=norm;y/=norm;z/=norm;
        }
        // Gravity moves opposite to the device. Rotation about gravity itself is unobservable.
        double a=y*pz-z*py,b=z*px-x*pz,c=x*py-y*px;
        double d=x*px+y*py+z*pz;
        px=x;py=y;pz=z;
        double sine=Math.sqrt(a*a+b*b+c*c);
        double rate=sine<1e-9?1/dt:Math.atan2(sine,d)/(sine*dt);
        return emit(a*rate,b*rate,c*rate,out);
    }

    private boolean emit(double x,double y,double z,float[] out){
        if(!Float.isFinite((float)x)||!Float.isFinite((float)y)||!Float.isFinite((float)z))return invalid();
        out[0]=(float)x;out[1]=(float)y;out[2]=(float)z;
        return true;
    }
}
