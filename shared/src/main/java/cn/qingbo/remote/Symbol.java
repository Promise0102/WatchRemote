package cn.qingbo.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Original, stroke-aligned 24-unit icon family for the phone and the watch. */
@android.annotation.SuppressLint("ViewConstructor")
final class Symbol extends View {
    static final int BRAND=1, VIDEO=2, BOOK=3, WATCH=4, CLOCK=5, RIGHT=6, ARROW=7, LAUNCH=8,
            PLAY=9, PREV=10, NEXT=11, UP=12, DOWN=13, LEFT=14, CHECK=15, TUNE=16, HELP=17,
            PHONE=18, BT=19, LINK=20, TOUCH=21, GESTURE=22, STOP=23, MINUS=24, PLUS=25, FLIP=26,
            BELL=27, SUN=28, SHIELD=29, DOTS=30, CLOSE=31, MUSIC=32, SWIPE=33, CONTROL=34,
            SCREEN=35, LIST=36, REFRESH=37, TARGET=38, LOCK=39, HAPTIC=40, CROWN=41, MOON=42,
            BACK=43, HAND=44, PAUSE=45, RULER=46, DIM=47, TIMER=48,
            GEAR=49, CAMERA=50, DEVICES=51;
    final int type;
    int color;
    final float ratio;
    private final Pen pen = new Pen();
    Symbol(Context c, int type, int color) { this(c, type, color, 1); }
    Symbol(Context c, int type, int color, float ratio) {
        super(c); this.type = type; this.color = color; this.ratio = ratio;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) * ratio;
        pen.icon(c, type, getWidth()*.5f, getHeight()*.5f, s, color);
    }
    static final class Pen {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        Pen() { p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); }
        private void line(Canvas c, float x, float y, float u, float v) { c.drawLine(x,y,u,v,p); }
        private void round(Canvas c, float x, float y, float u, float v, float r) { c.drawRoundRect(x,y,u,v,r,r,p); }
        private void dot(Canvas c, float x, float y, float r) {
            p.setStyle(Paint.Style.FILL); c.drawCircle(x,y,r,p); p.setStyle(Paint.Style.STROKE);
        }
        private void stroke(Canvas c) { c.drawPath(path,p); path.rewind(); }
        private void solid(Canvas c) {
            p.setStyle(Paint.Style.FILL); stroke(c); p.setStyle(Paint.Style.STROKE);
        }
        private void chevron(Canvas c, float x, float y, float r) {
            path.moveTo(x-r*.5f,y-r); path.lineTo(x+r*.5f,y); path.lineTo(x-r*.5f,y+r); stroke(c);
        }
        private void triangle(Canvas c,float x,float y,float r) {
            path.moveTo(x-r*.45f,y-r*.77f); path.quadTo(x-r*.45f,y-r,x-r*.23f,y-r*.87f);
            path.lineTo(x+r*.92f,y-r*.15f); path.quadTo(x+r*1.16f,y,x+r*.92f,y+r*.15f);
            path.lineTo(x-r*.23f,y+r*.87f); path.quadTo(x-r*.45f,y+r,x-r*.45f,y+r*.77f);
            path.close(); solid(c);
        }
        void icon(Canvas c, int kind, float x, float y, float size, int color) {
            int save = c.save();
            c.translate(x-size*.5f,y-size*.5f); c.scale(size/24f,size/24f);
            p.setColor(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.8f); path.rewind();
            switch (kind) {
                case BRAND:
                    for (int i=0;i<2;i++) {
                        path.moveTo(1,13.5f); path.lineTo(7.5f,5); path.quadTo(9,3,12,3);
                        path.lineTo(21,3); path.quadTo(23,3,21.6f,4.8f); path.lineTo(19,8.2f);
                        path.lineTo(11.7f,8.2f); path.lineTo(4.7f,17.4f); path.quadTo(3.4f,19,2.3f,17.4f);
                        path.lineTo(1,16); path.quadTo(.1f,15,1,13.5f); path.close(); solid(c);
                        c.rotate(180,12,12);
                    }
                    break;
                case VIDEO:
                    round(c,3,3,21,21,5.4f); triangle(c,11.4f,12,4.5f); break;
                case CAMERA:
                    round(c,2,5.7f,15.4f,18.4f,2.6f);
                    path.moveTo(15.6f,10.2f);path.lineTo(21.5f,6.6f);path.lineTo(21.5f,17.5f);
                    path.lineTo(15.6f,13.8f);stroke(c);break;
                case GEAR:
                    p.setStrokeWidth(1.7f);
                    for (int j=0;j<6;j++) {
                        float centerA=(float)(j*Math.PI/3-Math.PI/2);
                        for(int q=0;q<4;q++) {
                            float angle=centerA+(q==0?-.39f:q==1?-.205f:q==2?.205f:.39f);
                            float r=(q==1||q==2)?9.9f:8.1f;
                            float px=12+r*(float)Math.cos(angle),py=12+r*(float)Math.sin(angle);
                            if(j==0&&q==0)path.moveTo(px,py);else path.lineTo(px,py);
                        }
                    }
                    path.close();stroke(c);c.drawCircle(12,12,3.3f,p);break;
                case DEVICES:
                    round(c,3,2.4f,13.2f,19.2f,2.6f);round(c,15.8f,6.6f,21,21.5f,2);
                    line(c,7,16,9.3f,16);break;
                case BOOK:
                    path.moveTo(12,6); path.quadTo(7.4f,3.6f,2.5f,5.1f); path.lineTo(2.5f,19.1f);
                    path.quadTo(7,17.6f,12,20); path.quadTo(17,17.6f,21.5f,19.1f); path.lineTo(21.5f,5.1f);
                    path.quadTo(16.6f,3.6f,12,6); path.lineTo(12,20); stroke(c); break;
                case WATCH:
                    round(c,4.6f,4.8f,19.4f,19.2f,5.4f); line(c,8.7f,1.8f,15.3f,1.8f);
                    line(c,8.7f,22.2f,15.3f,22.2f); line(c,21.6f,10.5f,21.6f,13.5f);
                    path.moveTo(12,8.3f); path.lineTo(12,12.4f); path.lineTo(14.8f,14); stroke(c); break;
                case CLOCK:
                    c.drawCircle(12,12,9.2f,p); path.moveTo(12,6.8f); path.lineTo(12,12.5f); path.lineTo(15.7f,14.6f); stroke(c); break;
                case TIMER:
                    c.drawCircle(12,13.7f,7.9f,p); line(c,10,2,14,2); line(c,18,7.6f,19.8f,5.8f);
                    line(c,12,13.7f,15,10); dot(c,12,13.7f,1.3f); break;
                case RIGHT: case LEFT:
                    if (kind==LEFT) c.rotate(180,12,12);
                    chevron(c,12,12,5.5f); break;
                case ARROW: case BACK: case UP: case DOWN: case LAUNCH:
                    c.rotate(kind==UP ? -90 : kind==DOWN ? 90 : kind==LAUNCH ? -45 : kind==BACK ? 180 : 0,12,12);
                    p.setStrokeWidth(2.05f);
                    line(c,4.5f,12,19.5f,12); path.moveTo(13,5.5f); path.lineTo(19.5f,12);
                    path.lineTo(13,18.5f); stroke(c); break;
                case PLAY:
                    triangle(c,7.2f,12,7.5f); p.setStyle(Paint.Style.FILL);
                    round(c,16,5.2f,18.3f,18.8f,1.1f); round(c,20.1f,5.2f,22.4f,18.8f,1.1f); break;
                case PAUSE:
                    p.setStyle(Paint.Style.FILL); round(c,6,5,10,19,1.4f); round(c,14,5,18,19,1.4f); break;
                case NEXT: case PREV:
                    if (kind==PREV) c.rotate(180,12,12);
                    p.setStrokeWidth(2.3f); chevron(c,8,12,6.4f); chevron(c,15.4f,12,6.4f); break;
                case CHECK:
                    p.setStrokeWidth(2.3f); path.moveTo(4,12.6f); path.lineTo(9.5f,17.8f); path.lineTo(20,6.8f); stroke(c); break;
                case TUNE:
                    for (int i=0;i<2;i++) { line(c,3,7,6,7); line(c,12,7,21,7); c.drawCircle(9,7,3,p); c.rotate(180,12,12); }
                    break;
                case HELP:
                    c.drawCircle(12,12,9.3f,p);
                    path.moveTo(9.3f,9); path.cubicTo(9.6f,5.5f,15,5.8f,15,9.4f); path.cubicTo(15,11.7f,12,11.5f,12,13.5f);
                    stroke(c); dot(c,12,17,1.1f); break;
                case PHONE:
                    round(c,5.3f,2,18.7f,22,3.7f); line(c,10,18.7f,14,18.7f); break;
                case BT:
                    path.moveTo(5.5f,6); path.lineTo(17.6f,17.1f); path.lineTo(11.5f,22);
                    path.lineTo(11.5f,2); path.lineTo(17.6f,6.9f); path.lineTo(5.5f,18); stroke(c); break;
                case LINK:
                    c.rotate(-45,12,12); line(c,8,12,16,12); for(int i=0;i<2;i++) {
                        path.moveTo(10,7.6f); path.lineTo(6.7f,7.6f); path.cubicTo(.5f,7.6f,.5f,16.4f,6.7f,16.4f);
                        path.lineTo(10,16.4f); stroke(c); c.rotate(180,12,12);
                    } break;
                case TOUCH: case HAND:
                    path.moveTo(9.3f,21); path.lineTo(4,14.9f); path.cubicTo(2.6f,13,4.5f,11.2f,6.2f,12.6f);
                    path.lineTo(9.2f,15); path.lineTo(9.2f,6.5f); path.cubicTo(9.2f,4.3f,12.5f,4.3f,12.5f,6.5f);
                    path.lineTo(12.5f,11.3f); path.lineTo(16.5f,11.5f); path.quadTo(21,12,19.2f,18.2f);
                    path.lineTo(18.2f,21); path.close(); stroke(c); if (kind==TOUCH) c.drawArc(5.5f,1,16.2f,11.7f,158,224,false,p); break;
                case GESTURE: case SWIPE:
                    if (kind==GESTURE) c.rotate(-90,12,12);
                    for(int i=0;i<2;i++) {
                        line(c,4,8,20,8); path.moveTo(15,3); path.lineTo(20,8); path.lineTo(15,13); stroke(c);
                        c.rotate(180,12,12);
                    } break;
                case STOP: p.setStyle(Paint.Style.FILL); round(c,5.4f,5.4f,18.6f,18.6f,3); break;
                case MINUS: case PLUS: case CLOSE:
                    if (kind==CLOSE) c.rotate(45,12,12);
                    line(c,4.6f,12,19.4f,12); if(kind!=MINUS) line(c,12,4.6f,12,19.4f); break;
                case FLIP:
                    for (int i=0;i<2;i++) {
                        c.drawArc(4,4,20,20,194,134,false,p);
                        path.moveTo(19,3.5f);path.lineTo(19.5f,8.7f);path.lineTo(14,8.5f);stroke(c);
                        c.rotate(180,12,12);
                    } break;
                case BELL:
                    path.moveTo(4,18); path.quadTo(6,15,6,9); path.cubicTo(6,1,18,1,18,9);
                    path.quadTo(18,15,20,18); path.close(); stroke(c);line(c,10.7f,21,13.3f,21);break;
                case SUN:
                    c.drawCircle(12,12,4.2f,p);
                    for (int i=0;i<8;i++){line(c,12,2,12,4.2f); c.rotate(45,12,12);} break;
                case SHIELD:
                    path.moveTo(12,2.5f);path.lineTo(20,5.7f);path.lineTo(20,11);
                    path.quadTo(20,18.5f,12,21.6f);path.quadTo(4,18.5f,4,11);path.lineTo(4,5.7f);path.close();stroke(c);
                    path.moveTo(8.6f,11.9f);path.lineTo(11.2f,14.5f);path.lineTo(15.6f,9.7f);stroke(c);break;
                case DOTS: for(int j=0;j<3;j++) dot(c,5+7*j,12,1.8f);break;
                case MUSIC:
                    path.moveTo(3,9);path.lineTo(6,9);path.lineTo(11,5);path.lineTo(11,19);path.lineTo(6,15);path.lineTo(3,15);path.close();stroke(c);
                    c.drawArc(6,6.5f,17,17.5f,-45,90,false,p);c.drawArc(2,2.5f,21,21.5f,-45,90,false,p);break;
                case CONTROL:
                    round(c,3,3,10,10,2.3f); round(c,14,3,21,10,2.3f); round(c,3,14,10,21,2.3f);
                    c.drawCircle(17.5f,17.5f,3.6f,p); break;
                case SCREEN:
                    round(c,2.5f,4,21.5f,18,3); line(c,8,21.3f,16,21.3f); triangle(c,11.5f,11,4.1f); break;
                case LIST:
                    for(int j=0;j<3;j++){ dot(c,4,6+6*j,1.35f); line(c,9,6+6*j,21,6+6*j); } break;
                case REFRESH:
                    c.drawArc(4,4,20,20,-56,284,false,p); path.moveTo(18.8f,3.1f);path.lineTo(18.8f,8);path.lineTo(13.6f,8);stroke(c);break;
                case TARGET:
                    c.drawCircle(12,12,8,p); dot(c,12,12,2.6f);
                    for(int j=0;j<4;j++){line(c,12,1.7f,12,5.3f);c.rotate(90,12,12);}break;
                case LOCK:
                    round(c,4,10,20,21,3);c.drawArc(7,2,17,12,180,180,false,p);
                    line(c,7,7,7,10);line(c,17,7,17,10);line(c,12,14,12,17);break;
                case HAPTIC:
                    round(c,7,4.5f,17,19.5f,2.6f);
                    for (int j=0;j<2;j++){line(c,4,8,4,16);line(c,1,10,1,14);c.rotate(180,12,12);}break;
                case CROWN:
                    c.drawCircle(12,12,6.8f,p);c.drawArc(2,2,22,22,215,112,false,p);
                    c.drawArc(2,2,22,22,35,112,false,p); line(c,12,7,12,10); break;
                case MOON:
                    path.moveTo(20.5f,15.2f); path.cubicTo(12.5f,17,7.8f,12.5f,9,3.5f);
                    path.cubicTo(-3,8.3f,6.5f,29.5f,20.5f,15.2f);path.close();stroke(c);break;
                case RULER:
                    c.rotate(-45,12,12);round(c,2,7.8f,22,16.2f,2);
                    for(int j=0;j<4;j++) line(c,6+j*4,8,6+j*4,10.6f);break;
                case DIM:
                    c.drawCircle(12,12,9,p);p.setStyle(Paint.Style.FILL);c.drawArc(3,3,21,21,90,180,true,p);break;
                default: break;
            }
            c.restoreToCount(save);
        }
    }
}
