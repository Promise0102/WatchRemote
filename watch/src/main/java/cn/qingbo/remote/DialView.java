package cn.qingbo.remote;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import static cn.qingbo.remote.PadLogic.*;

@SuppressLint("ViewConstructor")
final class DialView extends ViewGroup {
    private final WatchActivity owner;
    private final WatchLink link;
    private final HaloPainter face=new HaloPainter();
    private final Button[] targets=new Button[9];
    private int[][] boxes;
    private int w,logicalH,offsetX,offsetY,downKey=NONE,downMode,downPhone;
    private float sx,sy,x0,y0;
    private long start,firstUp=-1,animationAt=-1;
    private boolean cancelled,dragging,quick,firstOnline,secondDown,stoppedAtTouch,fingerDown;
    private long suppressCenterUntil;
    private final Runnable clear=()->{face.message=null;face.liked=false;invalidate();};
    private final Runnable single=this::deliverSingle;
    private void deliverSingle(){
        firstUp=-1;
        if(isShown() && owner.dialVisible() && !owner.locked && !quick
                && link.mode==Wire.VIDEO && link.slot()==downPhone && link.online()==firstOnline) pressButton(PRIMARY);
    }
    private final Runnable hold=this::heldLong;
    private void heldLong(){
        if(cancelled||dragging||!owner.dialVisible())return;
        cancelled=true;face.held=NONE;cancelTap();resetDrag();
        if(owner.locked){owner.locked=false;updateLabels();owner.feedback("已解锁",false,true);owner.redraw();}
        else if(downKey==MORE&&!quick)pressButton(MORE);
        else if(downKey==AUTO&&!quick)owner.showPage(WatchActivity.SPEED);
        else if((downKey==MODE||downKey==PHONE)&&!quick)owner.showPage(WatchActivity.CONNECT);
        else togglePanel();
    }
    DialView(WatchActivity owner,WatchLink link){
        super(owner);this.owner=owner;this.link=link;
        setWillNotDraw(false);
        if(android.os.Build.VERSION.SDK_INT<28)setLayerType(LAYER_TYPE_SOFTWARE,null);
        for(int i=0;i<targets.length;i++) {
            final int id=i;
            Button b=new Button(owner,null,0);
            b.setPadding(0,0,0,0);b.setBackground(null);b.setStateListAnimator(null);
            b.setMinHeight(0);b.setMinWidth(0);b.setMinimumHeight(0);b.setMinimumWidth(0);
            b.setHapticFeedbackEnabled(false);b.setSoundEffectsEnabled(false);
            b.setOnClickListener(v->pressButton(id));
            b.setOnLongClickListener(v->{
                if(owner.locked)return true;
                if(id==MORE&&!quick)pressButton(MORE);
                else if(id==AUTO)owner.showPage(WatchActivity.SPEED);
                else if(id==MODE||id==PHONE)owner.showPage(WatchActivity.CONNECT);
                else togglePanel();
                return true;
            });
            targets[i]=b;addView(b);
        }
        setOnLongClickListener(v->{if(owner.locked){owner.locked=false;updateLabels();owner.redraw();}else togglePanel();return true;});
        updateLabels();
    }
    boolean panel(){return quick;}
    private boolean menuTouch(){return !quick&&downKey==MORE&&!owner.locked;}
    void targetChanged(){
        // A local menu tap is independent of the remote phone and mode.
        if(!fingerDown||cancelled||dragging||!menuTouch())cancelAll();
        else cancelTap();
    }
    boolean touchPending(){return fingerDown||firstUp>=0;}
    void togglePanel(){
        cancelAll();quick=!quick;face.quick=quick;
        if(quick)link.stopAuto(false);
        face.message=null;face.liked=false;
        updateLabels();requestLayout();owner.panelChanged();
    }
    void closePanel(){
        cancelAll();
        if(quick){quick=false;face.quick=false;updateLabels();requestLayout();}
    }
    void updateLabels() {
        String suffix=link.mode==Wire.BOOK?"页":"条";
        String[] words=quick? new String[]{"","增加音量","让手机返回","减小音量","","","","返回蓝环","更多设置"}:
                new String[]{"切换视频与小说","上一"+suffix,link.mode==Wire.BOOK?"下一页":"播放或暂停","下一"+suffix,
                        !link.online()?"连接手机":link.auto()?"停止自动":"每"+link.interval()+"秒切换，长按调速",
                        "更多设置","当前手机 "+link.slot()+"，点按切换",
                        link.mode==Wire.BOOK?"上一页":"向右滑",link.mode==Wire.BOOK?"下一页":"向左滑"};
        for(int i=0;i<targets.length;i++){
            targets[i].setContentDescription(words[i]);
            targets[i].setVisibility(words[i].isEmpty()?INVISIBLE:VISIBLE);
            targets[i].setImportantForAccessibility(owner.locked?IMPORTANT_FOR_ACCESSIBILITY_NO:IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
        setContentDescription(owner.locked?"防误触已开启，长按解锁":null);
        invalidate();
    }
    void tell(String message,boolean bad){
        face.message=message;face.error=bad;face.liked="已双击".equals(message);
        removeCallbacks(clear);postDelayed(clear,bad?1600:890);
        if(!bad)animateRing(face.flash);else invalidate();
    }
    private void animateRing(int key){
        face.flash=key;animationAt=ValueAnimator.areAnimatorsEnabled()?SystemClock.uptimeMillis():-1;invalidate();
    }
    @Override protected void onDetachedFromWindow(){cancelAll();removeCallbacks(clear);face.message=null;face.liked=false;super.onDetachedFromWindow();}
    void cancelAll(){cancelTap();removeCallbacks(hold);cancelled=true;fingerDown=false;face.held=NONE;resetDrag();}
    private void cancelTap(){removeCallbacks(single);firstUp=-1;secondDown=false;}
    private void resetDrag(){face.shiftX=face.shiftY=0;dragging=false;invalidate();}
    private int px(int n){return Math.round(n*w/200f);}
    @Override protected void onMeasure(int ws,int hs){
        int width=MeasureSpec.getSize(ws),height=MeasureSpec.getSize(hs);
        setMeasuredDimension(width,height);w=Math.max(1,Math.min(width,height));
        logicalH=owner.roundScreen()?200:Math.max(200,Math.min(280,Math.round(height*200f/w)));
        offsetX=(width-w)/2;offsetY=(height-px(logicalH))/2;
        boxes=zones(logicalH,owner.roundScreen(),quick);
        for(int i=0;i<targets.length;i++){
            int[] r=boxes[i];targets[i].measure(MeasureSpec.makeMeasureSpec(px(r[2])-px(r[0]),MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(px(r[3])-px(r[1]),MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean ch,int l,int t,int r,int b){
        for(int i=0;i<targets.length;i++){
            int[] z=boxes[i];targets[i].layout(offsetX+px(z[0]),offsetY+px(z[1]),offsetX+px(z[2]),offsetY+px(z[3]));
        }
    }
    @Override protected void onDraw(Canvas canvas) {
        face.round=owner.roundScreen();face.light=owner.light();face.slot=link.slot();face.mode=link.mode;
        face.lock=owner.locked;face.online=link.online();face.quick=quick;face.busy=link.working();
        face.auto=link.auto();face.progress=link.progress();face.sec=link.auto()?link.left():link.interval();
        long elapsed=SystemClock.uptimeMillis()-animationAt;
        face.pulse=animationAt<0?0:Math.max(0f,1f-elapsed/370f);
        if(face.pulse>0)postInvalidateOnAnimation();
        canvas.drawColor(face.light&&!face.round?0xfff3f5fa:Color.BLACK);
        int state=canvas.save();canvas.translate(offsetX,offsetY);canvas.scale(w/200f,w/200f);
        face.draw(canvas,logicalH);canvas.restoreToCount(state);
    }
    private void pressButton(int key){
        if(owner.locked||!owner.dialVisible())return;
        animateRing(key);
        if(quick){
            if(key==PREV)owner.panelVolume(true);
            else if(key==NEXT)owner.panelVolume(false);
            else if(key==PRIMARY)owner.phoneBack();
            else if(key==RIGHT)owner.showPage(WatchActivity.MENU);
            else togglePanel();
        } else {
            // Light the button under the finger. Only side taps reverse the phone gesture.
            owner.pressed(key==LEFT?RIGHT:key==RIGHT?LEFT:key);
        }
    }
    private void tapped(int key,float x,float y,long tick) {
        if(key==NONE)return;
        if(key==AUTO && stoppedAtTouch && !quick){owner.feedback("已停止自动",false,true);return;}
        if(key==PRIMARY&&!quick&&link.mode==Wire.VIDEO&&link.online()){
            if(secondDown && firstOnline && downPhone==link.slot()){
                cancelTap();owner.doubleTap();return;
            }
            cancelTap();firstUp=tick;x0=x;y0=y;firstOnline=link.online();
            postDelayed(single,DOUBLE_MS);
        }else{cancelTap();pressButton(key);}
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if(boxes==null)return false;
        int what=e.getActionMasked();
        if(what==MotionEvent.ACTION_DOWN)fingerDown=true;
        if(what==MotionEvent.ACTION_UP||what==MotionEvent.ACTION_CANCEL)fingerDown=false;
        float x=(e.getX()-offsetX)*200/w,y=(e.getY()-offsetY)*200/w;
        if(what==MotionEvent.ACTION_DOWN){
            start=e.getEventTime();sx=x;sy=y;cancelled=false;dragging=false;
            downKey=tap(boxes,x,y,quick);downMode=link.mode;downPhone=link.slot();
            face.held=downKey;
            stoppedAtTouch=false;
            if(!owner.locked && !quick){
                boolean alreadySent=link.timerPending();
                stoppedAtTouch=link.interruptTimer();
                if(alreadySent&&!menuTouch()){
                    suppressCenterUntil=start+DOUBLE_MS;
                    cancelAll();owner.feedback("自动已停止",false,true);return true;
                }
                if(downKey==PRIMARY && start<suppressCenterUntil){cancelAll();return true;}
            }
            if(downKey==PRIMARY && !quick&&!owner.locked&&secondTap(firstUp,start,x,y,x0,y0)){
                secondDown=true;removeCallbacks(single);
            }else cancelTap();
            removeCallbacks(hold);postDelayed(hold,owner.locked?800:HOLD_MS);
            invalidate();return true;
        }
        if(what==MotionEvent.ACTION_CANCEL||what==MotionEvent.ACTION_POINTER_DOWN||e.getPointerCount()>1){
            cancelAll();return true;
        }
        if(cancelled)return true;
        float dx=x-sx,dy=y-sy;
        // Allow a finger covering the dots to settle without turning it into
        // an accidental "previous" swipe. Preserve normal ring swipe thresholds.
        if(Math.hypot(dx,dy)>(menuTouch()?19:10)){
            removeCallbacks(hold);cancelTap();dragging=true;face.held=NONE;
            if(!quick&&!owner.locked&&!menuTouch()){
                face.shiftX=Math.min(14f,Math.max(-14f,dx*.22f));
                face.shiftY=Math.min(14f,Math.max(-14f,dy*.22f));invalidate();
            }
        }
        if(what==MotionEvent.ACTION_UP){
            removeCallbacks(hold);face.held=NONE;boolean dragged=dragging;resetDrag();
            long duration=e.getEventTime()-start;
            if(menuTouch()){
                // A gesture that starts on the local menu can only open it or
                // cancel. Never turn a slip off the button into a phone command.
                if(duration>=0&&(!dragged||tap(boxes,x,y,false)==MORE))pressButton(MORE);
                return true;
            }
            if(owner.locked||!owner.dialVisible()||link.slot()!=downPhone||link.mode!=downMode)return true;
            if(dragged){
                int direction=swipe(dx,dy,duration);
                if(quick){
                    if((direction==LEFT||direction==RIGHT)&&Math.abs(dx)>=46&&Math.abs(dx)>Math.abs(dy)*1.45f)togglePanel();
                }else if(direction!=NONE){
                    animateRing(direction);
                    owner.pressed(direction);
                }
            }else if(duration>=0&&duration<HOLD_MS){
                tapped(downKey,x,y,e.getEventTime());
            }
        }
        return true;
    }
}
