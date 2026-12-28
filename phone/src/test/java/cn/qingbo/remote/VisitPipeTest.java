package cn.qingbo.remote;

import android.os.Handler;
import android.os.Looper;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

/** Real async queues and encrypted application frames. Only the radio and persistent store are replaced. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class VisitPipeTest {
    private final Memory watchStore=new Memory(),phoneStore=new Memory();
    private Bus watch, phone;
    private static final class Memory implements VisitCipher.Store {
        private byte[] value;
        public byte[] load(){return value==null?null:value.clone();}
        public void save(byte[] keys){value=keys.clone();}
    }
    private static class Bus extends VisitPipe {
        final Handler handler=new Handler(Looper.getMainLooper());
        final List<byte[]> collected=new ArrayList<>();
        String code,error;
        int active,writes;
        boolean busy,block;
        Bus other;
        @Override boolean transmit(byte[] part){
            assertFalse("Only one indication/write may be in flight",busy);
            assertTrue(part.length<=mtu-3);busy=true;writes++;
            if(!block)handler.post(()->{other.received(part);busy=false;written(true);});
            return true;
        }
        @Override void showCode(String s){code=s;}
        @Override void approved(){active++;}
        @Override void payload(byte[] data){collected.add(data);}
        @Override void failure(String reason){error=reason;}
    }
    private void until(BooleanSupplier condition)throws Exception{
        long end=System.nanoTime()+5000000000L;
        while(System.nanoTime()<end){
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if(condition.getAsBoolean())return;
            Thread.sleep(3);
        }
        fail("Timeout. Watch="+watch.error+", phone="+phone.error);
    }
    private void start(int mtu){
        watch=new Bus();phone=new Bus();watch.other=phone;phone.other=watch;
        watch.mtu=phone.mtu=mtu;
        phone.begin(false,3035,phoneStore);
        watch.begin(true,3035,watchStore);
    }
    private void first()throws Exception{
        start(23);until(()->phone.code!=null&&watch.code!=null);
        assertEquals(watch.code,phone.code);watch.confirm();phone.confirm();
        until(()->watch.active==1&&phone.active==1);
    }
    @After public void close(){if(watch!=null)watch.close();if(phone!=null)phone.close();}
    @Test public void smallMtuBothDirectionsAndAutomaticReconnection()throws Exception{
        first();
        Wire.Frame q=Wire.request(Wire.Op.SWIPE_LEFT,Wire.VIDEO,28,764,137,0);
        watch.send(q.bytes());until(()->phone.collected.size()==1);
        assertArrayEquals(q.bytes(),phone.collected.get(0));
        byte[] receipt=Wire.reply(q,Wire.Status.OK,Wire.VIDEO,false,true,28,157,0,12,25,20).bytes();
        phone.send(receipt);until(()->watch.collected.size()==1);
        assertArrayEquals(receipt,watch.collected.get(0));assertTrue(watch.writes>5);
        close();start(185);until(()->watch.active==1&&phone.active==1);
        assertNull(watch.code);assertNull(phone.code);
        watch.send(q.bytes());until(()->phone.collected.size()==1);assertArrayEquals(q.bytes(),phone.collected.get(0));
    }
    @Test public void hungWriteClosesInsteadOfRepeating(){
        start(23);watch.block=true;
        try{until(()->watch.writes==1);}catch(Exception e){throw new AssertionError(e);}
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5500));
        assertNotNull(watch.error);assertEquals(1,watch.writes);assertTrue(phone.collected.isEmpty());
    }
    @Test public void noTransmissionOrLateApprovalAfterDisconnect()throws Exception{
        first();int n=watch.writes;
        watch.close();watch.send(new byte[Wire.LENGTH]);watch.confirm();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        assertEquals(n,watch.writes);assertEquals(1,watch.active);assertTrue(phone.collected.isEmpty());
    }
    @Test public void nonSequentialFragmentsFailClosed()throws Exception{
        first();phone.received(new byte[]{48,10,7});
        assertNotNull(phone.error);assertTrue(phone.collected.isEmpty());
    }
}
