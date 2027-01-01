package cn.qingbo.remote;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import static cn.qingbo.remote.PadLogic.*;

/** The ring is drawn in one radial pass. Its idle state schedules no animation frames. */
final class HaloPainter {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
    private final Symbol.Pen pen=new Symbol.Pen();
    private final RectF oval=new RectF();
    private final Path heart=new Path();
    private static final float[] MARKS={0,.20f,.32f,.43f,.54f,.63f,.72f,.82f,.94f,1};
    private final RadialGradient night=new RadialGradient(0,0,76,
            new int[]{0xff010510,0xff020b25,0xff052469,0xff094bc1,0xff0869ff,0xff075afa,0xff073ab6,0xff02195a,0xff010517,0x00000000},
            MARKS,Shader.TileMode.CLAMP);
    private final RadialGradient day=new RadialGradient(0,0,76,
            new int[]{0xfff3f7ff,0xffe9f1ff,0xffc8ddff,0xff7eaaff,0xff367dff,0xff1b6aff,0xff4d8dff,0xffa0c6ff,0xffe5efff,0x00f4f5fa},
            MARKS,Shader.TileMode.CLAMP);
    private static final int[] ACTIONS={PREV,RIGHT,NEXT,LEFT};
    boolean light,round,quick,online,busy,auto,lock;
    int mode,slot=1,sec,held=NONE,flash=NONE;
    float progress,shiftX,shiftY,pulse;
    String message;
    boolean error,liked;
    int foreground(){return light?0xff13141b:0xfff8f9ff;}
    private int soft(){return light?0xff5c6370:0xffaab3c7;}
    private int accent(){return light?0xff0758ca:0xff5fafff;}
    private void fill(int color){p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(color);}
    private void text(Canvas c,String s,float x,float y,float size,int color,Typeface f){
        fill(color);p.setTypeface(f);p.setTextSize(size);p.setTextAlign(Paint.Align.CENTER);
        c.drawText(s,x,y-(p.ascent()+p.descent())*.5f,p);
    }
    private void dot(Canvas c,float x,float y,float radius,int color){fill(color);c.drawCircle(x,y,radius,p);}
    void draw(Canvas c,int height){
        int save=c.save();int bg=light?0xfff3f5fa:0xff000000;
        fill(bg);if(round)c.drawCircle(100,100,100,p);else c.drawRect(0,0,200,height,p);
        float cy=height/2f;
        if(lock) {
            pen.icon(c,Symbol.LOCK,100,cy-25,37,accent());
            text(c,"防误触已开启",100,cy+13,15,foreground(),Ui.BOLD);
            text(c,"长按屏幕解锁",100,cy+35,12,soft(),Ui.NORMAL);
        }else if(quick){
            panel(c,cy,height);
        }else{
            float margin=round?22:height>225?25:22;
            float x=round?66:29;
            pen.icon(c,Symbol.PHONE,x-5.7f,margin,round?10:13.4f,online?accent():soft());
            text(c,String.valueOf(slot),x+5.3f,margin,round?9.3f:11.2f,foreground(),Ui.BOLD);
            if(round)pen.icon(c,mode==Wire.BOOK?Symbol.BOOK:Symbol.CAMERA,100,margin+1,15,soft());
            else {
                pen.icon(c,mode==Wire.BOOK?Symbol.BOOK:Symbol.CAMERA,85,margin,13.8f,soft());
                text(c,Ui.mode(mode),108,margin,11.7f,soft(),Ui.MEDIUM);
            }
            float menuX=round?138:165,menuY=round?23.5f:margin;
            boolean menuDown=held==MORE;
            dot(c,menuX,menuY,round?13.5f:18f,menuDown?Ui.BLUE:light?0xffdce9ff:0xff132745);
            pen.icon(c,Symbol.DOTS,menuX,menuY,round?17:21,menuDown?Ui.WHITE:accent());
            int body=c.save();
            c.translate(100,cy);
            float size=round?.865f:Math.min(1f,verticalPoint(height,false)/72f);
            c.scale(size,size);
            int moving=c.save();
            c.translate(shiftX,shiftY);
            float breathe=1f+pulse*.062f-(held==PRIMARY?.068f:0);
            c.scale(breathe,breathe);
            fill(0xffffffff);p.setShader(light?day:night);p.setAlpha(online?255:174);
            c.drawCircle(0,0,76,p);p.setShader(null);p.setAlpha(255);
            if(pulse>0) {
                fill(Ui.alpha(light?0xff115cfa:0xff95dfff,(int)(92*pulse)));
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.5f*pulse+.4f);
                c.drawCircle(0,0,48+26*(1-pulse),p);
            }
            if(!online)pen.icon(c,Symbol.LINK,0,0,23,foreground());
            else if(liked){drawHeart(c);}
            else if(busy){dot(c,0,0,2.8f,0xb3ffffff);}
            else if(auto)text(c,sec+"s",0,0,14.3f,foreground(),Ui.BOLD);
            c.restoreToCount(moving);
            if(auto){
                fill(accent());p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);
                oval.set(-76,-76,76,76);c.drawArc(oval,-90,progress*360,false,p);
            }
            for(int i=0;i<4;i++){
                boolean on=held==ACTIONS[i]||flash==ACTIONS[i]&&pulse>0;
                float yy=(i%2==0)?-verticalPoint(height,round)/size:-81f;
                int dotColor=on?accent():soft();
                dot(c,0,yy-(on?3:0),on?2:1.36f,dotColor);
                dot(c,-3.5f,yy+4,1,Ui.alpha(dotColor,171));
                dot(c,3.5f,yy+4,1,Ui.alpha(dotColor,171));
                c.rotate(90);
            }
            c.restoreToCount(body);
            float bottom=height-(round?15:height>225?20:15);
            if(message!=null&&!message.isEmpty()){
                String shown=message.length()>12?message.substring(0,11)+"…":message;
                text(c,shown,100,bottom,round&&shown.length()>8?9.1f:11.3f,
                    error?(light?0xffb94124:0xffffae9c):foreground(),Ui.MEDIUM);
            }else if(!online){
                text(c,"连接手机 "+slot,100,bottom,11.6f,foreground(),Ui.MEDIUM);
            }else {
                pen.icon(c,auto?Symbol.STOP:Symbol.TIMER,round?78:74,bottom,13.3f,auto?accent():soft());
                text(c,(auto?"停止 ":"自动 ")+sec+"s",110,bottom,10.7f,auto?accent():soft(),Ui.MEDIUM);
            }
        }
        c.restoreToCount(save);
    }
    private void panel(Canvas c,float cy,int height) {
        int[] positions={PREV,RIGHT,NEXT,LEFT,PRIMARY};
        float radius=round?68:72;
        for(int i=0;i<positions.length;i++){
            float x=i==1?100+radius:i==3?100-radius:100;
            float y=i==0?cy-radius:i==2?cy+radius:cy;
            int kind=i==0?Symbol.PLUS:i==1?Symbol.GEAR:i==2?Symbol.MINUS:i==3?0:Symbol.BACK;
            boolean press=held==positions[i];
            dot(c,x,y,(i==4?32:22)*(press?.9f:1),press?Ui.BLUE:(light?0xffffffff:i==4?0xff202126:0xff14151a));
            if(kind!=0)pen.icon(c,kind,x,y,i==4?26:18,press?0xffffffff:foreground());
            else {
                fill(0xffffffff);c.save();c.translate(x,y);c.scale(.17f,.17f);p.setShader(night);c.drawCircle(0,0,76,p);c.restore();
            }
        }
        if(!round&&height>222) {
            text(c,"控制面板",100,17,11.3f,soft(),Ui.MEDIUM);
            text(c,message==null?"点蓝环返回触控":message,100,height-18,11.1f,error?0xfff07453:soft(),Ui.MEDIUM);
        } else if(message!=null) {
            fill(light?0xf4ffffff:0xf426292f);c.drawRoundRect(40,cy+30,160,cy+51,10,10,p);
            text(c,message,100,cy+40,10.3f,foreground(),Ui.MEDIUM);
        }
    }
    private void drawHeart(Canvas c){
        heart.rewind();heart.moveTo(0,11);heart.cubicTo(-21,-2,-11,-17,0,-7);
        heart.cubicTo(11,-17,21,-2,0,11);heart.close();fill(0xffff496b);c.drawPath(heart,p);
    }
}
