package cn.qingbo.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** One application-level partner, independent of the OS Bluetooth bond table. */
final class LinkVault implements VisitCipher.Store {
    private static final Object LOCK=new Object();
    private static final String ALIAS="qingbo.link2.v1";
    private final SharedPreferences file;
    private final int id;
    private final long generation;
    private final boolean watch;
    private static SharedPreferences file(Context c){return c.getSharedPreferences("link2",Context.MODE_PRIVATE);}
    LinkVault(Context c,int number,boolean wrist){
        file=file(c);id=number;watch=wrist;generation=file.getLong("epoch",0);
    }
    static int number(Context c){
        SharedPreferences p=file(c);
        int n=p.getInt("id",0);
        return p.contains("box") && n>=1000 && n<=9999?n:0;
    }
    static boolean remembered(Context c){return number(c)!=0;}
    static void forget(Context c){
        synchronized(LOCK){
            SharedPreferences p=file(c);
            p.edit().clear().putLong("epoch",p.getLong("epoch",0)+1).apply();
            try{KeyStore ks=store();if(ks.containsAlias(ALIAS))ks.deleteEntry(ALIAS);}catch(Exception ignored){}
        }
    }
    private static KeyStore store()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);return ks;
    }
    private static SecretKey key(boolean create)throws Exception{
        KeyStore ks=store();
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        if(!create)throw new IllegalStateException("missing local identity");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).setKeySize(256).build());
        return generator.generateKey();
    }
    private byte[] context(){return ("qingbo/link2/v1/"+(watch?"watch/":"phone/")+id).getBytes(StandardCharsets.US_ASCII);}
    @Override public byte[] load() throws Exception{
        synchronized(LOCK){
            if(file.getLong("epoch",0)!=generation)throw new IllegalStateException("revoked");
            if(!file.contains("box"))return null;
            if(file.getInt("id",0)!=id)throw new IllegalStateException("wrong phone");
            byte[] blob=Base64.decode(file.getString("box",""),Base64.NO_WRAP);
            if(blob.length!=12+64+16)throw new IllegalStateException("bad identity");
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,blob,0,12));c.updateAAD(context());
            return c.doFinal(blob,12,blob.length-12);
        }
    }
    @Override public void save(byte[] record)throws Exception{
        if(record.length!=64||id<1000||id>9999)throw new IllegalArgumentException();
        synchronized(LOCK){
            if(generation!=file.getLong("epoch",0)||file.contains("box"))throw new IllegalStateException("association changed");
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,key(true));c.updateAAD(context());
            byte[] nonce=c.getIV();
            if(nonce.length!=12)throw new IllegalStateException("invalid nonce");
            byte[] ciphertext=c.doFinal(record),out=Arrays.copyOf(nonce,nonce.length+ciphertext.length);
            System.arraycopy(ciphertext,0,out,nonce.length,ciphertext.length);
            if(!file.edit().putString("box",Base64.encodeToString(out,Base64.NO_WRAP)).putInt("id",id).commit()){
                file.edit().remove("box").remove("id").apply();
                throw new IllegalStateException("could not store identity");
            }
        }
    }
}
