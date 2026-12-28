package cn.qingbo.remote;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import java.util.Locale;
import java.util.Random;
import static cn.qingbo.remote.Ui.*;

@SuppressLint("ViewConstructor")
final class PracticeSurface extends View {
    static final int PAGES=5;
    private static final String[] LAND={"山湖入暮","深蓝港湾","初夏林海","月下潮汐","破晓山谷"};
    private static final int[][] SKY={
            {0xff142133,0xff835574,0xffffa477,0xffffe4a9,0xff392434},
            {0xff081530,0xff31557a,0xff77c9cf,0xffdaf9fa,0xff132942},
            {0xff09272c,0xff32746d,0xffa0d19f,0xffffefc1,0xff103c36},
            {0xff0c0b2b,0xff434080,0xffb89ee4,0xfff6e8ff,0xff222049},
            {0xff3d2438,0xffba5f55,0xffffc38d,0xffffedc6,0xff4d2731}
    };
    private static final String[] PART={"投递","逆流","回音","灯塔","归航"};
    private static final String[] STORY={
            "　　潮水退到石阶的第七级时，许澄发现信箱里多了一枚贝壳。壳口塞着一卷纸，落款是明天。\n\n　　她沿着海堤走到尽头。守塔人正把一盏旧灯放上窗台。风把他的话吹得很远。\n\n　　“等到天黑，再拆那封信。”",
            "　　傍晚六点，海流忽然换了方向。渔船依次回港，只有一条蓝色的小船逆着它们驶向外海。\n\n　　许澄认得船身上那颗白色的星星。那是她九岁那年，和父亲一起画上去的。\n\n　　好多年了，油漆居然还没褪色。",
            "　　纸卷里只有一张航线图。她把它举到灯下，细密的针孔透出一条发亮的路。\n\n　　收音机里传来三声短促的敲击。停了一会儿，又响了两声。\n\n　　她伸出手，在玻璃窗上轻轻敲了三下。",
            "　　旧灯亮了。从窗外看去，海面浮着数不清的光点，缓慢地聚成一座小岛的轮廓。\n\n　　守塔人推开门，说岛上的人每年只寄一次信。他从衣袋里取出一支笔，放在她手心。\n\n　　“趁现在，写封回信吧。”",
            "　　黎明前，蓝色的小船靠了岸。甲板上放着一只湿漉漉的邮袋，里面装满来自不同年份的夏天。\n\n　　许澄把信放进去，在信封正面写下一个熟悉的地址。\n\n　　潮水涨到第七级石阶，远处有人朝她挥了挥手。"
    };
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint body=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Symbol.Pen pen=new Symbol.Pen();
    private final int mode;
    private final float d;
    private int top,bottom;
    private Bitmap scene;
    private StaticLayout pageText;
    private ValueAnimator loop;
    private float time;
    int index;
    boolean paused;
    boolean profile;
    private long heartTime=-1;
    private final Path heart=new Path();
    void simulateLike(){heartTime=android.os.SystemClock.uptimeMillis();invalidate();}
    void showProfile(boolean show){profile=show;invalidate();}
    PracticeSurface(Context c,int mode) {super(c);this.mode=mode;this.d=getResources().getDisplayMetrics().density;}
    void insets(int top,int bottom){this.top=top;this.bottom=bottom;pageText=null;invalidate();}
    @Override public boolean performClick(){return super.performClick();}
    void toggle(){paused=!paused;if(loop!=null){if(paused)loop.pause();else loop.resume();}invalidate();}
    void advance(boolean next) {
        profile=false;heartTime=-1;
        index=(index+(next?1:PAGES-1))%PAGES;scene=null;pageText=null;
        if(paused)toggle();
        if(loop!=null)loop.setCurrentPlayTime(0);
        if(ValueAnimator.areAnimatorsEnabled()) {
            setAlpha(.6f);animate().alpha(1).setDuration(240).start();
        }
        invalidate();
    }
    void resumeDrawing() {
        if(mode!=Wire.VIDEO || !ValueAnimator.areAnimatorsEnabled() || loop!=null)return;
        loop=ValueAnimator.ofFloat(0,1);loop.setDuration(12000);loop.setRepeatCount(ValueAnimator.INFINITE);
        loop.setInterpolator(new android.view.animation.LinearInterpolator());
        loop.addUpdateListener(a->{time=(float)a.getAnimatedValue();invalidate();});loop.start();
        if(paused)loop.pause();
    }
    void stopDrawing(){if(loop!=null)loop.cancel();loop=null;}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){scene=null;pageText=null;}
    private void ink(int c){p.setStyle(Paint.Style.FILL);p.setShader(null);p.setColor(c);}
    private void word(Canvas c,String s,float x,float y,float size,int color,Typeface font) {
        ink(color);p.setTypeface(font);p.setTextSize(size);p.setTextAlign(Paint.Align.LEFT);c.drawText(s,x,y,p);
    }
    private void scene(Canvas c,int w,int h) {
        int[] colors=SKY[index];Random r=new Random(225L+1049L*index);
        ink(-1);p.setShader(new LinearGradient(0,0,0,h,new int[]{colors[0],colors[1],colors[2],colors[1],colors[0],0xff070d17},
                new float[]{0,.28f,.49f,.66f,.81f,1},Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);
        float cx=w*(index%2==0?.62f:.38f),cy=h*.38f,radius=Math.min(w*.14f,h*.115f);
        for(int j=0;j<165;j++) {
            float y=r.nextFloat()*.34f;ink(Ui.alpha(0xffffffff,r.nextInt(131)+25));
            c.drawCircle(w*r.nextFloat(),y*h,r.nextFloat()*.85f+.3f,p);
        }
        p.setShader(new RadialGradient(cx,cy,radius*3,Ui.alpha(colors[3],170),Ui.alpha(colors[3],0),Shader.TileMode.CLAMP));
        c.drawCircle(cx,cy,radius*3,p);ink(colors[3]);c.drawCircle(cx,cy,radius,p);
        Path path=new Path();android.animation.ArgbEvaluator mix=new android.animation.ArgbEvaluator();
        for(int layer=0;layer<6;layer++) {
            float f=layer/5f;
            float a=r.nextFloat()*7,b=r.nextFloat()*8;
            path.rewind();path.moveTo(0,h*.57f);
            float last=0;
            for(int x=0;x<=w+2;x+=2) {
                float u=(float)x/w;
                last=.86f*last+.14f*r.nextFloat();
                float height=(float)(Math.sin(u*5+a)*.035+Math.cos(u*13+b)*.012+Math.cos(u*28+a)*.008
                        +Math.sin(u*41+b)*.004+.026*last);
                float ridge=Math.min(.565f,.393f+.028f*layer+height-.035f*Math.abs(2*u-1));
                path.lineTo(x,h*ridge);
            }
            path.lineTo(w,h*.57f);path.close();
            ink((int)mix.evaluate(.18f+.82f*f,colors[2],colors[4]));
            c.drawPath(path,p);
        }
        for(int j=0;j<620;j++) {
            float t=r.nextFloat(),y=h*(.57f+.23f*t),x=cx+(r.nextFloat()-.5f)*w*(.19f+t*.35f);
            ink(Ui.alpha(colors[3],(int)((1-t)*r.nextInt(136))));p.setStrokeWidth(r.nextFloat()*2f+.3f);
            c.drawLine(x,y,x+r.nextFloat()*26,y,p);
        }
        for(int j=0;j<2000;j++) {
            ink(Ui.alpha(colors[4],r.nextInt(82)));float x=w*r.nextFloat(),y=h*(.57f+.29f*r.nextFloat());
            p.setStrokeWidth(r.nextFloat()*2.5f+.5f);c.drawLine(x,y,x+r.nextFloat()*38,y,p);
        }
        p.setShader(new LinearGradient(0,h*.62f,0,h,0,0xee050910,Shader.TileMode.CLAMP));p.setAlpha(255);c.drawRect(0,h*.62f,w,h,p);
    }
    @Override protected void onDraw(Canvas canvas) {
        int w=getWidth(),h=getHeight();
        if(w==0||h==0)return;
        if(mode==Wire.BOOK) {drawBook(canvas,w,h);return;}
        if(scene==null){scene=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);scene(new Canvas(scene),w,h);}
        ink(-1);canvas.drawBitmap(scene,0,0,p);
        int q=canvas.save();canvas.scale(d,d);float width=w/d,height=h/d;
        for(int i=0;i<38;i++) {
            float f=(time+i*.1679f)%1f;
            float x=width*((i*.726f)%1f)+(float)Math.sin(i*16+f*6)*10;
            ink(Ui.alpha(SKY[index][3],(int)(170*Math.sin(Math.PI*f))));
            canvas.drawCircle(x,height*(.64f-.56f*f),.6f+(i%4)*.39f,p);
        }
        if(paused){ink(0x6507090e);canvas.drawCircle(width/2,height/2,35,p);pen.icon(canvas,Symbol.PAUSE,width/2,height/2,32,WHITE);}
        float y=height-bottom/d-100;
        word(canvas,LAND[index],25,y-48,27,WHITE,BOLD);
        word(canvas,paused?"已暂停  ·  轻点继续":"上下滑动切换，点画面暂停",25,y-17,14,0xffe0ebec,NORMAL);
        ink(0x44ffffff);canvas.drawRoundRect(25,y,width-25,y+2.5f,3,3,p);
        ink(WHITE);canvas.drawRoundRect(25,y,25+(width-50)*time,y+2.5f,3,3,p);
        if(profile)drawProfile(canvas,width,height);
        else if(heartTime>=0)drawHeart(canvas,width,height);
        canvas.restoreToCount(q);
    }
    private void drawProfile(Canvas c,float width,float height){
        float topY=top/d+78;
        ink(0xfff4f5f9);c.drawRoundRect(13,topY,width-13,height-bottom/d-88,25,25,p);
        ink(0xffdce8ff);c.drawCircle(66,topY+56,32,p);
        pen.icon(c,Symbol.BRAND,66,topY+56,35,0xff1b70fa);
        word(c,"轻拨 · 练习作者",111,topY+51,19,0xff14161d,BOLD);
        word(c,"右滑或轻点返回",111,topY+76,14,0xff696c79,MEDIUM);
        if(height-bottom/d-88<topY+170)return;
        float span=(width-81)/3f;
        float bottomY=Math.min(topY+126+span*1.5f,height-bottom/d-120);
        for(int n=0;n<3;n++) {
            float left=33+n*(span+7);
            int which=(index+n)%PAGES;
            ink(SKY[which][0]);c.drawRoundRect(left,topY+119,left+span,bottomY,10,10,p);
            ink(SKY[which][2]);c.drawCircle(left+span*.53f,(bottomY+topY+119)*.5f,Math.max(2,Math.min(span*.23f,(bottomY-topY-125)*.32f)),p);
            if(bottomY-topY>210)word(c,LAND[which],left+10,bottomY-14,12,WHITE,MEDIUM);
        }
    }
    private void drawHeart(Canvas c,float w,float h) {
        long age=android.os.SystemClock.uptimeMillis()-heartTime;
        if(age>=950){heartTime=-1;return;}
        float t=age/950f;
        int save=c.save();c.translate(w*.48f,h*.46f-42*t);c.rotate(-11);
        float size=Math.min(1,age/118f)*(1.1f-.15f*t);
        c.scale(size,size);heart.rewind();heart.moveTo(0,36);heart.cubicTo(-76,-5,-34,-58,0,-22);
        heart.cubicTo(34,-58,76,-5,0,36);heart.close();
        ink(Ui.alpha(0xffff315f,Math.round(255*Math.min(1,(1-t)*2.5f))));c.drawPath(heart,p);
        c.restoreToCount(save);postInvalidateOnAnimation();
    }
    private void drawBook(Canvas c,int w,int h) {
        c.drawColor(0xfff6efdf);
        int q=c.save();c.scale(d,d);float width=w/d,height=h/d,topY=top/d+111,base=height-bottom/d-104;
        float margin=Math.max(26,(width-470)*.5f);float textWidth=width-margin*2;
        boolean shortDisplay=base-topY<260;
        if(shortDisplay)topY=top/d+78;
        word(c,"潮 汐 来 信    /    0"+(index+1),margin,topY,12.2f,0xff986443,MEDIUM);
        if(!shortDisplay)word(c,PART[index],margin,topY+48,29,0xff443422,BOLD);
        float start=topY+(shortDisplay?13:76);
        if(pageText==null){
            body.setColor(0xff493d30);body.setTypeface(Typeface.SERIF);
            for(float size=18.6f;size>=11;size-=.6f) {
                body.setTextSize(size);
                pageText=StaticLayout.Builder.obtain(STORY[index],0,STORY[index].length(),body,Math.max(1,(int)textWidth))
                        .setLineSpacing(0,1.54f).setIncludePad(false).build();
                if(pageText.getHeight()<base-start-19)break;
            }
        }
        c.save();c.clipRect(margin,start,margin+textWidth,base-9);c.translate(margin,start);pageText.draw(c);c.restore();
        ink(0x38594835);c.drawRect(margin,base,width-margin,base+1,p);
        word(c,"轻拨  ·  阅读练习",margin,base+22,12.8f,0xff826d55,NORMAL);
        c.restoreToCount(q);
    }
}
