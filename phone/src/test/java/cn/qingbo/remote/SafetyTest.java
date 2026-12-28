package cn.qingbo.remote;

import org.junit.Test;
import java.util.Arrays;
import java.util.Random;
import static org.junit.Assert.*;

public class SafetyTest {
    private Wire.Frame packet(Wire.Op command,long ticket,long seq,long now) {
        return Wire.request(command,Wire.VIDEO,ticket,seq,now,command==Wire.Op.INTERVAL?25:0);
    }
    @Test public void allCommandsRoundTripWithFixedLength() {
        for(Wire.Op op:Wire.Op.values()) {
            Wire.Frame req=packet(op,op==Wire.Op.HELLO?0:11,92312,901);
            byte[] data=req.bytes();
            assertEquals(Wire.LENGTH,data.length);Wire.Frame parsed=Wire.parse(data);
            assertNotNull(parsed);assertFalse(parsed.ack());assertEquals(op,parsed.op);assertArrayEquals(data,parsed.bytes());
            for(Wire.Status s:Wire.Status.values()) {
                Wire.Frame ack=Wire.reply(parsed,s,Wire.NONE,true,true,23,922,35,20,35,20);
                Wire.Frame decoded=Wire.parse(ack.bytes());assertNotNull(decoded);
                assertTrue(decoded.ack());assertTrue(decoded.armed());assertTrue(decoded.follow());
                assertEquals(s,decoded.status);assertEquals(92312,decoded.sequence);assertEquals(35,decoded.bookSeconds);
                assertEquals(35,decoded.value);assertEquals(23,decoded.ticket);
            }
        }
    }
    @Test public void malformedInputNeverDecodesIntoAControl() {
        byte[] b=packet(Wire.Op.NEXT,36,1,1).bytes();
        assertNull(Wire.parse(null));assertNull(Wire.parse(Arrays.copyOf(b,b.length-1)));
        assertNull(Wire.parse(Arrays.copyOf(b,b.length+1)));
        for(int pos=0;pos<8;pos++){byte[] corrupt=b.clone();corrupt[pos]=(byte)0xff;assertNull(Wire.parse(corrupt));}
        assertNull(Wire.parse(packet(Wire.Op.NEXT,0,1,1).bytes()));
        assertNull(Wire.parse(packet(Wire.Op.NEXT,8,0,1).bytes()));
        assertNull(Wire.parse(packet(Wire.Op.NEXT,8,1,-1).bytes()));
        assertNull(Wire.parse(packet(Wire.Op.HELLO,8,1,1).bytes()));
        assertNull(Wire.parse(Wire.request(Wire.Op.INTERVAL,0,8,1,1,121).bytes()));
        assertNull(Wire.parse(Wire.request(Wire.Op.NEXT,0,8,1,1,2).bytes()));
        assertNull(Wire.parse(Wire.request(Wire.Op.TOGGLE,Wire.NONE,8,1,1,0).bytes()));
    }
    @Test public void rejectsRandomShortFramesAndUnknownProtocol() {
        Random random=new Random(65);
        for(int n=0;n<1000;n++) {
            byte[] frame=new byte[random.nextInt(80)];random.nextBytes(frame);
            assertNull(Wire.parse(frame));
        }
    }
    @Test public void replaysCannotStealOrReopenExpiredSessions() {
        Session s=new Session();String source="wear:local";
        assertTrue(s.accept(source,packet(Wire.Op.HELLO,0,1,0),1));long first=s.ticket();
        assertNotEquals(0,first);
        assertTrue(s.accept(source,packet(Wire.Op.NEXT,first,2,10),20));
        assertFalse(s.accept(source,packet(Wire.Op.NEXT,first,2,11),22));
        assertFalse(s.accept("wear:different",packet(Wire.Op.NEXT,first,4,11),22));
        assertFalse(s.accept(source,packet(Wire.Op.NEXT,first,4,11),2512));
        assertFalse(s.accept(source,packet(Wire.Op.NEXT,first,4,5000),3888));
        assertFalse(s.accept(source,packet(Wire.Op.NEXT,first,4,24500),24501));
        assertFalse(s.connected(24501));
        assertTrue(s.accept(source,packet(Wire.Op.HELLO,0,5,0),24502));
        assertNotEquals(first,s.ticket());
        assertFalse(s.accept(source,packet(Wire.Op.TOGGLE,first,6,24502),24503));
        s.reset();assertFalse(s.connected(24504));
    }
    @Test public void automaticAdvanceNeedsEveryIndependentCondition() {
        Session s=new Session();assertTrue(s.accept("a",packet(Wire.Op.HELLO,0,1,0),1000));
        long ticket=s.ticket();s.arm(Wire.BOOK,1,3,1000);
        assertFalse(s.canStep(Wire.BOOK,1100));assertFalse(s.canStep(Wire.VIDEO,4200));
        assertTrue(s.canStep(Wire.BOOK,4200));s.recordStep(4200,3);assertFalse(s.canStep(Wire.BOOK,4300));
        assertFalse(s.armed(7500));assertTrue(s.accept("a",packet(Wire.Op.PING,ticket,2,7500),7500));
        assertFalse(s.armed(7500));s.arm(Wire.VIDEO,1,5,7500);
        for(int i=1;i<=12;i++) assertTrue(s.accept("a",packet(Wire.Op.PING,ticket,i+2,7500+i*5000),7500+i*5000));
        assertFalse(s.armed(67500));
    }
    @Test public void coordinatesBoundedForAllModesAndClampedExtremes() {
        for(int method=0;method<4;method++)for(boolean inverse:new boolean[]{false,true}) {
            for(int value:new int[]{-999,0,1,35,56,78,99,100,1024}) {
                Motion m=new Motion(method,value,value,value,value,inverse);
                for(Wire.Op op:new Wire.Op[]{Wire.Op.NEXT,Wire.Op.PREVIOUS,Wire.Op.STEP,Wire.Op.TOGGLE}) {
                    Motion.Stroke stroke=m.stroke(op);
                    for(float pt:new float[]{stroke.x1,stroke.y1,stroke.x2,stroke.y2})assertTrue(pt>=.099f && pt<=.901f);
                    assertTrue(stroke.millis>0 && stroke.millis<=550);
                    assertEquals(method>1 || op==Wire.Op.TOGGLE,stroke.tap());
                }
            }
        }
    }
    @Test public void swipeReverseAndEdgeTapAreMirrorImages() {
        for(int method=0;method<4;method++) {
            Motion m=new Motion(method,62,240,48,13,false);
            Motion inv=new Motion(method,62,240,48,13,true);
            Motion.Stroke a=m.stroke(Wire.Op.NEXT),b=inv.stroke(Wire.Op.PREVIOUS),step=m.stroke(Wire.Op.STEP);
            assertEquals(a.x1,b.x1,.001);assertEquals(a.y2,b.y2,.001);
            assertEquals(a.x2,step.x2,.001);assertEquals(a.y1,step.y1,.001);
            if(method==Motion.TAP)assertEquals(.87,a.x1,.001);
            if(method==Motion.VERTICAL_TAP)assertEquals(.87,a.y1,.001);
            if(method==Motion.HORIZONTAL)assertTrue(a.x1>a.x2);
            if(method==Motion.VERTICAL)assertTrue(a.y1>a.y2);
        }
    }
    @Test(expected=IllegalArgumentException.class) public void otherCommandsCannotCreateGestures() {
        new Motion(0,60,225,45,15,false).stroke(Wire.Op.HELLO);
    }
}
