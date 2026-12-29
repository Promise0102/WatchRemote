package cn.qingbo.remote;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.ScrollView;

/** A settings list with one-level navigation in either horizontal direction. */
@SuppressLint("ViewConstructor")
final class SwipeBackScrollView extends ScrollView {
    private static final int IDLE=0, TRACKING=1, VERTICAL=2, SLIDING=3, CANCELLED=4;
    private final Runnable goBack;
    private final int slop;
    private final float density;
    private final Paint hint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float startX,startY,offset;
    private int state;

    SwipeBackScrollView(Context context,Runnable goBack) {
        super(context);
        this.goBack=goBack;
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        density=getResources().getDisplayMetrics().density;
        hint.setStrokeWidth(2.2f*density);
        hint.setStrokeCap(Paint.Cap.ROUND);
        hint.setColor(Ui.BLUE);
    }
    private float distance(){
        return Math.max(3f*slop,Math.min(88*density,getWidth()*.23f));
    }
    private void cancelChild(MotionEvent event){
        MotionEvent cancel=MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }
    private void clear(int next){
        state=next;
        if(offset!=0){offset=0;invalidate();}
    }
    @Override protected void onDetachedFromWindow(){
        clear(IDLE);
        super.onDetachedFromWindow();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            clear(TRACKING);
            startX=event.getX();startY=event.getY();
            super.dispatchTouchEvent(event);
            return true;
        }
        if(state==IDLE||state==CANCELLED)return true;
        if(action==MotionEvent.ACTION_CANCEL||event.getPointerCount()!=1
                ||action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_POINTER_UP){
            if(state!=SLIDING)cancelChild(event);
            clear(CANCELLED);
            return true;
        }
        float dx=event.getX()-startX,dy=event.getY()-startY;
        float ax=Math.abs(dx),ay=Math.abs(dy);
        if(state==TRACKING&&Math.max(ax,ay)>slop){
            if(ax>ay*1.45f){
                // Cancel the pressed row before consuming the rest of the gesture.
                // This also covers quick flicks delivered as just DOWN and UP.
                cancelChild(event);
                state=SLIDING;
            } else state=VERTICAL;
        }
        if(state==SLIDING){
            if(action==MotionEvent.ACTION_UP){
                boolean commit=ax>=distance()&&ax>ay*1.45f;
                clear(IDLE);
                if(commit&&isAttachedToWindow())goBack.run();
            } else {
                offset=dx;invalidate();
            }
            return true;
        }
        if(action==MotionEvent.ACTION_UP)state=IDLE;
        return super.dispatchTouchEvent(event);
    }
    @Override protected void dispatchDraw(Canvas canvas) {
        if(offset==0){super.dispatchDraw(canvas);return;}
        float fraction=Math.min(1f,Math.abs(offset)/distance());
        float side=Math.signum(offset);
        int save=canvas.save();
        canvas.translate(side*fraction*22*density,0);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
        float x=getScrollX()+(side>0?10*density:getWidth()-10*density);
        float y=getScrollY()+getHeight()/2f;
        hint.setAlpha(Math.round(255*fraction));
        canvas.drawLine(x,y,x+side*5*density,y-5*density,hint);
        canvas.drawLine(x,y,x+side*5*density,y+5*density,hint);
    }
}
