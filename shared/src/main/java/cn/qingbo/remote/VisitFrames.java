package cn.qingbo.remote;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Bounded reassembly for a single ordered BLE ATT connection. */
final class VisitFrames {
    static final UUID BASE=UUID.fromString("cdba3417-ec39-4ef2-b6b4-45d391a20000");
    static final UUID MASK=UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffff0000");
    static final UUID SERVICE=UUID.fromString("b830d462-c31d-445f-b35b-c9f01f557cb9");
    static final UUID IO=UUID.fromString("571daf7f-fbc2-4c58-87ef-5da3c71bac3f");
    static final UUID CCC=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    static final long INVITE=120000L, HANDSHAKE=25000L, IDLE=22000L;
    static final UUID SAVED=UUID.fromString("e8f48569-3ec6-4fb3-a2d2-6d76b9d50000");
    static final int MIN_MTU=23;
    static UUID advertisement(int id){
        return advertisement(id,false);
    }
    static UUID advertisement(int id,boolean saved){
        if(id<1000||id>9999)throw new IllegalArgumentException("invitation");
        UUID prefix=saved?SAVED:BASE;
        return new UUID(prefix.getMostSignificantBits(),prefix.getLeastSignificantBits()|id);
    }
    static int number(UUID service){
        if(service==null||service.getMostSignificantBits()!=BASE.getMostSignificantBits()||
                (service.getLeastSignificantBits()&MASK.getLeastSignificantBits())!=BASE.getLeastSignificantBits())return -1;
        int n=(int)(service.getLeastSignificantBits()&0xffff);
        return n>=1000&&n<=9999?n:-1;
    }
    static List<byte[]> split(byte[] message,int mtu) {
        if(message==null||message.length>VisitCipher.MAX||message.length==0)throw new IllegalArgumentException("length");
        int max=Math.min(VisitCipher.MAX,Math.max(MIN_MTU,mtu)-5);
        List<byte[]> list=new ArrayList<>();
        for(int i=0;i<message.length;i+=max){
            int n=Math.min(max,message.length-i);
            byte[] part=new byte[n+2];part[0]=(byte)message.length;part[1]=(byte)i;
            System.arraycopy(message,i,part,2,n);list.add(part);
        }
        return list;
    }
    private byte[] pending;
    private int cursor;
    byte[] receive(byte[] part){
        if(part==null||part.length<3||part.length>VisitCipher.MAX+2)throw new IllegalArgumentException("fragment");
        int len=part[0]&255,offset=part[1]&255,n=part.length-2;
        if(len==0 ||len>VisitCipher.MAX||offset!=cursor||offset+n>len||
                (pending!=null && pending.length!=len))throw new IllegalArgumentException("order");
        if(pending==null)pending=new byte[len];
        System.arraycopy(part,2,pending,cursor,n);
        cursor+=n;
        if(cursor<len)return null;
        byte[] complete=pending;pending=null;cursor=0;
        return complete;
    }
}
