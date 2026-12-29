package cn.qingbo.remote;

import org.junit.Test;
import static org.junit.Assert.*;

public class CrownInputTest {
    private final CrownInput crown=new CrownInput();

    @Test public void defaultRejectsIncidentalAndOutsizedSingleEvents(){
        assertEquals(CrownInput.NORMAL,crown.level());
        assertEquals(0,crown.turn(-1,0,false));
        assertEquals(0,crown.turn(-32,700,false));
        assertEquals(-1,crown.turn(-1,790,false));
        assertEquals(0,crown.progress(),0);
    }
    @Test public void singleLongSpinAndItsTailNeverQueueASkip(){
        for(int level:new int[]{CrownInput.LOW,CrownInput.NORMAL}){
            crown.setLevel(level);
            int count=0;
            for(int t=0;t<3200;t+=40)count+=crown.turn(1,t,false);
            assertEquals(1,count);
            assertEquals(0,crown.turn(-1,3600,false));
            assertEquals(0,crown.turn(-1,4300,false));
        }
    }
    @Test public void lowNeedsThreeTicksAndANewGesture(){
        crown.setLevel(CrownInput.LOW);
        assertEquals(0,crown.turn(1,0,true));
        assertEquals(0,crown.turn(1,100,true));
        assertEquals(1,crown.turn(1,200,true));
        assertEquals(0,crown.turn(1,800,true));
        assertEquals(0,crown.turn(1,1050,true));
        assertEquals(0,crown.turn(1,1140,true));
        assertEquals(1,crown.turn(1,1230,true));
    }
    @Test public void highAllowsOriginalLightTurnAndRespectsCooldown(){
        crown.setLevel(CrownInput.HIGH);
        assertEquals(0,crown.turn(-.54f,0,false));
        assertEquals(-1,crown.turn(-.01f,10,false));
        assertEquals(0,crown.turn(-.8f,479,false));
        assertEquals(1,crown.turn(.8f,480,false));
    }
    @Test public void fractionsExpireAndReversingDirectionStartsFromZero(){
        assertEquals(0,crown.turn(.75f,0,false));
        assertEquals(0,crown.turn(.75f,50,false));
        assertEquals(.75f,crown.progress(),.001f);
        assertEquals(0,crown.turn(-.5f,75,false));
        assertEquals(.25f,crown.progress(),.001f);
        assertEquals(0,crown.turn(-1,600,false));
        assertEquals(0,crown.turn(-.75f,615,false));
        assertEquals(-1,crown.turn(-.25f,625,false));
    }
    @Test public void duplicateKeyAndAxisFromOneDetentCountOnce(){
        assertEquals(0,crown.turn(-1,100,true));
        assertEquals(0,crown.turn(-1,112,false));
        assertEquals(.5f,crown.progress(),.001f);
        assertEquals(-1,crown.turn(-1,190,false));
    }
    @Test public void invalidInputIsIgnoredAndResetsDiscardHistory(){
        crown.setLevel(900);
        assertEquals(CrownInput.NORMAL,crown.level());
        assertEquals(0,crown.turn(Float.NaN,10,false));
        assertEquals(0,crown.turn(Float.NEGATIVE_INFINITY,12,false));
        assertEquals(0,crown.turn(0,15,true));
        assertEquals(0,crown.turn(1,20,true));
        assertEquals(0,crown.turn(1,19,true));
        crown.reset();
        assertEquals(0,crown.turn(1,25,true));
        crown.setLevel(CrownInput.LOW);
        assertEquals(0,crown.progress(),0);
    }
    @Test public void menusScrollMoreSlowlyAndKeepSmallFractions(){
        assertEquals(36,crown.scrollPixels(-12,0,false,2f));
        assertEquals(0,crown.scrollPixels(-1,25,true,2f));
        crown.setLevel(CrownInput.LOW);
        assertEquals(-24,crown.scrollPixels(1,0,true,2f));
        assertEquals(0,crown.scrollPixels(-.025f,50,false,2f));
        assertEquals(1,crown.scrollPixels(-.025f,75,false,2f));
        assertEquals(0,crown.scrollPixels(.025f,100,false,2f));
        crown.setLevel(CrownInput.HIGH);
        assertEquals(64,crown.scrollPixels(-1,0,false,2f));
    }
}
