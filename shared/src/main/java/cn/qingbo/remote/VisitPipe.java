package cn.qingbo.remote;

import android.os.Handler;
import android.os.Looper;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Each GATT write/indication completes before the next one starts. Radio state is main-thread confined. */
abstract class VisitPipe implements AutoCloseable {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor(job -> new Thread(job,"QingBo-Visit"));
    private final VisitFrames frames=new VisitFrames();
    private final ArrayDeque<byte[]> tx=new ArrayDeque<>();
    private VisitCipher cipher;
    private boolean writing,started;
    private volatile boolean closed;
    private int queued;
    int mtu=VisitFrames.MIN_MTU;
    private final Runnable stalled=()->abort("蓝牙传输超时");
    interface Work {void run() throws Exception;}
    abstract boolean transmit(byte[] part);
    abstract void showCode(String code);
    abstract void approved();
    abstract void payload(byte[] data);
    abstract void failure(String why);
    private void post(Runnable task){main.post(()->{if(!closed)task.run();});}
    private final VisitCipher.Sink events=new VisitCipher.Sink(){
        @Override public void output(byte[] bytes){post(()->enqueue(bytes));}
        @Override public void compare(String code){post(()->showCode(code));}
        @Override public void authorized(){post(VisitPipe.this::approved);}
        @Override public void incoming(byte[] bytes){post(()->payload(bytes));}
    };
    private void work(Work task){
        if(closed)return;
        if(queued>=6){abort("连接异常，已停止");return;}
        queued++;
        worker.execute(()->{
            try{if(!closed)task.run();}
            catch(Exception|LinkageError bad){post(()->abort("验证失败，请重新邀请"));}
            finally{post(()->queued--);}
        });
    }
    void begin(boolean watch,int id,VisitCipher.Store store){
        if(started || closed)return;
        started=true;
        work(()->{cipher=new VisitCipher(watch,id,events,store);cipher.start();});
    }
    void confirm(){if(started)work(()->cipher.confirm());}
    void send(byte[] data){if(started)work(()->cipher.send(data));}
    void received(byte[] fragment) {
        if(closed)return;
        if(!started){abort("请重新发起连接");return;}
        try{
            byte[] data=frames.receive(fragment);
            if(data!=null)work(()->cipher.input(data));
        }catch(IllegalArgumentException malformed){abort("数据不完整，已断开");}
    }
    private void enqueue(byte[] packet){
        if(tx.size()>16){abort("连接繁忙，已停止");return;}
        tx.addAll(VisitFrames.split(packet,mtu));pump();
    }
    private void pump(){
        if(closed||writing||tx.isEmpty())return;
        writing=true;
        main.postDelayed(stalled,5000);
        try{if(transmit(tx.removeFirst()))return;}catch(RuntimeException ignored){}
        abort("蓝牙发送失败");
    }
    void written(boolean ok) {
        if(closed||!writing)return;
        main.removeCallbacks(stalled);writing=false;
        if(!ok){abort("蓝牙连接已中断");return;}
        pump();
    }
    private void abort(String text){if(!closed){close();failure(text);}}
    @Override public void close(){
        if(closed)return;closed=true;main.removeCallbacks(stalled);tx.clear();
        worker.execute(()->{if(cipher!=null)cipher.close();cipher=null;});
        worker.shutdown();
    }
}
