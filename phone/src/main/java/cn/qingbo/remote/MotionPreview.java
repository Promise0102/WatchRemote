package cn.qingbo.remote;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** A precise to-scale trace of the next action on a mock display. */
@SuppressLint("ViewConstructor")
final class MotionPreview extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tip=new Path();
    private final int accent,mode;
    private final Profile profile;
    private final Symbol.Pen pen=new Symbol.Pen();
    private Motion.Stroke stroke;
    private ValueAnimator animation;
    private float phase=.6f;
    private final LinearGradient surface;
    private boolean previous;
    MotionPreview(Context c,Profile p,int mode) {
        super(c);
        this.mode=mode;this.profile=p;this.accent=Ui.accent(mode);
        surface=new LinearGradient(30,0,310,185,new int[]{0xff101619,0xff141c20,0xff132b56},null,Shader.TileMode.CLAMP);
        update();
    }
    void update() {
        stroke=profile.motion(mode).stroke(previous?Wire.Op.PREVIOUS:Wire.Op.NEXT);
        invalidate();
    }
    void reverse() { previous=!previous;update();if(animation!=null)animation.setCurrentPlayTime(0); }
    boolean previous() {return previous;}
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if(ValueAnimator.areAnimatorsEnabled()) {
            animation=ValueAnimator.ofFloat(0,1);animation.setDuration(2050);
            animation.setRepeatCount(ValueAnimator.INFINITE);animation.setInterpolator(new LinearInterpolator());
            animation.addUpdateListener(anim -> {phase=(float)anim.getAnimatedValue();invalidate();});
            animation.start();
        }
    }
    @Override protected void onDetachedFromWindow() {
        if(animation!=null) animation.cancel();
        animation=null;super.onDetachedFromWindow();
    }
    private void fill(int c) {paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(c);}
    private void line(int c,float w) {fill(c);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(w);}
    @Override protected void onDraw(Canvas c) {
        int save=c.save();float scale=getHeight()/188f;float width=getWidth()/scale;
        c.scale(scale,scale);fill(0xffffffff);paint.setShader(surface);
        c.drawRoundRect(0,0,width,188,25,25,paint);
        for(int x=14;x<width-10;x+=13) for(int y=14;y<179;y+=13) {
            fill(Ui.alpha(accent, Math.min(50,(int)(70*x/width))));c.drawCircle(x,y,.68f,paint);
        }
        float cx=width/2f;
        for(int j=0;j<3;j++){
            line(Ui.alpha(accent,33-j*6),1);c.drawCircle(cx,94,73+j*27,paint);
        }
        c.translate(cx-39,14);
        line(0xff697579,1.25f);c.drawRoundRect(-2,-2,80,162,14,14,paint);
        fill(0xff090c0f);c.drawRoundRect(-1,-1,79,161,13,13,paint);
        fill(0xff222d44);c.drawRoundRect(1.5f,1.5f,76.5f,158.5f,11,11,paint);
        fill(0xff0c1115);c.drawCircle(39,7,2,paint);
        line(0xff596366,2);c.drawLine(28,154,50,154,paint);
        if(mode==Wire.BOOK) {
            for (int i=0;i<16;i++) {
                line(0x26ffffff,1.3f);
                c.drawLine(i%5==0?16:9,19+i*8,65-(i%5==4?15:0),19+i*8,paint);
            }
        } else {
            for(int i=0;i<3;i++) {fill(0x28ffffff);c.drawCircle(67,86+i*14,4.4f,paint);}
            line(0x23ffffff,2.7f);c.drawLine(10,129,30,129,paint);c.drawLine(10,136,51,136,paint);
            c.drawLine(10,142,42,142,paint);
        }
        float x=stroke.x1*78,y=stroke.y1*160,dx=(stroke.x2-stroke.x1)*78,dy=(stroke.y2-stroke.y1)*160;
        if(!stroke.tap()){
            line(Ui.alpha(accent,120),2.4f); c.drawLine(x,y,x+dx,y+dy,paint);
            int q=c.save();c.translate(x+dx,y+dy);c.rotate((float)Math.toDegrees(Math.atan2(dy,dx)));
            line(accent,2.3f);tip.rewind();tip.moveTo(-6,-4.8f);tip.lineTo(0,0);tip.lineTo(-6,4.8f);c.drawPath(tip,paint);
            c.restoreToCount(q);
        }
        float f=Math.min(1f,phase*1.45f);f=f*f*(3-2*f);
        float px=x+f*dx,py=y+f*dy;
        line(accent,2);c.drawCircle(x,y,3.7f,paint);
        if(!stroke.tap()){line(accent,2.6f);c.drawLine(x,y,px,py,paint);}
        fill(Ui.alpha(accent,65));c.drawCircle(px,py,stroke.tap()?6+13*phase:10,paint);
        fill(accent);c.drawCircle(px,py,4.6f,paint);
        c.restoreToCount(save);
    }
}
