package cn.qingbo.remote;

/** Turns a burst of rotary samples into at most one action at the two steadier settings. */
final class CrownInput {
    static final String PREF="crownSensitivity";
    static final int LOW=0, NORMAL=1, HIGH=2;
    static final long IDLE_MS=500;
    private static final long REST_MS=170, DUPLICATE_MS=45;
    private static final float[] THRESHOLD={3f,2f,.55f};
    private static final int[] COOLDOWN_MS={850,650,470};
    private static final int[] MENU_DP={12,18,32};
    private static final String[] LABEL={"低","中","高"};
    private int level=NORMAL;
    private long lastSample=-1, lastAction=-1;
    private boolean lastKey, waitForRest;
    private float travel, scrollFraction;

    void setLevel(int value) {
        level=value>=LOW&&value<=HIGH?value:NORMAL;
        reset();
    }
    int level(){return level;}
    static String label(int level){return LABEL[level];}
    void reset() {
        travel=scrollFraction=0;
        waitForRest=false;
        lastSample=lastAction=-1;
    }
    float progress(){return Math.min(1f,Math.abs(travel)/THRESHOLD[level]);}

    private boolean accept(float delta,long now,boolean key){
        if(!Float.isFinite(delta)||delta==0||now<0)return false;
        if(lastSample>=0&&now<lastSample)return false;
        long gap=now-lastSample;
        // Some watches report the same detent as both a scroll and a navigation key.
        if(lastSample>=0&&key!=lastKey&&gap<DUPLICATE_MS)return false;
        if(lastSample<0||gap>IDLE_MS){travel=0;scrollFraction=0;}
        if(gap>=REST_MS)waitForRest=false;
        lastSample=now;
        lastKey=key;
        return true;
    }

    /** Negative is next, positive is previous. Direction reversal never inherits travel. */
    int turn(float delta,long now,boolean key){
        if(!accept(delta,now,key))return 0;
        if(waitForRest||(lastAction>=0&&now-lastAction<COOLDOWN_MS[level]))return 0;
        if(Math.signum(delta)!=Math.signum(travel))travel=0;
        // Android vendors use different axis magnitudes. A single large event cannot
        // skip multiple pages or single-handedly trip the medium / low thresholds.
        travel+=Math.max(-1f,Math.min(1f,delta));
        if(Math.abs(travel)+.00001f<THRESHOLD[level])return 0;
        lastAction=now;
        waitForRest=level!=HIGH;
        travel=0;
        return delta<0?-1:1;
    }

    /** Menus still move continuously. Keep sub-pixel motion for high-resolution crowns. */
    int scrollPixels(float delta,long now,boolean key,float density){
        if(!accept(delta,now,key))return 0;
        if(Math.signum(delta)==Math.signum(scrollFraction))scrollFraction=0;
        scrollFraction-=Math.max(-1f,Math.min(1f,delta))*MENU_DP[level]*density;
        int pixels=(int)scrollFraction;
        scrollFraction-=pixels;
        return pixels;
    }
}
