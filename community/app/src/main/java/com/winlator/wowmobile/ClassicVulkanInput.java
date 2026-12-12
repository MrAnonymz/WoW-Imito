package com.winlator.wowmobile;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.CancellationSignal;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Bounded document-provider I/O. A provider ignoring cancellation cannot hold
 * the import caller/client lease forever or create an unbounded pool of threads. */
final class ClassicVulkanInput {
    private static final long TIMEOUT_MILLIS=120000;
    private static final ThreadPoolExecutor IO=pool("ImitoDriverDocument",true);
    private static final ThreadPoolExecutor CANCEL=pool("ImitoDriverDocumentCancel",false);
    private ClassicVulkanInput() {}
    private static ThreadPoolExecutor pool(String name,boolean queued){
        ThreadPoolExecutor pool=new ThreadPoolExecutor(queued?2:0,2,30,TimeUnit.SECONDS,
                queued?new ArrayBlockingQueue<>(2):new SynchronousQueue<>(),r->{
            Thread thread=new Thread(r,name);thread.setDaemon(true);return thread;
        },new ThreadPoolExecutor.AbortPolicy());
        pool.allowCoreThreadTimeOut(true);return pool;
    }
    static InputStream open(Context context,Uri uri,BooleanSupplier cancelled,
                            Consumer<Runnable> registerCancel)throws IOException {
        return open(context,uri,cancelled,registerCancel,TIMEOUT_MILLIS);
    }
    static InputStream open(Context context,Uri uri,BooleanSupplier cancelled,
                            Consumer<Runnable> registerCancel,long timeoutMillis)throws IOException {
        if(context==null||uri==null||cancelled==null||registerCancel==null||timeoutMillis<=0||timeoutMillis>TIMEOUT_MILLIS)
            throw new IOException("Invalid driver document request.");
        Owner owner=new Owner(cancelled,timeoutMillis);
        registerCancel.accept(owner::cancel);
        try {
            owner.await(()->{
                owner.check();
                AssetFileDescriptor descriptor=context.getContentResolver().openAssetFileDescriptor(uri,"r",owner.signal);
                if(descriptor==null)throw new IOException("Driver document unavailable.");
                InputStream input;
                try {
                    // Framework stream preserves both asset startOffset and declaredLength.
                    input=new FilterInputStream(descriptor.createInputStream()) {
                        @Override public void close()throws IOException {
                            try {super.close();}finally {descriptor.close();}
                        }
                    };
                } catch(Exception | Error failure) {
                    try {descriptor.close();}catch(IOException closing){failure.addSuppressed(closing);}
                    throw failure;
                }
                synchronized(owner){
                    if(!owner.closed&&!owner.cancelled.getAsBoolean()&&System.nanoTime()<owner.deadline){
                        owner.input=input;return null;
                    }
                }
                input.close();throw cancelled();
            });
            return new DocumentInput(owner);
        } catch(IOException failure){owner.close();throw failure;}
    }
    private static InterruptedIOException cancelled(){return new InterruptedIOException("Driver document cancelled or timed out.");}
    private static final class Owner {
        final BooleanSupplier cancelled;
        final CancellationSignal signal=new CancellationSignal();
        final AtomicBoolean signalRequested=new AtomicBoolean();
        final long deadline;
        InputStream input;
        boolean reading;
        volatile boolean closed;
        Owner(BooleanSupplier cancelled,long timeoutMillis){
            this.cancelled=cancelled;deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        }
        void check()throws IOException {
            if(closed||cancelled.getAsBoolean()||Thread.currentThread().isInterrupted()||System.nanoTime()>=deadline)throw cancelled();
        }
        void cancel(){
            closed=true;
            // CancellationSignal may make a remote Binder call. Never execute it
            // on MAIN, or on the worker currently blocked inside that provider.
            if(signalRequested.compareAndSet(false,true))try {CANCEL.execute(signal::cancel);}
            catch(RejectedExecutionException saturated){/* Caller still has its own deadline. */}
        }
        <T>T await(java.util.concurrent.Callable<T> operation)throws IOException {
            check();final Future<T> future;
            try {future=IO.submit(operation);}
            catch(RejectedExecutionException occupied){throw new IOException("Driver document workers are unavailable.");}
            try {
                while(true){
                    check();long remaining=deadline-System.nanoTime();
                    if(remaining<=0)throw cancelled();
                    try {
                        T result=future.get(Math.min(remaining,TimeUnit.MILLISECONDS.toNanos(250)),TimeUnit.NANOSECONDS);
                        check();return result;
                    }catch(TimeoutException pending){/* Recheck cancellation even when a provider ignores its signal. */}
                }
            }catch(InterruptedException interrupted){
                Thread.currentThread().interrupt();cancel();future.cancel(true);IO.remove((Runnable)future);throw cancelled();
            }catch(ExecutionException failed){
                Throwable cause=failed.getCause();
                if(cause instanceof IOException)throw (IOException)cause;
                throw new IOException("Unable to read driver document.");
            }catch(IOException failure){cancel();future.cancel(true);IO.remove((Runnable)future);throw failure;}
        }
        Chunk read(int maximum)throws IOException {
            return await(()->{
                final InputStream raw;
                synchronized(this){check();raw=input;if(raw==null)throw cancelled();reading=true;}
                try {
                    byte[] bytes=new byte[Math.min(maximum,65536)];
                    int count=raw.read(bytes);
                    return new Chunk(bytes,count);
                }finally{
                    InputStream discarded=null;
                    synchronized(this){reading=false;if(closed){discarded=input;input=null;}}
                    if(discarded!=null)discarded.close();
                }
            });
        }
        void close()throws IOException {
            InputStream discarded=null;
            synchronized(this){closed=true;if(!reading){discarded=input;input=null;}}
            // The import caller is an IO thread. If a read is still blocked, its
            // worker owns closure after returning; never close/reuse its live fd.
            if(discarded!=null)discarded.close();
        }
    }
    private static final class Chunk {
        final byte[] bytes;final int count;
        Chunk(byte[] bytes,int count){this.bytes=bytes;this.count=count;}
    }
    private static final class DocumentInput extends InputStream {
        final Owner owner;
        DocumentInput(Owner owner){this.owner=owner;}
        @Override public synchronized int read()throws IOException {
            byte[] one=new byte[1];int count;
            do {count=read(one,0,1);}while(count==0);
            return count<0?-1:one[0]&255;
        }
        @Override public synchronized int read(byte[] bytes,int offset,int length)throws IOException {
            if(bytes==null)throw new NullPointerException();
            if(offset<0||length<0||offset>bytes.length-length)throw new IndexOutOfBoundsException();
            if(length==0)return 0;
            try {
                Chunk chunk=owner.read(length);
                // A cancelled late read writes only its private buffer, never a
                // caller buffer that could already have been reused elsewhere.
                if(chunk.count>0)System.arraycopy(chunk.bytes,0,bytes,offset,chunk.count);
                return chunk.count;
            }catch(IOException failure){owner.close();throw failure;}
        }
        @Override public void close()throws IOException {owner.close();}
    }
}
