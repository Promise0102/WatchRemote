package cn.qingbo.remote;

import com.southernstorm.noise.protocol.CipherStatePair;
import com.southernstorm.noise.protocol.HandshakeState;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/**
 * First use requires a local comparison action on both devices. Subsequent Noise XX
 * handshakes check the pinned remote static public key and create fresh traffic keys.
 * The four-digit advertising number is a public selector, never an authorization.
 */
final class VisitCipher implements AutoCloseable {
    interface Store {
        byte[] load() throws Exception;
        void save(byte[] keys) throws Exception;
    }
    private final Store store;
    private byte[] keys;
    private final boolean known;
    interface Sink {
        void output(byte[] message);
        void compare(String code);
        void authorized();
        void incoming(byte[] payload);
    }
    private final Sink sink;
    private final boolean watch;
    private HandshakeState handshake;
    private CipherStatePair channel;
    private boolean local,remote,open,closed;
    private static final byte PHONE_OK=0x50, WATCH_OK=0x57;
    private static final byte[] EMPTY=new byte[0];
    static final int MAX=128;
    VisitCipher(boolean watch,int number,Sink sink) throws Exception {
        this(watch,number,sink,null);
    }
    VisitCipher(boolean watch,int number,Sink sink,Store store) throws Exception {
        this.sink=sink;
        this.watch=watch;
        this.store=store;
        if(number<1000||number>9999)throw new IllegalArgumentException("invalid invitation");
        keys=store==null?null:store.load();
        known=keys!=null;
        if(known&&keys.length!=64)throw new IllegalStateException("invalid binding");
        handshake=new HandshakeState("Noise_XX_25519_ChaChaPoly_SHA256",
                watch?HandshakeState.INITIATOR:HandshakeState.RESPONDER);
        byte[] prologue=("cn.qingbo.remote/link2/1/"+number+(known?"/known":"/new")).getBytes(StandardCharsets.US_ASCII);
        handshake.setPrologue(prologue,0,prologue.length);
        if(known)handshake.getLocalKeyPair().setPrivateKey(keys,0);
        else handshake.getLocalKeyPair().generateKeyPair();
        handshake.start();
    }
    void start() throws Exception {
        try {advance();}catch(Exception e){close();throw e;}
    }
    private void advance() throws Exception {
        if(handshake.getAction()==HandshakeState.WRITE_MESSAGE) {
            byte[] out=new byte[MAX];
            int n=handshake.writeMessage(out,0,EMPTY,0,0);
            sink.output(Arrays.copyOf(out,n));
        }
        if(handshake.getAction()==HandshakeState.SPLIT) {
            byte[] other=new byte[32];
            handshake.getRemotePublicKey().getPublicKey(other,0);
            if(known) {
                if(!java.security.MessageDigest.isEqual(other,Arrays.copyOfRange(keys,32,64)))
                    throw new IllegalStateException("unrecognized second phone");
            } else if(store!=null) {
                keys=new byte[64];
                handshake.getLocalKeyPair().getPrivateKey(keys,0);
                System.arraycopy(other,0,keys,32,32);
            }
            channel=handshake.split();
            byte[] hash=handshake.getHandshakeHash();
            long code=ByteBuffer.wrap(hash).getInt()&0xffffffffL;
            handshake.destroy();handshake=null;
            if(known)confirm();
            else sink.compare(String.format(Locale.ROOT,"%06d",code%1000000L));
        }
    }
    void input(byte[] data) throws Exception {
        if(closed)return;
        try {
            if(data==null||data.length==0||data.length>MAX) throw new IllegalArgumentException("bad message");
            if(handshake!=null) {
                if(handshake.getAction()!=HandshakeState.READ_MESSAGE ||
                        handshake.readMessage(data,0,data.length,new byte[MAX],0)!=0)
                    throw new IllegalStateException("unexpected handshake payload");
                advance();return;
            }
            byte[] result=new byte[MAX];
            int len=channel.getReceiver().decryptWithAd(null,data,0,result,0,data.length);
            if(!open) {
                if(remote || len!=1 || result[0]!=(watch?PHONE_OK:WATCH_OK))
                    throw new IllegalStateException("session not authorized");
                remote=true;promote();return;
            }
            if(len!=Wire.LENGTH)throw new IllegalArgumentException("unexpected length");
            sink.incoming(Arrays.copyOf(result,len));
        } catch(Exception err) {close();throw err;}
    }
    void confirm() throws Exception {
        if(closed||channel==null||local)return;
        local=true;
        try {encrypt(new byte[]{watch?WATCH_OK:PHONE_OK});promote();}
        catch(Exception err){close();throw err;}
    }
    private void promote() throws Exception {
        if(local && remote && !open && !closed){
            if(!known && store!=null)store.save(keys);
            wipe();open=true;sink.authorized();
        }
    }
    private void wipe(){if(keys!=null){Arrays.fill(keys,(byte)0);keys=null;}}
    private void encrypt(byte[] src)throws Exception{
        byte[] out=new byte[src.length+channel.getSender().getMACLength()];
        int n=channel.getSender().encryptWithAd(null,src,0,out,0,src.length);
        if(n!=out.length)throw new IllegalStateException("unexpected cipher output");
        sink.output(out);
    }
    void send(byte[] frame)throws Exception{
        if(!open||closed||frame==null||frame.length!=Wire.LENGTH)
            throw new IllegalStateException("session not open");
        try {encrypt(frame);} catch(Exception err){close();throw err;}
    }
    boolean active(){return open && !closed;}
    @Override public void close(){
        if(closed)return;
        closed=true;open=local=remote=false;wipe();
        if(handshake!=null){handshake.destroy();handshake=null;}
        if(channel!=null){channel.destroy();channel=null;}
    }
}
