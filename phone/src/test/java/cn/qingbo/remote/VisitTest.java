package cn.qingbo.remote;

import org.junit.Test;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import static org.junit.Assert.*;

public final class VisitTest {
    private static final class End implements VisitCipher.Sink {
        final ArrayDeque<byte[]> messages=new ArrayDeque<>();
        final VisitCipher device;
        final VisitFrames frames=new VisitFrames();
        String code;int opens;byte[] got;
        End(boolean watch,int id)throws Exception{device=new VisitCipher(watch,id,this);device.start();}
        End(boolean watch,int id,VisitCipher.Store store)throws Exception{device=new VisitCipher(watch,id,this,store);device.start();}
        @Override public void output(byte[] bytes){messages.add(bytes);}
        @Override public void compare(String value){code=value;}
        @Override public void authorized(){opens++;}
        @Override public void incoming(byte[] bytes){got=bytes;}
        void flush(End other,int mtu)throws Exception {
            while(!messages.isEmpty()){
                for(byte[] piece:VisitFrames.split(messages.removeFirst(),mtu)){
                    assertTrue(piece.length<=mtu-3);
                    byte[] whole=other.frames.receive(piece);
                    if(whole!=null)other.device.input(whole);
                }
            }
        }
    }
    private End watch,phone;
    private static final class Memory implements VisitCipher.Store {
        byte[] secret;
        @Override public byte[] load(){return secret==null?null:secret.clone();}
        @Override public void save(byte[] value){assertNull(secret);secret=value.clone();}
    }
    private void registered(Memory w,Memory p)throws Exception{
        phone=new End(false,7273,p);watch=new End(true,7273,w);
        watch.flush(phone,23);phone.flush(watch,23);watch.flush(phone,23);
        assertNotNull(watch.code);assertEquals(watch.code,phone.code);
        assertNull(w.secret);assertNull(p.secret);confirm(23);
        assertNotNull(w.secret);assertNotNull(p.secret);
        watch.device.close();phone.device.close();
    }
    @Test public void secondPhoneAutomaticallyReauthenticatesWithoutAnotherComparison()throws Exception{
        Memory w=new Memory(),p=new Memory();registered(w,p);
        byte[] previous=null;
        for(int i=0;i<4;i++){
            phone=new End(false,7273,p);watch=new End(true,7273,w);
            watch.flush(phone,23);phone.flush(watch,23);watch.flush(phone,23);phone.flush(watch,23);
            assertTrue(watch.device.active());assertTrue(phone.device.active());
            assertNull(watch.code);assertNull(phone.code);
            byte[] request=Wire.request(Wire.Op.NEXT,0,22,19,643,0).bytes();
            watch.device.send(request);byte[] encrypted=watch.messages.peek().clone();
            assertFalse(Arrays.equals(previous,encrypted));previous=encrypted;
            watch.flush(phone,23);assertArrayEquals(request,phone.got);
            phone.device.close();watch.device.close();
        }
    }
    @Test public void differentPhoneUsingSameInvitationNumberIsNotTrusted()throws Exception{
        Memory w1=new Memory(),p1=new Memory(),w2=new Memory(),p2=new Memory();
        registered(w1,p1);registered(w2,p2);
        End other=new End(false,7273,p2),mine=new End(true,7273,w1);
        mine.flush(other,185);
        assertThrows(Exception.class,()->{other.flush(mine,185);mine.flush(other,185);});
        assertEquals(0,mine.opens);assertEquals(0,other.opens);
    }
    @Test public void forgottenWatchCannotSilentlyPairAgain()throws Exception{
        Memory w=new Memory(),p=new Memory();registered(w,p);
        End other=new End(false,7273,p),fresh=new End(true,7273,new Memory());
        fresh.flush(other,185);assertThrows(Exception.class,()->other.flush(fresh,185));
        assertEquals(0,other.opens);assertEquals(0,fresh.opens);
    }
    @Test public void fixedReceiversAreAbsentFromInitialInviteResults(){
        assertEquals(-1,VisitFrames.number(VisitFrames.advertisement(6001,true)));
        assertNotEquals(VisitFrames.advertisement(6001,true),VisitFrames.advertisement(6001,false));
    }
    private void connect(int mtu)throws Exception{
        phone=new End(false,9276);watch=new End(true,9276);
        watch.flush(phone,mtu);phone.flush(watch,mtu);watch.flush(phone,mtu);
        assertNotNull(watch.code);assertEquals(watch.code,phone.code);assertTrue(watch.code.matches("[0-9]{6}"));
        assertFalse(phone.device.active());assertFalse(watch.device.active());
    }
    private void confirm(int mtu)throws Exception{
        watch.device.confirm();watch.flush(phone,mtu);
        assertFalse(phone.device.active());assertFalse(watch.device.active());
        phone.device.confirm();phone.flush(watch,mtu);
        assertTrue(watch.device.active());assertTrue(phone.device.active());assertEquals(1,watch.opens);assertEquals(1,phone.opens);
    }
    @Test public void bothScreensMustApprove()throws Exception{
        connect(23);phone.device.confirm();phone.flush(watch,23);
        assertFalse(watch.device.active());assertFalse(phone.device.active());
        assertThrows(IllegalStateException.class,()->watch.device.send(new byte[Wire.LENGTH]));
        watch.device.confirm();watch.flush(phone,23);
        assertTrue(phone.device.active());assertTrue(watch.device.active());
        phone.device.confirm();assertEquals(1,phone.opens);
    }
    @Test public void controlsAndReceiptsArePrivateAndWorkWithSmallMtu()throws Exception{
        for(int mtu:new int[]{23,40,185,517}) {
            connect(mtu);confirm(mtu);
            for(int i=1;i<=12;i++){
                Wire.Frame req=Wire.request(Wire.Op.NEXT,Wire.VIDEO,55,i,220+i,0);
                watch.device.send(req.bytes());assertFalse(Arrays.equals(req.bytes(),watch.messages.peek()));
                watch.flush(phone,mtu);assertArrayEquals(req.bytes(),phone.got);
                Wire.Frame result=Wire.reply(req,Wire.Status.OK,Wire.VIDEO,false,true,55,240+i,0,12,25,20);
                phone.device.send(result.bytes());phone.flush(watch,mtu);
                assertArrayEquals(result.bytes(),watch.got);
            }
            watch.device.close();phone.device.close();assertFalse(phone.device.active());
        }
    }
    @Test public void noDeliveriesAfterClose()throws Exception{
        connect(23);confirm(23);phone.device.close();
        watch.device.send(new byte[Wire.LENGTH]);watch.flush(phone,23);assertNull(phone.got);
        assertThrows(IllegalStateException.class,()->phone.device.send(new byte[Wire.LENGTH]));
    }
    @Test public void corruptedMessagesCloseSession()throws Exception{
        connect(23);confirm(23);watch.device.send(new byte[Wire.LENGTH]);byte[] frame=watch.messages.remove();
        frame[1]^=1;assertThrows(Exception.class,()->phone.device.input(frame));assertFalse(phone.device.active());assertNull(phone.got);
    }
    @Test public void cannotAdmitIfSavingTheNewBindingFails() throws Exception {
        VisitCipher.Store offlineStore=new VisitCipher.Store(){
            public byte[] load(){return null;}
            public void save(byte[] keys)throws Exception{throw new java.io.IOException("storage unavailable");}
        };
        phone=new End(false,9351,offlineStore);watch=new End(true,9351,new Memory());
        watch.flush(phone,23);phone.flush(watch,23);watch.flush(phone,23);
        watch.device.confirm();watch.flush(phone,23);
        assertThrows(java.io.IOException.class,()->phone.device.confirm());
        assertFalse(phone.device.active());assertEquals(0,phone.opens);
        assertThrows(IllegalStateException.class,()->phone.device.send(new byte[Wire.LENGTH]));
    }
    @Test public void replayIsRejectedBySession()throws Exception{
        connect(185);confirm(185);watch.device.send(new byte[Wire.LENGTH]);byte[] frame=watch.messages.peek().clone();watch.flush(phone,185);
        phone.got=null;assertThrows(Exception.class,()->phone.device.input(frame));assertNull(phone.got);
    }
    @Test public void anotherInviteCannotAttach()throws Exception{
        phone=new End(false,4234);watch=new End(true,4235);watch.flush(phone,23);
        assertThrows(Exception.class,()->phone.flush(watch,23));assertFalse(watch.device.active());assertNull(watch.code);
    }
    @Test public void invitationNamespaceAndBoundedReassembly(){
        for(int id:new int[]{1000,6579,9999})assertEquals(id,VisitFrames.number(VisitFrames.advertisement(id)));
        assertEquals(-1,VisitFrames.number(VisitFrames.SERVICE));assertEquals(-1,VisitFrames.number(UUID.randomUUID()));
        assertEquals(-1,VisitFrames.number(null));
        Random rng=new Random(2354);
        for(int mtu:new int[]{23,25,47,98,185,517}){
            for(int n=1;n<=128;n++){
                byte[] pkt=new byte[n];rng.nextBytes(pkt);VisitFrames f=new VisitFrames();byte[] done=null;
                for(byte[] b:VisitFrames.split(pkt,mtu)){assertNull(done);done=f.receive(b);}
                assertArrayEquals(pkt,done);
            }
        }
    }
    @Test public void dropsTruncatedOrOutOfOrderData(){
        List<byte[]> f=VisitFrames.split(new byte[64],23);VisitFrames r=new VisitFrames();
        assertThrows(IllegalArgumentException.class,()->r.receive(f.get(1)));assertNull(r.receive(f.get(0)));
        assertThrows(IllegalArgumentException.class,()->r.receive(f.get(0)));
        assertThrows(IllegalArgumentException.class,()->new VisitFrames().receive(new byte[0]));
        assertThrows(IllegalArgumentException.class,()->new VisitFrames().receive(new byte[]{(byte)255,0,1}));
        assertThrows(IllegalArgumentException.class,()->VisitFrames.split(new byte[129],23));
    }
}
