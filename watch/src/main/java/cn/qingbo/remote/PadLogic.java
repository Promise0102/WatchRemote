package cn.qingbo.remote;

/** Bounds in the same 200-unit coordinate space used for rendering. */
final class PadLogic {
    static final int NONE=-1,MODE=0,PREV=1,PRIMARY=2,NEXT=3,AUTO=4,MORE=5,PHONE=6,LEFT=7,RIGHT=8;
    static final int DOUBLE_MS=265, HOLD_MS=560;
    private PadLogic(){}
    static int header(int h,boolean round){return round?28:Math.round(33+(h-200)*.12f);}
    static int menuLeft(boolean round){return round?121:132;}
    static int menuBottom(boolean round){return round?46:60;}
    static float verticalPoint(int h,boolean round){
        return Math.min(round?62f:83f,h*.5f-header(h,round)-8f);
    }
    static int[][] zones(int h,boolean round,boolean quick){
        int cy=h/2,header=header(h,round);
        if(quick)return new int[][]{
            {0,0,0,0},{63,cy-96,137,cy-34},{64,cy-34,136,cy+34},{63,cy+34,137,cy+96},
            {0,0,0,0},{0,0,0,0},{0,0,0,0},{1,cy-34,64,cy+34},{136,cy-34,199,cy+34}};
        // The three dots have their own corner. The previous-item button must
        // never overlap the area below them, including for accessibility taps.
        int split=menuLeft(round);
        return new int[][]{
            {round?78:59,0,split,header},{0,header,split,cy-34},
            {57,cy-34,143,cy+34},{0,cy+34,200,h-header},{round?49:18,h-header,round?151:182,h},
            {split,0,200,menuBottom(round)},{round?48:0,0,round?78:59,header},
            {0,cy-34,57,cy+34},{143,cy-34,200,cy+34}};
    }
    static int tap(int[][] zones,float x,float y,boolean quick){
        for(int i=0;i<zones.length;i++) {
            int[] r=zones[i];if(x>=r[0]&&x<r[2]&&y>=r[1]&&y<r[3])return i;
        }
        // Retain the original upper-ring action below the extended menu target.
        if(!quick&&x>=zones[MORE][0]&&x<200&&y>=zones[MORE][3]&&y<zones[PREV][3])return PREV;
        return quick?LEFT:NONE;
    }
    static int swipe(float dx,float dy,long duration){
        if(duration<0||duration>1150||!Float.isFinite(dx)||!Float.isFinite(dy))return NONE;
        float x=Math.abs(dx),y=Math.abs(dy);
        if(Math.max(x,y)<(duration<=230?19:27))return NONE;
        if(y>=x*1.12f)return dy<0?NEXT:PREV;
        if(x>=y*1.12f)return dx<0?LEFT:RIGHT;
        return NONE;
    }
    static boolean secondTap(long first,long now,float x,float y,float x0,float y0){
        return first>=0&&now>=first&&now-first<=DOUBLE_MS&&Math.hypot(x-x0,y-y0)<29;
    }
}
